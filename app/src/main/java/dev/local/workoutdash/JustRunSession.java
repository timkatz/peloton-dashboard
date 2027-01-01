package dev.local.workoutdash;

/** Volatile display only. No connection to TreadStats, workout storage or sync. */
final class JustRunSession {
    static final String PACKAGE = "com.peloton.activity";
    static final String ACTIVITY = "com.onepeloton.freestyle.consolidated.activity.FreestyleWorkoutActivity";
    static final long TTL = 60_000;
    private long session, captured;
    private int window = -1;
    private boolean connected, optedIn, sawWorkout, matched;
    private int scans, readable, bothLabels, pairs;
    private int maps, measuredPairs, speedDifferences, inclineDifferences, keyFields;
    private JustRunDisplay display;
    private String keyNotice;
    private long announced;

    synchronized void connection(boolean enabled) {
        connected = enabled;
        optIn(false);
    }

    synchronized void timer(long id, boolean running) {
        long next = running && id > 0 ? id : 0;
        if (next != session) optIn(false);
        session = next;
    }

    synchronized void optIn(boolean enabled) {
        optedIn = enabled && connected && session > 0;
        window = -1;
        sawWorkout = matched = false;
        scans = readable = bothLabels = pairs = 0;
        maps = measuredPairs = speedDifferences = inclineDifferences = keyFields = 0;
        display = null;
        keyNotice = null;
    }

    synchronized boolean connected() { return connected; }
    synchronized boolean enabled() { return optedIn; }
    synchronized boolean sawWorkout() { return sawWorkout; }
    synchronized boolean matched() { return matched; }

    // Count stages of this opt-in only. Never keep a screen, label or failed value.
    synchronized void beginScan(int id) {
        if (accepts(PACKAGE, id)) scans++;
    }

    synchronized void scanned(int id, boolean labels, JustRunDisplay latest, long now) {
        if (!accepts(PACKAGE, id)) return;
        readable++;
        if (labels) bothLabels++;
        if (latest != null && latest.speed != null && latest.incline != null) pairs++;
        update(id, latest, now);
    }

    synchronized int scans() { return scans; }
    synchronized int readable() { return readable; }
    synchronized int bothLabels() { return bothLabels; }
    synchronized int pairs() { return pairs; }

    // Separate from screen scans. Count only direct Workout Services maps
    // during explicit opt-in. No readings, key values or target values enter here.
    synchronized void directMap(boolean pair, boolean speedDiffers, boolean gradeDiffers, boolean keyField) {
        if (!optedIn) return;
        maps++;
        if (keyField) keyFields++;
        if (!pair) return;
        measuredPairs++;
        if (speedDiffers) speedDifferences++;
        if (gradeDiffers) inclineDifferences++;
    }

    synchronized String counts() {
        if (!optedIn) return "reader=off";
        return "reader=on workoutWindow=" + sawWorkout + " scans=" + scans + " readable=" + readable
            + " bothLabels=" + bothLabels + " displayPairs=" + pairs + " directMaps=" + maps
            + " directPairs=" + measuredPairs + " speedDiffers=" + speedDifferences
            + " inclineDiffers=" + inclineDifferences + " keyFields=" + keyFields;
    }

    synchronized void windowChanged(String pkg, String activity, int id) {
        window = optedIn && PACKAGE.equals(pkg) && ACTIVITY.equals(activity) ? id : -1;
        if (window >= 0) sawWorkout = true;
    }

    synchronized boolean accepts(String pkg, int id) {
        return optedIn && id >= 0 && window == id && PACKAGE.equals(pkg);
    }

    synchronized void update(int id, JustRunDisplay latest, long now) {
        if (!accepts(PACKAGE, id) || latest == null) return;
        matched = true;
        display = latest;
        captured = now;
    }

    synchronized JustRunDisplay latest(long now) {
        if (now < captured || now - captured >= TTL) display = null;
        return display;
    }

    synchronized long ageSeconds(long now) { return (now - captured) / 1000; }

    // This is an observation of a message, never a reading of the interlock.
    // Discard all other announcements, including speed and incline targets.
    synchronized boolean announce(int id, CharSequence text, long now) {
        if (!accepts(PACKAGE, id) || text == null || text.length() > 64) return false;
        switch (text.toString()) {
            case "Safety Key Pulled":
            case "Stopping Tread. Safety Key pulled":
                keyNotice = "removal";
                break;
            case "Safety key reattached. Tread is ready":
                keyNotice = "reattachment";
                break;
            default: return false;
        }
        announced = now;
        return true;
    }

    synchronized String keyNotice(long now) {
        if (now < announced || now - announced >= TTL) keyNotice = null;
        return keyNotice;
    }

    synchronized long noticeAgeSeconds(long now) { return (now - announced) / 1000; }
}
