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
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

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
    final TreadStats stats = new TreadStats();
    private final AtomicBoolean sawMap = new AtomicBoolean();
    private IBinder service;
    private boolean bound;

    MachineStats(Context c) { context = c; }

    private final Binder listener = new Binder() {
        { attachInterface(null, LISTENER); }
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
            if (code != ON_UPDATE) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(LISTENER);
            try {
                Bundle update = data.readInt() != 0 ? Bundle.CREATOR.createFromParcel(data) : null;
                if (update != null && "METRICS".equals(update.getString("metrics_callback_type_name"))) {
                    Object payload = update.get(TreadStats.MAP);
                    if (payload instanceof Map && sawMap.compareAndSet(false, true))
                        Log.i(TAG, "received Tread metrics map");
                    stats.sample(payload, SystemClock.elapsedRealtime());
                }
            } catch (RuntimeException ignored) {
                // Other callbacks can contain Peloton-only parcelables. Never log their contents.
            }
            if (reply != null) reply.writeNoException();
            return true;
        }
    };

    // Binder transaction numbers are private to this specific service build.
    private boolean supported() {
        if (!"tread".equals(DeviceProfile.current().kind)) return false;
        try {
            return context.getPackageManager().getPackageInfo(TreadStats.PACKAGE, 0).versionCode == TreadStats.VERSION;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }

    private final ServiceConnection link = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder s) {
            if (!supported()) return;
            service = s;
            if (!tell(true)) service = null;
            Log.i(TAG, service == null ? "listener refused" : "listener registered");
        }
        @Override public void onServiceDisconnected(ComponentName n) { service = null; stats.disconnected(); }
    };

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
        if (bound || !supported()) return;
        try {
            // No BIND_AUTO_CREATE: it joins the service only while Peloton itself is running it.
            bound = context.bindService(new Intent(SERVICE).setPackage(TreadStats.PACKAGE), link, 0);
        } catch (SecurityException e) { bound = false; }
        Log.i(TAG, bound ? "asked to listen" : "not available on this machine");
    }

    void stop() {
        tell(false);
        service = null;
        if (bound) context.unbindService(link);
        bound = false;
    }
}
