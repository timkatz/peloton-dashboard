package dev.local.workoutdash;

import java.util.Map;

/** Offline fixtures only. Run with java -ea. */
public final class TreadStatsTest {
    static Map<String, Object> packet(double speed, double grade, double miles) {
        return Map.of("speed", Map.of("current", speed, "max", 11),
            "incline", Map.of("current", grade), "targetSpeed", Map.of("current", 12),
            "distance", miles);
    }

    public static void main(String[] args) {
        TreadStats t = new TreadStats();
        t.sample(packet(2, 3, 1), 0);
        assert t.snapshot(0).equals("{}");
        t.record(123, true, false);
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
        t.record(123, false, false);
        t.sample(packet(8, 9, 2), 2000);
        assert !t.snapshot(2000).contains("\"mph\"");
        t.record(123, true, false);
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
        t.record(0, false, false);
        assert t.snapshot(11000).equals("{}");
        t.record(124, true, true);
        t.sample(packet(0, 0, 0), 12000);
        assert t.snapshot(12000).contains("\"partial\":true");
        assert t.snapshot(12000).contains("\"peak_mph\":0.0");
    }
}
