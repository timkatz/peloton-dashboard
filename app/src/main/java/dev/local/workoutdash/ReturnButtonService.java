package dev.local.workoutdash;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small draggable button that brings the dashboard back from any app, with the player under it. */
public class ReturnButtonService extends Service {
    private static ReturnButtonService running;
    private static boolean dashboardVisible;
    private WindowManager wm;
    private static SidePlayer player;
    private static String title = "";
    private static boolean playing;
    private static String readout = "";
    private ReturnButton button;
    private LinearLayout box, controls;
    private TextView name, back, next;
    private ImageView toggle;
    private final Runnable dim = () -> { if (box != null) box.animate().alpha(0.7f).setDuration(600); };

    /** What Audible or Spotify is doing, or null when neither is open. */
    static void setAudio(SidePlayer from, String what, boolean on) {
        player = from;
        title = what;
        playing = on;
        if (running != null) running.refresh();
    }

    static void start(Context c) {
        if (!Settings.canDrawOverlays(c)) return;
        Intent i = new Intent(c, ReturnButtonService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    static void setDashboardVisible(boolean visible) {
        dashboardVisible = visible;
        if (running != null) running.refresh();
    }

    static void setReadout(String value) {
        if (value.equals(readout)) return;
        readout = value;
        if (running != null) running.updateCaption();
    }

    private void updateCaption() {
        button.showStats(dashboardVisible ? "" : readout);
    }

    // Reuse the existing touch area. No extra overlay, window or touch target.
    static final class ReturnButton extends TextView {
        private final String caption;
        private final int insetX, insetY;

        ReturnButton(Context context, String app) {
            super(context);
            float d = getResources().getDisplayMetrics().density;
            caption = "‹  " + app;
            setTypeface(null, android.graphics.Typeface.BOLD);
            GradientDrawable blue = new GradientDrawable();
            blue.setColor(0xFF0A84FF);
            blue.setCornerRadius(14 * d);
            setBackground(blue);
            setTextColor(Color.WHITE);
            setGravity(Gravity.CENTER);
            insetX = (int) (16 * d);
            insetY = (int) (14 * d);
            showStats("");
            measure(0, 0);
            setMinimumWidth(getMeasuredWidth());
            setMinimumHeight(getMeasuredHeight());
            setMaxLines(2);
        }

        void showStats(String value) {
            boolean plain = value.isEmpty();
            String text = plain ? caption : caption + "\n" + value;
            if (text.contentEquals(getText())) return;
            setPadding(plain ? insetX : 0, plain ? insetY : 0, plain ? insetX : 0, plain ? insetY : 0);
            setTextSize(16);
            if (!plain) {
                float width = Math.max(getPaint().measureText(caption), getPaint().measureText(value));
                float scale = Math.min((getMinimumWidth() - 8f) / width, getMinimumHeight() / (2.5f * getLineHeight()));
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getTextSize() * Math.min(1f, scale));
            }
            setText(text);
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    // The existing service is only a place to read counts. Never create a
    // listener, open a window or touch the accessibility service from dump().
    @Override protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter writer, String[] args) {
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                && args != null && args.length == 1 && "stride-direct".equals(args[0])) {
            writer.println(DirectCounts.report());
        }
    }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }

    @Override public void onCreate() {
        super.onCreate();
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("return", getString(R.string.app_name) + " button", NotificationManager.IMPORTANCE_MIN));
            b = new Notification.Builder(this, "return");
        } else {
            b = new Notification.Builder(this);
        }
        startForeground(1, b.setSmallIcon(R.drawable.ic_status).setContentTitle(getString(R.string.app_name) + " button is on").build());
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        addButton();
        running = this;
        refresh();
    }

    private void refresh() {
        if (box == null) return;
        int show = dashboardVisible ? View.GONE : View.VISIBLE;
        if (box.getVisibility() != show) { box.setVisibility(show); wake(); }
        updateCaption();
        controls.setVisibility(player == null ? View.GONE : View.VISIBLE);
        if (player == null) return;
        if (!title.contentEquals(name.getText())) name.setText(title);
        toggle.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        back.setText(player.backLabel());
        next.setText(player.nextLabel());
    }

    /** Clear while in use, then a little see-through so it does not get in the way of a film. */
    private void wake() {
        box.removeCallbacks(dim);
        box.animate().cancel();
        box.setAlpha(1f);
        box.postDelayed(dim, 6000);
    }

    private void act(String what) {
        wake();
        if (player != null) player.act(what);
    }

    private TextView key(String what) {
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> act(what));
        return t;
    }

    private void addButton() {
        float d = getResources().getDisplayMetrics().density;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        button = new ReturnButton(this, getString(R.string.app_name));
        name = new TextView(this);
        name.setTextColor(0xCCFFFFFF);
        name.setTextSize(13);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding((int) (12 * d), 0, (int) (12 * d), 0);
        back = key("back");
        next = key("next");
        toggle = new ImageView(this);
        toggle.setScaleType(ImageView.ScaleType.CENTER);
        toggle.setOnClickListener(v -> act("toggle"));
        LinearLayout keys = new LinearLayout(this);
        int size = (int) (52 * d);
        for (View v : new View[] { back, toggle, next }) keys.addView(v, new LinearLayout.LayoutParams(size, size));
        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.addView(name, new LinearLayout.LayoutParams(size * 3, -2));
        controls.addView(keys);
        // Narrow and stacked, so it stays clear of the lock keypad in the middle of the screen.
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(button, new LinearLayout.LayoutParams(-1, -2));
        box.addView(controls);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE61E1E25);
        bg.setCornerRadius(14 * d);
        box.setBackground(bg);

        int type = Build.VERSION.SDK_INT >= 26
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        // Left edge, away from the lock keypad (centre) and Peloton's stats bar (bottom).
        lp.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;

        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        button.setOnTouchListener(new View.OnTouchListener() {
            float downY; int startY; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        wake(); downY = e.getRawY(); startY = lp.y; moved = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getRawY() - downY) > slop) moved = true;
                        if (moved) { lp.y = startY + (int) (e.getRawY() - downY); wm.updateViewLayout(box, lp); }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) v.performClick();
                        return true;
                    default: return true;
                }
            }
        });
        button.setOnClickListener(v -> startActivity(new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        wm.addView(box, lp);
        wake();
    }

    @Override public void onDestroy() {
        if (box != null) { box.removeCallbacks(dim); wm.removeView(box); }
        if (running == this) running = null;
        super.onDestroy();
    }
}
