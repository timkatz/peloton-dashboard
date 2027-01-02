package dev.local.workoutdash;

import java.util.Map;

/** PLTN-TTR01 profile. All samples are unsolicited. Only the dashboard timer owns a recording. */
final class TreadStats {
    static final String PACKAGE = "com.onepeloton.workoutservices.app";
    static final int VERSION = 1041598;
    static final String MAP = "metrics_tread_map";
    static final long FRESH_MS = 5000;

    private long session, last = -1, segmentStart;
    private boolean running, partial, baseline;
    private double speed, grade, previous, miles, peakSpeed, peakGrade;
    private int count;
    private boolean automatic, bar, watching;
    private long firstMotion = -1, stationarySince = -1;
    private boolean confirmedRest;
    private long activeMs, anchor = -1, lastAdvance = -1, barBase;
    private static final long AUTO_TIMEOUT = 120_000;

    // The opt-in detector uses the same validated intervals as Auto record.
    // It has no workout ID until the dashboard claims measured activity.
    synchronized void watchMovement(boolean enabled, long now) {
        if (session != 0 || watching == enabled) return;
        if (!enabled) {
            record(0, false, false, now);
            return;
        }
        watching = automatic = running = true;
        segmentStart = now;
        last = anchor = lastAdvance = stationarySince = -1;
        confirmedRest = false;
    }

    synchronized boolean claimMovement(long id) {
        if (!watching || id <= 0 || activeMs < 1000 || firstMotion < 0) return false;
        watching = false;
        session = id;
        return true;
    }

    synchronized void record(long id, boolean on, boolean restored, long now) {
        if (id != session || watching) {
            watching = false;
            firstMotion = -1;
            session = id;
            automatic = bar = false;
            activeMs = 0;
            miles = peakSpeed = peakGrade = count = 0;
            partial = restored;
            running = false;
            last = -1;
        }
        boolean next = id > 0 && on;
        if (next && !running) {
            stationarySince = -1;
            confirmedRest = false;
            segmentStart = now;
            anchor = lastAdvance = -1;
        }
        if (running && !next && overdue(now)) partial = true;
        running = next;
        if (!running) {
            last = -1;
            bar = false;
        }
    }

    synchronized void recordAutomatic(long id, boolean on, long saved, boolean restored, long now) {
        boolean starting = id != session;
        record(id, on, restored, now);
        automatic = id > 0;
        if (starting && restored) activeMs = Math.max(0, saved);
    }

    // Restore totals only, never a live observation or a distance baseline.
    synchronized void restoreMeasured(long id, double distance, double mph, double incline) {
        if (id != session || id <= 0 || !automatic || running || count != 0 || activeMs <= 0
                || !(distance > 0 && distance <= 1000) || !(mph > 0 && mph <= 20)
                || !(incline >= 0 && incline <= 25)) return;
        miles = distance;
        peakSpeed = mph;
        peakGrade = incline;
        partial = true;
        count = 1;
    }

    private boolean expired(long now) {
        return automatic && running && (!watching || activeMs >= 1000)
            && now - Math.max(segmentStart, lastAdvance) >= AUTO_TIMEOUT;
    }

    private String autoState(long now) {
        if (!running) return "paused";
        if (expired(now)) return "expired";
        if (anchor >= 0 && isFresh(now) && lastAdvance >= anchor && now - lastAdvance <= FRESH_MS) return "recording";
        return activeMs == 0 ? "waiting" : "paused";
    }

    private boolean overdue(long now) {
        return now - (last < 0 ? segmentStart : last) > FRESH_MS;
    }

    synchronized void disconnected() {
        if (running && count > 0) partial = true;
        stationarySince = anchor = last = -1;
    }

    private static double number(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : Double.NaN;
    }

    private static double current(Object metric) {
        return metric instanceof Map ? number(((Map<?, ?>) metric).get("current")) : Double.NaN;
    }

    static final class Reading {
        final double mph, grade, distance;
        Reading(double mph, double grade, double distance) {
            this.mph = mph;
            this.grade = grade;
            this.distance = distance;
        }
    }

    // One decoder for the passive preview and the workout recorder. A missing
    // value is NaN internally. A present but invalid value rejects the packet.
    static Reading decode(Object payload) {
        if (!(payload instanceof Map<?, ?> fields)) return null;
        // Workout Services 1041598 puts the setpoint in speed.current outside
        // manual mode. Only the paired records keep sensor and target separate.
        double mph = current(fields.get("targetSpeed"));
        double incline = current(fields.get("targetIncline"));
        boolean hasDistance = fields.containsKey("distance");
        double distance = number(fields.get("distance"));
        boolean hasSpeed = fields.containsKey("targetSpeed");
        boolean hasGrade = fields.containsKey("targetIncline");
        // A missing record is different from a malformed or target-only record.
        if ((!hasSpeed && !hasGrade)
                || (hasSpeed && !(mph >= 0 && mph <= 20))
                || (hasGrade && !(incline >= 0 && incline <= 25))
                || (hasDistance && !(distance >= 0 && distance <= 1000))) return null;
        return new Reading(mph, incline, distance);
    }

    boolean sample(Object payload, long now) {
        return accept(decode(payload), now);
    }

    /** True only when the running timer accepted a current pair for display. */
    synchronized boolean accept(Reading reading, long now) {
        if (!running || expired(now) || now < segmentStart || now < last) return false;
        if (watching && activeMs > 0 && activeMs < 1000 && now - lastAdvance >= AUTO_TIMEOUT) {
            watchMovement(false, now);
            watchMovement(true, now);
        }
        if (reading == null) {
            disconnected();
            return false;
        }
        // A pair without a counter can update the live tiles only. Never
        // estimate mileage from speed or carry the baseline across the gap.
        double priorSpeed = speed, priorGrade = grade;
        speed = reading.mph;
        if (speed != 0) {
            confirmedRest = false;
            stationarySince = -1;
        }
        grade = reading.grade;
        if (!Double.isFinite(speed) || !Double.isFinite(grade)) {
            // Display one current field, never combine it with a previous
            // observation or let it contribute to distance and peaks.
            last = now;
            baseline = false;
            stationarySince = anchor = -1;
            partial = true;
            return false;
        }
        double distance = reading.distance;
        boolean hasDistance = Double.isFinite(distance);
        if (automatic) {
            // Only commit continuous intervals bracketed by advancing counters.
            // A rounded counter can repeat, so hold time provisionally for up
            // to a minute. Never infer movement from a repeated speed alone.
            long gap = now - last;
            double delta = distance - previous;
            boolean reset = last < 0 || !baseline || overdue(now) || delta < 0
                || delta > 0.011 + 20 * gap / 3600000.0 || (anchor >= 0 && now - anchor > 60_000);
            if (!hasDistance || (reset && count > 0 && last >= 0)) partial = true;
            // Signal loss is not a stop. Require sustained zero readings and
            // a stable distance counter before allowing a hands-free save.
            if (speed == 0 && hasDistance && !reset && delta == 0) {
                if (stationarySince < 0) stationarySince = now;
                if (now - stationarySince >= 1000) confirmedRest = true;
            } else {
                stationarySince = -1;
                confirmedRest = false;
            }
            if (!hasDistance || speed <= 0) anchor = -1;
            else if (reset || anchor < 0) anchor = now;
            else if (delta > 0 && gap > 0) {
                if (firstMotion < 0) {
                    firstMotion = anchor;
                    if (watching) partial = false; // Ignore gaps before detection.
                }
                activeMs += now - anchor;
                anchor = lastAdvance = now;
                miles += delta;
                peakSpeed = Math.max(peakSpeed, Math.max(speed, priorSpeed));
                peakGrade = Math.max(peakGrade, Math.max(grade, priorGrade));
                count++;
            }
            previous = distance;
            baseline = hasDistance;
            last = now;
            return true;
        }
        if (!hasDistance || overdue(now)) partial = true;
        else if (last >= 0 && baseline) {
            long gap = now - last;
            double delta = distance - previous;
            // Allow for counters rounded to hundredths. Never bridge a dropout or counter reset.
            if (delta < 0 || delta > 0.011 + 20 * gap / 3600000.0) partial = true;
            else miles += delta;
        }
        last = now;
        baseline = hasDistance;
        if (!hasDistance) return true;
        previous = distance;
        peakSpeed = Math.max(peakSpeed, speed);
        peakGrade = Math.max(peakGrade, grade);
        count++;
        return true;
    }

    private boolean isFresh(long now) {
        return last >= 0 && now >= last && now - last <= FRESH_MS;
    }

    // Take an atomic copy so the preview cannot pair fields from different packets.
    static final class Current {
        final long received;
        final double speed, grade;
        Current(long received, double speed, double grade) {
            this.received = received;
            this.speed = speed;
            this.grade = grade;
        }
    }

    synchronized Current current(long now) {
        return running && !expired(now) && isFresh(now) ? new Current(last, speed, grade) : null;
    }

    synchronized void showBar(long id, boolean show, long elapsed, long now) {
        if (id != session) return;
        bar = show && running;
        barBase = Math.max(0, elapsed) - now;
    }

    synchronized String readout(long now, boolean compact) {
        if (!bar || !running || expired(now)) return "";
        Current sample = current(now);
        long seconds = (automatic ? activeMs : barBase + now) / 1000;
        String time = String.format(java.util.Locale.US, "%02d:%02d", seconds / 60, seconds % 60);
        String label = automatic && !"recording".equals(autoState(now)) ? "Auto waiting" : time;
        if (sample == null) return compact ? label : label + "   ·   No readings";
        String mph = Double.isFinite(sample.speed) ? String.format(java.util.Locale.US, "%.1f", sample.speed) : "—";
        String incline = Double.isFinite(sample.grade) ? String.format(java.util.Locale.US, "%.1f", sample.grade) : "—";
        String pair = mph + " mph   " + incline + "%";
        return compact ? pair : label + "   ·   " + pair + " incline";
    }

    synchronized String snapshot(long now) {
        boolean fresh = isFresh(now) && !expired(now);
        if (!automatic && count == 0 && !fresh) return "{}";
        String progress = automatic ? "\"autoMs\":" + activeMs + ",\"autoState\":\"" + autoState(now) + "\"," : "";
        if (watching && fresh && baseline) progress += "\"detectionReady\":true,";
        if (watching && activeMs >= 1000) progress += "\"motionAgoMs\":" + (now - firstMotion) + ",";
        if (automatic && confirmedRest) progress += "\"confirmedRest\":true,";
        String totals = count == 0 ? "" : "\"miles\":" + miles + ",\"peak_mph\":" + peakSpeed
            + ",\"peak_grade\":" + peakGrade + ",";
        return "{" + progress + totals + "\"partial\":" + (partial || (running && !fresh))
            + (fresh && Double.isFinite(speed) ? ",\"mph\":" + speed : "")
            + (fresh && Double.isFinite(grade) ? ",\"grade\":" + grade : "") + "}";
    }
}
