package dev.local.workoutdash;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.pm.ApplicationInfo;
import java.io.PrintWriter;
import java.io.StringWriter;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAccessibilityService;
import org.robolectric.shadows.ShadowBuild;

import static dev.local.workoutdash.JustRunSession.ACTIVITY;
import static dev.local.workoutdash.JustRunSession.PACKAGE;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Simulated Android accessibility events. No device, recording or screen capture. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class JustRunAndroidTest {
    private JustRunService reader;
    private AccessibilityWindowInfo window;

    @Before public void setup() {
        ShadowBuild.setModel("PLTN-TTR01");
        reader = Robolectric.buildService(JustRunService.class).create().get();
        reader.onServiceConnected();
        window = AccessibilityWindowInfo.obtain();
        shadowOf(window).setId(7);
    }

    @After public void done() {
        reader.onDestroy();
        JustRunService.session.timer(0, false);
        window.recycle();
    }

    private static AccessibilityServiceInfo oldReader() {
        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
        info.packageNames = new String[] { PACKAGE };
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        return info;
    }

    @Implements(AccessibilityService.class)
    public static class UpdatedReader extends ShadowAccessibilityService {
        private AccessibilityServiceInfo active = oldReader();

        @Implementation protected AccessibilityServiceInfo getServiceInfo() { return active; }
        @Implementation protected void setServiceInfo(AccessibilityServiceInfo info) { active = info; }
    }

    @Test @Config(shadows = UpdatedReader.class)
    public void connectedReaderReportsRegistrationOnlyAndClearsItAtDisconnect() throws Exception {
        JSONObject status = new JSONObject(JustRunService.status());
        JSONObject flags = status.getJSONObject("registration");
        assertTrue(flags.getBoolean("windows"));
        assertTrue(flags.getBoolean("announcements"));
        assertTrue(flags.getBoolean("viewIds"));
        assertTrue(status.getBoolean("connected"));
        assertFalse(status.getBoolean("enabled"));
        assertFalse(status.has("display"));
        assertFalse(status.has("keyNotice"));
        reader.onUnbind(new android.content.Intent());
        status = new JSONObject(JustRunService.status());
        assertFalse(status.has("registration"));
        assertFalse(status.getBoolean("connected"));
    }

    private String diagnostics(String... args) {
        StringWriter output = new StringWriter();
        reader.dump(null, new PrintWriter(output), args);
        return output.toString().trim();
    }

    @Test @Config(shadows = UpdatedReader.class)
    public void diagnosticsRequireDebugAndNeverExposeValuesOrAnnouncements() throws Exception {
        ApplicationInfo info = reader.getApplicationInfo();
        int flags = info.flags;
        try {
            info.flags |= ApplicationInfo.FLAG_DEBUGGABLE;
            assertEquals("", diagnostics());
            assertEquals("", diagnostics("stride-counts", "other"));
            assertEquals("StrideReader windows=true viewIds=true announcements=true reader=off",
                diagnostics("stride-counts"));
            JustRunService.session.timer(1, true);
            JustRunService.session.optIn(true);
            show(node("Distance 4.21 mi"));
            assertTrue(event(ACTIVITY, 7).has("display"));
            assertTrue(JustRunService.session.announce(7, "Safety Key Pulled", 123));
            assertEquals("StrideReader windows=true viewIds=true announcements=true reader=on"
                + " workoutWindow=true scans=1 readable=1 bothLabels=1 displayPairs=1 directMaps=0"
                + " directPairs=0 speedDiffers=0 inclineDiffers=0 keyFields=0", diagnostics("stride-counts"));
            JustRunService.session.optIn(false);
            assertTrue(diagnostics("stride-counts").endsWith("reader=off"));
            info.flags &= ~ApplicationInfo.FLAG_DEBUGGABLE;
            assertEquals("", diagnostics("stride-counts"));
        } finally { info.flags = flags; }
    }

    @Test public void refreshesOldReaderOnceAndChecksWhatAndroidAccepted() throws Exception {
        AccessibilityServiceInfo[] active = { oldReader() };
        int[] writes = {0};
        JustRunService.Registration result = JustRunService.Registration.verify(() -> active[0], requested -> {
            writes[0]++;
            assertArrayEquals(new String[] {PACKAGE}, requested.packageNames);
            assertEquals(oldReader().eventTypes | AccessibilityEvent.TYPE_ANNOUNCEMENT, requested.eventTypes);
            assertEquals(AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS, requested.flags);
            assertEquals(AccessibilityServiceInfo.FEEDBACK_GENERIC, requested.feedbackType);
            assertEquals(0, requested.notificationTimeout);
            active[0] = requested;
        });
        assertEquals(1, writes[0]);
        assertTrue(result.windows && result.announcements && result.viewIds);
        assertFalse(JustRunService.session.enabled());
        assertFalse(new JSONObject(JustRunService.status()).has("display"));
        result = JustRunService.Registration.verify(() -> active[0], ignored -> fail("Already current"));
        assertTrue(result.announcements);
    }

    @Test public void neverReportsRequestedFlagsAsConfirmed() {
        AccessibilityServiceInfo stale = oldReader();
        JustRunService.Registration result = JustRunService.Registration.verify(() -> stale, ignored -> {});
        assertTrue(result.windows);
        assertFalse(result.announcements);
        assertFalse(result.viewIds);
        assertNull(JustRunService.Registration.verify(() -> stale, request -> { throw new SecurityException(); }));
        assertNull(JustRunService.Registration.verify(() -> null, ignored -> fail("No registration")));
        stale.packageNames = new String[] { PACKAGE, "other" };
        assertNull(JustRunService.Registration.verify(() -> stale, ignored -> fail("Unexpected scope")));
        stale.packageNames = new String[] { PACKAGE };
        stale.flags = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
        result = JustRunService.Registration.verify(() -> stale, ignored -> fail("Unexpected flags"));
        assertFalse(result.announcements);
        assertFalse(result.viewIds);
    }

    private AccessibilityNodeInfo node(String text) {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
        n.setPackageName(PACKAGE);
        n.setVisibleToUser(true);
        n.setText(text);
        shadowOf(n).setAccessibilityWindowInfo(window);
        return n;
    }

    private void show(AccessibilityNodeInfo extra) {
        AccessibilityNodeInfo root = node("");
        shadowOf(root).addChild(node("Speed (mph) 0"));
        shadowOf(root).addChild(node("Incline 1.5%"));
        if (extra != null) shadowOf(root).addChild(extra);
        shadowOf(reader).setRootInActiveWindow(root);
    }

    private JSONObject event(String activity, int id) throws Exception {
        int type = activity == null ? AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                : AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        AccessibilityEvent e = AccessibilityEvent.obtain(type);
        e.setPackageName(PACKAGE);
        e.setClassName(activity);
        shadowOf(e).setWindowId(id);
        reader.onAccessibilityEvent(e);
        e.recycle();
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS);
        return new JSONObject(JustRunService.status());
    }

    @Test public void readsOnlyAfterOptInAndExactWindow() throws Exception {
        show(node("Distance 0.00 mi"));
        JustRunService.session.timer(1, true);
        assertFalse(event(ACTIVITY, 7).has("display"));
        JustRunService.session.optIn(true);
        assertEquals("screen", event("BrowseActivity", 7).getString("waiting"));
        assertFalse(event(null, 7).has("display"));
        assertFalse(event(ACTIVITY, 10).has("display"));
        JSONObject snapshot = event(ACTIVITY, 7).getJSONObject("display");
        assertEquals("0 mph", snapshot.getString("speed"));
        assertEquals("1.5%", snapshot.getString("incline"));
        assertEquals("0.00 mi", snapshot.getString("distance"));
        assertFalse(snapshot.has("safetyKey"));
        show(null);
        assertFalse(event(null, 7).getJSONObject("display").has("distance"));
        shadowOf(Looper.getMainLooper()).idleFor(61, TimeUnit.SECONDS);
        assertEquals("expired", new JSONObject(JustRunService.status()).getString("waiting"));
    }

    @Test public void countsOnlyValidatedScreensAndClearsCountsOnStop() throws Exception {
        JustRunService.session.timer(1, true);
        JustRunService.session.optIn(true);
        assertFalse(event("BrowseActivity", 7).has("checks"));
        AccessibilityNodeInfo field = node("private text");
        field.setEditable(true);
        show(field);
        JSONObject rejected = event(ACTIVITY, 7).getJSONObject("checks");
        assertEquals(1, rejected.getInt("scans"));
        assertEquals(0, rejected.getInt("readable"));
        assertEquals(0, rejected.getInt("bothLabels"));
        assertEquals(0, rejected.getInt("pairs"));

        AccessibilityNodeInfo labels = node("");
        shadowOf(labels).addChild(node("Speed"));
        shadowOf(labels).addChild(node("Incline"));
        shadowOf(reader).setRootInActiveWindow(labels);
        JSONObject missing = event(null, 7);
        assertFalse(missing.has("display"));
        assertEquals(1, missing.getJSONObject("checks").getInt("bothLabels"));
        assertEquals(0, missing.getJSONObject("checks").getInt("pairs"));

        AccessibilityNodeInfo root = node(""), speed = node("3 mph"), incline = node("2.0");
        speed.setContentDescription("Speed");
        incline.setContentDescription("Incline (%)");
        shadowOf(root).addChild(speed);
        shadowOf(root).addChild(incline);
        shadowOf(reader).setRootInActiveWindow(root);
        JSONObject result = event(null, 7);
        assertEquals("3 mph", result.getJSONObject("display").getString("speed"));
        assertEquals("2.0%", result.getJSONObject("display").getString("incline"));
        JSONObject counts = result.getJSONObject("checks");
        assertEquals(4, counts.length());
        assertEquals(3, counts.getInt("scans"));
        assertEquals(2, counts.getInt("readable"));
        assertEquals(2, counts.getInt("bothLabels"));
        assertEquals(1, counts.getInt("pairs"));
        JustRunService.session.optIn(false);
        assertFalse(new JSONObject(JustRunService.status()).has("checks"));
        JustRunService.session.optIn(true);
        assertEquals(1, event(ACTIVITY, 7).getJSONObject("checks").getInt("scans"));
    }

    @Test public void separateScreensNeverCombineIntoOneReading() throws Exception {
        JustRunService.session.timer(1, true);
        JustRunService.session.optIn(true);
        AccessibilityNodeInfo first = node("");
        shadowOf(first).addChild(node("Speed 3 mph"));
        shadowOf(first).addChild(node("Distance 1 mi"));
        shadowOf(reader).setRootInActiveWindow(first);
        JSONObject speed = event(ACTIVITY, 7).getJSONObject("display");
        assertEquals("3 mph", speed.getString("speed"));
        assertFalse(speed.has("incline"));

        AccessibilityNodeInfo second = node("");
        shadowOf(second).addChild(node("Incline 0%"));
        shadowOf(second).addChild(node("Distance 1.1 mi"));
        shadowOf(reader).setRootInActiveWindow(second);
        JSONObject grade = event(null, 7).getJSONObject("display");
        assertEquals("0%", grade.getString("incline"));
        assertFalse(grade.has("speed"));
        assertFalse(grade.has("safetyKey"));
        JustRunService.session.timer(1, false);
        assertFalse(new JSONObject(JustRunService.status()).has("display"));
    }

    @Test public void descriptionsRemainDisplayOnlyEvenWhenCalledCurrent() throws Exception {
        JustRunService.session.timer(1, true);
        JustRunService.session.optIn(true);
        AccessibilityNodeInfo root = node("");
        AccessibilityNodeInfo speed = node("4.0"), incline = node("");
        speed.setContentDescription("current speed 4.0 mph,");
        incline.setContentDescription("current incline (%) 6.0 %,");
        shadowOf(root).addChild(speed);
        shadowOf(root).addChild(incline);
        shadowOf(reader).setRootInActiveWindow(root);
        JSONObject status = event(ACTIVITY, 7);
        JSONObject display = status.getJSONObject("display");
        assertEquals("4.0 mph", display.getString("speed"));
        assertEquals("6.0%", display.getString("incline"));
        assertEquals(3, display.length()); // speed, incline and age
        assertFalse(status.has("keyNotice"));
        assertFalse(status.has("mph"));
        assertFalse(status.has("grade"));
    }

    @Test public void readsInterleavedVisibleIdsInOneParent() throws Exception {
        JustRunService.session.timer(1, true);
        JustRunService.session.optIn(true);
        AccessibilityNodeInfo root = node("");
        String[] names = {"speed_label", "incline_label", "incline", "speed", "speed_unit", "incline_unit"};
        String[] labels = {"Speed", "Incline", "3", "5.0", "km/h", "%"};
        for (int i = 0; i < names.length; i++) {
            AccessibilityNodeInfo part = node(labels[i]);
            part.setViewIdResourceName(PACKAGE + ":id/all_collapsed_" + names[i]);
            shadowOf(root).addChild(part);
        }
        shadowOf(reader).setRootInActiveWindow(root);
        JSONObject display = event(ACTIVITY, 7).getJSONObject("display");
        assertEquals("5.0 km/h", display.getString("speed"));
        assertEquals("3%", display.getString("incline"));
    }

    private JSONObject announcement(String pkg, int id, String... messages) throws Exception {
        AccessibilityEvent e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT);
        e.setPackageName(pkg);
        shadowOf(e).setWindowId(id);
        for (String message : messages) e.getText().add(message);
        reader.onAccessibilityEvent(e);
        e.recycle();
        return new JSONObject(JustRunService.status());
    }

    @Test public void keyNoticesExpireIndependentlyAndNeverBecomeReadings() throws Exception {
        show(null);
        String pulled = "Stopping Tread. Safety Key pulled";
        JustRunService.session.timer(1, true);
        event(ACTIVITY, 7);
        assertFalse(announcement(PACKAGE, 7, pulled).has("keyNotice"));
        JustRunService.session.optIn(true);
        assertFalse(announcement(PACKAGE, 7, pulled).has("keyNotice"));
        event(ACTIVITY, 7);
        assertFalse(announcement("other", 7, pulled).has("keyNotice"));
        assertFalse(announcement(PACKAGE, 8, pulled).has("keyNotice"));
        assertFalse(announcement(PACKAGE, 7, pulled, "extra").has("keyNotice"));
        AccessibilityNodeInfo sensitive = node("");
        sensitive.setEditable(true);
        show(sensitive);
        assertFalse(announcement(PACKAGE, 7, pulled).has("keyNotice"));
        show(null);
        shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS);
        JSONObject notice = announcement(PACKAGE, 7, pulled);
        assertEquals("removal", notice.getJSONObject("keyNotice").getString("event"));
        assertEquals(10, notice.getJSONObject("display").getInt("age"));
        shadowOf(Looper.getMainLooper()).idleFor(51, TimeUnit.SECONDS);
        notice = new JSONObject(JustRunService.status());
        assertFalse(notice.has("display"));
        assertEquals(51, notice.getJSONObject("keyNotice").getInt("age"));
        notice = announcement(PACKAGE, 7, "Safety key reattached. Tread is ready");
        assertEquals("reattachment", notice.getJSONObject("keyNotice").getString("event"));
        assertFalse(notice.toString().contains("ready"));
        assertFalse(notice.has("safetyKey"));
        assertFalse(notice.has("display"));
        shadowOf(Looper.getMainLooper()).idleFor(61, TimeUnit.SECONDS);
        assertFalse(new JSONObject(JustRunService.status()).has("keyNotice"));
        assertTrue(announcement(PACKAGE, 7, pulled).has("keyNotice"));
        JustRunService.session.timer(1, false);
        assertFalse(new JSONObject(JustRunService.status()).has("keyNotice"));
    }

    @Test public void rejectsAnEntireMixedOrSensitiveTree() throws Exception {
        JustRunService.session.timer(1, true);
        JustRunService.session.optIn(true);
        AccessibilityNodeInfo other = node("");
        other.setPackageName("other");
        show(other);
        assertEquals("values", event(ACTIVITY, 7).getString("waiting"));
        AccessibilityNodeInfo field = node("");
        field.setEditable(true);
        show(field);
        assertFalse(event(null, 7).has("display"));
        AccessibilityNodeInfo password = node("");
        password.setPassword(true);
        show(password);
        assertFalse(event(null, 7).has("display"));
        show(null);
        assertTrue(event(null, 7).has("display"));
        JustRunService.session.timer(1, false);
        assertFalse(event(null, 7).has("display"));
    }
}
