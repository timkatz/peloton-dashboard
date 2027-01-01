package dev.local.workoutdash;

import org.json.JSONException;
import org.json.JSONObject;
import java.util.Map;

/**
 * Evidence for one trip away from Stride, independent of the preview and timer.
 * No packet contents, foreground app identity, wall clock, storage or network.
 * Recreating the activity deliberately loses coverage rather than reporting zero.
 */
final class TreadReceipts {
    enum Kind { OTHER, MISSING_MAP, DEFAULTS, INVALID, SINGLE, PAIR, UNREADABLE }

    // Check only the two names seen in the internal sensor model. Neither
    // their presence nor their absence establishes the key's position.
    static final class KeyFields {
        private int maps, matches;

        void observe(Map<?, ?> fields) {
            maps++;
            if (fields.containsKey("scEmergencyKeyState") || fields.containsKey("isSafetyKeyAttached")) matches++;
        }

        void append(JSONObject result) throws JSONException {
            result.put("treadMaps", maps).put("keyFieldMaps", matches);
        }
    }

    private static final class Interval {
        final long start;
        final String initial;
        final int[] counts = new int[Kind.values().length];
        final KeyFields keyFields = new KeyFields();
        int registrations, failures, disconnects;
        long end;

        Interval(long now, String state) {
            start = now;
            initial = state;
        }
    }

    private Interval active, previous;

    synchronized void leave(long now, String state) {
        previous = null;
        active = new Interval(now, state);
    }

    synchronized void resume(long now) {
        if (active == null) return;
        active.end = now;
        previous = active;
        active = null;
    }

    synchronized void registered() { if (active != null) active.registrations++; }
    synchronized void failed() { if (active != null) active.failures++; }
    synchronized void disconnected() { if (active != null) active.disconnects++; }
    void received(Kind kind) { received(kind, null); }

    synchronized void received(Kind kind, Map<?, ?> fields) {
        if (active == null) return;
        active.counts[kind.ordinal()]++;
        if (fields != null) active.keyFields.observe(fields);
    }

    synchronized String report() throws JSONException {
        Interval interval = previous;
        if (interval == null) return "null";
        JSONObject result = new JSONObject()
            .put("seconds", (interval.end - interval.start) / 1000)
            .put("initial", interval.initial)
            .put("registrations", interval.registrations)
            .put("failures", interval.failures)
            .put("disconnects", interval.disconnects);
        for (Kind kind : Kind.values()) result.put(kind.name(), interval.counts[kind.ordinal()]);
        interval.keyFields.append(result);
        return result.toString();
    }
}
