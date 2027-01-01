package dev.local.workoutdash;

import java.util.Map;

/** Display only. No USB, service discovery, recorder or persistence. */
final class PrismDisplay {
    private long previous = -1, received = -1;
    private PrismFrame current;

    synchronized void reset() {
        previous = received = -1;
        current = null;
    }

    // These are optional nested packet fields. The installed Workout Services
    // build has not been shown to forward them. Never treat metric maps as bytes.
    synchronized void observe(Object payload, long now) {
        current = null;
        if (!(payload instanceof Map<?, ?> fields)
                || !(fields.get("packetData") instanceof byte[] bytes)
                || !(fields.get("packetTime") instanceof Long time) || time < 0) {
            reset();
            return;
        }
        PrismFrame pair = PrismFrame.decode(bytes);
        if (pair == null) { reset(); return; }
        if (time <= previous) return;
        if (previous >= 0 && now >= received && now - received <= 500) current = pair;
        previous = time;
        received = now;
    }

    synchronized String snapshot(long now) {
        if (current == null || now < received || now - received > 500) return "{}";
        return "{\"mph\":" + current.mph() + ",\"grade\":" + current.grade() + "}";
    }
}
