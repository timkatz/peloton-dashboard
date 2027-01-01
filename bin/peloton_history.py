"""Export recent, completed workouts alongside an existing Peloton connector.

Only the connector handles authentication. The companion gets a separate,
read-only directory containing a small snapshot, never the connector session.
"""
import argparse
import hashlib
import importlib.util
import json
import math
import os
from pathlib import Path
import re
import sys
import tempfile
import time

WINDOW = 7 * 86400
PAGE = 25
SUMMARY_VERSION = 3


def fingerprint(value):
    if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9_-]{1,128}", value):
        raise ValueError("invalid identifier")
    return hashlib.sha256(value.encode()).hexdigest()


def get(session, path):
    res = session.get("https://api.onepeloton.com/api/" + path, timeout=25, allow_redirects=False)
    if res.status_code != 200:
        raise ValueError("request failed")
    data = res.json()
    if not isinstance(data, dict):
        raise ValueError("invalid response")
    return data


def number(v):
    return type(v) in (float, int) and math.isfinite(v) and v >= 0


def label(v):
    return v.strip()[:200] if isinstance(v, str) else ""


def speed_series(metrics):
    """Prefer the primary speed series, then Tread's alternative under pace."""
    for item in metrics:
        if item.get("slug") == "speed":
            yield item
    for item in metrics:
        alternatives = item.get("alternatives")
        if item.get("slug") == "pace" and isinstance(alternatives, list):
            for alt in alternatives:
                if isinstance(alt, dict) and alt.get("slug") == "speed":
                    yield alt


def speed_mph(item, value):
    unit = label(item.get("display_unit") or item.get("unit")).lower()
    if number(value):
        if unit in ("mph", "mi/h"):
            return value
        if unit in ("kph", "km/h", "kmh"):
            return value / 1.609344
    return None


def summary(w, graph):
    ride = w.get("ride") or {}
    title = label(ride.get("title") or w.get("name"))
    coach = label((ride.get("instructor") or {}).get("name"))
    kind = label(w.get("fitness_discipline")).replace("_", " ").title()
    row = {"title": title, "kind": kind, "coach": coach if coach.casefold() != title.casefold() else ""}
    if number(w.get("total_work")) and w["total_work"]:
        row["output_kj"] = round(w["total_work"] / 1000, 1)
    for item in graph["summaries"]:
        v, slug = item.get("value"), item.get("slug")
        unit = label(item.get("display_unit") or item.get("unit")).lower()
        if not number(v):
            continue
        if slug == "distance" and unit in ("mi", "miles", "km", "kilometers", "m"):
            row["miles"] = round(v / {"km": 1.609344, "kilometers": 1.609344, "m": 1609.344}.get(unit, 1), 2)
        elif slug == "calories":
            row["calories"] = v
        elif slug == "total_output" and unit == "kj":
            row.setdefault("output_kj", v)
    for speed in speed_series(graph["metrics"]):
        mph = speed_mph(speed, speed.get("average_value"))
        if mph is not None:
            row["mph"] = round(mph, 1)
            break
    for item in graph["metrics"]:
        v, slug = item.get("average_value"), item.get("slug")
        unit = label(item.get("display_unit") or item.get("unit")).lower()
        if slug == "heart_rate":
            for field, value in (("bpm", v), ("peak", item.get("max_value"))):
                if number(value) and 0 < value <= 300:
                    row[field] = round(value)
        elif number(v):
            if slug == "pace" and unit in ("min/mi", "min/km") and v > 0:
                # The Just Run graph reports decimal minutes per unit. Prefer
                # explicit speed if the graph supplies both, in either order.
                mph = 60 / v / (1.609344 if unit == "min/km" else 1)
                if 0.05 <= mph <= 35:
                    row.setdefault("mph", round(mph, 1))
            elif slug == "incline" and unit == "%":
                row["incline"] = v
                if number(item.get("max_value")):
                    row["peak_grade"] = item["max_value"]
            elif slug == "output" and unit in ("w", "watts"):
                row["watts"] = v
            elif slug == "cadence" and unit == "rpm":
                row["cadence"] = v
            elif slug == "resistance" and unit == "%":
                row["resistance"] = v
    return row


def recent(session, uid, now):
    seen = set()
    for page in range(10):
        result = get(session, f"user/{uid}/workouts?joins=ride,ride.instructor&limit={PAGE}&page={page}")
        rows = result["data"]
        if not isinstance(rows, list):
            raise ValueError("invalid page")
        if not rows:
            return
        before = len(seen)
        for w in rows:
            if w.get("user_id", uid) != uid:
                raise ValueError("wrong account")
            key = fingerprint(w["id"])
            if key in seen:
                continue
            seen.add(key)
            if w.get("status") != "COMPLETE":
                continue
            start = w.get("start_time") or w.get("created_at")
            end = w.get("end_time")
            if not number(start) or not now - WINDOW <= start < now:
                continue
            if not number(end) or not start < end <= now - 120:
                continue
            yield key, w, start, end
        if len(seen) == before:
            raise ValueError("repeated page")
        if all(number(w.get("created_at")) and w["created_at"] < now - WINDOW for w in rows):
            return
        if result.get("show_next") is False or (len(rows) < PAGE and not result.get("show_next")):
            return
    raise ValueError("page limit reached")


def publish(session, uid, account, directory, now):
    if fingerprint(uid) != account or get(session, "me")["id"] != uid:
        raise ValueError("wrong account")
    path = directory / "completed.json"
    previous = json.loads(path.read_text()) if path.exists() else {}
    if previous and previous.get("account") != account:
        raise ValueError("wrong directory")
    cached = {r["key"]: r for r in previous.get("workouts", [])} if previous.get("version") == SUMMARY_VERSION else {}
    workouts = []
    incomplete = False
    for key, w, start, end in recent(session, uid, now):
        if key in cached:
            workouts.append(cached[key])
            continue
        try:
            graph = get(session, f"workout/{w['id']}/performance_graph?every_n=1000")
            if not isinstance(graph.get("metrics"), list) or not isinstance(graph.get("summaries"), list):
                raise ValueError("incomplete summary")
            details = summary(w, graph)
        except Exception:
            # Avoid saving an incomplete, immutable row. Retry it on the next pull.
            incomplete = True
            continue
        duration = w.get("pedaling_duration")
        if not number(duration) or not 0 < duration <= end - start:
            duration = end - start
        created = w.get("created_at")
        workouts.append(dict(details, key=key, start=start,
                             created=created if number(created) else start, seconds=duration))
    payload = {"version": SUMMARY_VERSION, "account": account, "updated": now, "workouts": workouts, "incomplete": incomplete}
    with tempfile.NamedTemporaryFile(mode="w", dir=directory, delete=False) as tmp:
        try:
            json.dump(payload, tmp, allow_nan=False)
            tmp.flush()
            os.fsync(tmp.fileno())
            os.replace(tmp.name, path)
        finally:
            Path(tmp.name).unlink(missing_ok=True)
    return not incomplete


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("connector", type=Path)
    parser.add_argument("--identify", action="store_true", help="print the account fingerprint only")
    parser.add_argument("--directory", type=Path)
    args = parser.parse_args()
    account = os.environ.get("PELOTON_ACCOUNT_SHA256", "")
    if not args.identify and (not args.directory or not re.fullmatch("[0-9a-f]{64}", account)):
        parser.error("set PELOTON_ACCOUNT_SHA256 and --directory")
    spec = importlib.util.spec_from_file_location("history_source", args.connector)
    connector = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(connector)
    connector.load_env()
    session, uid = connector.get_session()
    if args.identify:
        if get(session, "me")["id"] != uid:
            raise ValueError("wrong account")
        print(fingerprint(uid))
    else:
        if not publish(session, uid, account, args.directory, int(time.time())):
            sys.exit("Some workout summaries were unavailable. The next sync will retry them.")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        sys.exit("Peloton sync failed. Check connector access, account and private export directory.")
