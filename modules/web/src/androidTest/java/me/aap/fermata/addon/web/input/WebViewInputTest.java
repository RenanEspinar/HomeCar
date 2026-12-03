package me.aap.fermata.addon.web.input;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;
import static me.aap.fermata.addon.web.input.InputPolicy.*;

/** Exercises the production JS asset and native WebView key pair on a local, network-free fixture. */
@RunWith(AndroidJUnit4.class)
public class WebViewInputTest {
	@Test public void enterActivatesOnlyTheSelectedShadowButton() throws Exception {
		var inst = InstrumentationRegistry.getInstrumentation();
		Context target = inst.getTargetContext();
		Intent launch = target.getPackageManager().getLaunchIntentForPackage(target.getPackageName());
		assertNotNull(launch);
		launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
		Activity activity = inst.startActivitySync(launch);
		var dialog = new AtomicReference<Dialog>();
		var view = new AtomicReference<WebView>();
		var dom = new AtomicReference<DashboardDom>();
		var loaded = new CountDownLatch(1);
		try {
			inst.runOnMainSync(() -> {
				WebView web = new WebView(activity);
				view.set(web);
				Dialog fixture = new Dialog(activity);
				dialog.set(fixture);
				fixture.setContentView(web, new FrameLayout.LayoutParams(-1,-1));
				fixture.show();
				fixture.getWindow().setLayout(-1, -1);
				web.setFocusableInTouchMode(true);
				web.requestFocus();
				web.getSettings().setBlockNetworkLoads(true);
				web.getSettings().setJavaScriptEnabled(true);
				dom.set(new DashboardDom(web,null,true));
				web.setWebViewClient(new WebViewClient() {
					@Override public void onPageFinished(WebView v, String url) {
						dom.get().install();
						v.evaluateJavascript("!!window.homeCarController", r -> loaded.countDown());
					}
				});
				web.loadDataWithBaseURL(null,"<x-ha></x-ha><script>window.taps=0;" +
						"document.querySelector('x-ha').attachShadow({mode:'open'}).innerHTML=" +
						"'<button>Test</button>';" +
						"document.querySelector('x-ha').shadowRoot.firstChild.onclick=()=>window.taps++;</script>",
						"text/html","UTF-8",null);
			});
			assertTrue("Practice document did not load", loaded.await(60,TimeUnit.SECONDS));
			long deadline = android.os.SystemClock.elapsedRealtime() + 25_000;
			while (!"focused".equals(result(cb -> cb.onReceiveValue(
					view.get().hasWindowFocus() && view.get().requestFocus() ? "focused" : "waiting")))) {
				assertTrue("Fixture window still covered by another window",
						android.os.SystemClock.elapsedRealtime() < deadline);
				Thread.sleep(150);
			}
			assertEquals("focused", result(cb -> dom.get().move(Command.NEXT,cb)));
			inst.runOnMainSync(() -> dom.get().arm());
			assertEquals("key_sent", result(cb -> dom.get().confirm(Strategy.ENTER, KeyEvent.KEYCODE_ENTER,true,null,null,cb)));
			inst.waitForIdleSync();
			assertEquals("1", result(cb -> view.get().evaluateJavascript("window.taps",cb)));
		} finally {
			inst.runOnMainSync(() -> {
				WebView web = view.get();
				if (web != null) {
					((android.view.ViewGroup) web.getParent()).removeView(web);
					web.destroy();
					if (dialog.get() != null) dialog.get().dismiss();
				}
				activity.finish();
			});
		}
	}
	@Test public void persistedMappingsAndDiagnosticAllowlist() {
		Context testContext = InstrumentationRegistry.getInstrumentation().getContext();
		ControllerConfig config = new ControllerConfig(testContext);
		// Instrumentation package preferences are separate from the installed app's settings.
		config.prefs.edit().clear().commit();
		try {
			config.saveCalibration(java.util.Map.of("k23", Command.CONFIRM, "a26+", Command.NEXT));
			ControllerConfig copy = new ControllerConfig(testContext);
			assertEquals(Profile.CUSTOM, copy.profile);
			assertEquals(Command.CONFIRM, copy.mapping.get("k23"));
			assertEquals(Command.NEXT, copy.mapping.get("a26+"));
			ControllerTrace.clear();
			String sentinel = "private-canary.invalid";
			ControllerTrace.add(copy, ControllerTrace.Kind.RESULT, 23, 8, 257, 1, 0, 0, 0, 0,
					Command.CONFIRM, ControllerTrace.Focus.DASHBOARD, true, sentinel);
			assertFalse(ControllerTrace.export().contains("RESULT"));
			copy.prefs.edit().putBoolean("diagnostics", true).commit();
			for (int i = 0; i < 300; i++) ControllerTrace.add(copy, ControllerTrace.Kind.RESULT,
					23, 8, 257, 1, 0, 0, 0, 0, Command.CONFIRM, ControllerTrace.Focus.DASHBOARD, true, sentinel);
			String export = ControllerTrace.export();
			assertFalse(export.contains(sentinel));
			assertTrue(export.contains("unavailable"));
			assertEquals(258, export.split("\\n").length);
		} finally {
			ControllerTrace.clear();
			config.prefs.edit().clear().commit();
		}
	}
	private interface Call { void run(android.webkit.ValueCallback<String> cb); }
	private static String result(Call call) throws InterruptedException {
		var value = new AtomicReference<String>();
		var latch = new CountDownLatch(1);
		InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
				call.run(r -> { value.set(r); latch.countDown(); }));
		assertTrue(latch.await(10,TimeUnit.SECONDS));
		return value.get();
	}
}
