"""One opt-in account check. No device access, recorder, background job or export."""
import argparse
import contextlib
import importlib.util
import io
import os
from pathlib import Path
import re
import sys
import time

from peloton_history import fingerprint, get, number
from peloton_progress import same_active_tread, sample_tail


def observe(session, uid, account, *, wait_for_first_minute=False, wait=time.sleep, clock=time.time):
    """Compare up to three intervals of an existing workout. Return timing only."""
    if fingerprint(uid) != account or get(session, "me").get("id") != uid:
        raise ValueError("Account mismatch")
    rows = get(session, f"user/{uid}/workouts?limit=1&page=0").get("data")
    if not isinstance(rows, list) or len(rows) != 1:
        return "No unique latest workout."
    row = rows[0]
    if row.get("user_id") != uid or row.get("status") != "IN_PROGRESS":
        return "No active workout for the configured account."
    key = row["id"]
    fingerprint(key)  # Validate the path segment before constructing a URL.
    path = f"workout/{key}"
    initial = get(session, path)
    start = initial.get("start_time")
    now = clock()
    if not number(start) or start <= 0 or start > now:
        return "No verified workout start."

    def active(detail):
        return (detail.get("id") == key and detail.get("user_id") == uid
                and same_active_tread(initial, detail))

    if not active(initial):
        return "No verified unpaused Tread session."

    # Some Peloton graphs start empty. Never wait for a new workout or
    # change the workout ID if this one ends during the initial delay.
    delay = max(0, start + 60 - now) if wait_for_first_minute else 0
    if delay:
        wait(delay)
        if not active(get(session, path)):
            return "Session changed or paused. Comparison discarded."

    previous_offset = None
    last_offset = -1
    paired = unchanged = advances = near = 0
    for index in range(4):
        if index:
            wait(10)
            if not active(get(session, path)):
                return "Session changed or paused. Comparison discarded."
        graph = get(session, path + "/performance_graph?every_n=1")
        received = clock()
        # A graph can become available only at Finish. Verify activity
        # again after each response, including the last one.
        detail = get(session, path)
        if not active(detail):
            return "Session changed or paused. Comparison discarded."
        tail = sample_tail(graph)
        if tail is None:
            # Don't bridge a missing graph or forget the last verified clock.
            previous_offset = None
            continue
        if tail.elapsed < last_offset or tail.elapsed > received - start + 2:
            return "Inconsistent graph clock. Comparison discarded."
        paired += 1
        last_offset = tail.elapsed
        if previous_offset is not None:
            if tail.elapsed == previous_offset:
                unchanged += 1
            else:
                advances += 1
                near += int(abs(received - start - tail.elapsed) <= 5)
        previous_offset = tail.elapsed
    return (f"Graphs with timestamped speed and incline: {paired}/4. "
            f"Intervals with advancing speed and incline samples: {advances}/3. "
            f"Unchanged timestamp: {unchanged}/3. "
            f"Missing a comparable pair: {3 - advances - unchanged}/3. "
            f"Within five seconds of wall-clock elapsed time: {near}/3. "
            "Pauses and clock differences affect this comparison. "
            "Sensor latency and safety-key state are unknown.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("connector", type=Path, help="trusted Peloton connector")
    parser.add_argument("--wait-for-first-minute", action="store_true",
                        help="if already active, wait until one minute after workout start before sampling")
    args = parser.parse_args()
    account = os.environ.get("PELOTON_ACCOUNT_SHA256", "")
    if not re.fullmatch("[0-9a-f]{64}", account):
        parser.error("set PELOTON_ACCOUNT_SHA256 before connecting")
    with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
        try:
            spec = importlib.util.spec_from_file_location("progress_source", args.connector)
            source = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(source)
            source.load_env()
            session, uid = source.get_session()
            report = observe(session, uid, account, wait_for_first_minute=args.wait_for_first_minute)
        except SystemExit:
            # A connector can exit with a private diagnostic as its message.
            raise ValueError("Connector exited") from None
    print(report)


if __name__ == "__main__":
    try:
        main()
    except Exception:
        sys.exit("No verified account comparison. Check connector access and configuration.")
