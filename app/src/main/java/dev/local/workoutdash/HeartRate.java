package dev.local.workoutdash;

import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Reads any band that broadcasts the standard Bluetooth heart rate service: WHOOP HR Broadcast,
    Garmin broadcast, Peloton's band, chest straps. The user picks which one is theirs. */
final class HeartRate {
    private static final UUID SERVICE = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb");
    private static final UUID MEASURE = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb");
    private static final UUID NOTIFY = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private BluetoothLeScanner scanner;
    private ScanCallback scan;
    private BluetoothGatt gatt;
    private static final long RETRY_MS = 8_000, SILENCE_MS = 15_000;
    private final Runnable timeout = this::retry;
    private final Runnable restart = this::start;
    private final Runnable checkConnected = this::checkConnected;
    private boolean profileReady;
    /** Bands heard nearby, by address. Only touched while holding its lock. */
    private final Map<String, String> nearby = new LinkedHashMap<>();
    volatile String state = "off", name = "";
    /** Added to every saved key. Empty for the first person. */
    private volatile String who = "";
    volatile int bpm, peak;
    private long sum, readings;

    HeartRate(Context c, SharedPreferences p) {
        context = c;
        prefs = p;
        context.registerReceiver(adapterChanges, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
    }

    // An adapter restart invalidates both the scanner registration and any
    // GATT client. Android may leave the old Java objects without callbacks.
    private final BroadcastReceiver adapterChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent event) {
            if (!BluetoothAdapter.ACTION_STATE_CHANGED.equals(event.getAction())) return;
            int power = event.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (!profileReady || !wanted() || power == BluetoothAdapter.ERROR) return;
            stop();
            if (power == BluetoothAdapter.STATE_ON) {
                diagnostic("Bluetooth back, reconnecting");
                state = "searching";
                ui.postDelayed(restart, 1000);
            } else {
                state = "bluetooth";
            }
        }
    };

    void destroy() {
        profileReady = false;
        context.unregisterReceiver(adapterChanges);
        stop();
    }

    // Kept here, not in the page, so it carries on behind a video or another app.
    private synchronized void count(int now) {
        if (now == 0) return;
        sum += now;
        readings++;
        peak = Math.max(peak, now);
    }
    synchronized int average() { return readings == 0 ? 0 : (int) Math.round((double) sum / readings); }
    synchronized void resetTotals() { sum = 0; readings = 0; peak = 0; }

    boolean wanted() { return prefs.getBoolean("heart" + who, false); }

    Map<String, String> found() { synchronized (nearby) { return new LinkedHashMap<>(nearby); } }

    boolean chosen() { return prefs.contains("band" + who); }

    /** Each person has their own band. */
    void person(String key) {
        if (profileReady && key.equals(who)) return;
        profileReady = true;
        stop();
        resetTotals();
        who = key;
        name = "";
        start();
    }

    /** Choose a band by address, or null to choose again. */
    void pick(String id) {
        SharedPreferences.Editor e = prefs.edit();
        if (id == null) e.remove("band" + who).remove("bandName" + who);
        else e.putString("band" + who, id).putString("bandName" + who, found().getOrDefault(id, ""));
        e.apply();
        stop();
        start();
    }

    boolean allowed() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            && context.getSystemService(LocationManager.class).isLocationEnabled();
    }

    void set(boolean on) {
        prefs.edit().putBoolean("heart" + who, on).apply();
        stop();
        if (on) start();
    }

    void start() {
        if (!profileReady || !wanted() || scanner != null || gatt != null) return;
        ui.removeCallbacks(restart);
        if (!allowed()) { state = "blocked"; return; }
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null || !a.isEnabled()) { state = "bluetooth"; return; }
        state = "searching";
        name = prefs.getString("bandName" + who, "");
        synchronized (nearby) { nearby.clear(); }
        if (connectSaved()) return;
        scanner = a.getBluetoothLeScanner();
        if (scanner == null) { retry(); return; }
        scan = new BandScan();
        try {
            scanner.startScan(
                Collections.singletonList(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build()),
                new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(), scan);
            if (chosen()) ui.postDelayed(checkConnected, RETRY_MS);
        } catch (IllegalStateException | SecurityException e) { retry(); }
    }

    // Peloton can already have the band connected, even before Stride opens.
    private boolean connectSaved() {
        String saved = prefs.getString("band" + who, null);
        if (saved == null) return false;
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        if (manager == null) return false;
        BluetoothDevice band;
        try {
            band = HeartBand.connected(saved, manager.getConnectedDevices(BluetoothProfile.GATT),
                BluetoothDevice::getAddress);
        } catch (IllegalStateException | SecurityException unavailable) { return false; }
        if (band == null) return false;
        diagnostic("saved band already connected to Android");
        connect(band);
        return true;
    }

    private void checkConnected() {
        if (scanner != null && chosen() && !connectSaved()) ui.postDelayed(checkConnected, RETRY_MS);
    }

    private void connect(BluetoothDevice band) {
        stopScan();
        state = "connecting";
        try {
            gatt = band.connectGatt(context, false, link, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) retry();
            else ui.postDelayed(timeout, SILENCE_MS);
        } catch (IllegalStateException | SecurityException e) { retry(); }
    }

    private void diagnostic(String event) {
        if ((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            android.util.Log.i("StrideBand", event);
    }

    private void stop() {
        ui.removeCallbacksAndMessages(null);
        stopScan();
        // Release only Stride's client. Another app may still be using this link.
        BluetoothGatt old = gatt;
        gatt = null;
        if (old != null) {
            try { old.close(); } catch (IllegalStateException | SecurityException ignored) { }
        }
        bpm = 0;
        state = "off";
    }

    private void stopScan() {
        ui.removeCallbacks(checkConnected);
        if (scanner == null) return;
        try { scanner.stopScan(scan); } catch (IllegalStateException | SecurityException ignored) { }
        scanner = null;
        scan = null;
    }

    private void retry() {
        stop();
        if (!wanted()) return;
        diagnostic("retry scheduled");
        state = "searching";
        ui.postDelayed(restart, RETRY_MS);
    }

    private final class BandScan extends ScanCallback {
        @Override public void onScanResult(int type, ScanResult r) {
            ui.post(() -> {
                if (scan != this) return;
                String n = r.getScanRecord() == null ? null : r.getScanRecord().getDeviceName();
                if (n == null) n = r.getDevice().getName();
                if (n == null) n = "Heart rate band";
                String id = r.getDevice().getAddress(), mine = prefs.getString("band" + who, null);
                synchronized (nearby) { nearby.put(id, n); }
                if (!id.equals(mine)) return;
                name = n;
                connect(r.getDevice());
            });
        }
        @Override public void onScanFailed(int error) {
            ui.post(() -> { if (scan == this) retry(); });
        }
    }

    // Serialize callbacks with profile changes and cancellation on the UI thread.
    private final BluetoothGattCallback link = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int now) {
            ui.post(() -> {
                if (g != gatt) return;
                if (status != BluetoothGatt.GATT_SUCCESS || now == BluetoothProfile.STATE_DISCONNECTED) {
                    retry();
                } else if (now == BluetoothProfile.STATE_CONNECTED) {
                    try {
                        if (!g.discoverServices()) retry();
                    } catch (IllegalStateException | SecurityException e) { retry(); }
                }
            });
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            ui.post(() -> {
                if (g != gatt) return;
                if (status != BluetoothGatt.GATT_SUCCESS) { retry(); return; }
                BluetoothGattService s = g.getService(SERVICE);
                BluetoothGattCharacteristic c = s == null ? null : s.getCharacteristic(MEASURE);
                BluetoothGattDescriptor d = c == null ? null : c.getDescriptor(NOTIFY);
                try {
                    if (d == null || !g.setCharacteristicNotification(c, true)
                            || !d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                            || !g.writeDescriptor(d)) retry();
                } catch (IllegalStateException | SecurityException e) { retry(); }
            });
        }

        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) ui.post(() -> { if (g == gatt) retry(); });
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (!MEASURE.equals(c.getUuid())) return;
            int value = HeartBand.measurement(c.getValue());
            if (value == 0) return;
            ui.post(() -> {
                if (g != gatt) return;
                ui.removeCallbacks(timeout);
                ui.postDelayed(timeout, SILENCE_MS);
                bpm = value;
                if (!state.equals("live")) diagnostic("notifications live");
                state = "live";
                count(value);
            });
        }
    };
}
