package dev.local.workoutdash;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.InputStream;
import java.net.URL;
import java.util.Arrays;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Audible or Spotify in a panel at the side, so the video stays in view. The panel tucks itself
 * away when something starts playing, and a small player takes its place.
 */
final class SidePlayer {
    static final String AUDIBLE = "https://www.audible.com/", SPOTIFY = "https://open.spotify.com/";
    private static final int NOTHING = 0, PAUSED = 1, PLAYING = 2;

    interface Host {
        /** The panel opened or closed, or the small player appeared or went. */
        void changed();
        void keyboard(WebView page, String site);
        void leaving(WebView page);
        /** Whether a video or website is showing. The home page draws its own small player. */
        boolean covered();
    }

    private final Activity activity;
    private final FrameLayout root;
    private final Host host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String url;
    private View scrim;
    private LinearLayout panel, pill;
    private WebView web;
    private TextView title, author;
    private ImageView cover, toggle;
    private boolean open;
    private int state = NOTHING;
    private String art = "";
    /** Read by the home page from another thread. */
    private volatile String now = "{\"open\":false}";

    SidePlayer(Activity a, FrameLayout r, Host h) { activity = a; root = r; host = h; }

    static boolean owns(String u) { return u.startsWith(AUDIBLE) || u.startsWith(SPOTIFY); }

    String backLabel() { return spotify() ? "Back" : "\u221230"; }
    String nextLabel() { return spotify() ? "Next" : "+30"; }

    boolean isOpen() { return open; }

    String now() { return now; }

    private boolean spotify() { return url != null && url.startsWith(SPOTIFY); }

    // ---- The panel ----

    void show(String which) {
        boolean itemLink = which != null && (which.startsWith(SPOTIFY + "track/") || which.startsWith(SPOTIFY + "episode/"));
        if (which == null) which = url;
        if (which == null || open) return;
        // One at a time, and the app's own name is enough to tell them apart.
        if (url != null && which.startsWith(SPOTIFY) != spotify()) close();
        if (web == null) { url = which; build(); }
        else if (itemLink && !which.equals(web.getUrl())) {
            host.leaving(web);
            url = which;
            web.loadUrl(which);
        }
        open = true;
        scrim.setVisibility(View.VISIBLE);
        scrim.animate().alpha(1f).setDuration(250);
        scrim.bringToFront();
        panel.bringToFront();
        panel.animate().translationX(0).setDuration(320);
        refresh();
        host.changed();
    }

    /** Slid aside rather than hidden, because a hidden web page may stop playing. */
    void hide() {
        if (!open) return;
        host.leaving(web);
        open = false;
        panel.animate().translationX(panel.getWidth() + dp(40)).setDuration(280);
        scrim.animate().alpha(0f).setDuration(250).withEndAction(() -> { if (!open && scrim != null) scrim.setVisibility(View.GONE); });
        refresh();
        host.changed();
    }

    void back() { if (web.canGoBack()) web.goBack(); else hide(); }

    void close() {
        ui.removeCallbacksAndMessages(null);
        if (web == null) return;
        host.leaving(web);
        root.removeView(scrim);
        root.removeView(panel);
        root.removeView(pill);
        web.destroy();
        web = null;
        scrim = null;
        url = null;
        open = false;
        state = NOTHING;
        art = "";
        now = "{\"open\":false}";
        ReturnButtonService.setAudio(null, "", false);
        host.changed();
    }

    private void build() {
        scrim = new View(activity);
        scrim.setBackgroundColor(0x59000000);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(x -> hide());
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(shape(0xFF1E1E25, 28));
        panel.setElevation(dp(16));
        panel.setClipToOutline(true);
        panel.setClickable(true);
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(22), dp(8), dp(10), dp(8));
        head.addView(text(spotify() ? "Spotify" : "Audible", 20, true), new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(key("Keyboard", 0, x -> host.keyboard(web, spotify() ? "spotify" : "audible")));
        head.addView(key("Stop", 0x3D787880, x -> close()));
        LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(-2, -2);
        g.leftMargin = dp(8);
        head.addView(key("Done", 0xFF0A84FF, x -> hide()), g);
        panel.addView(head);

        web = new WebView(activity);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        // Both only offer their web players to computers.
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString()
            .replaceFirst("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)").replace("Version/4.0 ", "").replace(" Mobile", ""));
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest r) {
                // Copy-protected playback, for these two sites' own pages only.
                String h = r.getOrigin().getHost();
                boolean ours = h != null && (h.endsWith(".audible.com") || h.endsWith(".spotify.com"));
                if (ours && Arrays.asList(r.getResources()).contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                    r.grant(new String[] { PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID });
                else r.deny();
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView w, String url, Bitmap icon) { host.leaving(w); }
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                return !"https".equals(r.getUrl().getScheme());
            }
        });
        panel.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        // Spotify's page needs more room than Audible's.
        int width = Math.round(root.getWidth() * (spotify() ? 0.62f : 0.5f));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(width, -1, Gravity.RIGHT);
        pl.setMargins(0, dp(16), dp(16), dp(16));
        panel.setTranslationX(width + dp(40));
        root.addView(panel, pl);
        buildPill();
        web.loadUrl(spotify() ? url : AUDIBLE + "library/titles");
        ui.post(watch);
    }

    // ---- The small player ----

    private void buildPill() {
        pill = new LinearLayout(activity);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(8), dp(8), dp(8), dp(8));
        pill.setBackground(shape(0xD91E1E25, 22));
        cover = new ImageView(activity);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(shape(spotify() ? 0xFF1DB954 : 0xFFF07800, 12));
        cover.setClipToOutline(true);
        pill.addView(cover, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(12), 0, dp(10), 0);
        title = text("", 16, true);
        author = text("", 13, false);
        author.setTextColor(0xB3FFFFFF);
        words.addView(title);
        words.addView(author);
        pill.addView(words, new LinearLayout.LayoutParams(dp(210), -2));
        pill.addView(key(backLabel(), 0, x -> act("back")));
        toggle = new ImageView(activity);
        toggle.setImageResource(R.drawable.ic_play);
        toggle.setScaleType(ImageView.ScaleType.CENTER);
        toggle.setBackground(ripple(0x3DFFFFFF, 28));
        toggle.setOnClickListener(x -> act("toggle"));
        pill.addView(toggle, new LinearLayout.LayoutParams(dp(56), dp(56)));
        pill.addView(key(nextLabel(), 0, x -> act("next")));
        // The cover and the title open the full panel again.
        cover.setOnClickListener(x -> show(null));
        words.setOnClickListener(x -> show(null));
        pill.setVisibility(View.GONE);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        l.setMargins(0, dp(20), dp(24), 0);
        root.addView(pill, l);
    }

    /** The small player over a video, or null when it is not in use there. */
    View pill() { return web != null && !open && host.covered() ? pill : null; }

    /** Call when a video or website opens or closes. */
    void refresh() {
        if (web == null) return;
        boolean here = pill() != null;
        pill.setVisibility(here ? View.VISIBLE : View.GONE);
        if (here) { pill.setAlpha(1f); pill.bringToFront(); }
    }

    void act(String what) {
        if (web == null) return;
        String code;
        if (spotify()) {
            // Spotify keeps its audio to itself, so its own on-page buttons are pressed instead.
            String id = "toggle".equals(what) ? "playpause" : "back".equals(what) ? "skip-back" : "skip-forward";
            code = "var b=document.querySelector('[data-testid=\"control-button-" + id + "\"]');if(b)b.click()";
        } else {
            code = "var m=" + MEDIA + ";if(m){" + ("toggle".equals(what) ? "m.paused?m.play():m.pause()"
                : "m.currentTime+=" + ("back".equals(what) ? "-30" : "30")) + "}";
        }
        web.evaluateJavascript("(function(){" + code + "})()", null);
        ui.removeCallbacks(watch);
        ui.postDelayed(watch, 200);
    }

    private static final String MEDIA =
        "([].slice.call(document.querySelectorAll('audio,video')).sort(function(a,b){return a.paused-b.paused})[0])";

    /** Audible does not always say which cover it is playing. Then: the biggest square book picture, best in its player. */
    private static final String COVER = "if(!/^https:/.test(a)){var best=0;[].forEach.call(document.images,function(i){"
        + "var r=i.getBoundingClientRect(),w=i.naturalWidth,h=i.naturalHeight,u=i.currentSrc||i.src;"
        + "if(!/^https:.*(media-amazon|images-amazon|scdn)\\./.test(u)||w<60||Math.abs(w-h)>w*0.1||!r.width)return;"
        + "var n=r.width*(i.closest('[id*=player i],[class*=player i],[data-testid*=playing i]')?1000:1);"
        + "if(n>best){best=n;a=u}})}";

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (web == null) return;
            String playing = spotify()
                ? "(function(){var b=document.querySelector('[data-testid=\"control-button-playpause\"]');return !b?0:/pause/i.test(b.getAttribute('aria-label')||'')?2:1})()"
                : "(function(){var m=" + MEDIA + ";return !m?0:m.paused?1:2})()";
            WebView asked = web;
            web.evaluateJavascript("(function(){var d=navigator.mediaSession&&navigator.mediaSession.metadata,"
                + "a=d&&d.artwork&&d.artwork.length?d.artwork[d.artwork.length-1].src:'';" + COVER
                + "return {state:" + playing + ",title:d&&d.title||'',author:d&&(d.artist||d.album)||'',art:/^https:/.test(a)?a:''}})()",
                s -> { if (asked == web) read(s); });
            ui.postDelayed(this, 1000);
        }
    };

    private void read(String json) {
        JSONObject o;
        try { o = new JSONObject(json); } catch (JSONException e) { return; }
        int next = o.optInt("state");
        String t = o.optString("title");
        if (t.isEmpty()) t = spotify() ? "Spotify" : "Audible";
        String by = o.optString("author");
        if (by.isEmpty()) by = next == PLAYING ? "Playing" : next == PAUSED ? "Paused" : "Tap to choose something";
        if (!t.contentEquals(title.getText())) title.setText(t);
        if (!by.contentEquals(author.getText())) author.setText(by);
        if (next != state) toggle.setImageResource(next == PLAYING ? R.drawable.ic_pause : R.drawable.ic_play);
        String a = o.optString("art");
        if (!a.equals(art)) { art = a; load(a); }
        boolean started = next == PLAYING && state != PLAYING;
        state = next;
        try {
            now = new JSONObject().put("open", true).put("app", spotify() ? "spotify" : "audible").put("playing", next == PLAYING)
                .put("title", t).put("author", by).put("art", a).toString();
        } catch (JSONException ignored) { }
        ReturnButtonService.setAudio(this, t, next == PLAYING);
        if (started) hide();
    }

    private void load(String from) {
        cover.setImageDrawable(null);
        Log.i("SidePlayer", from.isEmpty() ? "no cover found" : "cover from " + Uri.parse(from).getHost());
        if (from.isEmpty()) return;
        ImageView into = cover;
        new Thread(() -> {
            try (InputStream in = new URL(from).openStream()) {
                Bitmap b = BitmapFactory.decodeStream(in);
                ui.post(() -> { if (into == cover && from.equals(art)) into.setImageBitmap(b); });
            } catch (Exception e) { Log.i("SidePlayer", "cover did not load: " + e.getClass().getSimpleName()); } // the colored square stays
        }).start();
    }

    // ---- Small view helpers ----

    private int dp(int v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private RippleDrawable ripple(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), shape(color, radius), shape(Color.WHITE, radius));
    }

    private TextView text(String s, int size, boolean strong) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (strong) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private TextView key(String s, int color, View.OnClickListener l) {
        TextView t = text(s, 17, true);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(56));
        t.setMinHeight(dp(52));
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setBackground(ripple(color, 26));
        t.setOnClickListener(l);
        return t;
    }
}
