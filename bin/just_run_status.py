"""Read the already-running Stride debug reader's aggregate counters only (#1, #2).

No listener activation, screen access, saved reports or changes to Android.
"""
import argparse
from pathlib import Path
import os
import re
import subprocess
import sys
import time

from tread_status import describe, metadata


ROOT = Path(__file__).resolve().parents[1]
COUNTS = ("scans", "readable", "bothLabels", "displayPairs", "directMaps",
          "directPairs", "speedDiffers", "inclineDiffers", "keyFields")
VALID = re.compile(
    r"StrideReader (registration=unknown|windows=(true|false) viewIds=(true|false) announcements=(true|false)) "
    r"reader=(off|on workoutWindow=(true|false)" + "".join(" " + k + "=[0-9]{1,10}" for k in COUNTS) + ")"
)
QUERY = (
    "dumpsys activity service dev.local.workoutdash/.JustRunService stride-counts 2>/dev/null "
    "| sed -n 's/^[[:space:]]*\\(StrideReader [a-zA-Z0-9= ]*\\)$/\\1/p'"
)
DIRECT_QUERY = (
    "dumpsys activity service dev.local.workoutdash/.ReturnButtonService stride-direct 2>/dev/null "
    "| sed -n 's/^[[:space:]]*\\(StrideDirect [a-zA-Z0-9= ]*\\)$/\\1/p'"
)
DIRECT_FIELDS = ("maps", "speeds", "inclines", "pairs", "counters", "speedDiffers", "inclineDiffers", "keyFields")
ZERO_FIELDS = ("ambiguousSpeeds", "ambiguousInclines")
DIRECT_LINE = re.compile("StrideDirect interval=([a-f0-9]{32})"
                         + "".join(" " + k + "=([0-9]{1,12})" for k in DIRECT_FIELDS)
                         + "(?:" + "".join(" " + k + "=([0-9]{1,12})" for k in ZERO_FIELDS) + ")?")


def validate_counts(values):
    scans, readable, labels, display, maps, pairs, speed, incline, keys = (values[k] for k in COUNTS)
    # One asynchronous scan may still be in flight at either boundary.
    if not (min(values.values()) >= 0 and display <= labels <= readable <= scans + 1
            and max(speed, incline) <= pairs <= maps and keys <= maps):
        raise ValueError("inconsistent counters")


def counts(line):
    fields = dict(field.split("=") for field in line.split()[1:])
    return {k: int(fields[k]) for k in COUNTS}


def checked(text):
    line = text.strip()
    if not VALID.fullmatch(line):
        raise ValueError("unverified reader report")
    if "reader=on " in line:
        values = counts(line)
        validate_counts(values)
        if values["readable"] > values["scans"] or ("workoutWindow=false" in line and values["scans"]):
            raise ValueError("inconsistent report")
    return line


def _shell(*args):
    target = next((s.split("=", 1)[1].strip().strip('"').strip("'")
                   for s in (ROOT / ".env").read_text().splitlines() if s.startswith("TREAD_ADB=")), "")
    if not re.fullmatch(r"[a-zA-Z0-9_.:-]+", target):
        raise ValueError("invalid target")
    adb = Path(os.environ.get("ANDROID_HOME", "/opt/homebrew/share/android-commandlinetools")) / "platform-tools/adb"
    result = subprocess.run([str(adb), "-s", target, "shell", *args], check=True,
                            text=True, capture_output=True, timeout=10)
    return result.stdout


def read():
    return checked(_shell(QUERY))


def service_status():
    return describe(_shell("dumpsys", "activity", "services",
                           "com.onepeloton.workoutservices.app").splitlines())


def direct_counts(row):
    m = DIRECT_LINE.fullmatch(row.strip())
    if not m:
        raise ValueError("missing direct counts")
    return m[1], tuple(int(v) for v in m.groups()[1:] if v is not None)


def validate_direct(values):
    maps, speeds, grades, pairs, counters, speed, grade, keys, *zeros = values
    if (min(values) < 0 or max(counters, speed, grade) > pairs or pairs > min(speeds, grades)
            or speeds + grades - pairs > maps or keys > maps
            or (zeros and (speeds + zeros[0] > maps or grades + zeros[1] > maps))):
        raise ValueError("inconsistent direct counts")


def observe_direct(fetch=lambda: _shell(DIRECT_QUERY), wait=time.sleep):
    first = fetch().strip()
    if first == "StrideDirect detached":
        return "No attached direct listener. No counts compared."
    interval, previous = direct_counts(first)
    validate_direct(previous)
    fields = DIRECT_FIELDS if len(previous) == len(DIRECT_FIELDS) else DIRECT_FIELDS + ZERO_FIELDS
    baseline = previous
    totals = [0] * len(previous)
    paired = 0
    for _ in range(3):
        wait(5)
        row = fetch().strip()
        if row == "StrideDirect detached":
            return "Direct listener detached. Comparison discarded."
        current, values = direct_counts(row)
        if current != interval:
            return "Direct listener changed. Comparison discarded."
        if len(values) != len(previous):
            raise ValueError("direct count format changed")
        delta = [b - a for a, b in zip(previous, values)]
        validate_direct(delta)
        paired += int(delta[DIRECT_FIELDS.index("pairs")] > 0)
        totals = [a + b for a, b in zip(totals, delta)]
        previous = values
    def summary(counts):
        return " ".join(f"{name}={n}" for name, n in zip(fields, counts))

    return (f"Already received by this listener before sampling — {summary(baseline)}\n"
            f"Intervals with new paired callbacks: {paired}/3\n"
            f"New during sampling — {summary(totals)}"
            + "\nDelivery counts only. Repeated values, units, sensor freshness and key state are unverified.")


def observe(fetch=read, wait=time.sleep, *, first=None):
    """Compare existing counters only. Stop immediately on opt-out or a detected reset."""
    first = checked(fetch() if first is None else first)
    if first.endswith("reader=off"):
        return first + "\nNo active reader interval. No samples checked."
    previous = counts(first)
    seen = "workoutWindow=true" in first
    totals = dict.fromkeys(COUNTS, 0)
    intervals = display_intervals = 0
    for _ in range(3):
        wait(5)
        line = checked(fetch())
        if line.endswith("reader=off"):
            return "Reader stopped. Comparison discarded."
        if line.split(" reader=")[0] != first.split(" reader=")[0] or (seen and "workoutWindow=false" in line):
            raise ValueError("reader changed")
        seen = "workoutWindow=true" in line
        current = counts(line)
        delta = {k: current[k] - previous[k] for k in COUNTS}
        validate_counts(delta)
        intervals += int(delta["directPairs"] > 0)
        display_intervals += int(delta["displayPairs"] > 0)
        for key in COUNTS:
            totals[key] += delta[key]
        previous = current
    return (f"Intervals with new direct pairs: {intervals}/3\n"
            + f"Intervals with display matches: {display_intervals}/3 (may be targets)\n"
            + " ".join(f"{k}={totals[k]}" for k in COUNTS)
            + "\nCounts show delivery only. Sensor freshness and key position remain unknown.")


def watch(seconds, *, both=False, fetch=read, status=service_status, wait=time.sleep,
          clock=time.monotonic, emit=print):
    """The display reader is independent of whether Peloton publishes metrics."""
    if not 1 <= seconds <= 1200:
        raise ValueError("invalid watch duration")
    start = clock()
    previous = None
    samples = 0
    enabled = False

    def sample():
        nonlocal previous, samples
        summary = status()
        samples += 1
        if summary != previous:
            emit(f"+{int(clock() - start)}s {summary}", flush=True)
            previous = summary
        return "stride=binder-present" in summary.split()

    def next_report():
        sample()
        return fetch()

    while True:
        bound = sample()
        if both or bound:
            first = checked(fetch())
            if enabled and first.endswith("reader=off"):
                return "Reader stopped. Comparison discarded."
            enabled = "reader=on " in first
            if bound or "workoutWindow=true" in first:
                return observe(next_report, wait, first=first)
            if not enabled:
                # Don't poll an opted-out reader while waiting for the service.
                both = False
        remaining = seconds - (clock() - start)
        if remaining <= 0:
            return f"No confirmed Stride binder across {samples} samples. Delivery unverified."
        wait(min(5, remaining))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--direct", action="store_true", help="compare passive listener counts without accessibility")
    mode.add_argument("--observe", action="store_true", help="compare three five-second intervals while already opted in")
    mode.add_argument("--watch", type=int, help="wait for a Stride service connection")
    mode.add_argument("--watch-both", type=int, help="also check an independently opted-in Just Run reader")
    args = parser.parse_args()
    try:
        if args.direct or args.watch is not None or args.watch_both is not None:
            if _shell("getprop", "ro.product.model").strip() != "PLTN-TTR01":
                sys.exit("No verified Tread connection.")
            packages = _shell("pm", "list", "packages", "--show-versioncode", "com.onepeloton.workoutservices.app")
            if metadata("version", packages.splitlines()) != "workout-services=1041598":
                sys.exit("Unverified Workout Services build.")
            if args.direct:
                print(observe_direct())
            else:
                both = args.watch_both is not None
                print(watch(args.watch_both if both else args.watch, both=both))
        else:
            print(observe() if args.observe else read())
    except (ValueError, OSError, subprocess.SubprocessError):
        sys.exit("No verified Stride reader report. Missing data is inconclusive.")
