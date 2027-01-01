package dev.local.workoutdash;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.HashMap;
import java.util.Map;

/** Synthetic Android nodes only. Each instance represents one offline replay. */
final class PrismDiagnosticReader {
    static final String PACKAGE = "com.onepeloton.sensor.diagnostics";
    static final String ACTIVITY = PACKAGE + ".prism.ui.PrismActivity";
    static final int VERSION = 2040409;
    private static final String ID = PACKAGE + ":id/";
    private static final long MAX_GAP_MS = 2_000;

    // The display already scales the two doubles. Codes remain uninterpreted.
    record Sample(double speed, double incline, int speedUnitCode, int emergencyKeyCode) {}

    private int lastWindow = -1;
    private long lastPacket, lastArrival;
    private boolean sawNonzeroSpeed;

    boolean sawNonzeroSpeed() { return sawNonzeroSpeed; }

    private void reset() {
        lastWindow = -1;
        lastPacket = lastArrival = 0;
    }

    // The root belongs to the caller. Only a new packet from the same window
    // can confirm that the display is updating. Never combine different rows
    // across reads, even when the packet number appears to match.
    Sample read(AccessibilityNodeInfo root, int version, String activity, int window, long elapsedMs) {
        if (version != VERSION || !ACTIVITY.equals(activity) || window < 0 || elapsedMs < 0) {
            reset();
            return null;
        }
        try {
            Map<String, String> fields = valid(root, window) ? rows(root, window) : null;
            if (fields == null || fields.size() != 7 || !"0".equals(fields.get("mcbError"))
                    || !"0".equals(fields.get("scError"))) {
                reset();
                return null;
            }
            long packet = Long.parseLong(fields.get("packetTime"));
            double speed = Double.parseDouble(fields.get("currentSpeed"));
            double grade = Double.parseDouble(fields.get("currentIncline"));
            int unit = Integer.parseInt(fields.get("mcbSpeedUnit"));
            int key = Integer.parseInt(fields.get("scEmergencyKeyState"));
            if (packet <= 0 || speed > 33 || grade > 25) {
                reset();
                return null;
            }
            if (window == lastWindow && (packet < lastPacket || elapsedMs < lastArrival)) {
                reset();
                return null;
            }
            if (window == lastWindow && packet == lastPacket) return null;
            boolean advancing = window == lastWindow && packet > lastPacket
                && elapsedMs > lastArrival && elapsedMs - lastArrival <= MAX_GAP_MS;
            lastWindow = window;
            lastPacket = packet;
            lastArrival = elapsedMs;
            if (!advancing || (speed == 0 && sawNonzeroSpeed)) return null;
            return new Sample(speed, grade, unit, key);
        } catch (IllegalStateException | NumberFormatException ignored) {
            reset();
            return null;
        }
    }

    private static boolean valid(AccessibilityNodeInfo node, int window) {
        return node != null && node.getWindowId() == window
            && PACKAGE.equals(String.valueOf(node.getPackageName())) && node.isVisibleToUser()
            && !node.isEditable() && !node.isPassword();
    }

    private Map<String, String> rows(AccessibilityNodeInfo root, int window) {
        // Restrict the search to the real-time list. The same activity also
        // hosts a command pane. Never traverse that pane or read its text.
        var lists = root.findAccessibilityNodeInfosByViewId(ID + "packet_data_recyclerview");
        if (lists == null) return null;
        try {
            if (lists.size() != 1) return null;
            AccessibilityNodeInfo list = lists.get(0);
            if (!valid(list, window) || !(ID + "packet_data_recyclerview").equals(list.getViewIdResourceName()))
                return null;
            int count = list.getChildCount();
            if (count > 96) return null;
            Map<String, String> fields = new HashMap<>();
            for (int i = 0; i < count; i++) {
                AccessibilityNodeInfo row = list.getChild(i);
                if (row == null) return null;
                try {
                    if (!valid(row, window) || !(ID + "data_field_item").equals(row.getViewIdResourceName())
                            || row.getChildCount() != 2 || !readRow(row, window, fields)) return null;
                } finally { row.recycle(); }
            }
            return list.getChildCount() == count ? fields : null;
        } finally {
            for (AccessibilityNodeInfo list : lists) list.recycle();
        }
    }

    private boolean readRow(AccessibilityNodeInfo row, int window, Map<String, String> fields) {
        AccessibilityNodeInfo name = row.getChild(0);
        AccessibilityNodeInfo value = null;
        try {
            value = row.getChild(1);
            if (!valid(name, window) || !valid(value, window)
                    || !(ID + "name").equals(name.getViewIdResourceName())
                    || !(ID + "value").equals(value.getViewIdResourceName())
                    || name.getChildCount() != 0 || value.getChildCount() != 0) return false;
            String label = String.valueOf(name.getText()).trim();
            if (label.startsWith("Error") || !label.endsWith(":")) return false;
            String key = label.substring(0, label.length() - 1);
            boolean decimal = key.equals("currentSpeed") || key.equals("currentIncline");
            if (!decimal && !key.equals("packetTime") && !key.equals("mcbSpeedUnit")
                    && !key.equals("scEmergencyKeyState") && !key.equals("mcbError") && !key.equals("scError"))
                return true; // Skip all other values, including identifiers and packet contents.
            String text = String.valueOf(value.getText()).trim();
            if (!text.matches(decimal ? "[0-9]{1,2}(\\.[0-9]{1,3})?" : "[0-9]{1,19}")) return false;
            // Preserve the first observed nonzero value even if the packet is
            // incomplete, duplicated, stale or immediately followed by zero.
            if (key.equals("currentSpeed") && Double.parseDouble(text) > 0) sawNonzeroSpeed = true;
            return fields.put(key, text) == null;
        } finally {
            if (name != null) name.recycle();
            if (value != null) value.recycle();
        }
    }
}
