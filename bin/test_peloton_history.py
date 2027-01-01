"""No network calls, connector imports, credentials or real workouts."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from urllib.parse import urlparse, parse_qs

from peloton_history import fingerprint, publish, summary
from peloton_progress import Sample, advancing_sample
from check_peloton_progress import observe

NOW = 1800000000
UID = "sample-account"
ACCOUNT = fingerprint(UID)
DONE = dict(id="sample", user_id=UID, status="COMPLETE", created_at=NOW-3600,
            start_time=NOW-3595, end_time=NOW-1800, pedaling_duration=1740,
            fitness_discipline="walking", ride={"title": "Sample Walk"},
            total_work=40000, email="private-field")
GRAPH = dict(summaries=[dict(slug="distance", value=1.609344, display_unit="km")],
             metrics=[dict(slug="heart_rate", average_value=105, max_value=120),
                      dict(slug="speed", average_value=4.828, display_unit="km/h"),
                      dict(slug="incline", average_value=2.5, display_unit="%")])


class Session:
    def __init__(self):
        self.uid, self.graphs, self.fail = UID, 0, False

    def get(self, url, *, timeout, allow_redirects):
        assert url.startswith("https://api.onepeloton.com/api/") and not allow_redirects and timeout > 0
        path = urlparse(url)
        if path.path == "/api/me":
            result = {"id": self.uid}
        elif path.path == f"/api/user/{UID}/workouts":
            if parse_qs(path.query)["page"] == ["0"]:
                result = {"data": [dict(DONE, id="pending", status="IN_PROGRESS"),
                                   dict(DONE, id="just-ended", end_time=NOW-20)], "show_next": True}
            else:
                result = {"data": [DONE, DONE], "show_next": False}
        elif path.path == "/api/workout/sample/performance_graph":
            self.graphs += 1
            if self.fail:
                raise ValueError("sensitive-error")
            result = GRAPH
        else:
            raise AssertionError("unexpected route")
        return type("Response", (), {"status_code": 200, "json": lambda self: result})()


class ExportTest(unittest.TestCase):
    def test_retry_cache_and_scope(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            path = directory / "completed.json"
            session = Session()
            session.fail = True
            self.assertFalse(publish(session, UID, ACCOUNT, directory, NOW))
            self.assertEqual(json.loads(path.read_text())["workouts"], [])
            self.assertNotIn("sensitive-error", path.read_text())
            session.fail = False
            for i in (1, 2):
                self.assertTrue(publish(session, UID, ACCOUNT, directory, NOW+i))
            self.assertEqual(session.graphs, 2)
            self.assertEqual(path.stat().st_mode & 0o077, 0)
            before = path.read_text()
            self.assertNotIn("private-field", before)
            self.assertNotIn(UID, before)
            self.assertEqual(len(json.loads(before)["workouts"]), 1)
            session.uid = "other"
            with self.assertRaises(ValueError):
                publish(session, UID, ACCOUNT, directory, NOW+3)
            self.assertEqual(path.read_text(), before)

    def test_unknown_units_are_omitted(self):
        result = summary(DONE, {"metrics": [dict(slug="speed", average_value=3)],
                                "summaries": [dict(slug="distance", value=10)]})
        self.assertNotIn("mph", result)
        self.assertNotIn("miles", result)

    def test_decimal_pace_and_priority(self):
        def read(*items):
            return summary(DONE, {"metrics": list(items), "summaries": []})
        pace = dict(slug="pace", average_value=12.5, display_unit="min/mi")
        self.assertEqual(read(pace)["mph"], 4.8)
        self.assertEqual(read(dict(pace, display_unit="min/km"))["mph"], 3.0)
        self.assertNotIn("mph", read(dict(pace, average_value=0)))
        self.assertNotIn("mph", read(dict(pace, display_unit="min")))
        speed = dict(slug="speed", average_value=5, display_unit="mph")
        self.assertEqual(read(speed, pace)["mph"], 5)
        self.assertEqual(read(pace, speed)["mph"], 5)
        grade = dict(slug="incline", average_value=1.25, max_value=2, display_unit="%")
        self.assertEqual(read(grade)["peak_grade"], 2)


class TreadGraphTest(unittest.TestCase):
    def setUp(self):
        self.detail = dict(id="walk", user_id=UID, status="IN_PROGRESS", is_paused=False,
                           device_type="home_tread", fitness_discipline="walking")
        self.speed = dict(slug="speed", display_unit="mph", average_value=3, values=[2, 4])
        self.pace = dict(slug="pace", display_unit="min/mi", average_value=22.5,
                         values=[30, 15], alternatives=[self.speed])
        self.grade = dict(slug="incline", display_unit="%", average_value=3, values=[2, 4])
        self.graph = dict(metrics=[self.pace, self.grade], summaries=[],
                          seconds_since_pedaling_start=[0, 75])
        self.before = dict(self.graph, seconds_since_pedaling_start=[0, 65])

    def compare(self):
        return advancing_sample(self.detail, self.before, self.detail, self.graph)

    def test_summary_priority_and_invalid_alternatives(self):
        def read():
            return summary(DONE, self.graph)["mph"]
        self.assertEqual(read(), 3)
        self.graph["metrics"].append(dict(self.speed, average_value=5))
        self.assertEqual(read(), 5)
        self.graph["metrics"].pop()
        self.speed.update(display_unit="kph", average_value=6.437376)
        self.assertEqual(read(), 4)
        self.speed["average_value"] = 0
        self.assertEqual(read(), 0)
        for malformed in (None, {}, [None], [dict(self.speed, display_unit="knots")]):
            self.pace["alternatives"] = malformed
            self.assertEqual(read(), 2.7)

    def test_advancing_clock_with_constant_values(self):
        self.assertEqual(self.compare(), Sample(75, 4, 4))
        self.speed.update(display_unit="km/h", values=[0, 3.218688])
        self.assertEqual(self.compare(), Sample(75, 2, 4))
        self.grade["values"][-1] = self.speed["values"][-1] = 0
        self.assertEqual(self.compare(), Sample(75, 0, 0))

    def test_no_inference_from_stale_or_missing_samples(self):
        for offsets in ([0, 65], [0, 64], [75, 75], [75, 70], [0, None], [75], []):
            self.graph["seconds_since_pedaling_start"] = offsets
            self.assertIsNone(self.compare())
        self.graph["seconds_since_pedaling_start"] = [0, 75]
        for metric in (self.speed, self.grade):
            original = metric.copy()
            for values in ([], [3], [3, None], [3, False], [3, float("nan")], [3, -1]):
                metric["values"] = values
                self.assertIsNone(self.compare())
            metric.update(original, display_unit="unknown")
            self.assertIsNone(self.compare())
            metric.update(original)
        self.pace.pop("alternatives")
        self.assertIsNone(self.compare())

    def test_only_same_active_tread_workout(self):
        for field, value in (("status", "COMPLETE"), ("is_paused", True), ("is_paused", None),
                             ("id", "other"), ("user_id", "other"), ("device_type", "bike"),
                             ("fitness_discipline", "cycling")):
            other = dict(self.detail, **{field: value})
            self.assertIsNone(advancing_sample(self.detail, self.before, other, self.graph))
            if field not in ("id", "user_id"):
                self.assertIsNone(advancing_sample(other, self.before, other, self.graph))

    def test_checker_cli_keeps_connector_errors_private(self):
        script = Path(__file__).with_name("check_peloton_progress.py")
        with tempfile.TemporaryDirectory() as tmp:
            connector = Path(tmp) / "stub.py"
            connector.write_text("def load_env():\n    print('private-output')\n"
                                 "    raise SystemExit('private-error')\n")
            result = subprocess.run([sys.executable, "-B", str(script), str(connector)],
                                    env=dict(os.environ, PELOTON_ACCOUNT_SHA256=ACCOUNT),
                                    text=True, capture_output=True, timeout=10)
            self.assertNotEqual(result.returncode, 0)
            self.assertEqual(result.stdout, "")
            self.assertIn("No verified account comparison", result.stderr)
            self.assertNotIn("private", result.stderr)

    def test_ambiguous_series_are_rejected(self):
        self.pace["alternatives"].append(self.speed)
        self.assertIsNone(self.compare())
        self.graph["metrics"].extend([self.speed, self.speed])
        self.assertIsNone(self.compare())

    def observe_graphs(self, offsets, change_at=None, change=None, *, age=75,
                       wait_first=False, status="IN_PROGRESS"):
        detail = dict(self.detail, start_time=NOW-age)
        self.requests = []
        self.sleeps = []
        self.graphs = 0

        def read(url, *, timeout, allow_redirects):
            self.assertFalse(allow_redirects)
            self.assertTrue(url.startswith("https://api.onepeloton.com/api/"))
            path = url.split("/api/")[1]
            self.requests.append(path)
            if path == "me":
                result = dict(id=UID)
            elif path == f"user/{UID}/workouts?limit=1&page=0":
                # The list can omit is_paused. Only a detail response may confirm it.
                result = dict(data=[dict(id="walk", user_id=UID, status=status)])
            elif path == "workout/walk":
                result = dict(detail)
                if len(self.requests) == change_at:
                    result.update(change)
            elif path == "workout/walk/performance_graph?every_n=1":
                offset = offsets[self.graphs]
                result = {} if offset is None else dict(self.graph, seconds_since_pedaling_start=[1, offset])
                self.graphs += 1
            else:
                self.fail("unexpected request")
            return type("Response", (), {"status_code": 200, "json": lambda _: result})()

        session = type("Session", (), {"get": staticmethod(read)})()
        return observe(session, UID, ACCOUNT, wait=self.sleeps.append, clock=lambda: NOW + sum(self.sleeps),
                       wait_for_first_minute=wait_first)

    def test_first_minute_wait_is_optional_bounded_and_for_active_sessions_only(self):
        offsets = [60, 70, 80, 90]
        for age in (0, 20, 59, 60, 75):
            result = self.observe_graphs(offsets, age=age, wait_first=True)
            self.assertIn("samples: 3/3", result)
            self.assertEqual(self.sleeps, ([60-age] if age < 60 else []) + [10, 10, 10])
            self.assertEqual(self.graphs, 4)
        self.observe_graphs([None]*4, age=20)
        self.assertEqual(self.sleeps, [10, 10, 10])
        result = self.observe_graphs([], age=20, wait_first=True, status="COMPLETE")
        self.assertIn("No active", result)
        self.assertEqual(self.sleeps, [])
        self.assertEqual(len(self.requests), 2)

    def test_rechecks_session_after_startup_wait_before_reading_any_graph(self):
        for change in (dict(status="COMPLETE"), dict(is_paused=True), dict(start_time=NOW),
                       dict(id="another"), dict(user_id="other")):
            result = self.observe_graphs([], 4, change, age=10, wait_first=True)
            self.assertIn("discarded", result)
            self.assertEqual(self.graphs, 0)
            self.assertEqual(self.sleeps, [50])

    def test_missing_graphs_do_not_count_as_stalled_or_advancing(self):
        result = self.observe_graphs([None, 85, 85, 105])
        self.assertIn("incline: 3/4", result)
        self.assertIn("samples: 1/3", result)
        self.assertIn("Unchanged timestamp: 1/3", result)
        self.assertIn("Missing a comparable pair: 1/3", result)
        result = self.observe_graphs([75, None, 95, None])
        self.assertIn("samples: 0/3", result)
        self.assertIn("Missing a comparable pair: 3/3", result)
        self.assertIn("discarded", self.observe_graphs([75, None, 65]))

    def test_four_bounded_reads_count_advancing_offsets_not_changes_in_values(self):
        result = self.observe_graphs([75, 85, 85, 105])
        self.assertIn("samples: 2/3", result)
        self.assertIn("time: 2/3", result)
        self.assertEqual(self.sleeps, [10, 10, 10])
        self.assertEqual(self.graphs, 4)
        for private in (UID, "walk", "mph", "75", "105"):
            self.assertNotIn(private, result)
        result = self.observe_graphs([10, 20, 30, 40])
        self.assertIn("samples: 3/3", result)
        self.assertIn("time: 0/3", result)
        self.assertIn("discarded", self.observe_graphs([75, 200]))
        self.assertIn("discarded", self.observe_graphs([75, 85, 75, 85]))

    def test_no_graph_reads_after_pause_or_wrong_identity(self):
        for change in (dict(user_id="other"), dict(id="other"), dict(device_type="bike"),
                       dict(is_paused=True), dict(is_paused=None), dict(status="COMPLETE")):
            self.assertIn("No verified", self.observe_graphs([], 3, change))
            self.assertEqual(self.graphs, 0)
            self.assertIn("discarded", self.observe_graphs([75], 6, change))
            self.assertEqual(self.graphs, 1)
        self.assertIn("discarded", self.observe_graphs([75, 85, 95, 105], 14, dict(status="COMPLETE")))


if __name__ == "__main__":
    if len(sys.argv) == 2 and sys.argv[1] == "--fixture":
        with tempfile.TemporaryDirectory() as tmp:
            publish(Session(), UID, ACCOUNT, Path(tmp), NOW)
            print((Path(tmp) / "completed.json").read_text())
    else:
        unittest.main()
