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
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;

/** Small draggable button that brings the dashboard back from any app. */
public class ReturnButtonService extends Service {
    private static ReturnButtonService running;
    private static boolean dashboardVisible;
    private WindowManager wm;
    private TextView button;

    static void start(Context c) {
        if (!Settings.canDrawOverlays(c)) return;
        Intent i = new Intent(c, ReturnButtonService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    static void setDashboardVisible(boolean visible) {
        dashboardVisible = visible;
        if (running != null) running.refresh();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }

    @Override public void onCreate() {
        super.onCreate();
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("return", "Dashboard button", NotificationManager.IMPORTANCE_MIN));
            b = new Notification.Builder(this, "return");
        } else {
            b = new Notification.Builder(this);
        }
        startForeground(1, b.setSmallIcon(R.drawable.ic_dash).setContentTitle("Dashboard button is on").build());
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        addButton();
        running = this;
        refresh();
    }

    private void refresh() {
        if (button != null) button.setVisibility(dashboardVisible ? View.GONE : View.VISIBLE);
    }

    private void addButton() {
        float d = getResources().getDisplayMetrics().density;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        button = new TextView(this);
        button.setText("Dashboard");
        button.setTextColor(Color.WHITE);
        button.setTextSize(16);
        button.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC1F5A3A);
        bg.setCornerRadius(14 * d);
        button.setBackground(bg);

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
                        downY = e.getRawY(); startY = lp.y; moved = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getRawY() - downY) > slop) moved = true;
                        if (moved) { lp.y = startY + (int) (e.getRawY() - downY); wm.updateViewLayout(v, lp); }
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
        wm.addView(button, lp);
    }

    @Override public void onDestroy() {
        if (button != null) wm.removeView(button);
        if (running == this) running = null;
        super.onDestroy();
    }
}
