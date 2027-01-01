package dev.local.workoutdash;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Optional second display source. Main thread owns each connection. Binder
 * threads can update only their own callback. Never write to the recorder.
 */
final class LivePlugin {
    private final Context app;
    private volatile Link active;
    private volatile Report last;
    private volatile String state = "off";
    private long session;
    private boolean resumed;
    private volatile long visibilityEpoch;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) hide();
        }
    };

    LivePlugin(Context app) { this.app = app; }

    void resume() {
        if (resumed) return;
        visibilityEpoch++;
        resumed = true;
    }

    void pause() {
        hide();
        resumed = false;
    }

    void hide() {
        visibilityEpoch++;
        stop("off");
    }

    // Capture the tap on the bridge thread. A delayed enable must not win
    // after focus loss, even if Stride is already visible again.
    Runnable request(boolean enabled, BooleanSupplier visible) {
        long epoch = visibilityEpoch;
        return () -> {
            if (!enabled) enable(false);
            else if (epoch == visibilityEpoch && resumed && visible.getAsBoolean()) enable(true);
        };
    }

    void timer(long id, boolean running) {
        long next = running && id > 0 ? id : 0;
        if (session != next) stop("off");
        session = next;
    }

    void enable(boolean enabled) {
        if ("unconfirmed".equals(state)) return;
        if (!enabled) { stop("off"); return; }
        if (!resumed || session == 0 || active != null) return;
        last = null;
        if (!PluginMetrics.supported(app)) { state = "unsupported"; return; }
        state = "waiting";
        Link link = new Link();
        try {
            if (app.bindService(PluginMetrics.intent(), link, 0)) {
                try {
                    app.registerReceiver(screen, new IntentFilter(Intent.ACTION_SCREEN_OFF));
                } catch (SecurityException e) {
                    app.unbindService(link);
                    state = "unavailable";
                    return;
                }
                active = link;
                return;
            }
        } catch (SecurityException ignored) { }
        state = "unavailable";
    }

    private void stop(String reason) {
        if ("unconfirmed".equals(state)) return;
        Link old = active;
        active = null;
        state = reason;
        if (old == null) return;
        app.unregisterReceiver(screen);
        if (!old.retire()) state = "unconfirmed";
        app.unbindService(old);
        old.report.outcome = state;
        last = old.report;
    }

    // Only a completed attempt is published. No values, packet contents,
    // timestamps or Binder references survive the last callback's retirement.
    private static final class Report {
        final TreadReceipts.KeyFields keyFields = new TreadReceipts.KeyFields();
        int registrations, disconnects, updates, metrics, pairs, unreadable;
        String outcome;

        String json() throws JSONException {
            JSONObject result = new JSONObject().put("registrations", registrations)
                .put("disconnects", disconnects).put("updates", updates)
                .put("metrics", metrics).put("pairs", pairs)
                .put("unreadable", unreadable).put("outcome", outcome);
            keyFields.append(result);
            return result.toString();
        }
    }

    String lastReport() throws JSONException {
        Report report = last;
        return report == null ? "null" : report.json();
    }

    private final class Link implements ServiceConnection {
        final Report report = new Report();
        private IBinder service;
        private volatile Listener current;

        boolean retire() {
            Listener before = current;
            current = null;
            if (before == null) return true;
            before.retire();
            boolean removed = PluginMetrics.subscribe(app, service, before, false);
            service = null;
            return removed;
        }

        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (active != this || service == binder) return;
            if (!retire()) { stop("unconfirmed"); return; }
            Listener listener = new Listener(report);
            if (!PluginMetrics.subscribe(app, binder, listener, true)) {
                listener.retire();
                stop("unavailable");
                return;
            }
            service = binder;
            report.registrations++;
            current = listener;
            state = "listening";
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            if (active != this) return;
            report.disconnects++;
            if (current != null) current.retire();
            current = null;
            service = null;
            state = "waiting";
        }
        @Override public void onBindingDied(ComponentName name) { if (active == this) stop("unavailable"); }
        @Override public void onNullBinding(ComponentName name) { if (active == this) stop("unavailable"); }
    }

    private static final class Listener extends Binder {
        private final Report report;
        private TreadFields fields;
        private long received;
        private boolean retired;

        Listener(Report report) {
            this.report = report;
            attachInterface(null, PluginMetrics.CALLBACK);
        }

        synchronized void retire() { retired = true; fields = null; }

        @Override protected synchronized boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code != PluginMetrics.UPDATE) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(PluginMetrics.CALLBACK);
            if (retired) {
                if (reply != null) reply.writeNoException();
                return true;
            }
            report.updates++;
            try {
                if (data.readInt() == 0) {
                    fields = null;
                    report.unreadable++;
                }
                else {
                    Bundle b = Bundle.CREATOR.createFromParcel(data);
                    b.setClassLoader(LivePlugin.class.getClassLoader());
                    if ("METRICS".equals(b.getString("plugin_overlay_callback_type_name"))) {
                        Object payload = b.get("ws_metrics");
                        TreadFields pair = TreadFields.displayPair(payload);
                        if (TreadFields.isTread(payload)) report.keyFields.observe((Map<?, ?>) payload);
                        report.metrics++;
                        if (pair != null) report.pairs++;
                        fields = pair;
                        received = SystemClock.elapsedRealtime();
                    }
                }
            } catch (RuntimeException ignored) {
                fields = null;
                report.unreadable++;
            }
            if (reply != null) reply.writeNoException();
            return true;
        }

        synchronized void append(JSONObject result, long now) throws JSONException {
            result.put("updates", report.updates).put("packets", report.metrics);
            long age = now - received;
            if (age > TreadStats.FRESH_MS) fields = null;
            if (fields != null && age >= 0) {
                result.put("speed", fields.speed).put("incline", fields.incline).put("ageMs", age);
            }
        }
    }

    String snapshot(long now) throws JSONException {
        Link link = active;
        Listener listener = link == null ? null : link.current;
        JSONObject result = new JSONObject().put("state", state);
        if (listener != null) {
            listener.append(result, now);
            if (link != active || listener != link.current) return new JSONObject().put("state", state).toString();
        }
        return result.toString();
    }
}
