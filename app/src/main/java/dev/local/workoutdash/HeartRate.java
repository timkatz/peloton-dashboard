package dev.local.workoutdash;

import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.content.SharedPreferences;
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
    private BluetoothGatt gatt;
    /** Bands heard nearby, by address. Only touched while holding its lock. */
    private final Map<String, String> nearby = new LinkedHashMap<>();
    volatile String state = "off", name = "";
    /** Added to every saved key. Empty for the first person. */
    private volatile String who = "";
    volatile int bpm, peak;
    private long sum, readings;

    HeartRate(Context c, SharedPreferences p) { context = c; prefs = p; }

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
        if (key.equals(who)) return;
        stop();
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
        if (!wanted() || scanner != null || gatt != null) return;
        if (!allowed()) { state = "blocked"; return; }
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null || !a.isEnabled()) { state = "blocked"; return; }
        state = "searching";
        name = prefs.getString("bandName" + who, "");
        synchronized (nearby) { nearby.clear(); }
        scanner = a.getBluetoothLeScanner();
        scanner.startScan(
            Collections.singletonList(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build()),
            new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(), scan);
    }

    void stop() {
        ui.removeCallbacksAndMessages(null);
        stopScan();
        if (gatt != null) { gatt.close(); gatt = null; }
        bpm = 0;
        state = "off";
    }

    private void stopScan() {
        if (scanner == null) return;
        try { scanner.stopScan(scan); } catch (IllegalStateException ignored) { }
        scanner = null;
    }

    private void retry() {
        if (gatt != null) { gatt.close(); gatt = null; }
        bpm = 0;
        state = "searching";
        // Android stops apps that scan more than 5 times in 30 seconds.
        ui.postDelayed(this::start, 8000);
    }

    private final ScanCallback scan = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) {
            ui.post(() -> {
                if (scanner == null) return;
                String n = r.getScanRecord() == null ? null : r.getScanRecord().getDeviceName();
                if (n == null) n = r.getDevice().getName();
                if (n == null) n = "Heart rate band";
                String id = r.getDevice().getAddress(), mine = prefs.getString("band" + who, null);
                synchronized (nearby) { nearby.put(id, n); }
                // Some bands change address for privacy, so the same name counts as the same band.
                if (mine == null || !(mine.equals(id) || n.equals(prefs.getString("bandName" + who, "")))) return;
                stopScan();
                name = n;
                state = "connecting";
                gatt = r.getDevice().connectGatt(context, false, link, BluetoothDevice.TRANSPORT_LE);
            });
        }
        @Override public void onScanFailed(int error) { ui.post(() -> { scanner = null; retry(); }); }
    };

    private final BluetoothGattCallback link = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int now) {
            if (now == BluetoothProfile.STATE_CONNECTED) g.discoverServices();
            else if (now == BluetoothProfile.STATE_DISCONNECTED) ui.post(() -> { if (g == gatt) retry(); });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService s = g.getService(SERVICE);
            BluetoothGattCharacteristic c = s == null ? null : s.getCharacteristic(MEASURE);
            BluetoothGattDescriptor d = c == null ? null : c.getDescriptor(NOTIFY);
            if (d == null) { g.disconnect(); return; }
            g.setCharacteristicNotification(c, true);
            d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            g.writeDescriptor(d);
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            byte[] v = c.getValue();
            if (v == null || v.length < 2) return;
            boolean wide = (v[0] & 1) == 1 && v.length > 2;
            bpm = wide ? (v[1] & 0xff) | (v[2] & 0xff) << 8 : v[1] & 0xff;
            state = "live";
            count(bpm);
        }
    };
}
