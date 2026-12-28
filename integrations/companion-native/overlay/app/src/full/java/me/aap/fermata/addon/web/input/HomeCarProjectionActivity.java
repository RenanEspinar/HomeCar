package me.aap.fermata.addon.web.input;

import io.homeassistant.companion.android.util.compose.webview.HomeCarTimers;
import android.annotation.SuppressLint;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONTokener;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceError;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.apps.auto.sdk.CarActivity;
import io.homeassistant.companion.android.homecar.HomeCarIntegration;
import io.homeassistant.companion.android.homecar.ProjectionAuthBridge;
import android.view.ContextThemeWrapper;
import org.json.JSONObject;
import kotlinx.coroutines.Job;
import static me.aap.fermata.addon.web.input.InputPolicy.Command;

/**
 * Standalone adapter for the RC4 DOM engine with origin-scoped Companion authentication.
 * The upstream Companion app owns phone onboarding, sensor and notification services.
 * Experimental parked testing only: not a verified production car UI.
 */
public final class HomeCarProjectionActivity extends CarActivity {
    private final PressTracker tracker = new PressTracker();
    private WebView web;
    private LinearLayout root;
    private TextView status;
    private String origin;
    private String script;
    private Job gate;
    private ProjectionAuthBridge authBridge;
    private boolean disposed, ready;
    private int generation;
    private long lastBack = -1000;
    private final Handler resumeHandler = new Handler(Looper.getMainLooper());
    private String resumeKey, lastPath, restorePath;
    private int lastScroll, restoreScroll;
    private long lastSaved, restoreUntil;
    private boolean paused, sampling, timersRegistered;

    // The car can receive its WebView asynchronously, before or after onResume.
    private void syncTimers() {
        if (web == null) return;
        boolean active = !disposed && !paused;
        if (active == timersRegistered) return;
        if (active) HomeCarTimers.start(web);
        else HomeCarTimers.stop(web);
        timersRegistered = active;
    }
    private final Runnable sampleTask = this::sampleDashboard;
    // Search only HA dashboard hosts; do not traverse arbitrary cards or record their data.
    private static final String DASHBOARD_JS =
            "const findDashboard = () => {\n" +
            "  const roots = [document], seen = new Set();\n" +
            "  while (roots.length && seen.size < 40) {\n" +
            "    const r = roots.shift(); if (seen.has(r)) continue; seen.add(r);\n" +
            "    const hui = r.querySelector(\"hui-root\"); if (hui) return hui;\n" +
            "    for (const e of r.querySelectorAll(\"home-assistant,home-assistant-main,partial-panel-resolver,ha-panel-lovelace,ha-drawer,ha-app-layout\")) {\n" +
            "      if (e.shadowRoot) roots.push(e.shadowRoot);\n" +
            "    }\n" +
            "  }\n" +
            "  return null;\n" +
            "};\n" +
            "const findScroller = hui => {\n" +
            "  const candidates = [document.scrollingElement];\n" +
            "  if (hui.shadowRoot) {\n" +
            "    for (const e of hui.shadowRoot.querySelectorAll(\"#view,#content,ha-app-layout,hui-view,hui-masonry-view,hui-sections-view,hui-panel-view\")) {\n" +
            "      candidates.push(e);\n" +
            "      if (e.shadowRoot) candidates.push(...e.shadowRoot.querySelectorAll(\"#view,#content,#container,main\"));\n" +
            "    }\n" +
            "  }\n" +
            "  return candidates.filter(e=>e && e.clientHeight>0).sort((a,b)=>\n" +
            "    (b.scrollTop>0)-(a.scrollTop>0) || (b.scrollHeight-b.clientHeight)-(a.scrollHeight-a.clientHeight))[0] || null;\n" +
            "};\n";

    private void stage(String value) {
        android.util.Log.i("HomeCarProjection", value);
        try { HomeCarIntegration.recordProjectionStage(getApplicationContext(), value); }
        catch (RuntimeException ignored) { /* Diagnostic storage must not break projection. */ }
    }

    @Override public void onCreate(Bundle state) {
        android.util.Log.i("HomeCarProjection", "SDK activity creating");
        super.onCreate(state);
        stage("SDK activity created");
        try {
        root = new LinearLayout(HomeCarProjectionActivity.this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff0b1422);
        status = new TextView(HomeCarProjectionActivity.this);
        status.setTextColor(Color.WHITE);
        status.setText("Connecting to Home Assistant…");
        status.setPadding(20,20,20,20);
        root.addView(status);
        setContentView(root);
        stage("Projection content attached");
        gate = HomeCarIntegration.resolve(HomeCarProjectionActivity.this, config -> {
            if (disposed) return;
            if (config == null) { stage("Configuration unavailable"); status.setText("Connect to Home Assistant in the phone app. Projection requires an authenticated HTTPS server without app lock."); return; }
            try {
                origin = origin(config.getUrl());
                script = config.getScript();
                stage("Creating dashboard WebView");
                createWeb(config);
            } catch (Exception error) {
                stage("Dashboard initialization failed: " + error.getClass().getSimpleName());
                status.setVisibility(android.view.View.VISIBLE);
                status.setText("Dashboard initialization failed. Open the phone settings.");
            }
        });
        } catch (RuntimeException error) {
            stage("Projection startup failed: " + error.getClass().getSimpleName());
            if (status != null) { status.setVisibility(android.view.View.VISIBLE); status.setText("Projection startup failed. See phone diagnostics."); }
        }
    }

    private String origin(String url) {
        if (url == null) return null;
        Uri u = Uri.parse(url);
        if (!"https".equals(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null) return null;
        String host = u.getHost();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "["+host+"]";
        return "https://"+host.toLowerCase(java.util.Locale.ROOT)+
                (u.getPort() == -1 || u.getPort() == 443 ? "" : ":"+u.getPort());
    }
    private boolean allowed(String url) { return origin != null && origin.equals(origin(url)); }

    @SuppressLint("SetJavaScriptEnabled")
    private void createWeb(HomeCarIntegration.ProjectionConfig config) {
        String url = config.getUrl();
        if (!allowed(url)) throw new IllegalStateException("Invalid projection origin");
        resumeKey = config.getResumeKey();
        HomeCarIntegration.ResumeSnapshot saved = config.getResume();
        if (saved != null && ResumePolicy.dashboardPath(saved.getPath())) {
            restorePath = saved.getPath();
            restoreScroll = saved.getScroll();
            url = Uri.parse(origin).buildUpon().encodedPath(restorePath).build().toString();
            stage("Smart Resume: restoring recent dashboard");
        }
        int theme = config.getDark() ? android.R.style.Theme_Material_NoActionBar :
                android.R.style.Theme_Material_Light_NoActionBar;
        ContextThemeWrapper themed = new ContextThemeWrapper(HomeCarProjectionActivity.this, theme);
        root.setBackgroundColor(config.getDark() ? 0xff121212 : Color.WHITE);
        status.setTextColor(config.getDark() ? Color.WHITE : Color.BLACK);
        stage("Constructing WebView");
        web = new WebView(themed);
        stage("WebView constructed");
        web.setBackgroundColor(config.getDark() ? 0xff121212 : Color.WHITE);
        authBridge = new ProjectionAuthBridge(getApplicationContext(), config, origin);
        if (!authBridge.attach(web)) throw new IllegalStateException("Secure auth bridge unavailable");
        stage("Secure bridge attached");
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        web.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setFocusableInTouchMode(true);
        web.setOnKeyListener((v, code, event) -> route(event));
        web.setOnTouchListener((v, event) -> { restorePath = null; return false; });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return r.isForMainFrame() && !allowed(r.getUrl().toString());
            }
            @Override public void onPageStarted(WebView v, String u, android.graphics.Bitmap icon) {
                ready = false; generation++; tracker.reset();
                lastPath = null;
                if (!allowed(u)) { v.stopLoading(); status.setVisibility(android.view.View.VISIBLE); status.setText("External navigation blocked."); }
            }
            @Override public void onPageFinished(WebView v, String u) {
                if (!allowed(u) || disposed) return;
                stage("Dashboard page finished");
                int page = generation;
                v.evaluateJavascript("(() => {if(location.origin !== new URL("+JSONObject.quote(origin)+").origin) return false; "+
                        script+"\nif(window.homeCarController) window.homeCarController.setWheelEnabled(false,false);"+
                        "return !!window.homeCarController;})()", value -> {
                    if (!disposed && page == generation) ready = "true".equals(value);
                });
                status.setVisibility(android.view.View.GONE);
                v.requestFocus();
                if (restorePath != null && restoreUntil == 0) restoreUntil = SystemClock.uptimeMillis() + 15_000;
                scheduleSample(250);
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) { stage("Dashboard load error: " + err.getErrorCode()); ready=false; status.setVisibility(android.view.View.VISIBLE); status.setText("Connection failed. Check the phone settings."); }
            }
        });
        root.addView(web,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
        syncTimers();
        web.loadUrl(Uri.parse(url).buildUpon().appendQueryParameter("external_auth", "1").build().toString());
        stage("Dashboard navigation requested");
    }

    private void scheduleSample(long delay) {
        resumeHandler.removeCallbacks(sampleTask);
        if (!disposed && !paused && web != null) resumeHandler.postDelayed(sampleTask, delay);
    }

    private void persistSnapshot(boolean force) {
        if (lastPath == null || resumeKey == null) return;
        long now = SystemClock.uptimeMillis();
        if (force || now - lastSaved >= 15_000) {
            lastSaved = now;
            HomeCarIntegration.saveResume(getApplicationContext(), resumeKey, lastPath, lastScroll);
        }
    }

    private void sampleDashboard() {
        if (disposed || paused || web == null) return;
        if (sampling || !allowed(web.getUrl())) { scheduleSample(1000); return; }
        if (restorePath != null && restoreUntil > 0 && SystemClock.uptimeMillis() > restoreUntil) restorePath = null;
        final String pending = restoreUntil > 0 ? restorePath : null;
        final int page = generation;
        final String js = "(() => {if(location.origin !== new URL("+JSONObject.quote(origin)+").origin) return null;"
                + DASHBOARD_JS + "const hui=findDashboard(); if(!hui) return null; "
                + "const sc=findScroller(hui); const path=location.pathname; let restored=false;"
                + (pending == null ? "" :
                    "if(path==="+JSONObject.quote(pending)+" && ("+restoreScroll+"===0 || (sc && sc.scrollHeight-sc.clientHeight >= "+restoreScroll+"))) {"
                    + "if(sc) sc.scrollTop="+restoreScroll+"; restored=true;}")
                + "return JSON.stringify({path:path,y:sc?Math.round(sc.scrollTop):Math.round(window.scrollY),restored:restored});})()";
        sampling = true;
        web.evaluateJavascript(js, value -> {
            sampling = false;
            if (disposed || paused) return;
            if (page != generation) { scheduleSample(250); return; }
            try {
                Object raw = new JSONTokener(value == null ? "null" : value).nextValue();
                if (raw instanceof String) {
                    JSONObject snapshot = new JSONObject((String) raw);
                    String path = snapshot.optString("path");
                    int y = ResumePolicy.clampScroll(snapshot.optInt("y"));
                    if (ResumePolicy.dashboardPath(path)) {
                        if (pending != null && pending.equals(restorePath) && snapshot.optBoolean("restored")) {
                            restorePath = null;
                            stage("Smart Resume: dashboard restored");
                        }
                        // Never overwrite saved scroll while waiting for the dashboard to render.
                        if (restorePath == null) {
                            boolean changed = !path.equals(lastPath) || y != lastScroll;
                            lastPath = path; lastScroll = y;
                            persistSnapshot(changed);
                        }
                    }
                }
            } catch (Exception ignored) { /* Optional snapshot must not break the dashboard. */ }
            scheduleSample(restorePath != null ? 500 : 2000);
        });
    }

    private void dom(String method) {
        if (web == null || !ready || disposed || !allowed(web.getUrl())) return;
        web.evaluateJavascript("location.origin === new URL("+JSONObject.quote(origin)+").origin && "+
                "window.homeCarController && window.homeCarController."+method,null);
    }

    private boolean route(KeyEvent event) {
        if (disposed || event.getAction() == KeyEvent.ACTION_MULTIPLE) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) restorePath = null;
        Command c = InputPolicy.key(HomeCarIntegration.profile(HomeCarProjectionActivity.this),event.getKeyCode(),event.isShiftPressed());
        if (c == Command.PASS) return false;
        boolean release = event.getAction() == KeyEvent.ACTION_UP;
        if (HomeCarIntegration.diagnostics(HomeCarProjectionActivity.this)) HomeCarDiagnostics.key(event,c,true);
        if (c == Command.BACK) {
            if (!release && event.getRepeatCount()==0 && !event.isCanceled()) back();
            return true;
        }
        if (!ready) return false;
        if (c == Command.CONFIRM && !release && event.getRepeatCount()==0) dom("arm()");
        long now=SystemClock.uptimeMillis();
        int limit=ViewConfiguration.getLongPressTimeout();
        boolean fire = event.getSource()==0 && event.getScanCode()==0 ?
                tracker.stepProjected(event.getDeviceId(),event.getKeyCode(),now,release,event.getRepeatCount(),event.isCanceled(),limit,c) :
                tracker.step(event.getDeviceId(),event.getKeyCode(),event.getDownTime(),event.getEventTime(),release,event.getRepeatCount(),event.isCanceled(),limit,c);
        if (fire) {
            if (c == Command.CONFIRM) dom("confirm('DOM',true)");
            else dom("move('"+c.name()+"')");
        }
        return true;
    }

    private void back() {
        long now=SystemClock.uptimeMillis();
        if (now-lastBack < 120) return;
        lastBack=now;
        if (web!=null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) { return route(event) || super.onKeyDown(code,event); }
    @Override public boolean onKeyUp(int code, KeyEvent event) { return route(event) || super.onKeyUp(code,event); }
    @Override public void onBackPressed() { back(); }
    @Override public void onPause() {
        paused = true;
        resumeHandler.removeCallbacks(sampleTask);
        persistSnapshot(true);
        tracker.reset();
        if (web!=null) web.onPause();
        syncTimers();
        super.onPause();
    }
    @Override public void onResume() {
        super.onResume();
        paused = false;
        syncTimers();
        if (web!=null) { web.onResume(); scheduleSample(250); }
    }
    @Override public void onDestroy() {
        stage("Projection destroyed");
        persistSnapshot(true);
        disposed=true;
        syncTimers();
        resumeHandler.removeCallbacks(sampleTask);
        ready=false;
        if (gate!=null) gate.cancel(null);
        if (authBridge!=null) authBridge.close();
        tracker.reset();
        if (web!=null) { root.removeView(web); web.stopLoading(); web.destroy(); web=null; }
        super.onDestroy();
    }
}
