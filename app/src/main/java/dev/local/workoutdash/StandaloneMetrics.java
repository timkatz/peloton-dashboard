package dev.local.workoutdash;

import android.content.*;
import android.os.*;
import com.onepeloton.workoutservices.library.core.dto.heartrate.HeartRateZoneData;
import java.util.function.BooleanSupplier;

/**
 * One foreground opt-in on PLTN-TTR01 / 1041598. Keep the passive listener as
 * the only data path. Hold a second binding only for standalone collection.
 * There is no ownership token in this protocol. Yield on ambiguous state.
 */
final class StandaloneMetrics {
    private static final String API = "com.onepeloton.workoutservices.metrics.IMetricsServiceInterface";
    private static final ComponentName COMPONENT = new ComponentName(TreadStats.PACKAGE,
        "com.onepeloton.workoutservices.metrics.MetricsService");
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final BooleanSupplier eligible, ensureListener;
    private IBinder passive;
    private volatile Request request;
    private volatile String status = "off";

    StandaloneMetrics(Context context, BooleanSupplier eligible, BooleanSupplier ensureListener) {
        this.context = context;
        this.eligible = eligible;
        this.ensureListener = ensureListener;
    }

    String status() { return status; }

    void open(BooleanSupplier foreground) {
        if (request != null) return;
        if (passive != null || !eligible.getAsBoolean() || !ensureListener.getAsBoolean()) {
            status = "unavailable";
            return;
        }
        Request next = new Request(foreground);
        request = next;
        status = "connecting";
        try {
            if (context.bindService(new Intent(API).setPackage(TreadStats.PACKAGE),
                    next, Context.BIND_AUTO_CREATE)) {
                main.postDelayed(next.timeout, 8000);
                return;
            }
        } catch (SecurityException ignored) { }
        next.release("unavailable");
    }

    void attached(IBinder binder) {
        passive = binder;
        if (request != null) request.check();
    }

    void detached() {
        passive = null;
        if (request != null) request.release("unavailable");
    }

    // Called on Binder threads. Invalidate ownership immediately, even if
    // a finish tap is already queued on the main thread.
    void notice(Bundle update) {
        Request current = request;
        if (current == null) return;
        String kind = update == null ? null : update.getString("metrics_callback_type_name");
        if ("HEART_RATE_ZONE".equals(kind) && update.size() == 2 &&
                update.get("heart_rate_zone_data") instanceof HeartRateZoneData) return;
        if ("METRICS".equals(kind) && current.sent) return;
        if ("WORKOUT_STATE".equals(kind) && current.sent) {
            if (update.containsKey("metrics_state_inactive_map")) {
                current.invalidate(current.ending ? "off" : "unavailable");
                return;
            }
            if (update.containsKey("metrics_state_tracking_map") && !current.confirmed) {
                current.confirmed = true;
                main.post(current::acknowledged);
                return;
            }
        }
        current.invalidate("unavailable");
    }

    void close() {
        Request current = request;
        if (current == null) { status = "off"; return; }
        current.closing = true;
        if (!current.sent || current.invalid) current.release("off");
        else if (current.confirmed) current.end();
        // If the request is in flight, wait for acknowledgement or timeout.
    }

    private final class Request implements ServiceConnection {
        BooleanSupplier foreground;
        IBinder bound;
        boolean scheduled, closing;
        volatile boolean sent, confirmed, invalid, ending;
        final Runnable timeout = () -> release("unconfirmed");
        final Runnable begin = () -> {
            if (request != this || invalid) return;
            if (!foreground.getAsBoolean() || !send(true)) release("unavailable");
        };

        Request(BooleanSupplier foreground) { this.foreground = foreground; }

        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (request != this) return;
            if (!COMPONENT.equals(name) || bound != null) { release("unavailable"); return; }
            bound = binder;
            check();
        }
        public void onServiceDisconnected(ComponentName name) { release("unavailable"); }
        public void onNullBinding(ComponentName name) { release("unavailable"); }
        public void onBindingDied(ComponentName name) { release("unavailable"); }

        void check() {
            if (bound == null || passive == null || scheduled) return;
            if (bound != passive) { release("unavailable"); return; }
            scheduled = true;
            main.postDelayed(begin, 2000);
        }

        void invalidate(String result) {
            invalid = true;
            main.post(() -> release(result));
        }

        void acknowledged() {
            if (request != this || invalid || ending) return;
            main.removeCallbacks(timeout);
            status = "tracking";
            if (closing) end();
        }

        void end() {
            if (ending) return;
            ending = true;
            status = "releasing";
            main.removeCallbacks(timeout);
            if (send(false)) main.postDelayed(timeout, 3000);
            else release("unconfirmed");
        }

        boolean send(boolean beginCollection) {
            if (request != this || bound == null || bound != passive || !eligible.getAsBoolean()) return false;
            Parcel data = Parcel.obtain();
            try {
                if (!API.equals(bound.getInterfaceDescriptor())) return false;
                // Only the standalone, no-workout bundle verified on this build.
                Bundle message = new Bundle();
                message.putString("metrics_service_action_name", beginCollection ? "START" : "END");
                data.writeInterfaceToken(API);
                data.writeInt(1);
                message.writeToParcel(data, 0);
                if (invalid || (beginCollection ? sent || closing : !confirmed)) return false;
                sent = true;
                return bound.transact(1, data, null, IBinder.FLAG_ONEWAY);
            } catch (RemoteException | RuntimeException ignored) { return false; }
            finally { data.recycle(); }
        }

        void release(String result) {
            if (request != this) return;
            request = null;
            main.removeCallbacks(begin);
            main.removeCallbacks(timeout);
            status = result;
            try { context.unbindService(this); }
            catch (IllegalArgumentException ignored) { }
        }
    }
}
