package dev.local.workoutdash;

import android.os.Bundle;
import android.os.Parcel;
import android.os.RemoteException;
import com.onepeloton.workoutservices.library.core.dto.metrics.MetricsUpdateSource;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** Exercise the debug receiver's inbound Binder only. Never bind or broadcast. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class TreadProbeAndroidTest {
    private final TreadProbe.Callback callback = new TreadProbe.Callback();

    private void deliver(String type, HashMap<String, Object> fields) throws RemoteException {
        Bundle event = new Bundle();
        event.putString("plugin_overlay_callback_type_name", type);
        if (fields != null) event.putSerializable("ws_metrics", fields);
        Parcel p = Parcel.obtain(), reply = Parcel.obtain();
        try {
            p.writeInterfaceToken("com.onepeloton.systempluginui.services.metrics.ISystemPluginMetricsCallback");
            p.writeInt(1);
            event.writeToParcel(p, 0);
            assertTrue(callback.transact(1, p, reply, 0));
            reply.readException();
        } finally { p.recycle(); reply.recycle(); }
    }

    @Test public void separatesOtherEnvelopesAndReportsOnlyCounts() throws Exception {
        HashMap<String, Object> tread = new HashMap<>();
        tread.put("metrics_hardware_type", "com.onepeloton.workoutservices.library.core.dto.metrics.MetricsV2$Tread");
        tread.put("metrics_speed", new HashMap<>(Map.of("metrics_current", 8.0)));
        tread.put("metrics_incline", new HashMap<>(Map.of("metrics_current", 3.5)));
        tread.put("metrics_distance", 0.25);
        // An extra Parcelable requires the local loader even when unused.
        tread.put("fixture", new MetricsUpdateSource.Unknown());
        deliver("UNRELATED", null);
        deliver("OTHER", new HashMap<>(Map.of("metrics_hardware_type", "Other")));
        deliver("OTHER", tread);
        assertEquals("updates=3 metrics=0 complete=0 treadPackets=0 speedFields=0 inclineFields=0 "
            + "distanceFields=0 currentPairs=0 ambiguousZeros=0 otherTreadMaps=1 unreadable=0", callback.report());
        deliver("METRICS", tread);
        assertTrue(callback.report().contains("currentPairs=0"));
        tread.put("metrics_target_speed", new HashMap<>(Map.of(
            "metrics_current", 4.25, "metrics_target", 8.0, "update_source", "Hardware")));
        tread.put("metrics_target_incline", new HashMap<>(Map.of(
            "metrics_current", 3.5, "metrics_target", 6.0, "update_source", "App")));
        deliver("METRICS", tread);
        assertEquals("updates=5 metrics=2 complete=1 treadPackets=2 speedFields=1 inclineFields=1 "
            + "distanceFields=2 currentPairs=1 ambiguousZeros=0 otherTreadMaps=1 unreadable=0", callback.report());
    }
}
