"""Run the offline Java recorder with synthetic time and independent key labels."""
import json
from pathlib import Path
import subprocess
import unittest

COMMAND = Path(__file__).with_name("simulate-tread").resolve()


def replay(events=None):
    args = [COMMAND] if events is None else [COMMAND, "-"]
    run = subprocess.run(args, input=events, text=True, capture_output=True, check=True)
    return [json.loads(row) for row in run.stdout.splitlines()]


class SimulatorTest(unittest.TestCase):
    def test_demo(self):
        frames = replay()
        self.assertTrue(all(frame["simulation"] for frame in frames))
        timeline = {f["ms"]: f["readings"] for f in frames}
        self.assertEqual(timeline[3100]["grade"], 6)
        self.assertEqual(timeline[3100]["mph"], 3)
        self.assertNotIn("mph", timeline[6800])
        self.assertEqual(timeline[8100]["miles"], timeline[5100]["miles"])
        self.assertTrue(timeline[9000]["partial"])
        self.assertNotIn("mph", timeline[10000])
        self.assertEqual(timeline[17000]["miles"], timeline[8100]["miles"])
        self.assertAlmostEqual(timeline[19000]["miles"], 0.0037)
        self.assertEqual(timeline[19000]["peak_mph"], 3)
        self.assertEqual(timeline[19000]["peak_grade"], 6)
        self.assertFalse(frames[-1]["timerRunning"])

    def test_keys_are_independent_and_never_persist(self):
        frames = replay("""0 begin
100 sample 2 3 0 out
200 sample 2 3 0 in
300 sample 2 3 0 unknown
6000 tick
6100 sample 0 0 1 unknown
6200 finish
6300 restore
6400 sample 0 0 0 unknown
""")
        self.assertEqual([f["syntheticKey"] for f in frames[1:5]], ["out", "in", "unknown", "unknown"])
        self.assertEqual(frames[1]["readings"], frames[2]["readings"])
        self.assertEqual(frames[2]["readings"], frames[3]["readings"])
        self.assertNotIn("mph", frames[4]["readings"])
        self.assertEqual(frames[5]["readings"]["miles"], 0)
        self.assertEqual(frames[-1]["readings"]["peak_mph"], 0)
        self.assertTrue(frames[-1]["readings"]["partial"])

    def test_invalid_timeline_fails(self):
        result = subprocess.run([COMMAND, "-"], input="5 begin\n4 pause\n", capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)
        self.assertIn("line 2", result.stderr)

    def test_missing_current_field_replaces_previous_tile(self):
        frames = replay("""0 begin
100 sample - 6 1 unknown
200 sample 3 - 1.001 unknown
300 sample 2 1 1.002 unknown
""")
        self.assertEqual(frames[1]["readings"], {"partial": True, "grade": 6})
        self.assertEqual(frames[2]["readings"], {"partial": True, "mph": 3})
        self.assertEqual(frames[3]["readings"]["miles"], 0)
        self.assertEqual(frames[3]["readings"]["peak_grade"], 1)
        self.assertEqual(frames[3]["readings"]["peak_mph"], 2)

    def test_html_embeds_only_validated_frames(self):
        html = subprocess.run([COMMAND, "--html", "-"], text=True, capture_output=True, check=True,
                              input="# ignore </script><script>alert(1)</script>\n0 begin\n5 sample 2 1 - out\n").stdout
        self.assertNotIn("alert(1)", html)
        self.assertNotIn("// FRAMES", html)
        self.assertEqual(html.count('"simulation":true'), 2)
        self.assertIn('"syntheticKey":"out"', html)
        self.assertIn("default-src 'none'", html)


if __name__ == "__main__":
    unittest.main()
