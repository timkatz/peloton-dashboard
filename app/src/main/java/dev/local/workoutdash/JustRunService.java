package dev.local.workoutdash;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Passive, event-driven observation of a single Peloton activity. No actions or input events. */
public final class JustRunService extends AccessibilityService {
    static final JustRunSession session = new JustRunSession();
    private static final int WINDOWS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
    private static final int EVENTS = WINDOWS | AccessibilityEvent.TYPE_ANNOUNCEMENT;
    private static final int IDS = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
    private static Registration registration;

    /** Only the flags Android reported at connection. Never retain the service or package data. */
    static final class Registration {
        final boolean windows, announcements, viewIds;

        private Registration(AccessibilityServiceInfo info) {
            windows = (info.eventTypes & WINDOWS) == WINDOWS;
            announcements = (info.eventTypes & AccessibilityEvent.TYPE_ANNOUNCEMENT) != 0;
            viewIds = (info.flags & IDS) != 0;
        }

        private static boolean scoped(AccessibilityServiceInfo info) {
            return info != null && info.packageNames != null && info.packageNames.length == 1
                && JustRunSession.PACKAGE.equals(info.packageNames[0]);
        }

        static Registration verify(Supplier<AccessibilityServiceInfo> read,
                                   Consumer<AccessibilityServiceInfo> apply) {
            try {
                AccessibilityServiceInfo info = read.get();
                if (!scoped(info)) return null;
                // Some updates leave the old two-event subscription in place.
                // Only refresh the known profile. Never request other flags or packages.
                if ((info.eventTypes == WINDOWS || info.eventTypes == EVENTS)
                        && (info.flags == 0 || info.flags == IDS)
                        && (info.eventTypes != EVENTS || info.flags != IDS)) {
                    AccessibilityServiceInfo request = new AccessibilityServiceInfo();
                    request.packageNames = new String[] { JustRunSession.PACKAGE };
                    request.eventTypes = EVENTS;
                    request.flags = IDS;
                    request.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
                    request.notificationTimeout = 0;
                    apply.accept(request);
                    info = read.get();
                }
                return scoped(info) ? new Registration(info) : null;
            } catch (IllegalStateException | SecurityException unavailable) {
                return null;
            }
        }
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastScan;
    private int pending = -1;
    private final Runnable scan = this::readWindow;
    private final Runnable expire = () -> session.latest(SystemClock.elapsedRealtime());
    private final Runnable expireNotice = () -> session.keyNotice(SystemClock.elapsedRealtime());

    // Android service diagnostics only. Do not call status(), access the window,
    // modify registration or return the last observed values or key notice.
    @Override protected void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0
                || args == null || args.length != 1 || !"stride-counts".equals(args[0])) return;
        synchronized (session) {
            String flags = registration == null ? "registration=unknown"
                : "windows=" + registration.windows + " viewIds=" + registration.viewIds
                    + " announcements=" + registration.announcements;
            writer.println("StrideReader " + flags + " " + session.counts());
        }
    }

    static String status() throws JSONException {
        synchronized (session) {
            long now = SystemClock.elapsedRealtime();
            JSONObject json = new JSONObject().put("connected", session.connected()).put("enabled", session.enabled());
            if (session.connected() && registration != null) {
                json.put("registration", new JSONObject().put("windows", registration.windows)
                    .put("viewIds", registration.viewIds).put("announcements", registration.announcements));
            }
            if (session.enabled() && session.sawWorkout()) {
                json.put("checks", new JSONObject().put("scans", session.scans())
                    .put("readable", session.readable()).put("bothLabels", session.bothLabels())
                    .put("pairs", session.pairs()));
            }
            JustRunDisplay data = session.latest(now);
            if (data != null) {
                json.put("display", new JSONObject().put("speed", data.speed).put("incline", data.incline)
                    .put("distance", data.distance).put("age", session.ageSeconds(now)));
            } else if (session.enabled()) {
                json.put("waiting", session.matched() ? "expired" : session.sawWorkout() ? "values" : "screen");
            }
            String notice = session.keyNotice(now);
            if (notice != null) {
                json.put("keyNotice", new JSONObject().put("event", notice).put("age", session.noticeAgeSeconds(now)));
            }
            return json.toString();
        }
    }

    @Override protected void onServiceConnected() {
        boolean supported = "tread".equals(DeviceProfile.current().kind);
        Registration checked = supported ? Registration.verify(this::getServiceInfo, this::setServiceInfo) : null;
        synchronized (session) {
            registration = checked;
            session.connection(supported);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!session.enabled()) return;
        int id = event.getWindowId();
        String pkg = String.valueOf(event.getPackageName());
        if (event.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT) {
            if (session.accepts(pkg, id) && !event.isPassword()) readWindow(id, event);
            return;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            handler.removeCallbacks(scan);
            pending = -1;
            session.windowChanged(pkg, String.valueOf(event.getClassName()), id);
        } else if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
        if (!session.accepts(pkg, id) || pending == id) return;
        pending = id;
        // Coalesce bursts without continually postponing a read on a busy screen.
        handler.postDelayed(scan, Math.max(0, 500 - (SystemClock.elapsedRealtime() - lastScan)));
    }

    private void readWindow() {
        int id = pending;
        pending = -1;
        if (!session.accepts(JustRunSession.PACKAGE, id)) return;
        lastScan = SystemClock.elapsedRealtime();
        session.beginScan(id);
        readWindow(id, null);
    }

    private void readWindow(int id, AccessibilityEvent announcement) {
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        List<Integer> parents = new ArrayList<>();
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            nodes.add(root);
            parents.add(-1);
            // Validate the whole window before touching text. Reject edits, password
            // fields, another package, detached nodes and unexpected large trees.
            for (int i = 0; i < nodes.size(); i++) {
                AccessibilityNodeInfo n = nodes.get(i);
                if (n.getWindowId() != id || !session.accepts(String.valueOf(n.getPackageName()), id)
                        || n.isPassword() || n.isEditable() || n.getChildCount() > 256 - nodes.size()) return;
                for (int j = 0; j < n.getChildCount(); j++) {
                    AccessibilityNodeInfo child = n.getChild(j);
                    if (child == null) return;
                    nodes.add(child);
                    parents.add(i);
                }
            }
            // Read only a single announcement from a validated workout window.
            // It cannot refresh a display snapshot or contribute to a workout.
            if (announcement != null) {
                if (root.isVisibleToUser() && announcement.getText().size() == 1
                        && session.announce(id, announcement.getText().get(0), SystemClock.elapsedRealtime())) {
                    handler.removeCallbacks(expireNotice);
                    handler.postDelayed(expireNotice, JustRunSession.TTL);
                }
                return;
            }
            List<JustRunDisplay.Node> tree = new ArrayList<>();
            for (int i = 0; i < nodes.size(); i++) {
                AccessibilityNodeInfo n = nodes.get(i);
                JustRunDisplay.Node item = n.isVisibleToUser()
                    ? new JustRunDisplay.Node(n.getText(), n.getContentDescription(), n.getViewIdResourceName())
                    : new JustRunDisplay.Node(null, null);
                tree.add(item);
                if (i > 0) tree.get(parents.get(i)).children.add(item);
            }
            JustRunDisplay.Node screen = tree.get(0);
            JustRunDisplay data = JustRunDisplay.parse(screen);
            session.scanned(id, screen.mentions("speed") && screen.mentions("incline"),
                data, SystemClock.elapsedRealtime());
            if (data != null) {
                handler.removeCallbacks(expire);
                handler.postDelayed(expire, JustRunSession.TTL);
            }
        } catch (IllegalStateException | SecurityException ignored) {
            // Android may detach the window during traversal. Never log screen contents.
        } finally {
            for (AccessibilityNodeInfo n : nodes) n.recycle();
        }
    }

    @Override public void onInterrupt() {
        handler.removeCallbacksAndMessages(null);
        pending = -1;
        session.optIn(false);
    }

    private void disconnected() {
        onInterrupt();
        synchronized (session) {
            registration = null;
            session.connection(false);
        }
    }

    @Override public boolean onUnbind(Intent intent) {
        disconnected();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnected();
        super.onDestroy();
    }
}
