package dev.local.workoutdash;

import android.app.Activity;
import android.app.KeyguardManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** One locally requested field in a visible provider WebView. No system input or clipboard. */
final class CompanionKeyboard {
    private final Activity activity;
    private final FrameLayout root;
    private final WebView dash;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView page;
    private WebMessagePort channel;
    private String site, host, kind, pending;
    private int request;
    private long deadline;
    private LinearLayout panel;
    private TextView label, insert;

    CompanionKeyboard(Activity activity, FrameLayout root, WebView dash) {
        this.activity = activity;
        this.root = root;
        this.dash = dash;
    }

    static String destination(String site, String url) {
        if (site == null || url == null) return null;
        Uri uri = Uri.parse(url);
        String h = uri.getHost();
        if (h == null || !"https".equals(uri.getScheme()) || !h.equals(uri.getEncodedAuthority())) return null;
        boolean allowed = switch (site) {
            case "audible" -> h.equals("www.audible.com") || h.equals("www.amazon.com") || h.equals("amazon.com");
            case "spotify" -> h.equals("accounts.spotify.com") || h.equals("open.spotify.com");
            case "plex" -> h.equals("app.plex.tv") || h.equals("plex.tv") || h.equals("www.plex.tv") || h.equals("accounts.plex.tv");
            case "youtube" -> h.equals("accounts.google.com");
            default -> false;
        };
        return allowed ? h : null;
    }

    private boolean ready(int id) {
        return id == request && page != null && page.isShown() && page.hasWindowFocus()
            && !activity.isFinishing() && SystemClock.elapsedRealtime() < deadline
            && !activity.getSystemService(KeyguardManager.class).isKeyguardLocked()
            && host.equals(destination(site, page.getUrl()));
    }

    void begin(WebView web, String name) {
        cancel();
        String hostname = destination(name, web.getUrl());
        if (hostname == null) { notice("Keyboard is unavailable on this page."); return; }
        page = web;
        host = hostname;
        site = name;
        deadline = SystemClock.elapsedRealtime() + 90000;
        final int id = ++request;
        if (!ready(id)) { cancel(); return; }
        final String nonce = UUID.randomUUID().toString(), origin = "https://" + host;
        handler.postDelayed(this::cancel, 90000);
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                activity.getAssets().open("field.js"), StandardCharsets.UTF_8))) {
            StringBuilder code = new StringBuilder();
            for (String line; (line = in.readLine()) != null;) code.append(line).append('\n');
            web.evaluateJavascript(code + "(" + JSONObject.quote(nonce) + "," + JSONObject.quote(origin) + ")", ok -> {
                if (!ready(id)) return;
                if (!"true".equals(ok)) {
                    notice("Tap an email, username or password field first.");
                    cancel();
                    return;
                }
                WebMessagePort[] pair = web.createWebMessageChannel();
                channel = pair[0];
                channel.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                    @Override public void onMessage(WebMessagePort port, WebMessage message) {
                        if (id != request || port != channel) return;
                        String value = message.getData();
                        if (!ready(id) || kind != null || !("account".equals(value) || "password".equals(value))) {
                            cancel();
                            return;
                        }
                        kind = value;
                        showPanel();
                        dash.evaluateJavascript("window.startKeyboard?.(" + id + "," + JSONObject.quote(site) + ","
                            + JSONObject.quote(host) + "," + JSONObject.quote(kind) + ")", null);
                    }
                });
                web.postWebMessage(new WebMessage(nonce, new WebMessagePort[]{pair[1]}), Uri.parse(origin));
            });
        } catch (java.io.IOException ignored) { cancel(); }
    }

    void code(int id, String value) {
        if (!ready(id) || kind == null || pending != null) return;
        if (value == null || !value.matches("[0-9]{10}")) {
            notice("Check tablet pairing, close any Stride timer and try again.");
            cancel();
            return;
        }
        label.setText(host + "   ·   " + kind + "\nCompanion code   " + value.substring(0,5) + " " + value.substring(5));
    }

    void receive(int id, String value) {
        if (!ready(id) || kind == null || pending != null || value == null || value.isEmpty()
                || value.length() > 256 || value.chars().anyMatch(Character::isISOControl)) return;
        pending = value;
        label.setText(host + "\nInsert the " + kind + " you just sent?");
        insert.setVisibility(View.VISIBLE);
    }

    private void showPanel() {
        panel = new LinearLayout(activity);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF202027);
        bg.setCornerRadius(dp(22));
        panel.setBackground(bg);
        panel.setElevation(dp(12));
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(14), dp(6), dp(14), dp(6));
        label = add("Connecting to companion…", Color.WHITE);
        insert = add("Insert", 0xFF72BDFF);
        insert.setVisibility(View.GONE);
        final int id = request;
        insert.setOnClickListener(v -> {
            if (ready(id) && pending != null && channel != null) channel.postMessage(new WebMessage(pending));
            cancel();
        });
        add("Cancel", Color.WHITE).setOnClickListener(v -> cancel());
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        position.topMargin = dp(16);
        root.addView(panel, position);
    }

    private TextView add(String text, int color) {
        TextView t = new TextView(activity);
        t.setText(text);
        t.setTextSize(18);
        t.setTextColor(color);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setMinHeight(dp(52));
        t.setGravity(Gravity.CENTER);
        panel.addView(t);
        return t;
    }

    private void notice(String s) { Toast.makeText(activity, s, Toast.LENGTH_LONG).show(); }
    private int dp(int value) { return Math.round(activity.getResources().getDisplayMetrics().density * value); }
    void leaving(WebView view) { if (view == page) cancel(); }
    void cancel() {
        if (page == null) return;
        request++;
        handler.removeCallbacksAndMessages(null);
        pending = kind = host = site = null;
        page = null;
        if (channel != null) { channel.close(); channel = null; }
        if (panel != null) { root.removeView(panel); panel = null; }
        label = insert = null;
        dash.evaluateJavascript("window.stopKeyboard?.()", null);
    }
}
