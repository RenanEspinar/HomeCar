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
import io.homeassistant.companion.android.R;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import kotlinx.coroutines.Job;
import static me.aap.fermata.addon.web.input.InputPolicy.Command;

/**
 * Standalone adapter for the RC4 DOM engine. No native auth bridge is exposed.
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
    private boolean disposed, ready;
    private int generation;
    private long lastBack = -1000;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        root = new LinearLayout(HomeCarProjectionActivity.this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff0b1422);
        status = new TextView(HomeCarProjectionActivity.this);
        status.setTextColor(Color.WHITE);
        status.setText("Connecting to Home Assistant…");
        status.setPadding(20,20,20,20);
        root.addView(status);
        setContentView(root);
        gate = HomeCarIntegration.resolve(HomeCarProjectionActivity.this, url -> {
            if (disposed) return;
            if (url == null) { status.setText("Connect to a registered Home Assistant server with an HTTPS frontend in the phone app."); return; }
            try {
                origin = origin(url);
                script = readScript();
                createWeb(url);
            } catch (Exception ignored) {
                status.setVisibility(android.view.View.VISIBLE);
                status.setText("Dashboard initialization failed. Open the phone settings.");
            }
        });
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

    private String readScript() throws Exception {
        try (InputStream in = HomeCarProjectionActivity.this.getResources().openRawResource(R.raw.homecar_controller);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) != -1) bytes.write(b,0,n);
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void createWeb(String url) {
        if (!allowed(url)) return;
        web = new WebView(HomeCarProjectionActivity.this);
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
                if (req.isForMainFrame()) { ready=false; status.setVisibility(android.view.View.VISIBLE); status.setText("Connection failed. Check the phone settings."); }
            }
        });
        root.addView(web,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
        web.loadUrl(url);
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
        disposed=true;
        ready=false;
        if (gate!=null) gate.cancel(null);
        tracker.reset();
        if (web!=null) { root.removeView(web); web.stopLoading(); web.destroy(); web=null; }
        super.onDestroy();
    }
}
