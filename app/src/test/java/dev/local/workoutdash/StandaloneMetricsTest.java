package dev.local.workoutdash;

import android.content.*;
import android.os.*;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class StandaloneMetricsTest {
    private static final String API = "com.onepeloton.workoutservices.metrics.IMetricsServiceInterface";
    private static final ComponentName NAME = new ComponentName(TreadStats.PACKAGE,
        "com.onepeloton.workoutservices.metrics.MetricsService");
    private final List<String> calls = new ArrayList<>();
    private ServiceConnection link;
    private boolean visible = true, supported = true, listenerAvailable = true;
    private StandaloneMetrics metrics;
    private final Binder fake = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            assertEquals(1, code);
            assertEquals(IBinder.FLAG_ONEWAY, flags);
            data.enforceInterface(API);
            assertEquals(1, data.readInt());
            Bundle message = Bundle.CREATOR.createFromParcel(data);
            assertEquals(1, message.size());
            assertEquals(0, data.dataAvail());
            calls.add(message.getString("metrics_service_action_name"));
            return true;
        }
    };

    @Before public void setup() {
        fake.attachInterface(null, API);
        metrics = new StandaloneMetrics(new ContextWrapper(RuntimeEnvironment.getApplication()) {
            public boolean bindService(Intent intent, ServiceConnection connection, int flags) {
                assertEquals(TreadStats.PACKAGE, intent.getPackage());
                assertEquals(API, intent.getAction());
                assertEquals(BIND_AUTO_CREATE, flags);
                assertNull(intent.getExtras());
                assertNull(link);
                link = connection;
                return true;
            }
            public void unbindService(ServiceConnection connection) {
                assertSame(link, connection);
                link = null;
            }
        }, () -> supported, () -> listenerAvailable);
    }

    private void connect() {
        metrics.open(() -> visible);
        link.onServiceConnected(NAME, fake);
        metrics.attached(fake);
    }
    private void advance(int ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    private void state(String kind) {
        Bundle b = new Bundle();
        b.putString("metrics_callback_type_name", "WORKOUT_STATE");
        b.putBundle("metrics_state_" + kind + "_map", new Bundle());
        metrics.notice(b);
        advance(1);
    }
    @Test public void confirmedOnlyAndSingleRelease() {
        connect();
        advance(1999);
        assertTrue(calls.isEmpty());
        advance(2);
        state("tracking");
        assertEquals("tracking", metrics.status());
        metrics.close();
        metrics.close();
        assertEquals(List.of("START", "END"), calls);
        state("inactive");
        assertNull(link);
        assertEquals("off", metrics.status());
    }
    @Test public void cancelledWhileAwaitingAck() {
        connect();
        advance(2001);
        metrics.close();
        assertEquals(List.of("START"), calls);
        state("tracking");
        assertEquals(List.of("START", "END"), calls);
        advance(3100);
        assertNull(link);
        assertEquals("unconfirmed", metrics.status());
    }
    @Test public void noAckNeverEndsSomeoneElsesSession() {
        connect();
        advance(8500);
        metrics.close();
        assertNull(link);
        assertEquals(List.of("START"), calls);
    }
    @Test public void existingConnectionStaysPassive() {
        metrics.attached(fake);
        metrics.open(() -> true);
        assertNull(link);
        assertTrue(calls.isEmpty());
    }
    @Test public void incomingActivityCancelsQuietPeriod() {
        connect();
        state("tracking");
        advance(3000);
        assertTrue(calls.isEmpty());
        assertNull(link);
    }
    @Test public void changedOwnershipStopsOurRequests() {
        connect();
        advance(2100);
        state("tracking");
        state("active");
        metrics.close();
        assertEquals(List.of("START"), calls);
        assertNull(link);
    }
    @Test public void hiddenBeforeRequest() {
        connect();
        visible = false;
        advance(2100);
        assertTrue(calls.isEmpty());
        assertNull(link);
    }
    @Test public void failedListenerRepairDoesNotStartCollection() {
        listenerAvailable = false;
        metrics.open(() -> true);
        assertNull(link);
        assertEquals("unavailable", metrics.status());
        assertTrue(calls.isEmpty());
    }
    @Test public void unsupportedBuildDoesNotBind() {
        supported = false;
        metrics.open(() -> true);
        assertNull(link);
    }
    @Test public void disconnectNeverReplays() {
        connect();
        advance(2100);
        state("tracking");
        ServiceConnection previous = link;
        metrics.detached();
        previous.onServiceConnected(NAME, fake);
        advance(3000);
        metrics.close();
        assertEquals(List.of("START"), calls);
        assertNull(link);
    }
}
