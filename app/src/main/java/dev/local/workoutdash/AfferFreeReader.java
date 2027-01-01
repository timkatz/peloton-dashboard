package dev.local.workoutdash;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.afferfree.client.IAfferFree;
import org.json.JSONException;
import org.json.JSONObject;

/** Display only. Lifecycle and delivery run on main, Binder reads on one worker. */
final class AfferFreeReader {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Link current;
    private long session;
    private volatile String state = "off";
    private volatile Sample sample;

    AfferFreeReader(Context context) { this.context = context; }

    void timer(long id, boolean running) {
        long next = running ? id : 0;
        if (next != session) stop();
        session = next;
    }

    void start() {
        if (current != null || session <= 0) return;
        state = "unavailable";
        if (!"tread".equals(DeviceProfile.current().kind)) return;
        Intent intent = new Intent("org.afferfree.client.USB")
            .setClassName("org.afferfree", "org.afferfree.BikeService");
        Link link = new Link();
        current = link;
        state = "waiting";
        try {
            // No AUTO_CREATE. Never bring up a hardware owner.
            if (!context.bindService(intent, link, 0)) { link.fail(); return; }
            main.postDelayed(link.timeout, 3000);
        } catch (RuntimeException denied) { link.fail(); }
    }

    void stop() {
        Link old = current;
        current = null;
        state = "off";
        sample = null;
        if (old == null) return;
        main.removeCallbacks(old.timeout);
        main.removeCallbacks(old);
        try { context.unbindService(old); }
        catch (IllegalArgumentException ignored) { /* No binding registered. */ }
    }

    void destroy() { stop(); worker.shutdownNow(); }

    private final class Link implements ServiceConnection, Runnable {
        final Runnable timeout = this::fail;
        IAfferFree api;
        void fail() {
            if (current != this) return;
            stop();
            state = "unavailable";
        }
        public void onServiceDisconnected(ComponentName name) { fail(); }
        public void onBindingDied(ComponentName name) { fail(); }
        public void onNullBinding(ComponentName name) { fail(); }
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (current != this || api != null) return;
            main.removeCallbacks(timeout);
            api = IAfferFree.Stub.asInterface(binder);
            state = "connected";
            run();
        }
        public void run() {
            if (current != this) return;
            main.postDelayed(timeout, 3000);
            worker.execute(() -> {
                try {
                    Bundle data = api.getLatest();
                    Sample next = decode(data, SystemClock.elapsedRealtime());
                    main.post(() -> {
                        if (current != this) return;
                        main.removeCallbacks(timeout);
                        sample = next;
                        main.postDelayed(this, 150);
                    });
                } catch (RemoteException | RuntimeException error) { main.post(this::fail); }
            });
        }
    }

    record Sample(long at, double mph, double grade) {
        boolean fresh(long now) { return at >= 0 && at <= now && now - at <= 500; }
    }

    static Sample decode(Bundle b, long now) {
        if (b == null || !"tread".equals(b.getString("machine")) || !"usb".equals(b.getString("source"))) return null;
        Sample s = new Sample(b.getLong("receivedElapsedRealtimeMs", -1),
            b.getDouble("speedMph", Double.NaN), b.getDouble("gradePercent", Double.NaN));
        return s.fresh(now) && s.mph >= 0 && s.mph <= 12.5 && s.grade >= 0 && s.grade <= 12.5 ? s : null;
    }

    String snapshot() throws JSONException {
        Sample s = sample;
        String status = state;
        JSONObject result = new JSONObject().put("state", status);
        if ("connected".equals(status) && s != null && s.fresh(SystemClock.elapsedRealtime()))
            result.put("mph", s.mph).put("grade", s.grade);
        return result.toString();
    }
}
