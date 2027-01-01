"""Offline check for advancing Peloton Tread graphs (#1). No login or polling.

Compare two responses for the same workout. Sample offsets measure workout
time, not wall time. Even an advancing pair cannot establish sensor latency,
belt motion, or safety-key state. Never send these values to the recorder.
"""
from typing import NamedTuple

from peloton_history import label, number, speed_mph, speed_series


class Sample(NamedTuple):
    elapsed: int
    mph: float
    incline: float


def sample_tail(graph):
    """Use only explicit, aligned samples. Never fill a gap from an older row."""
    if not isinstance(graph, dict):
        return None
    offsets = graph.get("seconds_since_pedaling_start")
    metrics = graph.get("metrics")
    if not isinstance(offsets, list) or not offsets or not isinstance(metrics, list):
        return None
    if not all(isinstance(m, dict) for m in metrics):
        return None
    previous = -1
    for offset in offsets:
        if type(offset) is not int or offset <= previous:
            return None
        previous = offset

    def last(metric):
        values = metric.get("values")
        if isinstance(values, list) and len(values) == len(offsets):
            return values[-1]
        return None

    # An explicit top-level series wins over pace alternatives. Never
    # guess between two candidates at the same priority.
    speeds = [m for m in metrics if m.get("slug") == "speed"] or list(speed_series(metrics))
    grades = [m for m in metrics if m.get("slug") == "incline"]
    if len(speeds) != 1 or len(grades) != 1:
        return None
    speed = speeds[0]
    grade = grades[0]
    if label(grade.get("display_unit") or grade.get("unit")) != "%":
        return None
    mph, incline = speed_mph(speed, last(speed)), last(grade)
    if mph is None or not number(incline):
        return None
    return Sample(offsets[-1], mph, incline)


def same_active_tread(first_detail, second_detail):
    """Require two consistent, unpaused Tread workout descriptions."""
    if not isinstance(first_detail, dict) or not isinstance(second_detail, dict):
        return False
    for field in ("id", "user_id"):
        value = first_detail.get(field)
        if not isinstance(value, str) or not value or value != second_detail.get(field):
            return False
    return (first_detail.get("start_time") == second_detail.get("start_time")
            and first_detail.get("device_type") == second_detail.get("device_type") in ("home_tread", "prism")
            and first_detail.get("fitness_discipline") == second_detail.get("fitness_discipline") in ("running", "walking")
            and all(d.get("status") == "IN_PROGRESS" and d.get("is_paused") is False
                    for d in (first_detail, second_detail)))


def advancing_sample(first_detail, first_graph, second_detail, second_graph):
    """Return the newer pair only if both snapshots show one active Tread workout."""
    if not same_active_tread(first_detail, second_detail):
        return None
    before, after = sample_tail(first_graph), sample_tail(second_graph)
    if before is None or after is None or after.elapsed <= before.elapsed:
        return None
    return after
