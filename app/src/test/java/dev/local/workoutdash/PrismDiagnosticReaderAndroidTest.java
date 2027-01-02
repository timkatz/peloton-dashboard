package dev.local.workoutdash;

import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;

import static dev.local.workoutdash.PrismDiagnosticReader.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Synthetic Android nodes only. No accessibility service or diagnostic app is started. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = PrismDiagnosticReaderAndroidTest.Node.class)
public class PrismDiagnosticReaderAndroidTest {
    private static final String PREFIX = PACKAGE + ":id/";
    private final PrismDiagnosticReader reader = new PrismDiagnosticReader();
    private AccessibilityWindowInfo window;
    private AccessibilityNodeInfo root, list;

    // Simulate Android's resource-ID lookup without requesting screen access.
    @Implements(AccessibilityNodeInfo.class)
    public static class Node extends ShadowAccessibilityNodeInfo {
        @Implementation protected List<AccessibilityNodeInfo> findAccessibilityNodeInfosByViewId(String id) {
            assertEquals(PREFIX + "packet_data_recyclerview", id);
            List<AccessibilityNodeInfo> matches = new ArrayList<>();
            for (int i = 0; i < getChildCount(); i++) {
                AccessibilityNodeInfo child = getChild(i);
                if (id.equals(child.getViewIdResourceName())) matches.add(child);
                else child.recycle();
            }
            return matches;
        }
    }

    @Before public void setup() {
        window = AccessibilityWindowInfo.obtain();
        shadowOf(window).setId(4);
    }

    @After public void done() { window.recycle(); }

    private AccessibilityNodeInfo node(String id, String text) {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
        n.setPackageName(PACKAGE);
        n.setViewIdResourceName(PREFIX + id);
        n.setVisibleToUser(true);
        n.setText(text);
        shadowOf(n).setAccessibilityWindowInfo(window);
        return n;
    }

    private AccessibilityNodeInfo add(String label, String value) {
        AccessibilityNodeInfo row = node("data_field_item", "");
        shadowOf(row).addChild(node("name", label + ": "));
        AccessibilityNodeInfo number = node("value", value);
        shadowOf(row).addChild(number);
        shadowOf(list).addChild(row);
        return number;
    }

    private void frame(long packet, String speed, String key) {
        frame(packet, speed, key, "0", "0");
    }

    private void frame(long packet, String speed, String key, String mcbError, String scError) {
        root = node("root", "");
        list = node("packet_data_recyclerview", "");
        shadowOf(root).addChild(node("other", "unrelated pane"));
        shadowOf(root).addChild(list);
        add("packetTime", Long.toString(packet));
        add("mcbSpeedUnit", "1");
        add("mcbError", mcbError);
        add("scError", scError);
        add("targetSpeed", "8.0");
        add("targetIncline", "7.0");
        if (speed != null) add("currentSpeed", speed);
        add("currentIncline", "1.5");
        if (key != null) add("scEmergencyKeyState", key);
    }

    private Sample read(long now) { return reader.read(root, VERSION, ACTIVITY, 4, now); }

    @Test public void firstNonzeroCannotBeLostWhenTheNextFrameIsZero() {
        frame(1, "2.0", "1");
        assertNull(read(0));
        assertTrue(reader.sawNonzeroSpeed());
        frame(2, "0", "1");
        assertNull(read(350));
        frame(3, "0", "1");
        assertNull(read(700));
        assertTrue(reader.sawNonzeroSpeed());
    }

    @Test public void partialFrameAndErrorCannotClearNonzeroEvidence() {
        frame(1, "0.1", null);
        assertNull(read(0));
        assertTrue(reader.sawNonzeroSpeed());
        frame(2, "0", "1", "1", "0");
        assertNull(read(350));
        assertTrue(reader.sawNonzeroSpeed());
        assertFalse(new PrismDiagnosticReader().sawNonzeroSpeed());
    }

    @Test public void syncedShortcutsCannotOpenVendorTools() {
        String self = "dev.local.workoutdash";
        assertFalse(MainActivity.allowedApp(PACKAGE, self));
        assertFalse(MainActivity.allowedApp(self, self));
        assertFalse(MainActivity.allowedApp("io.github.aleixrodriala.arc", self));
        assertTrue(MainActivity.allowedApp("dev.local.viewtubelandscape", self));
        assertTrue(MainActivity.allowedApp("com.peloton.activity", self));
        assertTrue(MainActivity.allowedApp("org.mozilla.firefox", self));
    }

    @Test public void requiresTwoAdvancingPacketsAndKeepsKeyRaw() {
        frame(100, "0.0", "0");
        assertNull(read(0));
        assertNull(read(100));
        frame(101, "0.0", "0");
        assertEquals(new Sample(0, 1.5, 1, 0), read(200));
        assertFalse(reader.sawNonzeroSpeed()); // targetSpeed is nonzero.
        frame(102, "2.5", "1");
        assertEquals(new Sample(2.5, 1.5, 1, 1), read(300));
        assertNull(read(2200));
        frame(103, "2.5", "1");
        assertNull(read(2400));
        frame(3, "2.5", "1");
        assertNull(read(2500));
        frame(103, "2.5", "1");
        assertNull(read(2600));
    }

    @Test public void rejectsControllerErrorsInvalidCodesAndAmbiguousLists() {
        frame(1, "0", "1");
        assertNull(read(0));
        frame(2, "0", "1", "0", "3");
        assertNull(read(100));
        frame(3, "0", "1");
        assertNull(read(200));
        frame(4, "0", "1", "2", "0");
        assertNull(read(300));
        frame(5, "0", "1");
        assertNull(read(400));
        frame(6, "0", "2147483648");
        assertNull(read(500));
        frame(7, "0", "1");
        assertNull(read(600));
        frame(8, "0", "1");
        shadowOf(root).addChild(node("packet_data_recyclerview", ""));
        assertNull(read(700));
        frame(9, "0", "1");
        assertNull(read(800));
        frame(10, "0", "1");
        add("other", "").setPassword(true);
        assertNull(read(900));
    }

    @Test public void neverJoinsScreensOrGuessesMissingValues() {
        frame(1, "0", "0");
        assertNull(read(1));
        frame(2, "0", null);
        assertNull(read(2));
        frame(3, null, "1");
        assertNull(read(3));
        frame(4, "0", "0");
        assertNull(read(4));
        frame(5, "0", "0");
        add("scEmergencyKeyState", "1");
        assertNull(read(5));
        frame(6, "NaN", "1");
        assertNull(read(6));
        frame(7, "2.5", "0");
        assertNull(read(7));
        frame(8, "2.5", "0");
        add("Error0", "unverified");
        assertNull(read(8));
    }

    @Test public void rejectsWrongWindowPackageVersionOrSensitiveRows() {
        frame(1, "0", "1");
        assertNull(read(1));
        frame(2, "0", "1");
        assertNull(reader.read(root, VERSION, ACTIVITY, 9, 2));
        assertNull(read(3));
        frame(3, "0", "1");
        assertNull(reader.read(root, VERSION + 1, ACTIVITY, 4, 4));
        assertNull(read(5));
        frame(4, "0", "1");
        assertNull(reader.read(root, VERSION, "Other", 4, 6));
        assertNull(read(7));
        frame(5, "0", "1");
        add("other", "").setPackageName("other");
        assertNull(read(8));
        frame(6, "0", "1");
        assertNull(read(9));
        frame(7, "0", "1");
        add("other", "").setEditable(true);
        assertNull(read(10));
    }
}
