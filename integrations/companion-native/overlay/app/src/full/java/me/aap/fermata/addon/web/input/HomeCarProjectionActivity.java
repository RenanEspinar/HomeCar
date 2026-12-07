package me.aap.fermata.addon.web.input;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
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
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return r.isForMainFrame() && !allowed(r.getUrl().toString());
            }
            @Override public void onPageStarted(WebView v, String u, android.graphics.Bitmap icon) {
                ready = false; generation++; tracker.reset();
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
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) { stage("Dashboard load error: " + err.getErrorCode()); ready=false; status.setVisibility(android.view.View.VISIBLE); status.setText("Connection failed. Check the phone settings."); }
            }
        });
        root.addView(web,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
        web.loadUrl(Uri.parse(url).buildUpon().appendQueryParameter("external_auth", "1").build().toString());
        stage("Dashboard navigation requested");
    }

    private void dom(String method) {
        if (web == null || !ready || disposed || !allowed(web.getUrl())) return;
        web.evaluateJavascript("location.origin === new URL("+JSONObject.quote(origin)+").origin && "+
                "window.homeCarController && window.homeCarController."+method,null);
    }

    private boolean route(KeyEvent event) {
        if (disposed || event.getAction() == KeyEvent.ACTION_MULTIPLE) return false;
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
        tracker.reset();
        if (web!=null) web.onPause();
        super.onPause();
    }
    @Override public void onResume() {
        super.onResume();
        if (web!=null) web.onResume();
    }
    @Override public void onDestroy() {
        stage("Projection destroyed");
        disposed=true;
        ready=false;
        if (gate!=null) gate.cancel(null);
        if (authBridge!=null) authBridge.close();
        tracker.reset();
        if (web!=null) { root.removeView(web); web.stopLoading(); web.destroy(); web=null; }
        super.onDestroy();
    }
}
