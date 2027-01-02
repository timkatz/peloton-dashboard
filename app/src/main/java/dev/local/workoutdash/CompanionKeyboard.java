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
import android.widget.ImageView;
import android.graphics.Bitmap;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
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
    private ImageView qr;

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
        if (!ready(id)) { notice("Return to the sign-in page and try Keyboard again."); cancel(); return; }
        showPanel();
        label.setText("Tap the email, username or password box on this page.\nYour 10-digit Stride code will appear here.");
        final String nonce = UUID.randomUUID().toString(), origin = "https://" + host;
        handler.postDelayed(() -> {
            if (id == request) {
                notice(kind == null ? "No supported field found. Use the tablet keyboard or choose email sign-in." : "Code expired. Tap Keyboard for another.");
                cancel();
            }
        }, 90000);
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                activity.getAssets().open("field.js"), StandardCharsets.UTF_8))) {
            StringBuilder code = new StringBuilder();
            for (String line; (line = in.readLine()) != null;) code.append(line).append('\n');
            String script = code + "(" + JSONObject.quote(nonce) + "," + JSONObject.quote(origin) + ")";
            findField(web, id, script, nonce, origin);
        } catch (java.io.IOException ignored) {
            notice("Keyboard couldn’t start. Use the tablet keyboard.");
            cancel();
        }
    }

    private void findField(WebView web, int id, String script, String nonce, String origin) {
        if (id != request) return;
        if (!ready(id)) { cancel(); return; }
        web.evaluateJavascript(script, ok -> {
            if (id != request) return;
            if (!ready(id)) { cancel(); return; }
            if (!"true".equals(ok)) {
                handler.postDelayed(() -> findField(web, id, script, nonce, origin), 450);
                return;
            }
            label.setText("Connecting to companion…");
            handler.postDelayed(() -> {
                if (id == request && kind == null) {
                    notice("The field didn’t connect. Tap the email box and try Keyboard again.");
                    cancel();
                }
            }, 5000);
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
                    handler.removeCallbacksAndMessages(null);
                    deadline = SystemClock.elapsedRealtime() + 90000;
                    handler.postDelayed(() -> {
                        if (id == request) { notice("Code expired. Tap Keyboard for another."); cancel(); }
                    }, 90000);
                    dash.evaluateJavascript("window.startKeyboard?.(" + id + "," + JSONObject.quote(site) + ","
                        + JSONObject.quote(host) + "," + JSONObject.quote(kind) + ")", null);
                }
            });
            web.postWebMessage(new WebMessage(nonce, new WebMessagePort[]{pair[1]}), Uri.parse(origin));
        });
    }

    void code(int id, String value) {
        if (!ready(id) || kind == null || pending != null) return;
        if (value == null || !value.matches("[0-9]{10}")) {
            notice(switch (value == null ? "" : value) {
                case "timer" -> "Finish your Stride timer before using Keyboard.";
                case "unpaired" -> "Pair this tablet in Stride Settings → Companion first.";
                case "expired" -> "Code expired. Tap Keyboard for another.";
                default -> "Can’t reach the companion. Check your connection and pairing.";
            });
            cancel();
            return;
        }
        String digits = value.substring(0,5) + " " + value.substring(5);
        String title = host + "   ·   " + kind;
        label.setText(title + "\nEnter this in the companion:   " + digits);
        if (BuildConfig.KEYBOARD_HOST.isEmpty() || qr != null) return;
        try {
            Bitmap bitmap = keyboardQr(BuildConfig.KEYBOARD_HOST, site, value, dp(164));
            qr = new ImageView(activity);
            qr.setContentDescription("Scan to open the Stride keyboard on your phone");
            qr.setImageBitmap(bitmap);
            panel.addView(qr, 0, new LinearLayout.LayoutParams(bitmap.getWidth(), bitmap.getHeight()));
            label.setText(title + "\nScan with your phone\nor enter " + digits + " in Stride");
        } catch (WriterException ignored) { /* Keep the manual code available. */ }
    }

    static Bitmap keyboardQr(String hostname, String site, String code, int size) throws WriterException {
        // The fragment stays out of HTTP requests. No external QR service.
        String url = "https://" + hostname + "/#keyboard/" + site + "/" + code;
        BitMatrix matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size);
        int width = matrix.getWidth();
        int[] pixels = new int[width * width];
        for (int y = 0; y < width; y++) for (int x = 0; x < width; x++)
            pixels[y * width + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
        return Bitmap.createBitmap(pixels, width, width, Bitmap.Config.ARGB_8888);
    }

    void receive(int id, String value) {
        if (!ready(id) || kind == null || pending != null || value == null || value.isEmpty()
                || value.length() > 256 || value.chars().anyMatch(Character::isISOControl)) return;
        pending = value;
        if (qr != null) qr.setVisibility(View.GONE);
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
        qr = null;
        dash.evaluateJavascript("window.stopKeyboard?.()", null);
    }
}
