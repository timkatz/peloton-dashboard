package dev.local.workoutdash;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import android.util.Log;
import com.onepeloton.workoutservices.library.core.dto.metrics.MetricsUpdateSource;
import java.util.Map;

/**
 * Listens to the live numbers Peloton's own metrics service sends to its apps (speed, incline).
 * LISTEN ONLY. The one thing ever sent is "add me" or "remove me" as a listener. That service also
 * has calls that do things; they must never be used here.
 */
class MachineStats {
    private static final String TAG = "MachineStats";
    private static final String SERVICE = "com.onepeloton.workoutservices.metrics.IMetricsServiceInterface";
    private static final String LISTENER = "com.onepeloton.workoutservices.metrics.IMetricsServiceCallback";
    private static final int ADD_LISTENER = 3, REMOVE_LISTENER = 4, ON_UPDATE = 1;

    private final Context context;
    final StandaloneMetrics standalone;
    final PrismDisplay prism = new PrismDisplay();
    final TreadStats stats = new TreadStats();
    final TreadTelemetry telemetry = new TreadTelemetry(stats);
    final TreadReceipts receipts = new TreadReceipts();
    private Listener listener;
    private IBinder service;
    private Link link;

    MachineStats(Context c) {
        context = c;
        standalone = new StandaloneMetrics(c, this::supported, this::ensureListener);
    }

    void background() {
        receipts.leave(SystemClock.elapsedRealtime(), telemetry.connectionState());
    }

    // TreadStatsReader initializes both records this way before its first
    // sensor update. A real stationary sample can look identical.
    private static boolean zero(Object value) {
        return value instanceof Number n && n.doubleValue() == 0;
    }

    private static boolean initialRecord(Object value) {
        return value instanceof Map<?, ?> record
            && record.get("updateSource") instanceof MetricsUpdateSource.Unknown
            && zero(record.get("current")) && zero(record.get("target"));
    }

    private static boolean differs(Object field, double current, double limit) {
        if (!(field instanceof Map<?, ?> record) || !(record.get("target") instanceof Number target)) return false;
        double requested = target.doubleValue();
        return requested >= 0 && requested <= limit && Math.abs(requested - current) > 0.001;
    }

    // Only report aggregate evidence from the same decoded map. A re-sent map
    // is still just a callback, not proof of fresh sensor data or belt motion.
    private void countMap(DirectCounts counts, Map<?, ?> fields, TreadStats.Reading reading) {
        boolean pair = reading != null && Double.isFinite(reading.mph) && Double.isFinite(reading.grade);
        boolean speed = pair && differs(fields.get("targetSpeed"), reading.mph, 20);
        boolean grade = pair && differs(fields.get("targetIncline"), reading.grade, 25);
        boolean key = fields.containsKey("scEmergencyKeyState") || fields.containsKey("isSafetyKeyAttached");
        counts.received(reading, speed, grade, key,
            initialRecord(fields.get("targetSpeed")), initialRecord(fields.get("targetIncline")));
        JustRunSession session = JustRunService.session;
        synchronized (session) {
            if (!session.enabled()) return;
            session.directMap(pair, speed, grade, key);
        }
    }

    // The two records may initialize independently. A valid companion field
    // or cumulative distance cannot prove that a default zero was measured.
    private static TreadStats.Reading measured(Map<?, ?> fields, TreadStats.Reading decoded) {
        boolean defaultSpeed = initialRecord(fields.get("targetSpeed"));
        boolean defaultGrade = initialRecord(fields.get("targetIncline"));
        if (!defaultSpeed && !defaultGrade) return decoded;
        double mph = defaultSpeed ? Double.NaN : decoded.mph;
        double grade = defaultGrade ? Double.NaN : decoded.grade;
        if (!Double.isFinite(mph) && !Double.isFinite(grade)) return null;
        return new TreadStats.Reading(mph, grade, Double.NaN);
    }

    // Binder calls can outlive the service connection that queued them.
    // Serialize local delivery with retirement, never with a remote call.
    private final class Listener extends Binder {
        private boolean retired, sawMap, sawPair, unreadable;
        private final DirectCounts counts =
            (context.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                ? new DirectCounts() : null;

        Listener() { attachInterface(null, LISTENER); }

        synchronized void retire() {
            retired = true;
            prism.reset();
            if (counts != null) counts.retired();
            telemetry.connection("waiting");
            stats.disconnected();
        }

        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
            if (code != ON_UPDATE) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(LISTENER);
            receive(data);
            if (reply != null) reply.writeNoException();
            return true;
        }

        private synchronized void receive(Parcel data) {
            if (retired) return;
            try {
                if (data.readInt() == 0) {
                    standalone.notice(null);
                    receipts.received(TreadReceipts.Kind.UNREADABLE);
                    prism.reset();
                    telemetry.update(null, SystemClock.elapsedRealtime());
                    stats.disconnected();
                    return;
                }
                Bundle update = Bundle.CREATOR.createFromParcel(data);
                // Android can unpack source markers on the first getString.
                update.setClassLoader(MachineStats.class.getClassLoader());
                standalone.notice(update);
                if (!"METRICS".equals(update.getString("metrics_callback_type_name"))) {
                    receipts.received(TreadReceipts.Kind.OTHER);
                    return;
                }
                Object payload = update.get(TreadStats.MAP);
                TreadStats.Reading reading = TreadStats.decode(payload);
                if (payload instanceof Map<?, ?> fields) {
                    if (!sawMap) Log.i(TAG, "received Tread metrics map");
                    sawMap = true;
                    if (reading == null) {
                        receipts.received(TreadReceipts.Kind.INVALID, fields);
                    } else {
                        reading = measured(fields, reading);
                        if (reading == null) receipts.received(TreadReceipts.Kind.DEFAULTS, fields);
                        else if (Double.isFinite(reading.mph) && Double.isFinite(reading.grade))
                            receipts.received(TreadReceipts.Kind.PAIR, fields);
                        else receipts.received(TreadReceipts.Kind.SINGLE, fields);
                    }
                } else receipts.received(TreadReceipts.Kind.MISSING_MAP);
                long now = SystemClock.elapsedRealtime();
                prism.observe(payload, now);
                telemetry.update(reading, now);
                if (stats.accept(reading, now) && !sawPair) {
                    Log.i(TAG, "accepted current speed and incline during recording");
                    sawPair = true;
                }
                if (counts != null && payload instanceof Map<?, ?> fields
                        && (context.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                    try { countMap(counts, fields, reading); }
                    catch (RuntimeException ignored) { /* Diagnostics cannot invalidate a reading. */ }
                }
            } catch (RuntimeException ignored) {
                standalone.notice(null);
                receipts.received(TreadReceipts.Kind.UNREADABLE);
                prism.reset();
                // A skipped update cannot safely contribute distance across this gap.
                telemetry.update(null, SystemClock.elapsedRealtime());
                stats.disconnected();
                if (!unreadable) Log.i(TAG, "unreadable callback");
                unreadable = true;
            }
        }
    }

    private void detach(boolean unregister) {
        if (listener == null) return;
        standalone.detached();
        listener.retire();
        if (unregister) tell(false);
        listener = null;
        service = null;
    }

    // Binder transaction numbers are private to this specific service build.
    private boolean supported() {
        if (!"tread".equals(DeviceProfile.current().kind)) return false;
        try {
            return context.getPackageManager().getPackageInfo(TreadStats.PACKAGE, 0).versionCode == TreadStats.VERSION;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }

    // Each passive request owns its callbacks. A late reply from a retired
    // request must never register a listener or detach its replacement.
    private final class Link implements ServiceConnection {
        @Override public void onServiceConnected(ComponentName n, IBinder s) {
            if (link != this) return;
            if (!supported()) { release("unsupported service"); return; }
            if (service == s) return;
            detach(true);
            listener = new Listener();
            service = s;
            telemetry.connection("listening");
            if (!tell(true)) {
                release("listener refused");
                return;
            }
            standalone.attached(s);
            receipts.registered();
            if (listener.counts != null) listener.counts.attached();
            Log.i(TAG, "listener registered");
        }
        @Override public void onServiceDisconnected(ComponentName n) {
            if (link != this) return;
            receipts.disconnected();
            detach(false);
        }
        @Override public void onNullBinding(ComponentName n) { release("service returned no binder"); }
        @Override public void onBindingDied(ComponentName n) { release("binding died"); }

        private void release(String reason) {
            if (link != this) return;
            // These connections cannot recover. The next normal start may
            // request a new passive binding. Never start or restart Peloton.
            Log.i(TAG, reason);
            receipts.failed();
            detach(false);
            stop();
        }
    }

    private boolean tell(boolean register) {
        if (service == null) return false;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SERVICE);
            data.writeStrongBinder(listener);
            if (!SERVICE.equals(service.getInterfaceDescriptor())) return false;
            if (!service.transact(register ? ADD_LISTENER : REMOVE_LISTENER, data, reply, 0)) return false;
            reply.readException();
            return true;
        } catch (Exception e) {
            Log.i(TAG, "refused: " + e.getClass().getSimpleName());
            return false;
        } finally { data.recycle(); reply.recycle(); }
    }

    void start() {
        receipts.resume(SystemClock.elapsedRealtime());
        ensureListener();
    }

    // Android can retire the passive binding after an earlier collection
    // ends while this activity stays foreground. Repair it only on demand.
    private boolean ensureListener() {
        if (link != null) return true;
        if (!supported()) { telemetry.connection("unsupported"); return false; }
        telemetry.connection("waiting");
        Link request = new Link();
        try {
            // No BIND_AUTO_CREATE: it joins the service only while Peloton itself is running it.
            if (context.bindService(new Intent(SERVICE).setPackage(TreadStats.PACKAGE), request, 0)) {
                link = request;
                Log.i(TAG, "asked to listen");
                return true;
            }
        } catch (SecurityException ignored) { /* No access. Do not retry here. */ }
        // Android can retain a ServiceConnection even when bindService fails.
        try { context.unbindService(request); }
        catch (IllegalArgumentException ignored) { /* No connection was allocated. */ }
        telemetry.connection("unavailable");
        Log.i(TAG, "not available on this machine");
        return false;
    }

    void stop() {
        standalone.close();
        Link old = link;
        link = null;
        detach(true);
        telemetry.connection("unavailable");
        if (old != null) context.unbindService(old);
    }
}
