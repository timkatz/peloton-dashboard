package dev.local.workoutdash;

import java.util.Map;

/** Offline fixtures only. Run with java -ea. */
public final class TreadStatsTest {
    static Map<String, Object> packet(double speed, double grade, double miles) {
        return Map.of("isManualMode", false, "speed", Map.of("current", 12, "max", 12),
            "incline", Map.of("current", grade),
            "targetSpeed", Map.of("current", speed, "target", 12),
            "targetIncline", Map.of("current", grade, "target", 10),
            "distance", miles);
    }

    public static void main(String[] args) {
        TreadStats t = new TreadStats();
        t.sample(packet(2, 3, 1), 0);
        assert t.snapshot(0).equals("{}");
        t.record(123, true, false, 0);
        t.sample(Map.of("targetSpeed", 5), 0);
        t.sample(packet(Double.NaN, 1, 0), 0);
        t.sample(packet(1, 2, -1), 0);
        assert t.snapshot(0).equals("{}");
        t.sample(packet(3, 4, 1), 0);
        t.sample(packet(4, 2, 1.001), 1000);
        String live = t.snapshot(1000);
        assert live.contains("\"mph\":4.0") && live.contains("\"grade\":2.0");
        assert live.contains("\"peak_grade\":4.0") && live.contains("\"peak_mph\":4.0");
        assert live.contains("\"partial\":false");
        t.record(123, false, false, 1100);
        t.sample(packet(8, 9, 2), 2000);
        assert !t.snapshot(2000).contains("\"mph\"");
        t.record(123, true, false, 2800);
        t.sample(packet(3, 3, 3), 3000);
        assert live.split(",")[0].equals(t.snapshot(3000).split(",")[0]);
        assert !t.snapshot(9000).contains("\"mph\"");
        t.sample(packet(3, 3, 3.1), 9000);
        t.sample(packet(3, 3, 0), 10000);
        t.sample(packet(3, 3, 8), 11000);
        assert live.split(",")[0].equals(t.snapshot(11000).split(",")[0]);
        assert t.snapshot(11000).contains("\"partial\":true");
        t.disconnected();
        assert !t.snapshot(11000).contains("\"grade\"");
        t.record(0, false, false, 11000);
        assert t.snapshot(11000).equals("{}");
        t.record(124, true, true, 12000);
        t.sample(packet(0, 0, 0), 12000);
        assert t.snapshot(12000).contains("\"partial\":true");
        assert t.snapshot(12000).contains("\"peak_mph\":0.0");

        // A stale feed must not become complete again when the timer is paused.
        t.record(125, true, false, 13000);
        t.sample(packet(3, 1, 0), 13000);
        assert t.snapshot(18001).contains("\"partial\":true");
        t.record(125, false, false, 18001);
        assert t.snapshot(18002).contains("\"partial\":true");

        // A lap also calls record. It cannot reset the wait for the first sample.
        t.record(126, true, false, 20000);
        t.record(126, true, false, 24000);
        t.sample(packet(2, 3, 1), 25001);
        assert t.snapshot(25001).contains("\"partial\":true");
        assert t.snapshot(25001).contains("\"miles\":0.0");

        // Paused time is excluded. Ignore a queued pre-resume sample.
        t.record(127, true, false, 30000);
        t.sample(packet(1, 1, 1), 35000);
        t.record(127, false, false, 35001);
        t.record(127, true, false, 60000);
        t.sample(packet(15, 5, 1), 59999);
        assert !t.snapshot(60000).contains("\"mph\"");
        t.sample(packet(1, 1, 2), 61000);
        assert t.snapshot(61000).contains("\"partial\":false");
        assert t.snapshot(61000).contains("\"peak_mph\":1.0");
        assert t.snapshot(61000).contains("\"miles\":0.0");

        // A malformed sample breaks continuity even if a valid one follows quickly.
        t.sample(packet(9, Double.NaN, 2.001), 62000);
        assert !t.snapshot(62000).contains("\"mph\"");
        t.sample(packet(2, 2, 2.002), 63000);
        assert t.snapshot(63000).contains("\"miles\":0.0");
        assert t.snapshot(63000).contains("\"partial\":true");
        assert t.snapshot(63000).contains("\"peak_mph\":2.0");

        // A pair of current fields with no distance can only feed the live tiles.
        Map<String, Object> pair = Map.of("targetSpeed", Map.of("current", 7),
            "targetIncline", Map.of("current", 8));
        t.record(128, true, false, 70000);
        t.sample(pair, 70001);
        String tiles = t.snapshot(70001);
        assert tiles.contains("\"mph\":7.0") && tiles.contains("\"grade\":8.0");
        assert !tiles.contains("peak") && !tiles.contains("miles") && tiles.contains("\"partial\":true");
        assert t.snapshot(75002).equals("{}");
        t.sample(packet(2, 1, 1), 76000);
        t.sample(pair, 77000);
        t.sample(packet(3, 2, 1.01), 78000);
        String resumed = t.snapshot(78000);
        assert resumed.contains("\"miles\":0.0") && resumed.contains("\"partial\":true");
        assert resumed.contains("\"peak_mph\":3.0") && resumed.contains("\"peak_grade\":2.0");
        t.sample(packet(3, 2, 1.02), 79000);
        assert t.snapshot(79000).contains("\"miles\":0.01");
        t.sample(packet(3, 2, Double.NaN), 80000);
        assert !t.snapshot(80000).contains("\"mph\"");
        t.sample(pair, 80500);
        t.record(128, false, false, 81000);
        assert !t.snapshot(81000).contains("\"mph\"");
        t.record(129, true, false, 82000);
        // Neither the headline values nor setpoints establish what the belt did.
        t.sample(Map.of("speed", Map.of("current", 7), "incline", Map.of("current", 8),
            "distance", 0), 82001);
        assert t.snapshot(82001).equals("{}");
        t.sample(Map.of("speed", Map.of("current", 7), "targetSpeed", Map.of("target", 7),
            "targetIncline", Map.of("current", 8), "distance", 0), 82002);
        assert t.snapshot(82002).equals("{}");
        t.sample(Map.of("targetSpeed", Map.of("current", 7), "incline", Map.of("current", 8),
            "targetIncline", Map.of("target", 8), "distance", 0), 82003);
        assert t.snapshot(82003).equals("{}");
        t.sample(packet(0, 0, 0), 82004);
        String stopped = t.snapshot(82004);
        assert stopped.contains("\"mph\":0.0") && stopped.contains("\"grade\":0.0");
        assert stopped.contains("\"peak_mph\":0.0") && stopped.contains("\"peak_grade\":0.0");

        t.record(130, true, false, 90000);
        Map<String, Object> inclineOnly = Map.of("targetIncline", Map.of("current", 6, "target", 10),
            "speed", Map.of("current", 11), "distance", 4);
        Map<String, Object> speedOnly = Map.of("targetSpeed", Map.of("current", 3, "target", 12));
        assert !t.sample(inclineOnly, 90000);
        assert t.snapshot(90000).equals("{\"partial\":true,\"grade\":6.0}");
        assert !t.sample(speedOnly, 90100);
        assert t.snapshot(90100).equals("{\"partial\":true,\"mph\":3.0}");
        assert t.snapshot(95101).equals("{}");
        t.sample(packet(1, 2, 1), 96000);
        t.sample(inclineOnly, 97000);
        assert !t.snapshot(97000).contains("\"mph\"");
        t.sample(packet(1, 2, 1.01), 98000);
        assert t.snapshot(98000).contains("\"miles\":0.0,");
        assert t.snapshot(98000).contains("\"peak_grade\":2.0");
        t.sample(speedOnly, 99000);
        t.record(130, false, false, 99001);
        assert !t.snapshot(99001).contains("\"mph\"");
    }
}
