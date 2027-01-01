package dev.local.workoutdash;

import android.content.ContextWrapper;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBuild;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class LivePluginAndroidTest {
    private LivePlugin plugin;
    private ServiceConnection link;
    private IBinder callback;
    private int binds, registrations, removals;
    private boolean refuseRemoval;

    private final Binder fake = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            data.enforceInterface("com.onepeloton.systempluginui.services.metrics.ISystemPluginMetrics");
            IBinder incoming = data.readStrongBinder();
            assertEquals(0, data.dataAvail());
            if (code == 1) { assertNull(callback); callback = incoming; registrations++; }
            else if (code == 2) {
                assertSame(callback, incoming);
                if (refuseRemoval) return false;
                callback = null;
                removals++;
            }
            else fail("Unexpected service operation");
            reply.writeNoException();
            return true;
        }
    };

    @Before public void setup() {
        ShadowBuild.setModel("PLTN-TTR01");
        ContextWrapper app = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public boolean bindService(Intent intent, ServiceConnection connection, int flags) {
                assertEquals("com.onepeloton.systempluginui.services.metrics.SystemPluginMetricsService",
                    intent.getComponent().getClassName());
                assertEquals(0, flags);
                assertNull(intent.getExtras());
                link = connection;
                binds++;
                return true;
            }
            @Override public void unbindService(ServiceConnection connection) {
                assertSame(link, connection);
                link = null;
            }
        };
        PackageInfo info = new PackageInfo();
        info.packageName = PluginMetrics.PKG;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = info.packageName;
        info.applicationInfo.flags = ApplicationInfo.FLAG_SYSTEM;
        info.versionCode = 1011303;
        shadowOf(app.getPackageManager()).installPackage(info);
        fake.attachInterface(null, PluginMetrics.SERVICE);
        plugin = new LivePlugin(app);
        plugin.resume();
    }

    @After public void cleanup() { plugin.pause(); }

    private void send(IBinder to, String type, double speed, double grade, String source) throws Exception {
        HashMap<String,Object> fields = new HashMap<>();
        fields.put("metrics_hardware_type", "com.onepeloton.workoutservices.library.core.dto.metrics.MetricsV2$Tread");
        fields.put("metrics_target_speed", new HashMap<>(Map.of("metrics_current", speed, "metrics_target", 12, "update_source", source)));
        fields.put("metrics_target_incline", new HashMap<>(Map.of("metrics_current", grade, "metrics_target", 10, "update_source", "App")));
        fields.put("metrics_distance", 1.1);
        fields.put("isSafetyKeyAttached", true);
        Bundle event = new Bundle();
        event.putString("plugin_overlay_callback_type_name", type);
        event.putSerializable("ws_metrics", fields);
        Parcel p = Parcel.obtain(), reply = Parcel.obtain();
        try {
            p.writeInterfaceToken(PluginMetrics.CALLBACK);
            p.writeInt(1);
            event.writeToParcel(p, 0);
            assertTrue(to.transact(1, p, reply, 0));
            reply.readException();
        } finally { p.recycle(); reply.recycle(); }
    }

    private JSONObject read() throws Exception {
        return new JSONObject(plugin.snapshot(SystemClock.elapsedRealtime()));
    }

    @Test public void completedReportKeepsOnlyCountsAcrossReconnectAndDropsLatePackets() throws Exception {
        assertEquals("null", plugin.lastReport());
        plugin.timer(42, true);
        plugin.enable(true);
        link.onServiceConnected(null, fake);
        send(callback, "TARGET_METRICS", 4.5, 3.5, "App");
        send(callback, "METRICS", 3.5, 5.5, "Hardware");
        callback = null;
        link.onServiceDisconnected(null);
        link.onServiceConnected(null, fake);
        send(callback, "METRICS", 2.5, 4.5, "Unknown");
        IBinder retired = callback;
        assertEquals("null", plugin.lastReport());
        plugin.hide();
        send(retired, "METRICS", 2.5, 4.5, "Hardware");
        plugin.pause();
        plugin.resume();
        JSONObject report = new JSONObject(plugin.lastReport());
        assertEquals(9, report.length());
        assertEquals(2, report.getInt("treadMaps"));
        assertEquals(2, report.getInt("keyFieldMaps"));
        assertFalse(report.has("isSafetyKeyAttached"));
        assertEquals("off", report.getString("outcome"));
        assertEquals(2, report.getInt("registrations"));
        assertEquals(1, report.getInt("disconnects"));
        assertEquals(3, report.getInt("updates"));
        assertEquals(2, report.getInt("metrics"));
        assertEquals(1, report.getInt("pairs"));
        assertEquals(0, report.getInt("unreadable"));
        plugin.enable(true);
        assertEquals("null", plugin.lastReport());
        plugin.enable(false);
        assertEquals(0, new JSONObject(plugin.lastReport()).getInt("registrations"));
    }

    @Test public void sleepRetiresDataAndWakeDoesNotRestoreTheRelay() throws Exception {
        plugin.timer(42, true);
        plugin.request(true, () -> true).run();
        link.onServiceConnected(null, fake);
        IBinder old = callback;
        send(old, "METRICS", 3, 6, "Hardware");
        assertTrue(read().has("speed"));
        RuntimeEnvironment.getApplication().sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(link);
        assertEquals(1, removals);
        send(old, "METRICS", 5, 8, "Hardware");
        assertEquals(1, new JSONObject(plugin.lastReport()).getInt("pairs"));
        plugin.pause();
        plugin.resume();
        plugin.timer(42, true);
        assertEquals(1, binds);
        assertEquals("off", read().getString("state"));
        assertFalse(read().has("speed"));
        plugin.request(true, () -> true).run();
        assertEquals(2, binds);
    }

    @Test public void focusAndPauseInvalidatePendingTapsAndServiceConnections() throws Exception {
        plugin.timer(42, true);
        Runnable queued = plugin.request(true, () -> true);
        plugin.hide();
        queued.run();
        plugin.request(true, () -> false).run();
        assertEquals(0, binds);
        plugin.request(true, () -> true).run();
        ServiceConnection late = link;
        plugin.pause();
        assertNull(link);
        plugin.request(true, () -> true).run();
        Runnable duringPause = plugin.request(true, () -> true);
        plugin.resume();
        duringPause.run();
        late.onServiceConnected(null, fake);
        assertEquals(1, binds);
        assertEquals(0, registrations);
        assertEquals("off", read().getString("state"));
    }

    @Test public void explicitPerTimerOptInAndRetirement() throws Exception {
        plugin.enable(true);
        plugin.timer(42, true);
        assertEquals(0, binds);
        plugin.enable(true);
        assertEquals("waiting", read().getString("state"));
        link.onServiceConnected(null, fake);
        plugin.timer(42, true);
        plugin.enable(true);
        assertEquals(1, binds);
        assertEquals(1, registrations);
        IBinder old = callback;
        plugin.timer(42, false);
        assertNull(link);
        assertEquals(1, removals);
        send(old, "METRICS", 4, 2, "Hardware");
        assertEquals("off", read().getString("state"));
        assertEquals(1, read().length());
        plugin.timer(42, true);
        assertEquals(1, binds);
        plugin.enable(true);
        link.onServiceConnected(null, fake);
        plugin.timer(43, true);
        assertEquals(2, removals);
    }

    @Test public void onlyFreshValidatedPairsAreDisplayed() throws Exception {
        plugin.timer(42, true);
        plugin.enable(true);
        link.onServiceConnected(null, fake);
        send(callback, "TARGET_METRICS", 6, 3, "Hardware");
        assertFalse(read().has("speed"));
        send(callback, "METRICS", 3, 6, "Hardware");
        JSONObject sample = read();
        assertEquals(3, sample.getDouble("speed"), 0);
        assertEquals(6, sample.getDouble("incline"), 0);
        assertEquals(2, sample.getInt("updates"));
        assertEquals(1, sample.getInt("packets"));
        assertEquals(6, sample.length());
        assertFalse(new JSONObject(plugin.snapshot(SystemClock.elapsedRealtime() + 5001)).has("speed"));
        send(callback, "METRICS", 0, 0, "Hardware");
        assertEquals(0, read().getDouble("incline"), 0);
        send(callback, "METRICS", 0, 0, "Unknown");
        assertFalse(read().has("speed"));
        send(callback, "METRICS", 21, 6, "Hardware");
        assertFalse(read().has("incline"));
        send(callback, "METRICS", 2, Double.NaN, "Hardware");
        assertFalse(read().has("speed"));
        IBinder previous = callback;
        callback = null;
        link.onServiceDisconnected(null);
        link.onServiceConnected(null, fake);
        send(previous, "METRICS", 5, 7, "Hardware");
        assertFalse(read().has("speed"));
        plugin.enable(false);
        assertNull(link);
    }

    @Test public void failedRemovalRetiresCallbackAndPreventsRetries() throws Exception {
        plugin.timer(42, true);
        plugin.enable(true);
        link.onServiceConnected(null, fake);
        refuseRemoval = true;
        plugin.enable(false);
        assertNull(link);
        send(callback, "METRICS", 3, 6, "Hardware");
        plugin.timer(43, true);
        plugin.enable(true);
        assertEquals(1, binds);
        assertEquals("unconfirmed", read().getString("state"));
        assertFalse(read().has("speed"));
    }

    @Test public void unknownDeviceOrDescriptorCannotSubscribe() throws Exception {
        plugin.timer(5, true);
        ShadowBuild.setModel("unrecognized");
        plugin.enable(true);
        assertEquals("unsupported", read().getString("state"));
        assertEquals(0, binds);
        ShadowBuild.setModel("PLTN-TTR01");
        plugin.enable(true);
        fake.attachInterface(null, "unknown");
        link.onServiceConnected(null, fake);
        assertEquals("unavailable", read().getString("state"));
        assertNull(link);
        assertEquals(0, registrations);
    }
}
