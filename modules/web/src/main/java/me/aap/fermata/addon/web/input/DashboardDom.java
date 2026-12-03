package me.aap.fermata.addon.web.input;

import android.net.Uri;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.webkit.ValueCallback;
import android.webkit.WebView;

import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import me.aap.fermata.addon.web.R;
import static me.aap.fermata.addon.web.input.InputPolicy.*;

/** Renderer calls never cross a navigation generation. Page-supplied text is never logged. */
final class DashboardDom {
	private static String script;
	private final WebView view;
	private final String guard;
	private int generation;
	private boolean ready;
	private long targetRevision;

	DashboardDom(WebView view, String configured, boolean practice) {
		this.view = view;
		String origin = origin(configured);
		guard = practice ? "true" : origin == null ? "false" :
				"location.origin === new URL(" + JSONObject.quote(origin) + ").origin";
	}
	static String origin(String url) {
		if (url == null) return null;
		Uri uri = Uri.parse(url);
		String host = uri.getHost(), scheme = uri.getScheme();
		if (host == null || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) return null;
		return new Uri.Builder().scheme(scheme.toLowerCase(java.util.Locale.ROOT))
				.encodedAuthority(host + (uri.getPort() < 0 ? "" : ":" + uri.getPort())).build().toString();
	}
	void install() { install(false, false); }
	void install(boolean wheel, boolean diagnostics) {
		invalidate();
		int page = generation;
		if (script == null) {
			try (var reader = new BufferedReader(new InputStreamReader(
					view.getResources().openRawResource(R.raw.homecar_controller), StandardCharsets.UTF_8))) {
				script = reader.lines().collect(Collectors.joining("\n"));
			} catch (IOException e) { return; }
		}
		view.evaluateJavascript("(() => { if (!(" + guard + ")) return false; " + script +
				"\nif (window.homeCarController) window.homeCarController.setWheelEnabled(" + wheel + "," + diagnostics + ");" +
				"\nreturn !!window.homeCarController; })()", result -> {
			if (page == generation) ready = "true".equals(result);
		});
	}
	void configureWheel(boolean enabled, boolean diagnostics) {
		view.evaluateJavascript("(" + guard + ") && window.homeCarController && " +
				"window.homeCarController.setWheelEnabled(" + enabled + "," + diagnostics + ")", null);
	}
	void disableWheel() { configureWheel(false, false); }
	void invalidate() { generation++; targetRevision++; ready = false; }
	boolean ready() { return ready; }
	void clear() {
		targetRevision++;
		if (ready) call("clear()", ignored -> {});
	}
	void arm() { if (ready) call("arm()", ignored -> {}); }
	void move(Command action, ValueCallback<String> result) {
		targetRevision++;
		call("move('" + action.name() + "')", result);
	}
	void confirm(Strategy strategy, int code, boolean armed, KeyEvent nativeDown, KeyEvent nativeUp,
			ValueCallback<String> result) {
		long revision = targetRevision;
		call("confirm('" + strategy.name() + "'," + armed + ")", value -> {
			if (!"key_ready".equals(value)) { result.onReceiveValue(value); return; }
			if (revision != targetRevision || !view.isAttachedToWindow() || !view.hasWindowFocus()
					|| !view.requestFocus() || (nativeDown == null && !InputPolicy.learnable(code))) {
				result.onReceiveValue("inactive"); return;
			}
			long t = SystemClock.uptimeMillis();
			boolean original = strategy == Strategy.NATIVE && nativeDown != null && nativeUp != null;
			boolean down = view.dispatchKeyEvent(original ? nativeDown :
					new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
			boolean up = view.dispatchKeyEvent(original ? nativeUp :
					new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
			result.onReceiveValue(down || up ? "key_sent" : "key_unhandled");
		});
	}
	private void call(String method, ValueCallback<String> result) {
		if (!ready) { result.onReceiveValue("inactive"); return; }
		int page = generation;
		view.evaluateJavascript("(" + guard + ") && window.homeCarController && window.homeCarController." +
				method, value -> {
			if (page != generation) return;
			switch (value == null ? "" : value) {
				case "\"focused\"", "\"empty\"", "\"edge\"", "\"unfocused\"", "\"stale\"", "\"obscured\"",
						"\"click_sent\"", "\"pointer_sent\"", "\"key_ready\"" ->
						result.onReceiveValue(value.substring(1, value.length()-1));
				default -> result.onReceiveValue("unavailable");
			}
		});
	}
}
