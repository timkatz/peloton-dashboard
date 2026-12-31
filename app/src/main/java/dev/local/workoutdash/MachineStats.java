package dev.local.workoutdash;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;
import java.util.TreeSet;

/**
 * Listens to the live numbers Peloton's own metrics service sends to its apps (speed, incline).
 * LISTEN ONLY. The one thing ever sent is "add me" or "remove me" as a listener. That service also
 * has calls that do things; they must never be used here.
 * For now it only writes to the log what kinds of numbers arrive, to learn what is there.
 */
class MachineStats {
    private static final String TAG = "MachineStats";
    private static final String SERVICE = "com.onepeloton.workoutservices.metrics.IMetricsServiceInterface";
    private static final String LISTENER = "com.onepeloton.workoutservices.metrics.IMetricsServiceCallback";
    private static final int ADD_LISTENER = 3, REMOVE_LISTENER = 4, ON_UPDATE = 1;

    private final Context context;
    private final TreeSet<String> seen = new TreeSet<>();
    private IBinder service;
    private boolean bound;

    MachineStats(Context c) { context = c; }

    private final Binder listener = new Binder() {
        { attachInterface(null, LISTENER); }
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
            if (code != ON_UPDATE) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(LISTENER);
            try { note("", data.readInt() != 0 ? Bundle.CREATOR.createFromParcel(data) : null); }
            catch (RuntimeException e) { Log.i(TAG, "could not read an update: " + e.getClass().getSimpleName()); }
            if (reply != null) reply.writeNoException();
            return true;
        }
    };

    /** Each name once, with its type. The value only when it is a number, never text. */
    private void note(String in, Bundle b) {
        if (b == null) return;
        for (String key : b.keySet()) {
            Object v = b.get(key);
            if (v instanceof Bundle) { note(in + key + "/", (Bundle) v); continue; }
            boolean moving = key.toLowerCase().matches(".*(speed|incline|distance).*");
            if (seen.add(in + key) || (moving && v instanceof Number))
                Log.i(TAG, in + key + " " + (v == null ? "null" : v.getClass().getSimpleName()) + (v instanceof Number ? " " + v : ""));
        }
    }

    private final ServiceConnection link = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder s) { service = s; Log.i(TAG, "listening: " + tell(ADD_LISTENER)); }
        @Override public void onServiceDisconnected(ComponentName n) { service = null; }
    };

    private boolean tell(int what) {
        if (service == null) return false;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SERVICE);
            data.writeStrongBinder(listener);
            service.transact(what, data, reply, 0);
            reply.readException();
            return true;
        } catch (Exception e) {
            Log.i(TAG, "refused: " + e.getClass().getSimpleName());
            return false;
        } finally { data.recycle(); reply.recycle(); }
    }

    void start() {
        if (bound) return;
        try {
            // No BIND_AUTO_CREATE: it joins the service only while Peloton itself is running it.
            bound = context.bindService(new Intent(SERVICE).setPackage("com.onepeloton.workoutservices.app"), link, 0);
        } catch (SecurityException e) { bound = false; }
        Log.i(TAG, bound ? "asked to listen" : "not available on this machine");
    }

    void stop() {
        tell(REMOVE_LISTENER);
        service = null;
        if (bound) context.unbindService(link);
        bound = false;
    }
}
