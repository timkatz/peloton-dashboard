package dev.local.workoutdash;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String HOME = "https://dash.local";
    private static final String AUDIBLE = "https://www.audible.com/", SPOTIFY = "https://open.spotify.com/";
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
    /** Audible or Spotify. Once opened it stays alive, off to the side, so it plays on under anything. */
    private String bookUrl;
    private FrameLayout bookPage;
    private WebView book;
    private LinearLayout player;
    private TextView playerButton;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("dash", MODE_PRIVATE);
        heart = new HeartRate(getApplicationContext(), prefs);
        headphones = new Headphones(getApplicationContext());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        root = new FrameLayout(this);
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
        dash.loadUrl(HOME + "/index.html");
        return dash;
    }

    private WebResourceResponse bundled(String path) {
        try {
            if (path.startsWith("/icon/")) {
                Drawable d = getPackageManager().getApplicationIcon(path.substring(6));
                Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 192, 192);
                d.draw(new Canvas(b));
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
                return new WebResourceResponse("image/png", null, new ByteArrayInputStream(out.toByteArray()));
            }
            String type = path.endsWith(".js") ? "text/javascript" : path.endsWith(".css") ? "text/css"
                : path.endsWith(".woff2") ? "font/woff2" : path.endsWith(".svg") ? "image/svg+xml" : "text/html";
            return new WebResourceResponse(type, "utf-8", getAssets().open("web" + path));
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", null, new ByteArrayInputStream(new byte[0]));
        }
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
        @JavascriptInterface public void openSite(String url) { if (url.startsWith("https://")) ui.post(() -> { if (url.startsWith(AUDIBLE) || url.startsWith(SPOTIFY)) openBook(url); else site(url); }); }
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
                .put("chosen", prefs.contains("band")).put("found", new JSONObject(heart.found())).toString();
        }
        /** A new workout: begin the average again. */
        @JavascriptInterface public void heartReset() { heart.resetTotals(); }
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

    // ---- Audible and Spotify, playing on under videos, the home page and Peloton ----

    private void openBook(String url) {
        if (!url.equals(bookUrl)) closeBook(); // one at a time
        bookUrl = url;
        if (bookPage == null) {
            bookPage = new FrameLayout(this);
            bookPage.setBackgroundColor(Color.BLACK);
            book = new WebView(this);
            book.getSettings().setJavaScriptEnabled(true);
            book.getSettings().setDomStorageEnabled(true);
            book.getSettings().setMediaPlaybackRequiresUserGesture(false);
            book.getSettings().setAllowFileAccess(false);
            book.getSettings().setUseWideViewPort(true);
            book.getSettings().setLoadWithOverviewMode(true);
            // Both only offer their web players to computers.
            book.getSettings().setUserAgentString(book.getSettings().getUserAgentString()
                .replaceFirst("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)").replace("Version/4.0 ", "").replace(" Mobile", ""));
            book.setWebChromeClient(new WebChromeClient() {
                @Override public void onPermissionRequest(PermissionRequest r) {
                    // Copy-protected playback, for these two sites' own pages only.
                    String host = r.getOrigin().getHost();
                    boolean ours = host != null && (host.endsWith(".audible.com") || host.endsWith(".spotify.com"));
                    if (ours && Arrays.asList(r.getResources()).contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                        r.grant(new String[] { PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID });
                    else r.deny();
                }
            });
            book.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                    return !"https".equals(r.getUrl().getScheme());
                }
            });
            bookPage.addView(book, fill());
            LinearLayout keys = new LinearLayout(this);
            keys.addView(button("Done", x -> hideBook()));
            keys.addView(button("Stop", x -> closeBook()), gap(dp(10)));
            FrameLayout.LayoutParams kl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT);
            kl.setMargins(dp(20), 0, 0, dp(20));
            bookPage.addView(keys, kl);
            root.addView(bookPage, fill());
            book.loadUrl(url);
        }
        if (player != null) player.setVisibility(View.GONE);
        bookPage.setTranslationX(0);
        bookPage.bringToFront();
        away(true);
    }

    /** Slid aside rather than hidden, because a hidden web page may stop playing. */
    private void hideBook() {
        bookPage.setTranslationX(root.getWidth());
        if (videoPage == null) away(false);
        if (player == null) {
            player = new LinearLayout(this);
            player.addView(button(spotify() ? "Back" : "\u221230", x -> bookJs(spotify() ? press("skip-back") : "m.currentTime-=30")));
            playerButton = button("Play", x -> bookJs(spotify() ? press("playpause") : "m.paused?m.play():m.pause()"));
            player.addView(playerButton, gap(dp(8)));
            player.addView(button(spotify() ? "Next" : "+30", x -> bookJs(spotify() ? press("skip-forward") : "m.currentTime+=30")), gap(dp(8)));
            player.addView(button(spotify() ? "Spotify" : "Audible", x -> openBook(bookUrl)), gap(dp(8)));
            FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT);
            pl.setMargins(0, dp(20), dp(24), 0);
            root.addView(player, pl);
        }
        player.setVisibility(View.VISIBLE);
        player.bringToFront();
        ui.removeCallbacks(bookWatch);
        bookWatch.run();
    }

    private boolean spotify() { return bookUrl != null && bookUrl.startsWith(SPOTIFY); }

    /** Spotify keeps its audio to itself, so its own on-page buttons are pressed instead. */
    private static String press(String name) {
        return "var b=document.querySelector('[data-testid=\"control-button-" + name + "\"]');if(b)b.click()";
    }

    private void bookJs(String code) {
        if (book != null) book.evaluateJavascript("(function(){var m=document.querySelector('audio,video');if(m||" + spotify() + "){" + code + "}})()", null);
    }

    private final Runnable bookWatch = new Runnable() {
        @Override public void run() {
            if (book == null || player == null || player.getVisibility() != View.VISIBLE) return;
            book.evaluateJavascript(spotify()
                ? "(function(){var b=document.querySelector('[data-testid=\"control-button-playpause\"]');return !b?0:/pause/i.test(b.getAttribute('aria-label')||'')?2:1})()"
                : "(function(){var m=document.querySelector('audio,video');return !m?0:m.paused?1:2})()",
                s -> { if (playerButton != null) playerButton.setText("2".equals(s) ? "Pause" : "1".equals(s) ? "Play" : "Nothing playing"); });
            ui.postDelayed(this, 1000);
        }
    };

    private void closeBook() {
        if (bookPage == null) return;
        root.removeView(bookPage);
        if (player != null) root.removeView(player);
        book.destroy();
        book = null;
        bookPage = null;
        player = null;
        playerButton = null;
        bookUrl = null;
        if (videoPage == null) away(false);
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
        if (player != null) player.bringToFront();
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
        away(false);
    }

    @Override public void onBackPressed() {
        if (bookPage != null && bookPage.getTranslationX() == 0) { if (book.canGoBack()) book.goBack(); else hideBook(); }
        else if (videoPage != null && playing == null && web.canGoBack()) web.goBack();
        else if (videoPage != null) closeVideo(); // on the home page, back does nothing
    }

    // ---- Lifecycle ----

    @Override protected void onStart() {
        super.onStart();
        ReturnButtonService.setDashboardVisible(true);
        ReturnButtonService.start(this);
        heart.start();
        if (videoPage == null) away(false);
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
        closeBook();
        heart.stop();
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
