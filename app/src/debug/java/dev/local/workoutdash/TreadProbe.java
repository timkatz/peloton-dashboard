package dev.local.workoutdash;

import android.content.*;
import android.os.*;

/** Debug only. Sample field availability without starting a tracker or storing workout data. */
public final class TreadProbe extends BroadcastReceiver implements ServiceConnection {
    private Context app;
    private PendingResult result;
    private IBinder registered;
    private boolean bound;
    private String status = "no connection";
    private final Callback listener = new Callback();

    @Override public void onReceive(Context context, Intent intent) {
        if (!isOrderedBroadcast()) return;
        app = context.getApplicationContext();
        if (!PluginMetrics.supported(app)) { setResultData("unsupported"); return; }
        result = goAsync();
        try {
            // Never auto-create. Only join an instance already running for System UI.
            bound = app.bindService(PluginMetrics.intent(), this, 0);
        } catch (SecurityException e) { status = "denied"; }
        if (bound) new Handler(Looper.getMainLooper()).postDelayed(this::finish, 7000);
        else finish();
    }

    static final class Callback extends Binder {
        private final TreadFields.Counts fields = new TreadFields.Counts();
        private int updates, metrics, otherTreadMaps, unreadable;

        Callback() { attachInterface(null, PluginMetrics.CALLBACK); }

        @Override protected synchronized boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code != PluginMetrics.UPDATE) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(PluginMetrics.CALLBACK);
            updates++;
            try {
                if (data.readInt() != 0) {
                    Bundle b = Bundle.CREATOR.createFromParcel(data);
                    b.setClassLoader(TreadProbe.class.getClassLoader());
                    if ("METRICS".equals(b.getString("plugin_overlay_callback_type_name"))) {
                        metrics++;
                        fields.observe(b.get("ws_metrics"));
                    } else if (TreadFields.isTread(b.get("ws_metrics"))) {
                        // Count only the envelope. Do not interpret a different event as a sample.
                        otherTreadMaps++;
                    }
                }
            } catch (RuntimeException e) {
                // Other events can contain plugin-only parcelables. Never log their contents.
                unreadable++;
            }
            if (reply != null) reply.writeNoException();
            return true;
        }
        synchronized String report() {
            return "updates=" + updates + " metrics=" + metrics + " " + fields.report()
                + " otherTreadMaps=" + otherTreadMaps + " unreadable=" + unreadable;
        }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder service) {
        if (result == null) return;
        if (PluginMetrics.subscribe(app, service, listener, true)) {
            registered = service;
            status = "registered";
        } else status = "refused";
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        registered = null;
        status = "disconnected";
    }

    private void finish() {
        if (registered != null) status += PluginMetrics.subscribe(app, registered, listener, false) ? " and removed" : " removal failed";
        if (bound) app.unbindService(this);
        result.setResultData(status + " " + listener.report());
        result.finish();
        result = null;
    }
}
