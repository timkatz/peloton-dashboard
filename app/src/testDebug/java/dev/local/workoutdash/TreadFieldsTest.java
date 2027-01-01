package dev.local.workoutdash;

import java.util.HashMap;
import java.util.Map;

public final class TreadFieldsTest {
    static boolean complete(Object payload) {
        TreadFields f = TreadFields.decode(payload);
        return f != null && f.complete();
    }

    public static void main(String[] args) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("metrics_hardware_type",
            "com.onepeloton.workoutservices.library.core.dto.metrics.MetricsV2$Tread");
        TreadFields.Counts counts = new TreadFields.Counts();
        fields.put("metrics_speed", Map.of("metrics_current", 8.0));
        fields.put("metrics_incline", Map.of("metrics_current", 6.0));
        fields.put("metrics_target_speed", Map.of("metrics_target", 8.0));
        fields.put("metrics_target_incline", Map.of("metrics_target", 6.0));
        fields.put("metrics_distance", 0.0);
        assert !complete(fields);
        counts.observe(fields);
        fields.put("metrics_target_speed", Map.of("metrics_current", 0.0, "metrics_target", 8.0));
        assert !complete(fields);
        counts.observe(fields);
        fields.put("metrics_target_incline", Map.of("metrics_current", 0.0, "metrics_target", 6.0));
        assert complete(fields);
        assert TreadFields.decode(fields).speed == 0 && TreadFields.decode(fields).incline == 0;
        fields.put("metrics_target_speed", Map.of("metrics_current", 4.75, "metrics_target", 8.0));
        fields.put("metrics_target_incline", Map.of("metrics_current", 1.5, "metrics_target", 6.0));
        fields.put("metrics_distance", 0.21);
        TreadFields reading = TreadFields.decode(fields);
        assert reading.speed == 4.75 && reading.incline == 1.5 && reading.distance == 0.21;
        counts.observe(fields);
        fields.put("metrics_distance", Double.NaN);
        assert !complete(fields);
        fields.remove("metrics_distance");
        counts.observe(fields);
        fields.put("metrics_distance", 0.0);
        Map<String, Object> empty = Map.of("metrics_current", 0.0, "metrics_target", 0.0, "update_source", "Unknown");
        fields.put("metrics_target_speed", empty);
        fields.put("metrics_target_incline", empty);
        assert !complete(fields);
        counts.observe(fields);
        fields.put("metrics_target_speed", Map.of("metrics_current", 0.0, "metrics_target", 0.0, "update_source", "Hardware"));
        assert complete(fields);
        fields.put("metrics_target_incline", Map.of("metrics_current", -1.0));
        assert !complete(fields);
        fields.put("metrics_distance", 1.0);
        fields.remove("metrics_hardware_type");
        assert !complete(fields);
        assert !complete(null);
        counts.observe(fields);
        assert counts.report().equals("complete=1 treadPackets=5 speedFields=3 inclineFields=2 "
            + "distanceFields=3 currentPairs=2 ambiguousZeros=1") : counts.report();
    }
}
