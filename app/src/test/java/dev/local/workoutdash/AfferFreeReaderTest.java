package dev.local.workoutdash;

import android.content.ContextWrapper;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Bundle;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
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
public class AfferFreeReaderTest {
    ServiceConnection link;
    int released;
    AfferFreeReader reader = new AfferFreeReader(new ContextWrapper(RuntimeEnvironment.getApplication()) {
        @Override public boolean bindService(Intent i, ServiceConnection c, int flags) {
            assertEquals(0, flags);
            assertEquals("org.afferfree.client.USB", i.getAction());
            assertEquals("org.afferfree/org.afferfree.BikeService", i.getComponent().flattenToString());
            link = c;
            return true;
        }
        @Override public void unbindService(ServiceConnection c) { assertSame(link, c); released++; }
    });

    @After public void close() { reader.destroy(); }

    private Bundle sample(long time) {
        Bundle b = new Bundle();
        b.putString("machine", "tread");
        b.putString("source", "usb");
        b.putLong("receivedElapsedRealtimeMs", time);
        b.putDouble("speedMph", 2.4);
        b.putDouble("gradePercent", 1.5);
        b.putDouble("targetSpeedMph", 8);
        b.putDouble("targetGradePercent", 9);
        return b;
    }

    @Test public void acceptsOnlyFreshActualTreadPairs() {
        assertNull(AfferFreeReader.decode(null, 1000));
        assertNull(AfferFreeReader.decode(sample(499), 1000));
        assertNull(AfferFreeReader.decode(sample(1001), 1000));
        assertNotNull(AfferFreeReader.decode(sample(500), 1000));
        for (String key : new String[]{"machine","source","speedMph","gradePercent","receivedElapsedRealtimeMs"}) {
            Bundle b = sample(1000);
            b.remove(key);
            assertNull(AfferFreeReader.decode(b, 1000));
        }
        for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -1, 13}) {
            Bundle b = sample(1000);
            b.putDouble("speedMph", value);
            assertNull(AfferFreeReader.decode(b, 1000));
        }
    }

    @Test public void readsThroughSnapshotTransactionOnly() throws Exception {
        ShadowBuild.setModel("PLTN-TTR01");
        reader.start();
        assertNull(link);
        reader.timer(1, true);
        reader.start();
        link.onServiceConnected(null, new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                assertEquals(1, code);
                data.enforceInterface("org.afferfree.client.IAfferFree");
                assertEquals(0, data.dataAvail());
                reply.writeNoException();
                reply.writeInt(1);
                sample(SystemClock.elapsedRealtime()).writeToParcel(reply, 0);
                return true;
            }
        });
        for (int i = 0; i < 200 && !reader.snapshot().contains("mph"); i++) {
            Thread.sleep(5);
            shadowOf(Looper.getMainLooper()).idle();
        }
        JSONObject s = new JSONObject(reader.snapshot());
        assertEquals(2.4, s.getDouble("mph"), 0);
        assertEquals(1.5, s.getDouble("grade"), 0);
        assertEquals(3, s.length());
        SystemClock.sleep(501);
        assertFalse(reader.snapshot().contains("mph"));
        reader.timer(1, false);
        assertEquals(1, released);
        link.onServiceDisconnected(null);
        assertEquals("off", new JSONObject(reader.snapshot()).getString("state"));
    }

    @Test public void dormantServiceTimesOut() throws Exception {
        ShadowBuild.setModel("PLTN-TTR01");
        reader.timer(1, true);
        reader.start();
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
        assertEquals(1, released);
        assertEquals("unavailable", new JSONObject(reader.snapshot()).getString("state"));
    }
}
