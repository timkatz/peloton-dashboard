package dev.local.workoutdash;

import android.bluetooth.*;
import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Paired Bluetooth devices, and connecting headphones from our own settings page. */
final class Headphones {
    private final BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
    private volatile BluetoothProfile audio;

    Headphones(Context c) {
        if (adapter != null) adapter.getProfileProxy(c, new BluetoothProfile.ServiceListener() {
            @Override public void onServiceConnected(int p, BluetoothProfile proxy) { audio = proxy; }
            @Override public void onServiceDisconnected(int p) { audio = null; }
        }, BluetoothProfile.A2DP);
    }

    String list() throws JSONException {
        JSONArray all = new JSONArray();
        boolean on = adapter != null && adapter.isEnabled();
        if (on) for (BluetoothDevice d : adapter.getBondedDevices()) {
            BluetoothClass k = d.getBluetoothClass();
            all.put(new JSONObject().put("id", d.getAddress())
                .put("name", d.getName() == null ? "Unnamed" : d.getName())
                .put("audio", k != null && k.getMajorDeviceClass() == BluetoothClass.Device.Major.AUDIO_VIDEO)
                .put("connected", audio != null && audio.getConnectionState(d) == BluetoothProfile.STATE_CONNECTED));
        }
        return new JSONObject().put("on", on).put("devices", all).toString();
    }

    /** Android has no public way to do this, so it may refuse; the caller then opens the system page. */
    boolean connect(String id, boolean on) {
        if (audio == null) return false;
        try {
            Object ok = audio.getClass().getMethod(on ? "connect" : "disconnect", BluetoothDevice.class)
                .invoke(audio, adapter.getRemoteDevice(id));
            return Boolean.TRUE.equals(ok);
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    void close() { if (audio != null) adapter.closeProfileProxy(BluetoothProfile.A2DP, audio); }
}
