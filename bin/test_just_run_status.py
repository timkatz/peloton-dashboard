"""Synthetic reports only. No Android or connector access."""
import subprocess
import unittest

from just_run_status import checked, observe, watch, QUERY, DIRECT_QUERY, observe_direct


FLAGS = "StrideReader windows=true viewIds=true announcements=false "
ON = (FLAGS + "reader=on workoutWindow=true scans=9 readable=8 bothLabels=6 displayPairs=5 "
      "directMaps=4 directPairs=2 speedDiffers=1 inclineDiffers=0 keyFields=0")


class ReaderStatus(unittest.TestCase):
    def test_independent_direct_counts(self):
        def report(n):
            return ("StrideDirect interval=" + "a" * 32
                    + f" maps={n} speeds={n} inclines={n} pairs={n} counters={n}"
                    + " speedDiffers=0 inclineDiffers=0 keyFields=0")
        rows = iter([report(5), report(5), report(7), report(8)])
        delays = []
        result = observe_direct(lambda: next(rows), delays.append)
        self.assertEqual(delays, [5, 5, 5])
        self.assertIn("paired callbacks: 2/3", result)
        self.assertIn("maps=3 speeds=3 inclines=3 pairs=3 counters=3", result)
        self.assertNotIn("interval=", result)
        self.assertIn("No attached", observe_direct(lambda: "StrideDirect detached", self.fail))
        for row in ("StrideDirect detached", report(9).replace("a"*32, "b"*32)):
            rows = iter([report(8), row])
            self.assertIn("discarded", observe_direct(lambda: next(rows), lambda _: None))
        for row in ("", report(8) + " private", report(7), report(9).replace("pairs=9", "pairs=8")):
            rows = iter([report(8), row])
            with self.assertRaises(ValueError):
                observe_direct(lambda: next(rows), lambda _: None)
        command, pipe = DIRECT_QUERY.split("|", 1)
        self.assertEqual(command.strip(), "dumpsys activity service dev.local.workoutdash/.ReturnButtonService stride-direct 2>/dev/null")
        output = subprocess.run(["sh", "-c", pipe], text=True, capture_output=True, check=True,
                                input="SERVICE private-header\n    " + report(2) + "\nprivate text\n")
        self.assertEqual(output.stdout, report(2) + "\n")

    def test_ambiguous_fields_are_counted_separately_from_accepted_zeros(self):
        def line(n):
            return ("StrideDirect interval=" + "b"*32
                    + f" maps={2*n} speeds={n} inclines={2*n} pairs={n} counters={n}"
                    + f" speedDiffers=0 inclineDiffers=0 keyFields=0 ambiguousSpeeds={n} ambiguousInclines=0")
        samples = iter(map(line, range(4)))
        output = observe_direct(lambda: next(samples), lambda _: None)
        self.assertIn("maps=6 speeds=3 inclines=6 pairs=3", output)
        self.assertIn("ambiguousSpeeds=3 ambiguousInclines=0", output)
        for changed in (line(1).replace("ambiguousInclines=0", "ambiguousInclines=1"),
                        line(1).split(" ambiguousSpeeds")[0]):
            samples = iter([line(0), changed])
            with self.assertRaises(ValueError):
                observe_direct(lambda: next(samples), lambda _: None)

    def test_early_map_is_visible_but_never_counted_as_fresh(self):
        line = ("StrideDirect interval=" + "b"*32
                + " maps=1 speeds=0 inclines=0 pairs=0 counters=0 speedDiffers=0 inclineDiffers=0"
                + " keyFields=0 ambiguousSpeeds=1 ambiguousInclines=1")
        result = observe_direct(lambda: line, lambda _: None)
        before, intervals, during, _ = result.splitlines()
        self.assertIn("maps=1", before)
        self.assertIn("ambiguousSpeeds=1 ambiguousInclines=1", before)
        self.assertIn("0/3", intervals)
        self.assertIn("maps=0", during)
        self.assertIn("ambiguousSpeeds=0 ambiguousInclines=0", during)

    def test_display_works_independently_of_a_missing_publisher(self):
        before = FLAGS + "reader=on workoutWindow=false" + ON[ON.index(" scans="):]
        before = "".join("0" if c.isdigit() else c for c in before)
        updated = ON.replace("readable=8 bothLabels=6 displayPairs=5",
                             "readable=9 bothLabels=7 displayPairs=6")
        rows = iter([before, ON, ON, updated, updated])
        delays = []
        states = []
        report = watch(30, both=True, fetch=lambda: next(rows), wait=delays.append,
                       status=lambda: "process=absent stride=waiting", clock=lambda: sum(delays),
                       emit=lambda line, **kw: states.append(line))
        self.assertEqual(delays, [5, 5, 5, 5])
        self.assertEqual(len(states), 1)
        self.assertIn("new direct pairs: 0/3", report)
        self.assertIn("display matches: 1/3 (may be targets)", report)
        self.assertIn("displayPairs=1 directMaps=0", report)

    def test_dual_watch_stops_collecting_on_opt_out(self):
        off = FLAGS + "reader=off"
        for rows in (iter([off]), iter([ON, off])):
            delays = []
            result = watch(10, both=True, fetch=lambda: next(rows), wait=delays.append,
                           status=lambda: "process=absent stride=waiting", clock=lambda: sum(delays),
                           emit=lambda *a, **kw: None)
            self.assertNotIn("directPairs=", result)

    def test_no_polling_when_off_or_paused(self):
        off = FLAGS + "reader=off"
        self.assertIn("No active reader", observe(lambda: off, self.fail))
        rows = iter((ON, off))
        self.assertIn("discarded", observe(lambda: next(rows), lambda _: None))

    def test_replays_and_screen_events_do_not_count_as_direct_delivery(self):
        changed = ON.replace("readable=8 bothLabels=6 displayPairs=5",
                             "readable=9 bothLabels=7 displayPairs=6")
        rows = iter((ON, ON, changed, changed))
        delays = []
        report = observe(lambda: next(rows), delays.append)
        self.assertEqual(delays, [5, 5, 5])
        self.assertIn("0/3", report)
        self.assertIn("displayPairs=1 directMaps=0 directPairs=0", report)

    def test_separates_packets_from_intervals_and_rejects_resets(self):
        def added(n):
            return ON.replace("directMaps=4 directPairs=2", f"directMaps={4+n} directPairs={2+n}")
        rows = iter((ON, added(2), added(2), added(5)))
        report = observe(lambda: next(rows), lambda _: None)
        self.assertIn("2/3", report)
        self.assertIn("directMaps=5 directPairs=5", report)
        for changed in (ON, added(2).replace("speedDiffers=1", "speedDiffers=2"),
                        added(2).replace("windows=true", "windows=false")):
            rows = iter((added(2), changed))
            with self.assertRaises(ValueError):
                observe(lambda: next(rows), lambda _: None)

    def test_valid_and_unknown(self):
        for line in (FLAGS + "reader=off", "StrideReader registration=unknown reader=off", ON):
            self.assertEqual(checked(line + "\n"), line)

    def test_rejects_extra_fields_duplicates_and_inconsistent_counts(self):
        for text in ("", ON + "\n" + ON, ON + " speed=3", ON + " private",
                     ON.replace("scans=9", "scans=1"), ON.replace("directPairs=2", "directPairs=8"),
                     ON.replace("speedDiffers=1", "speedDiffers=4"), ON.replace("keyFields=0", "keyFields=6")):
            with self.assertRaises(ValueError):
                checked(text)

    def test_tablet_filter_discards_service_headers(self):
        # Exercise only the text filter with a synthetic Android service dump.
        command, pipe = QUERY.split("|", 1)
        self.assertEqual(command.strip(), "dumpsys activity service dev.local.workoutdash/.JustRunService stride-counts 2>/dev/null")
        result = subprocess.run(["sh", "-c", pipe], text=True, capture_output=True, check=True,
                                input="SERVICE private-header\n    " + ON + "\nother text\n")
        self.assertEqual(result.stdout, ON + "\n")
