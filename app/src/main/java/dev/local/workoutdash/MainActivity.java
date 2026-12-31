package dev.local.workoutdash;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String HOME = "https://dash.local";
    private static final Set<String> HIDDEN = new HashSet<>(Arrays.asList(
        "com.leanbitlab.ltvL", "com.android.traceur", "com.android.webview", "com.android.webview.devtools"));

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private HeartRate heart;
    private Headphones headphones;
    private FrameLayout root;
    private WebView dash;
    /** The page on top of the home page (a video or a website), when there is one. */
    private View videoPage;
    private WebView web;
    private LinearLayout bar;
    private String playing;
    private boolean muted = true;
    private SidePlayer side;
    private MachineStats machine;
    private PhotoPicker photos;
    private final ExecutorService net = Executors.newSingleThreadExecutor();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("dash", MODE_PRIVATE);
        heart = new HeartRate(getApplicationContext(), prefs);
        machine = new MachineStats(getApplicationContext());
        photos = new PhotoPicker(this);
        headphones = new Headphones(getApplicationContext());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        root = new FrameLayout(this);
        side = new SidePlayer(this, root, new SidePlayer.Host() {
            @Override public void changed() {
                if (dash != null) away(side.isOpen() || videoPage != null);
                if (playing != null) controls(true);
            }
            @Override public boolean covered() { return videoPage != null; }
        });
        root.setBackgroundColor(Color.BLACK);
        root.addView(home());
        setContentView(root);
    }

    // ---- Home page: our own web page, bundled in the app ----

    private View home() {
        dash = new WebView(this);
        dash.setBackgroundColor(Color.BLACK);
        dash.getSettings().setJavaScriptEnabled(true);
        dash.getSettings().setDomStorageEnabled(true);
        dash.getSettings().setAllowFileAccess(false);
        dash.getSettings().setTextZoom(100);
        dash.addJavascriptInterface(new Bridge(), "Native");
        dash.setWebViewClient(new WebViewClient() {
            // Only our bundled page may load here, because it can call Native.
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
                Uri u = r.getUrl();
                return HOME.equals(u.getScheme() + "://" + u.getHost()) ? bundled(u.getPath()) : null;
            }
        });
        dash.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> callback, FileChooserParams params) {
                photos.open(callback);
                return true;
            }
        });
        dash.loadUrl(HOME + "/index.html");
        return dash;
    }

    private WebResourceResponse bundled(String path) {
        try {
            if (path.startsWith("/icon/")) {
                Bitmap b = icon(path.substring(6));
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
                return new WebResourceResponse("image/png", null, new ByteArrayInputStream(out.toByteArray()));
            }
            if (path.endsWith(".jpg")) return new WebResourceResponse("image/jpeg", null, getAssets().open("web" + path));
            String type = path.endsWith(".js") ? "text/javascript" : path.endsWith(".css") ? "text/css"
                : path.endsWith(".woff2") ? "font/woff2" : path.endsWith(".svg") ? "image/svg+xml" : "text/html";
            return new WebResourceResponse(type, "utf-8", getAssets().open("web" + path));
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", null, new ByteArrayInputStream(new byte[0]));
        }
    }

    /** An app's sharpest icon, filling the whole square so the page can round it. */
    private Bitmap icon(String id) throws PackageManager.NameNotFoundException {
        int size = 384;
        PackageManager pm = getPackageManager();
        ApplicationInfo info = pm.getApplicationInfo(id, 0);
        Drawable d = null;
        try {
            if (info.icon != 0) d = pm.getResourcesForApplication(info).getDrawableForDensity(info.icon, DisplayMetrics.DENSITY_XXXHIGH, null);
        } catch (Resources.NotFoundException ignored) { }
        if (d == null) d = pm.getApplicationIcon(info);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        if (Build.VERSION.SDK_INT >= 26 && d instanceof AdaptiveIconDrawable) {
            // The middle two thirds are what a launcher shows. Skip Android's own mask.
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
            for (Drawable layer : new Drawable[] { a.getBackground(), a.getForeground() }) {
                if (layer == null) continue;
                layer.setBounds(-size / 4, -size / 4, size + size / 4, size + size / 4);
                layer.draw(c);
            }
        } else {
            d.setBounds(0, 0, size, size);
            d.draw(c);
        }
        return b;
    }

    private void away(boolean away) {
        if (dash != null) dash.evaluateJavascript("window.dashAway&&dashAway(" + away + ")", null);
    }

    /** What the home page may ask Android to do. None of it controls the machine. */
    private final class Bridge {
        @JavascriptInterface public String apps() throws JSONException {
            JSONArray list = new JSONArray();
            PackageManager pm = getPackageManager();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo i : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String id = i.activityInfo.packageName;
                // Leave out Peloton's service tools; only its main app belongs here.
                if (id.equals(getPackageName()) || id.startsWith("com.onepeloton.") || HIDDEN.contains(id) || !seen.add(id)) continue;
                list.put(new JSONObject().put("id", id).put("name", i.loadLabel(pm).toString()));
            }
            return list.toString();
        }
        @JavascriptInterface public String audio() { return side.now(); }
        /** "toggle", "back", "next", or "open" for the full panel. */
        @JavascriptInterface public void audioDo(String what) { ui.post(() -> { if ("open".equals(what)) side.show(null); else side.act(what); }); }
        @JavascriptInterface public void recordMetrics(long session, boolean on, boolean restored) {
            machine.stats.record(session, on, restored);
        }
        @JavascriptInterface public String readings() { return machine.stats.snapshot(android.os.SystemClock.elapsedRealtime()); }
        @JavascriptInterface public String machine() { return DeviceProfile.current().kind; }
        @JavascriptInterface public void openApp(String id) {
            ui.post(() -> {
                Intent i = getPackageManager().getLaunchIntentForPackage(id);
                if (i == null) Toast.makeText(MainActivity.this, "That app is not installed", Toast.LENGTH_LONG).show();
                else startActivity(i);
            });
        }
        @JavascriptInterface public void openVideo(String id, String title) {
            if (id.matches("[A-Za-z0-9_-]{11}")) ui.post(() -> play(id));
        }
        @JavascriptInterface public void openSite(String url) { if (url.startsWith("https://")) ui.post(() -> { if (SidePlayer.owns(url)) side.show(url); else site(url); }); }
        @JavascriptInterface public void openSystem(String page) {
            String a = "bluetooth".equals(page) ? Settings.ACTION_BLUETOOTH_SETTINGS : "wifi".equals(page) ? Settings.ACTION_WIFI_SETTINGS
                : "sound".equals(page) ? Settings.ACTION_SOUND_SETTINGS : "location".equals(page) ? Settings.ACTION_LOCATION_SOURCE_SETTINGS
                : Settings.ACTION_SETTINGS;
            ui.post(() -> startActivity(new Intent(a)));
        }
        @JavascriptInterface public String bluetooth() throws JSONException { return headphones.list(); }
        @JavascriptInterface public boolean connect(String id, boolean on) { return headphones.connect(id, on); }
        @JavascriptInterface public String heart() throws JSONException {
            return new JSONObject().put("state", heart.state).put("bpm", heart.bpm).put("name", heart.name)
                .put("average", heart.average()).put("peak", heart.peak)
                .put("chosen", heart.chosen()).put("found", new JSONObject(heart.found())).toString();
        }
        /** A new workout: begin the average again. */
        @JavascriptInterface public void heartReset() { heart.resetTotals(); }
        /** Talks to the companion server, which the page cannot do itself because it is plain http. */
        @JavascriptInterface public void post(int id, String url, String key, String body) {
            net.execute(() -> {
                int status = 0;
                String text = "";
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(10000);
                    c.setInstanceFollowRedirects(false);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    if (!key.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + key);
                    try (OutputStream out = c.getOutputStream()) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
                    int code = c.getResponseCode();
                    try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
                        ByteArrayOutputStream all = new ByteArrayOutputStream();
                        byte[] part = new byte[16384];
                        for (int n; in != null && (n = in.read(part)) > 0; ) all.write(part, 0, n);
                        text = all.toString("UTF-8");
                    }
                    status = code;
                } catch (Exception e) { status = 0; }
                String reply = "window.dashReply&&dashReply(" + id + "," + status + "," + JSONObject.quote(text) + ")";
                ui.post(() -> { if (dash != null) dash.evaluateJavascript(reply, null); });
            });
        }
        /** Whose band to look for. */
        @JavascriptInterface public void heartPerson(String key) { ui.post(() -> heart.person(key)); }
        @JavascriptInterface public void heartPick(String id) { ui.post(() -> heart.pick(id.isEmpty() ? null : id)); }
        @JavascriptInterface public void heartOn(boolean on) {
            ui.post(() -> {
                heart.set(on);
                if (on && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION }, 1);
            });
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { heart.start(); }

    // ---- Websites (YouTube, Plex), with our Close button always on top ----

    private void site(String url) {
        closeVideo();
        openPage("\u2715  Close");
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                return !"https".equals(r.getUrl().getScheme());
            }
        });
        // Low on the left edge, clear of the site's own menus.
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
        p.gravity = Gravity.BOTTOM | Gravity.LEFT;
        p.setMargins(dp(20), 0, 0, dp(20));
        web.loadUrl(url);
    }

    // ---- Buttons over a video fade away, and any touch brings them back ----

    private final Runnable fade = () -> { if (playing != null && !side.isOpen()) controls(false); };
    private boolean faded, swallow;

    private void controls(boolean on) {
        ui.removeCallbacks(fade);
        faded = !on;
        for (View v : new View[] { bar, side.pill() }) if (v != null) v.animate().alpha(on ? 1f : 0f).setDuration(on ? 150 : 600);
        if (on && playing != null) ui.postDelayed(fade, 6000);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (playing != null) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // The touch that brings the buttons back must not also press one that could not be seen.
                swallow = faded;
                controls(true);
            }
            if (swallow) return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private void openPage(String closeLabel) {
        FrameLayout page = new FrameLayout(this);
        page.setBackgroundColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.getSettings().setAllowFileAccess(false);
        web.setWebChromeClient(new WebChromeClient());
        page.addView(web, fill());
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(button(closeLabel, x -> closeVideo()));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        bl.setMargins(dp(20), dp(20), 0, 0);
        page.addView(bar, bl);
        videoPage = page;
        root.addView(page, fill());
        side.refresh();
        away(true);
    }

    // ---- Video page ----

    private void play(String id) {
        closeVideo();
        openPage("\u2715  Close video");
        playing = id;
        muted = true; // audiobooks play from the phone
        web.setWebViewClient(new WebViewClient() {
            // Stay on the player: never follow links out to the full YouTube site.
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return r.isForMainFrame(); }
        });
        TextView sound = button("Sound off", null);
        sound.setOnClickListener(x -> {
            muted = !muted;
            js(muted ? "p.mute()" : "p.unMute();p.setVolume(100)");
            sound.setText(muted ? "Sound off" : "Sound on");
        });
        bar.addView(sound, gap(dp(10)));
        TextView pause = button("Pause", null);
        pause.setOnClickListener(x -> {
            boolean pausing = "Pause".contentEquals(pause.getText());
            js(pausing ? "p.pauseVideo()" : "p.playVideo()");
            pause.setText(pausing ? "Play" : "Pause");
        });
        bar.addView(pause, gap(dp(10)));
        int from = prefs.getInt("pos_" + id, 0);
        String origin = "https://" + getPackageName();
        String html = "<!doctype html><meta name=viewport content='width=device-width'>"
            + "<meta name=referrer content=strict-origin-when-cross-origin>"
            + "<style>html,body,#v{margin:0;width:100%;height:100%;background:#000;overflow:hidden;border:0}</style>"
            + "<div id=v></div><script src='https://www.youtube.com/iframe_api'></script><script>var p;"
            + "function onYouTubeIframeAPIReady(){p=new YT.Player('v',{videoId:'" + id + "',"
            + "playerVars:{autoplay:1,mute:1,controls:0,rel:0,playsinline:1,fs:0,disablekb:1,start:" + from
            + ",origin:'" + origin + "'},events:{onReady:function(e){e.target.mute();e.target.playVideo()},"
            + "onError:function(e){document.body.innerHTML='<p style=\"color:#fff;font:28px sans-serif;"
            + "padding:140px 40px\">This video would not play (code '+e.data+'). Tap Close video and pick another.</p>'}}})}"
            + "</script>";
        web.loadDataWithBaseURL(origin + "/", html, "text/html", "utf-8", null);
        ui.postDelayed(savePosition, 10000);
        controls(true);
    }

    private final Runnable savePosition = new Runnable() {
        @Override public void run() {
            rememberPosition();
            if (web != null) ui.postDelayed(this, 10000);
        }
    };

    private void rememberPosition() {
        if (web == null || playing == null) return;
        String id = playing;
        web.evaluateJavascript("(window.p&&p.getCurrentTime)?Math.floor(p.getCurrentTime()):-1", s -> {
            try {
                int t = Integer.parseInt(s);
                if (t > 0) prefs.edit().putInt("pos_" + id, t).apply();
            } catch (NumberFormatException ignored) { }
        });
    }

    private void js(String code) {
        if (web != null) web.evaluateJavascript("if(window.p&&p.playVideo){" + code + "}", null);
    }

    private void closeVideo() {
        ui.removeCallbacks(savePosition);
        if (videoPage == null) return;
        root.removeView(videoPage);
        web.destroy();
        web = null;
        videoPage = null;
        playing = null;
        faded = false;
        ui.removeCallbacks(fade);
        side.refresh();
        away(side.isOpen());
    }

    @Override public void onBackPressed() {
        if (side.isOpen()) side.back();
        else if (videoPage != null && playing == null && web.canGoBack()) web.goBack();
        else if (videoPage != null) closeVideo(); // on the home page, back does nothing
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        if (request == PhotoPicker.REQUEST) photos.result(code, data);
    }

    // ---- Lifecycle ----

    @Override protected void onStart() {
        super.onStart();
        ReturnButtonService.setDashboardVisible(true);
        ReturnButtonService.start(this);
        heart.start();
        machine.start();
        if (videoPage == null && !side.isOpen()) away(false);
        if (web != null) web.onResume();
    }

    @Override protected void onStop() {
        away(true);
        rememberPosition();
        if (web != null) web.onPause();
        ReturnButtonService.setDashboardVisible(false);
        super.onStop();
    }

    @Override protected void onDestroy() {
        closeVideo();
        side.close();
        net.shutdownNow();
        heart.stop();
        machine.stop();
        headphones.close();
        dash.destroy();
        dash = null;
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---- Small view helpers ----

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static LinearLayout.LayoutParams gap(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = left;
        return p;
    }

    private TextView button(String s, View.OnClickListener l) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xCC1E1E25);
        g.setCornerRadius(dp(30));
        g.setStroke(dp(1), 0x40FFFFFF);
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(18);
        t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(60));
        t.setPadding(dp(26), dp(10), dp(26), dp(10));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null));
        t.setOnClickListener(l);
        return t;
    }
}
