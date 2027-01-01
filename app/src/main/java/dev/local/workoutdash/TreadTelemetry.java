package dev.local.workoutdash;

import org.json.JSONException;
import org.json.JSONObject;

/** Short-lived Settings preview. No service calls, recording, history or sync. */
final class TreadTelemetry {
    private final TreadStats recorder;
    private String connection = "unavailable";
    private long until = -1, received = -1;
    private double speed, grade;
    private boolean invalid;

    TreadTelemetry(TreadStats recorder) { this.recorder = recorder; }

    synchronized String connectionState() { return connection; }

    synchronized void connection(String state) {
        connection = state;
        clear();
    }

    private void clear() {
        received = -1;
        speed = grade = Double.NaN;
        invalid = false;
    }

    synchronized void close() {
        until = -1;
        clear();
    }

    synchronized void update(TreadStats.Reading reading, long now) {
        if (now >= until || !"listening".equals(connection)) {
            clear();
            return;
        }
        if (reading == null) {
            clear();
            invalid = true;
            return;
        }
        received = now;
        invalid = false;
        speed = reading.mph;
        grade = reading.grade;
    }

    // The panel polls once a second. Forget earlier values on a missed lease
    // even if the WebView disappeared without sending its close notification.
    synchronized String poll(long now) throws JSONException {
        if (now >= until) clear();
        until = now + 2500;
        JSONObject result = new JSONObject().put("state", connection);
        if (invalid) return result.put("state", "invalid").toString();
        // While switching from an active workout into Settings, the recorder
        // may have received a packet before the panel's first poll. Borrow
        // only that live reading. Never cache it or extend its timestamp.
        if (received < 0 && "listening".equals(connection)) {
            TreadStats.Current sample = recorder.current(now);
            if (sample != null) return display(result, now - sample.received, sample.speed, sample.grade);
        }
        if (received >= 0) {
            long age = now - received;
            if (age < 0 || age > TreadStats.FRESH_MS) {
                result.put("state", "expired");
                speed = grade = Double.NaN;
            } else {
                return display(result, age, speed, grade);
            }
        }
        return result.toString();
    }

    private static String display(JSONObject result, long age, double speed, double grade) throws JSONException {
        result.put("state", "received").put("ageMs", age);
        if (Double.isFinite(speed)) result.put("mph", speed);
        if (Double.isFinite(grade)) result.put("grade", grade);
        return result.toString();
    }
}
