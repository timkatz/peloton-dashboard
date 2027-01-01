package dev.local.workoutdash;

import java.util.Map;

/** System Plugin UI 1.1.1303. Never assume units or mix this counter with Workout Services. */
final class TreadFields {
    private static final String TREAD =
        "com.onepeloton.workoutservices.library.core.dto.metrics.MetricsV2$Tread";
    final double speed, incline, distance;

    private TreadFields(double speed, double incline, double distance) {
        this.speed = speed;
        this.incline = incline;
        this.distance = distance;
    }

    private static double number(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : Double.NaN;
    }

    private static double current(Object field) {
        return field instanceof Map ? number(((Map<?, ?>) field).get("metrics_current")) : Double.NaN;
    }

    private static boolean initialRecord(Object field) {
        return field instanceof Map<?, ?> record && current(record) == 0
            && number(record.get("metrics_target")) == 0 && "Unknown".equals(record.get("update_source"));
    }

    static boolean isTread(Object payload) {
        return payload instanceof Map<?, ?> fields && TREAD.equals(fields.get("metrics_hardware_type"));
    }

    static TreadFields decode(Object payload) {
        if (!isTread(payload)) return null;
        Map<?, ?> fields = (Map<?, ?>) payload;
        // The plugin forwards Workout Services. Headline speed can be a setpoint.
        Object speed = fields.get("metrics_target_speed");
        Object incline = fields.get("metrics_target_incline");
        double distance = number(fields.get("metrics_distance"));
        // The plugin also synthesizes zero records when input is missing.
        if (initialRecord(speed) && initialRecord(incline) && !(distance > 0)) return null;
        return new TreadFields(current(speed), current(incline), distance);
    }

    private static boolean valid(double value) {
        return Double.isFinite(value) && value >= 0;
    }

    private static boolean sourced(Object field) {
        if (!(field instanceof Map<?, ?> record)) return false;
        Object source = record.get("update_source");
        return "Hardware".equals(source) || "App".equals(source);
    }

    // The mapper can manufacture zero records. Require source markers and
    // both current fields in a single Tread message. Discard the distance.
    static TreadFields displayPair(Object payload) {
        TreadFields f = decode(payload);
        if (f == null || !valid(f.speed) || !valid(f.incline) || f.speed > 20 || f.incline > 25) return null;
        Map<?, ?> map = (Map<?, ?>) payload;
        if (!sourced(map.get("metrics_target_speed")) || !sourced(map.get("metrics_target_incline"))) return null;
        return new TreadFields(f.speed, f.incline, Double.NaN);
    }

    boolean complete() {
        return valid(speed) && valid(incline) && valid(distance);
    }

    /** One check. Retain counts only, including which fields arrived in incomplete packets. */
    static final class Counts {
        private int tread, speed, incline, distance, pairs, defaults, complete;

        synchronized void observe(Object payload) {
            if (!isTread(payload)) return;
            tread++;
            TreadFields f = decode(payload);
            if (f == null) {
                defaults++;
                return;
            }
            if (valid(f.speed)) speed++;
            if (valid(f.incline)) incline++;
            if (valid(f.distance)) distance++;
            if (valid(f.speed) && valid(f.incline)) pairs++;
            if (f.complete()) complete++;
        }

        synchronized String report() {
            return "complete=" + complete + " treadPackets=" + tread + " speedFields=" + speed
                + " inclineFields=" + incline + " distanceFields=" + distance
                + " currentPairs=" + pairs + " ambiguousZeros=" + defaults;
        }
    }
}
