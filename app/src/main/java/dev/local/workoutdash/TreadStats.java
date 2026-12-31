package dev.local.workoutdash;

import java.util.Map;

/** PLTN-TTR01 profile. All samples are unsolicited. Only the dashboard timer owns a recording. */
final class TreadStats {
    static final String PACKAGE = "com.onepeloton.workoutservices.app";
    static final int VERSION = 1041598;
    static final String MAP = "metrics_tread_map";
    private static final long FRESH_MS = 5000;

    private long session, last = -1;
    private boolean running, partial;
    private double speed, grade, previous, miles, peakSpeed, peakGrade;
    private int count;

    synchronized void record(long id, boolean on, boolean restored) {
        if (id != session) {
            session = id;
            miles = peakSpeed = peakGrade = count = 0;
            partial = restored;
            last = -1;
        }
        running = id > 0 && on;
        if (!running) last = -1;
    }

    synchronized void disconnected() {
        if (running && count > 0) partial = true;
        last = -1;
    }

    private static double number(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : Double.NaN;
    }

    private static double current(Object metric) {
        return metric instanceof Map ? number(((Map<?, ?>) metric).get("current")) : Double.NaN;
    }

    synchronized void sample(Object payload, long now) {
        if (!running || !(payload instanceof Map)) return;
        Map<?, ?> fields = (Map<?, ?>) payload;
        double mph = current(fields.get("speed")), incline = current(fields.get("incline"));
        double distance = number(fields.get("distance"));
        // Reject implausible packets as a whole. Never substitute a target or infer key state.
        if (!(mph >= 0 && mph <= 20 && incline >= 0 && incline <= 25 && distance >= 0 && distance <= 1000)) return;
        if (last >= 0) {
            long gap = now - last;
            if (gap < 0) return;
            double delta = distance - previous;
            // Allow for counters rounded to hundredths. Never bridge a dropout or counter reset.
            if (gap > FRESH_MS || delta < 0 || delta > 0.011 + 20 * gap / 3600000.0) partial = true;
            else miles += delta;
        }
        previous = distance;
        last = now;
        speed = mph;
        grade = incline;
        peakSpeed = Math.max(peakSpeed, mph);
        peakGrade = Math.max(peakGrade, incline);
        count++;
    }

    synchronized String snapshot(long now) {
        if (count == 0) return "{}";
        boolean fresh = last >= 0 && now >= last && now - last <= FRESH_MS;
        return "{\"miles\":" + miles + ",\"peak_mph\":" + peakSpeed + ",\"peak_grade\":" + peakGrade
            + ",\"partial\":" + (partial || (running && !fresh))
            + (fresh ? ",\"mph\":" + speed + ",\"grade\":" + grade : "") + "}";
    }
}
