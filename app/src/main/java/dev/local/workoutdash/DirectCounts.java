package dev.local.workoutdash;

/** Aggregate evidence for one debug listener. No samples, screen data or workout IDs. */
final class DirectCounts {
    private static final java.util.concurrent.atomic.AtomicReference<DirectCounts> active =
        new java.util.concurrent.atomic.AtomicReference<>();
    // Changes on rebind or process recreation, so a comparison cannot span either.
    private final String interval = java.util.UUID.randomUUID().toString().replace("-", "");
    private long maps, speeds, inclines, pairs, counters, speedDiffers, inclineDiffers, keyFields;

    private long ambiguousSpeeds, ambiguousInclines;

    void attached() { active.set(this); }
    void retired() { active.compareAndSet(this, null); }

    synchronized void received(TreadStats.Reading reading, boolean differentSpeed,
                               boolean differentIncline, boolean key,
                               boolean ambiguousSpeed, boolean ambiguousIncline) {
        maps++;
        if (key) keyFields++;
        if (ambiguousSpeed) ambiguousSpeeds++;
        if (ambiguousIncline) ambiguousInclines++;
        if (reading == null) return;
        boolean speed = Double.isFinite(reading.mph), incline = Double.isFinite(reading.grade);
        if (speed) speeds++;
        if (incline) inclines++;
        if (!speed || !incline) return;
        pairs++;
        if (Double.isFinite(reading.distance)) counters++;
        if (differentSpeed) speedDiffers++;
        if (differentIncline) inclineDiffers++;
    }

    private synchronized String summary() {
        return "StrideDirect interval=" + interval + " maps=" + maps + " speeds=" + speeds
            + " inclines=" + inclines + " pairs=" + pairs + " counters=" + counters
            + " speedDiffers=" + speedDiffers + " inclineDiffers=" + inclineDiffers + " keyFields=" + keyFields
            + " ambiguousSpeeds=" + ambiguousSpeeds + " ambiguousInclines=" + ambiguousInclines;
    }

    static String report() {
        DirectCounts current = active.get();
        return current == null ? "StrideDirect detached" : current.summary();
    }
}
