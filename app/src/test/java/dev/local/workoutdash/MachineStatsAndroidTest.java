package dev.local.workoutdash;

import android.content.ComponentName;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.RemoteException;
import android.os.SystemClock;
import com.onepeloton.workoutservices.library.core.dto.metrics.MetricsUpdateSource;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBuild;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Local Android 10 simulation. Only the fake service below can receive calls. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class MachineStatsAndroidTest {
    private static final String API = "com.onepeloton.workoutservices.metrics.IMetricsServiceInterface";
    private static final String CALLBACK = "com.onepeloton.workoutservices.metrics.IMetricsServiceCallback";
    private final ComponentName component = new ComponentName(TreadStats.PACKAGE,
        "com.onepeloton.workoutservices.metrics.MetricsService");
    private MachineStats machine;
    private ServiceConnection waiting, collection;
    private boolean allowStandalone;
    private final java.util.List<String> actions = new java.util.ArrayList<>();
    private IBinder listener;
    private int requests, released;
    private boolean acceptBinding = true;

    private final Binder fake = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            data.enforceInterface(API);
            if (allowStandalone && code == 1) {
                assertEquals(IBinder.FLAG_ONEWAY, flags);
                assertEquals(1, data.readInt());
                Bundle action = Bundle.CREATOR.createFromParcel(data);
                assertEquals(1, action.size());
                actions.add(action.getString("metrics_service_action_name"));
                return true;
            }
            IBinder callback = data.readStrongBinder();
            assertEquals(0, data.dataAvail());
            if (code == 3) {
                assertNull(listener);
                listener = callback;
            } else if (code == 4) {
                assertSame(listener, callback);
                listener = null;
            } else fail("Unexpected operation on workout service");
            reply.writeNoException();
            return true;
        }
    };

    @Before public void prepare() {
        ShadowBuild.setModel("PLTN-TTR01");
        ContextWrapper context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public boolean bindService(Intent i, ServiceConnection link, int flags) {
                assertEquals(TreadStats.PACKAGE, i.getPackage());
                assertEquals(API, i.getAction());
                if (allowStandalone && flags == BIND_AUTO_CREATE) {
                    assertNull(collection);
                    collection = link;
                    return true;
                }
                assertEquals(0, flags);
                assertNull(i.getExtras());
                waiting = link;
                requests++;
                return acceptBinding;
            }
            @Override public void unbindService(ServiceConnection link) {
                if (link == collection) { collection = null; return; }
                assertSame(waiting, link);
                released++;
                waiting = null;
            }
        };
        PackageInfo info = new PackageInfo();
        info.packageName = TreadStats.PACKAGE;
        info.versionCode = TreadStats.VERSION;
        shadowOf(context.getPackageManager()).installPackage(info);
        fake.attachInterface(null, API);
        machine = new MachineStats(context);
        machine.start();
        assertNotNull(waiting);
    }

    private void send(Parcelable source, String type, double distance) throws RemoteException {
        send(source, type, distance, 2.25, 8.0, 1.5, 6.0);
    }

    private void send(Parcelable source, String type, double distance, double speed, double requestedSpeed,
                      double grade, double requestedGrade) throws RemoteException {
        deliver(listener, source, type, distance, speed, requestedSpeed, grade, requestedGrade);
    }

    private void deliver(IBinder recipient, Parcelable source, String type, double distance,
                         double speed, double requestedSpeed, double grade, double requestedGrade)
            throws RemoteException {
        HashMap<String,Object> fields = new HashMap<>();
        fields.put("isManualMode", false);
        fields.put("speed", new HashMap<>(Map.of("current", requestedSpeed)));
        fields.put("incline", new HashMap<>(Map.of("current", grade)));
        if (!Double.isNaN(speed)) fields.put("targetSpeed", new HashMap<>(Map.of(
            "current", speed, "target", requestedSpeed, "updateSource", source)));
        if (!Double.isNaN(grade)) fields.put("targetIncline", new HashMap<>(Map.of(
            "current", grade, "target", requestedGrade, "updateSource", source)));
        fields.put("distance", distance);
        sendMap(recipient, type, fields);
    }

    private void sendMap(IBinder recipient, String type, HashMap<String,Object> fields) throws RemoteException {
        Bundle message = new Bundle();
        message.putString("metrics_callback_type_name", type);
        message.putSerializable("metrics_tread_map", fields);
        Parcel p = Parcel.obtain(), reply = Parcel.obtain();
        try {
            p.writeInterfaceToken(CALLBACK);
            p.writeInt(1);
            message.writeToParcel(p, 0);
            assertTrue(recipient.transact(1, p, reply, 0));
            reply.readException();
        } finally { p.recycle(); reply.recycle(); }
    }

    private static byte[] prismPacket(int speed, int grade, int unit) {
        byte[] bytes = new byte[256];
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(bytes);
        b.putInt(0, 0xc0eeffc0).putInt(250, 0xefbeadde);
        bytes[87] = (byte) unit;
        bytes[92] = (byte) speed;
        bytes[93] = (byte) grade;
        bytes[94] = 70;
        bytes[95] = 35;
        bytes[134] = 1;
        int sum = 0;
        for (int i = 0; i < 250; i++) sum += bytes[i] & 255;
        b.putShort(254, (short) sum);
        return bytes;
    }

    @Test public void optionalPrismFramesAreIndependentOfRecorderAndExpire() throws Exception {
        waiting.onServiceConnected(component, fake);
        long now = SystemClock.elapsedRealtime();
        machine.stats.record(1, true, false, now);
        HashMap<String,Object> fields = new HashMap<>();
        fields.put("packetData", prismPacket(65, 30, 1));
        fields.put("packetTime", 10L);
        sendMap(listener, "METRICS", fields);
        assertEquals("{}", machine.prism.snapshot(now));
        fields.put("packetTime", 20L);
        sendMap(listener, "METRICS", fields);
        JSONObject pair = new JSONObject(machine.prism.snapshot(now));
        assertEquals(2, pair.length());
        assertEquals(6.5, pair.getDouble("mph"), 0);
        assertEquals(3, pair.getDouble("grade"), 0);
        assertFalse(new JSONObject(machine.stats.snapshot(now)).has("mph"));
        assertEquals("{}", machine.prism.snapshot(now + 501));
        sendMap(listener, "METRICS", fields);
        assertEquals("{}", machine.prism.snapshot(now));
        fields.put("packetTime", 19L);
        sendMap(listener, "METRICS", fields);
        assertEquals("{}", machine.prism.snapshot(now));
        fields.put("packetTime", 21L);
        sendMap(listener, "METRICS", fields);
        assertTrue(machine.prism.snapshot(now).contains("mph"));
        machine.stop();
        assertEquals("{}", machine.prism.snapshot(now));
    }

    @Test public void prismRejectsBadEnvelopesUnknownUnitsAndRange() {
        assertNull(PrismFrame.decode(null));
        assertNull(PrismFrame.decode(new byte[255]));
        assertNull(PrismFrame.decode(prismPacket(10, 20, 2)));
        assertNull(PrismFrame.decode(prismPacket(126, 20, 1)));
        assertNull(PrismFrame.decode(prismPacket(10, 255, 1)));
        for (int pos : new int[]{0, 92, 250, 255}) {
            byte[] frame = prismPacket(65, 30, 1);
            frame[pos] ^= 1;
            assertNull(PrismFrame.decode(frame));
        }
    }

    private JSONObject preview(long now) throws Exception {
        return new JSONObject(machine.telemetry.poll(now));
    }

    @Test public void directCountsDoNotDependOnTimerOrAccessibility() throws Exception {
        android.content.pm.ApplicationInfo info = RuntimeEnvironment.getApplication().getApplicationInfo();
        int flags = info.flags;
        try {
            info.flags |= android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE;
            waiting.onServiceConnected(component, fake);
            send(new MetricsUpdateSource.Hardware(), "OTHER", 1);
            send(new MetricsUpdateSource.Unknown(), "METRICS", 0, 0, 0, 0, 0);
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1, 3, 7, Double.NaN, 4);
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1, Double.NaN, 0, 5, 4);
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1, 2, 8, 3, 3);
            HashMap<String,Object> fields = new HashMap<>();
            fields.put("scEmergencyKeyState", 999);
            sendMap(listener, "METRICS", fields);
            String report = DirectCounts.report();
            assertTrue(report.matches("StrideDirect interval=[a-f0-9]{32} maps=5 speeds=2 inclines=2 pairs=1"
                + " counters=1 speedDiffers=1 inclineDiffers=0 keyFields=1 ambiguousSpeeds=1 ambiguousInclines=1"));
            send(new MetricsUpdateSource.Unknown(), "METRICS", 1, 0, 0, 3, 3);
            assertTrue(DirectCounts.report().endsWith("ambiguousSpeeds=2 ambiguousInclines=1"));
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1, 0, 0, 0, 0);
            assertTrue(DirectCounts.report().endsWith("ambiguousSpeeds=2 ambiguousInclines=1"));
            assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
            assertEquals("reader=off", JustRunService.session.counts());
            waiting.onServiceDisconnected(component);
            assertEquals("StrideDirect detached", DirectCounts.report());
            listener = null;
            waiting.onServiceConnected(component, fake);
            assertNotEquals(report.split(" ")[1], DirectCounts.report().split(" ")[1]);
            assertTrue(DirectCounts.report().contains(" maps=0 "));
        } finally {
            machine.stop();
            info.flags = flags;
        }
    }

    @Test public void directDiagnosticsStaySeparateFromDisplayAndTargets() throws Exception {
        JustRunSession session = JustRunService.session;
        android.content.pm.ApplicationInfo info = RuntimeEnvironment.getApplication().getApplicationInfo();
        int flags = info.flags;
        try {
            info.flags |= android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE;
            waiting.onServiceConnected(component, fake);
            session.connection(true);
            session.timer(11, true);
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1);
            assertEquals("reader=off", session.counts());
            session.optIn(true);
            send(new MetricsUpdateSource.Hardware(), "TARGET_METRICS", 1);
            send(new MetricsUpdateSource.Unknown(), "METRICS", 0, 0, 0, 0, 0);
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1, 2, 8, 3, 3);
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1, 2, 2, 3, 5);
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1, Double.NaN, 2, 3, 5);
            HashMap<String,Object> fields = new HashMap<>();
            fields.put("isSafetyKeyAttached", true);
            sendMap(listener, "METRICS", fields);
            assertEquals("reader=on workoutWindow=false scans=0 readable=0 bothLabels=0 displayPairs=0"
                + " directMaps=5 directPairs=2 speedDiffers=1 inclineDiffers=1 keyFields=1", session.counts());
            assertNull(session.latest(SystemClock.elapsedRealtime()));
            assertNull(session.keyNotice(SystemClock.elapsedRealtime()));
            session.timer(11, false);
            assertEquals("reader=off", session.counts());
            session.timer(12, true);
            session.optIn(true);
            info.flags &= ~android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE;
            send(new MetricsUpdateSource.Hardware(), "METRICS", 1);
            assertTrue(session.counts().contains("directMaps=0 directPairs=0"));
        } finally {
            session.connection(false);
            session.timer(0, false);
            info.flags = flags;
        }
    }

    @Test public void waitingTimerAcceptsLateConnectionWithoutAnotherBindOrReopeningSettings() throws Exception {
        long now = SystemClock.elapsedRealtime();
        machine.stats.record(25, true, false, now);
        assertEquals("waiting", preview(now).getString("state"));
        assertEquals("{}", machine.stats.snapshot(now));
        assertNull(listener);
        assertEquals(1, requests);
        waiting.onServiceConnected(component, fake);
        assertEquals("listening", preview(SystemClock.elapsedRealtime()).getString("state"));
        send(new MetricsUpdateSource.Hardware(), "TARGET_METRICS", 0, 2, 9, 3, 8);
        assertEquals("listening", preview(SystemClock.elapsedRealtime()).getString("state"));
        assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        send(new MetricsUpdateSource.Hardware(), "METRICS", 0, 2, 9, 3, 8);
        now = SystemClock.elapsedRealtime();
        JSONObject panel = preview(now);
        assertEquals("received", panel.getString("state"));
        assertEquals(2, panel.getDouble("mph"), 0);
        assertEquals(3, panel.getDouble("grade"), 0);
        assertEquals(4, panel.length());
        JSONObject recording = new JSONObject(machine.stats.snapshot(now));
        assertEquals(2, recording.getDouble("mph"), 0);
        assertEquals(3, recording.getDouble("grade"), 0);
        assertEquals(1, requests);
        machine.stop();
    }

    @Test public void backgroundReportCountsAlreadyConnectedPacketsWithNoTimerOrPreview() throws Exception {
        assertEquals("null", machine.receipts.report());
        waiting.onServiceConnected(component, fake);
        Parcelable source = new MetricsUpdateSource.Hardware();
        send(source, "METRICS", 1);
        machine.telemetry.close();
        machine.background();
        send(source, "TARGET_METRICS", 1);
        send(new MetricsUpdateSource.Unknown(), "METRICS", 0, 0, 0, 0, 0);
        send(source, "METRICS", 1, 24, 1, 5, 1);
        send(source, "METRICS", 1, Double.NaN, 1, 3, 1);
        send(source, "METRICS", 1);
        send(source, "METRICS", 1);
        assertEquals("null", machine.receipts.report());
        machine.start();
        String report = machine.receipts.report();
        JSONObject counts = new JSONObject(report);
        assertEquals("listening", counts.getString("initial"));
        assertEquals(0, counts.getInt("registrations"));
        assertEquals(2, counts.getInt("PAIR"));
        for (String key : new String[]{"OTHER", "DEFAULTS", "INVALID", "SINGLE"})
            assertEquals(key, 1, counts.getInt(key));
        assertEquals(14, counts.length());
        assertEquals(5, counts.getInt("treadMaps"));
        assertEquals(0, counts.getInt("keyFieldMaps"));
        assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        assertEquals(1, preview(SystemClock.elapsedRealtime()).length());
        send(source, "METRICS", 1);
        assertEquals(report, machine.receipts.report());
        assertEquals(1, requests);
        machine.stop();
    }

    @Test public void backgroundReportsDistinguishWaitingReconnectAndTerminalFailure() throws Exception {
        machine.background();
        machine.start();
        JSONObject silent = new JSONObject(machine.receipts.report());
        assertEquals("waiting", silent.getString("initial"));
        assertEquals(0, silent.getInt("registrations"));
        machine.background();
        waiting.onServiceConnected(component, fake);
        sendMap(listener, "METRICS", null);
        IBinder retired = listener;
        listener = null;
        waiting.onServiceDisconnected(component);
        deliver(retired, new MetricsUpdateSource.Hardware(), "METRICS", 1, 2, 3, 4, 5);
        waiting.onServiceConnected(component, fake);
        listener = null;
        waiting.onBindingDied(component);
        assertEquals(1, requests);
        machine.start();
        JSONObject report = new JSONObject(machine.receipts.report());
        assertEquals(2, report.getInt("registrations"));
        assertEquals(1, report.getInt("MISSING_MAP"));
        assertEquals(0, report.getInt("PAIR"));
        assertEquals(1, report.getInt("disconnects"));
        assertEquals(1, report.getInt("failures"));
        machine.background();
        machine.start();
        assertEquals(0, new JSONObject(machine.receipts.report()).getInt("failures"));
        machine.stop();
    }

    // First four rows follow AfferFree's synthetic examples/tread.bin at c1a44475.
    // Order: speed, grade, requested speed, requested grade (all in tenths).
    // Workout Services converts tenths before publishing. No raw packets are sent to Stride.
    @Test public void changingCurrentFieldsThroughAndroidCallback() throws Exception {
        waiting.onServiceConnected(component, fake);
        machine.background();
        long start = SystemClock.elapsedRealtime();
        machine.stats.record(4, true, false, start);
        preview(start);
        int[][] samples = {{0,0,0,0}, {30,15,40,20}, {65,30,70,35}, {72,40,72,40},
                           {36,40,25,40}, {36,5,25,0}, {0,0,0,0}};
        double[][] expected = {{0,0}, {3,1.5}, {6.5,3}, {7.2,4}, {3.6,4}, {3.6,0.5}, {0,0}};
        for (int i = 0; i < samples.length; i++) {
            SystemClock.sleep(250);
            int[] row = samples[i];
            Parcelable source = i == 0 ? new MetricsUpdateSource.Unknown() : new MetricsUpdateSource.Hardware();
            send(source, "METRICS", i * .0001, row[0]/10., row[2]/10., row[1]/10., row[3]/10.);
            long now = SystemClock.elapsedRealtime();
            JSONObject panel = preview(now);
            JSONObject timer = new JSONObject(machine.stats.snapshot(now));
            if (i == 0) {
                assertFalse(panel.has("mph") || panel.has("grade") || timer.has("mph") || timer.has("grade"));
            } else {
                for (JSONObject data : new JSONObject[]{panel,timer}) {
                    assertEquals(expected[i][0], data.getDouble("mph"), 0);
                    assertEquals(expected[i][1], data.getDouble("grade"), 0);
                }
            }
        }
        machine.start();
        JSONObject report = new JSONObject(machine.receipts.report());
        assertEquals(6, report.getInt("PAIR"));
        assertEquals(1, report.getInt("DEFAULTS"));
        JSONObject end = new JSONObject(machine.stats.snapshot(SystemClock.elapsedRealtime()));
        assertEquals(7.2, end.getDouble("peak_mph"), 0);
        assertEquals(4.0, end.getDouble("peak_grade"), 0);
        SystemClock.sleep(5001);
        assertFalse(preview(SystemClock.elapsedRealtime()).has("mph"));
        assertFalse(new JSONObject(machine.stats.snapshot(SystemClock.elapsedRealtime())).has("grade"));
        machine.stop();
    }

    @Test public void combinedWorkoutUpdatesDoNotInventDistanceOrExposeOtherMetrics() throws Exception {
        waiting.onServiceConnected(component, fake);
        long now = SystemClock.elapsedRealtime();
        machine.stats.record(1, true, false, now);
        // Registration alone does not replay the store in Workout Services 1041598.
        assertEquals("listening", preview(now).getString("state"));
        assertEquals("{}", machine.stats.snapshot(now));

        // Synthetic twelve-field callback. Only heart rate changes on the second delivery.
        HashMap<String,Object> fields = new HashMap<>();
        fields.put("power", Map.of("current", 55., "average", 40., "max", 65.));
        fields.put("speed", Map.of("current", 5., "average", 2., "max", 5.));
        fields.put("targetSpeed", Map.of("current", 2.75, "target", 5.,
            "updateSource", new MetricsUpdateSource.Hardware()));
        fields.put("incline", Map.of("current", 3., "average", 1., "max", 4.));
        fields.put("targetIncline", Map.of("current", 3., "target", 7.,
            "updateSource", new MetricsUpdateSource.App()));
        fields.put("effort", Map.of("zone", 1, "zones", java.util.List.of(100, 120, 140, 160),
            "timePerZone", java.util.List.of(10, 0, 0, 0, 0), "striveScore", 1.));
        fields.put("isManualMode", false);
        fields.put("elevation", 6.);
        fields.put("distance", 1.25);
        fields.put("calories", 20.);
        fields.put("output", 15.);
        for (double bpm : new double[]{90, 91}) {
            fields.put("heartRate", Map.of("current", bpm, "average", 89., "max", 95.));
            sendMap(listener, "METRICS", fields);
            JSONObject panel = preview(SystemClock.elapsedRealtime());
            assertEquals("received", panel.getString("state"));
            assertTrue(panel.has("ageMs"));
            assertEquals(2.75, panel.getDouble("mph"), 0);
            assertEquals(3., panel.getDouble("grade"), 0);
            assertEquals(4, panel.length());
        }
        machine.stats.record(1, false, false, SystemClock.elapsedRealtime());
        JSONObject totals = new JSONObject(machine.stats.snapshot(SystemClock.elapsedRealtime()));
        assertEquals(0, totals.getDouble("miles"), 0);
        assertEquals(2.75, totals.getDouble("peak_mph"), 0);
        assertEquals(3., totals.getDouble("peak_grade"), 0);
        assertEquals(4, totals.length());
        machine.stop();
    }

    @Test public void onlyPairedCurrentFieldsReachTheRecorderWhenSourcesDisagree() throws Exception {
        waiting.onServiceConnected(component, fake);
        long now = SystemClock.elapsedRealtime();
        machine.stats.record(1, true, false, now);
        preview(now);
        // Adversarial fixture. The extra key fields are not in the reviewed callback.
        HashMap<String,Object> fields = new HashMap<>();
        fields.put("speed", new HashMap<>(Map.of("current", 9)));
        fields.put("incline", new HashMap<>(Map.of("current", 11)));
        fields.put("targetSpeed", new HashMap<>(Map.of("current", 2.5, "target", 12)));
        fields.put("targetIncline", new HashMap<>(Map.of("current", 3.5, "target", 10)));
        fields.put("isSafetyKeyAttached", true);
        fields.put("scEmergencyKeyState", 1);
        fields.put("distance", 0);
        machine.background();
        sendMap(listener, "TARGET_METRICS", fields);
        assertEquals("{}", machine.stats.snapshot(now));
        sendMap(listener, "METRICS", fields);
        machine.start();
        JSONObject receipt = new JSONObject(machine.receipts.report());
        assertEquals(1, receipt.getInt("treadMaps"));
        assertEquals(1, receipt.getInt("keyFieldMaps"));
        assertFalse(receipt.has("isSafetyKeyAttached"));
        assertFalse(receipt.has("scEmergencyKeyState"));
        now = SystemClock.elapsedRealtime();
        JSONObject panel = preview(now);
        assertEquals(4, panel.length());
        assertEquals(2.5, panel.getDouble("mph"), 0);
        assertEquals(3.5, panel.getDouble("grade"), 0);
        machine.stats.record(1, false, false, now);
        JSONObject saved = new JSONObject(machine.stats.snapshot(now));
        assertEquals(4, saved.length());
        assertEquals(2.5, saved.getDouble("peak_mph"), 0);
        assertEquals(3.5, saved.getDouble("peak_grade"), 0);
        assertEquals(0, saved.getDouble("miles"), 0);
        assertFalse(saved.getBoolean("partial"));
        machine.stop();
    }

    @Test public void passivePreviewNeverStartsOrSeedsRecording() throws Exception {
        assertEquals("waiting", preview(SystemClock.elapsedRealtime()).getString("state"));
        assertNull(listener);
        waiting.onServiceConnected(component, fake);
        Parcelable source = new MetricsUpdateSource.Hardware();
        send(source, "METRICS", 2, 3, 12, 6, 10);
        long now = SystemClock.elapsedRealtime();
        JSONObject update = preview(now);
        assertEquals("received", update.getString("state"));
        assertEquals(3, update.getDouble("mph"), 0);
        assertEquals(6, update.getDouble("grade"), 0);
        assertEquals(4, update.length()); // state, age and current pair only
        assertEquals("{}", machine.stats.snapshot(now));
        machine.stats.record(1, true, false, now);
        assertEquals("{}", machine.stats.snapshot(now));
        send(source, "METRICS", 2.001, 1, 12, 1, 10);
        assertTrue(machine.stats.snapshot(SystemClock.elapsedRealtime()).contains("\"miles\":0.0,"));
        assertEquals(1, requests);
        machine.stop();
    }

    @Test public void previewDropsDefaultsOldPacketsAndDisconnectedValues() throws Exception {
        waiting.onServiceConnected(component, fake);
        Parcelable source = new MetricsUpdateSource.Hardware();
        send(source, "METRICS", 2);
        assertEquals("listening", preview(SystemClock.elapsedRealtime()).getString("state"));
        send(source, "METRICS", 2, 3, 12, Double.NaN, 10);
        JSONObject single = preview(SystemClock.elapsedRealtime());
        assertTrue(single.has("mph"));
        assertFalse(single.has("grade"));
        send(source, "METRICS", 2, Double.NaN, 12, 0, 10);
        single = preview(SystemClock.elapsedRealtime());
        assertEquals(0, single.getDouble("grade"), 0);
        assertFalse(single.has("mph"));
        send(new MetricsUpdateSource.Unknown(), "METRICS", 0, 0, 0, 0, 0);
        assertEquals("invalid", preview(SystemClock.elapsedRealtime()).getString("state"));
        send(source, "METRICS", 2);
        machine.telemetry.close();
        assertEquals("listening", preview(SystemClock.elapsedRealtime()).getString("state"));
        send(source, "METRICS", 2);
        IBinder oldListener = listener;
        listener = null;
        waiting.onServiceDisconnected(component);
        deliver(oldListener, source, "METRICS", 2, 2, 7, 5, 9);
        JSONObject stopped = preview(SystemClock.elapsedRealtime());
        assertEquals("waiting", stopped.getString("state"));
        assertEquals(1, stopped.length());
        machine.stop();
    }

    @Test public void openingPreviewDuringRecordingUsesOnlyTheLatestFreshPacket() throws Exception {
        waiting.onServiceConnected(component, fake);
        machine.stats.record(1, true, false, SystemClock.elapsedRealtime());
        Parcelable source = new MetricsUpdateSource.Hardware();
        send(source, "METRICS", 2, 3, 10, 6, 12);
        long now = SystemClock.elapsedRealtime();
        String before = machine.stats.snapshot(now);
        JSONObject first = preview(now + 1200);
        assertEquals("received", first.getString("state"));
        assertEquals(3, first.getDouble("mph"), 0);
        assertEquals(6, first.getDouble("grade"), 0);
        assertTrue(first.getLong("ageMs") >= 1200);
        assertEquals(4, first.length());
        assertEquals(before, machine.stats.snapshot(now));
        machine.telemetry.close();
        assertFalse(preview(now + 5001).has("mph"));
        machine.telemetry.close();

        send(source, "METRICS", 2, Double.NaN, 10, 0, 12);
        JSONObject single = preview(SystemClock.elapsedRealtime());
        assertFalse(single.has("mph"));
        assertEquals(0, single.getDouble("grade"), 0);
        machine.stats.record(1, false, false, SystemClock.elapsedRealtime());
        assertFalse(preview(SystemClock.elapsedRealtime()).has("grade"));
        machine.stop();
    }

    @Test public void previewDoesNotRecoverRejectedOrDisconnectedSamples() throws Exception {
        waiting.onServiceConnected(component, fake);
        machine.stats.record(1, true, false, SystemClock.elapsedRealtime());
        Parcelable source = new MetricsUpdateSource.Hardware();
        send(source, "METRICS", 1);
        send(source, "METRICS", 1, 22, 2, 0, 1);
        assertFalse(preview(SystemClock.elapsedRealtime()).has("mph"));
        machine.telemetry.close();
        send(source, "METRICS", 2);
        listener = null;
        waiting.onServiceDisconnected(component);
        assertEquals("waiting", preview(SystemClock.elapsedRealtime()).getString("state"));
        waiting.onServiceConnected(component, fake);
        assertEquals("listening", preview(SystemClock.elapsedRealtime()).getString("state"));
        machine.stop();
    }

    @Test public void previewExpiresWithOrWithoutPolling() throws Exception {
        TreadTelemetry t = machine.telemetry;
        t.connection("listening");
        t.poll(0);
        t.update(new TreadStats.Reading(1, 2, 3), 0);
        for (int i = 1; i <= 5; i++) assertTrue(new JSONObject(t.poll(i * 1000)).has("mph"));
        JSONObject expired = new JSONObject(t.poll(5001));
        assertEquals("expired", expired.getString("state"));
        assertEquals(1, expired.length());
        t.update(new TreadStats.Reading(2, 3, 4), 5100);
        assertEquals("listening", new JSONObject(t.poll(8000)).getString("state"));
        machine.stop();
    }

    @Test public void separatePacketsNeverCreateAPairOrPeaks() throws Exception {
        waiting.onServiceConnected(component, fake);
        machine.stats.record(1, true, false, SystemClock.elapsedRealtime());
        Parcelable hardware = new MetricsUpdateSource.Hardware();
        send(hardware, "METRICS", 2, Double.NaN, 11, 6, 10);
        assertEquals("{\"partial\":true,\"grade\":6.0}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        send(hardware, "METRICS", 2, 3, 12, Double.NaN, 7);
        assertEquals("{\"partial\":true,\"mph\":3.0}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        send(new MetricsUpdateSource.Unknown(), "METRICS", 2, Double.NaN, 12, 0, 0);
        assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        send(hardware, "METRICS", 2, Double.NaN, 12, 0, 0);
        assertEquals("{\"partial\":true,\"grade\":0.0}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        machine.stop();
        assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
    }

    @Test public void discardsLatePacketsAcrossServiceRestarts() throws Exception {
        waiting.onServiceConnected(component, fake);
        machine.stats.record(1, true, false, SystemClock.elapsedRealtime());
        Parcelable source = new MetricsUpdateSource.Hardware();
        send(source, "METRICS", 0.1);
        IBinder oldListener = listener;
        listener = null; // Simulate the remote process disappearing.
        waiting.onServiceDisconnected(component);
        deliver(oldListener, source, "METRICS", 0.105, 9, 9, 8, 8);
        assertFalse(machine.stats.snapshot(SystemClock.elapsedRealtime()).contains("\"mph\""));

        waiting.onServiceConnected(component, fake);
        send(source, "METRICS", 0.11);
        deliver(oldListener, source, "METRICS", 0.115, 9, 9, 8, 8);
        String json = machine.stats.snapshot(SystemClock.elapsedRealtime());
        assertTrue(json, json.contains("\"mph\":2.25") && json.contains("\"peak_mph\":2.25"));
        assertTrue(json, json.contains("\"miles\":0.0,") && json.contains("\"partial\":true"));
        machine.stop();
        assertFalse(machine.stats.snapshot(SystemClock.elapsedRealtime()).contains("\"mph\""));
    }

    @Test public void oneInitializedFieldCannotConfirmTheOtherFieldsStartupZero() throws Exception {
        waiting.onServiceConnected(component, fake);
        machine.stats.record(7, true, false, SystemClock.elapsedRealtime());
        machine.background();
        Parcelable unknown = new MetricsUpdateSource.Unknown();
        send(unknown, "METRICS", 0, 3, 3, 0, 0);
        JSONObject speed = new JSONObject(machine.stats.snapshot(SystemClock.elapsedRealtime()));
        assertEquals(3, speed.getDouble("mph"), 0);
        assertFalse(speed.has("grade"));
        assertFalse(speed.has("miles"));
        send(unknown, "METRICS", 1, 0, 0, 6, 6);
        JSONObject grade = new JSONObject(machine.stats.snapshot(SystemClock.elapsedRealtime()));
        assertEquals(6, grade.getDouble("grade"), 0);
        assertFalse(grade.has("mph"));
        assertFalse(grade.has("peak_grade"));
        send(unknown, "METRICS", 1, 0, 0, 0, 0);
        assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        machine.start();
        JSONObject report = new JSONObject(machine.receipts.report());
        assertEquals(2, report.getInt("SINGLE"));
        assertEquals(1, report.getInt("DEFAULTS"));
        assertEquals(0, report.getInt("PAIR"));
        machine.stop();
    }

    @Test public void skipsAmbiguousDefaultsButPreservesReportedZero() throws Exception {
        waiting.onServiceConnected(component, fake);
        machine.stats.record(1, true, false, SystemClock.elapsedRealtime());
        Parcelable unknown = new MetricsUpdateSource.Unknown();
        send(unknown, "METRICS", 0, 0, 0, 0, 0);
        assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        send(unknown, "METRICS", 0, 0, 3, 0, 6);
        String stopped = machine.stats.snapshot(SystemClock.elapsedRealtime());
        assertTrue(stopped, stopped.contains("\"mph\":0.0") && stopped.contains("\"grade\":0.0"));
        send(unknown, "METRICS", 0, 0, 0, 0, 0);
        assertFalse(machine.stats.snapshot(SystemClock.elapsedRealtime()).contains("\"mph\""));
        send(new MetricsUpdateSource.Hardware(), "METRICS", 0, 0, 0, 0, 0);
        assertTrue(machine.stats.snapshot(SystemClock.elapsedRealtime()).contains("\"mph\":0.0"));
        machine.stop();
    }

    @Test public void handlesSourcesWithoutStartingAnything() throws Exception {
        assertNull(listener);
        waiting.onServiceConnected(component, fake);
        assertNotNull(listener);
        machine.stats.record(1, true, false, SystemClock.elapsedRealtime());
        send(new MetricsUpdateSource.Unknown(), "OTHER", 0);
        assertEquals("{}", machine.stats.snapshot(SystemClock.elapsedRealtime()));
        for (Parcelable source : new Parcelable[]{new MetricsUpdateSource.Hardware(),
                new MetricsUpdateSource.App(), new MetricsUpdateSource.Unknown()}) {
            machine.stats.disconnected();
            send(source, "METRICS", 0.1);
            String json = machine.stats.snapshot(SystemClock.elapsedRealtime());
            assertTrue(json, json.contains("\"mph\":2.25") && json.contains("\"grade\":1.5"));
            assertTrue(json, json.contains("\"peak_mph\":2.25") && json.contains("\"peak_grade\":1.5"));
        }
        machine.stop();
        assertNull(listener);
        assertEquals(1, released);
    }

    @Test public void failedBindReleasesRequestAndDoesNotPollThePublisher() throws Exception {
        machine.stop();
        acceptBinding = false;
        machine.start();
        assertNull(waiting);
        assertEquals(2, released);
        assertEquals("unavailable", preview(SystemClock.elapsedRealtime()).getString("state"));
        assertEquals(2, requests);
        acceptBinding = true;
        machine.start();
        assertEquals(3, requests);
        assertNotNull(waiting);
        machine.stop();
        assertEquals(3, released);
    }

    @Test public void refusedRegistrationReleasesBindingUntilNextDashboardStart() throws Exception {
        Binder refusing = new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                data.enforceInterface(API);
                assertEquals(3, code);
                assertNotNull(data.readStrongBinder());
                assertEquals(0, data.dataAvail());
                return false;
            }
        };
        refusing.attachInterface(null, API);
        machine.background();
        waiting.onServiceConnected(component, refusing);
        assertEquals("unavailable", preview(SystemClock.elapsedRealtime()).getString("state"));
        assertNull(waiting);
        assertEquals(1, released);
        assertEquals(1, requests);
        machine.start();
        assertEquals(1, new JSONObject(machine.receipts.report()).getInt("failures"));
        assertEquals(2, requests);
        waiting.onServiceConnected(component, fake);
        assertEquals("listening", preview(SystemClock.elapsedRealtime()).getString("state"));
        send(new MetricsUpdateSource.Hardware(), "METRICS", 0);
        assertEquals(2.25, preview(SystemClock.elapsedRealtime()).getDouble("mph"), 0);
        machine.stop();
        assertEquals(2, released);
    }

    @Test public void retiredBindingCannotRegisterOrDropTheReplacement() throws Exception {
        ServiceConnection stale = waiting;
        stale.onNullBinding(component);
        machine.start();
        assertNotSame(stale, waiting);
        stale.onServiceConnected(component, fake);
        assertNull(listener);
        waiting.onServiceConnected(component, fake);
        IBinder current = listener;
        stale.onServiceDisconnected(component);
        stale.onBindingDied(component);
        stale.onNullBinding(component);
        assertEquals(1, released);
        assertSame(current, listener);
        assertEquals("listening", preview(SystemClock.elapsedRealtime()).getString("state"));
        send(new MetricsUpdateSource.Hardware(), "METRICS", 0);
        assertEquals(1.5, preview(SystemClock.elapsedRealtime()).getDouble("grade"), 0);
        machine.stop();
    }

    @Test public void terminalBindingNeedsAFreshPassiveRequest() {
        machine.start();
        assertEquals(1, requests);
        waiting.onNullBinding(component);
        assertNull(waiting);
        assertEquals(1, released);
        machine.start();
        assertEquals(2, requests);
        waiting.onBindingDied(component);
        assertNull(waiting);
        assertNull(listener);
        assertEquals(2, released);
        assertEquals(2, requests);
    }

    private void stateNotice(String state) throws Exception {
        Bundle message = new Bundle();
        message.putString("metrics_callback_type_name", "WORKOUT_STATE");
        message.putBundle("metrics_state_" + state + "_map", new Bundle());
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(CALLBACK);
            data.writeInt(1);
            message.writeToParcel(data, 0);
            assertTrue(listener.transact(1, data, reply, 0));
            reply.readException();
        } finally { data.recycle(); reply.recycle(); }
        shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    @Test public void secondOptInReplacesDeadListenerWithoutActivityRestart() throws Exception {
        allowStandalone = true;
        machine.stats.record(25, true, false, SystemClock.elapsedRealtime());
        ServiceConnection stale = null;
        for (int cycle = 1; cycle <= 2; cycle++) {
            machine.standalone.open(() -> true);
            assertNotNull(collection);
            assertNotNull("missing passive request on cycle " + cycle, waiting);
            collection.onServiceConnected(component, fake);
            waiting.onServiceConnected(component, fake);
            if (stale != null) stale.onBindingDied(component);
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2100));
            stateNotice("tracking");
            assertEquals("tracking", machine.standalone.status());
            send(new MetricsUpdateSource.Hardware(), "METRICS", 0);
            assertEquals(1.5, new JSONObject(machine.stats.snapshot(SystemClock.elapsedRealtime())).getDouble("grade"), 0);
            machine.standalone.close();
            stateNotice("inactive");
            assertNull(collection);
            stale = waiting;
            listener = null; // The simulated service process exits.
            stale.onBindingDied(component);
            assertNull(waiting);
            assertEquals(cycle, requests);
        }
        assertEquals(java.util.List.of("START", "END", "START", "END"), actions);
    }
}
