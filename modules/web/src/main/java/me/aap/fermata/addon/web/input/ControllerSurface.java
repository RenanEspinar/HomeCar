package me.aap.fermata.addon.web.input;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.AttributeSet;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import me.aap.fermata.addon.web.FermataWebView;
import me.aap.fermata.addon.web.R;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.fragment.DashboardInput;

import static me.aap.fermata.addon.web.input.InputPolicy.*;
import static me.aap.fermata.addon.web.input.ControllerTrace.*;

/** Only bind() on a projected, non-mirrored HomeCar dashboard enables interception. */
public final class ControllerSurface extends LinearLayout implements DashboardInput {
	private FermataWebView browser;
	private DashboardDom dashboard, practice;
	private ControllerConfig config;
	private LinearLayout rail, sheet;
	private TextView prompt;
	private WebView sample;
	private Runnable back;
	private boolean observing;
	private long lastRawBack = -1000, lastHostBack = -1000;
	private View armedButton;
	private KeyEvent nativePress;
	private final PressTracker presses = new PressTracker();
	private final Detents detents = new Detents();
	private final Runnable sessionListener = this::showSession;
	private final SharedPreferences.OnSharedPreferenceChangeListener prefListener = (p, k) -> {
		resetGesture();
		config.read();
		dashboard.clear();
		if (config.profile == Profile.LEGACY) {
			dashboard.disableWheel();
			dashboard.invalidate();
		} else if (!dashboard.ready()) pageFinished();
		else dashboard.configureWheel(false, diagnostics());
		updateRail();
		if (!p.getBoolean("diagnostics", false)) ControllerTrace.clear();
	};

	public ControllerSurface(Context ctx, AttributeSet attrs) { super(ctx, attrs); }

	public void bind(FermataWebView web, Runnable back) {
		this.back = back;
		if (browser == web) return;
		browser = web;
		browser.setFocusable(true);
		browser.setFocusableInTouchMode(true);
		browser.setOnGenericMotionListener((v, event) -> routeScroll(event));
		View exit = findViewById(R.id.homeCarBackButton);
		if (exit != null) {
			exit.setFocusable(true);
			exit.setFocusableInTouchMode(true);
		}
		config = new ControllerConfig(getContext());
		dashboard = new DashboardDom(web, web.getAddon().getHomeUrl(), false);
		rail = new LinearLayout(getContext());
		for (Command command : new Command[]{Command.PREVIOUS, Command.NEXT, Command.CONFIRM}) {
			Button b = new Button(getContext());
			b.setText(switch (command) {
				case PREVIOUS -> R.string.controller_previous;
				case NEXT -> R.string.controller_next;
				default -> R.string.controller_select;
			});
			rail.addView(b, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
			b.setOnClickListener(v -> nativeClick(command));
		}
		addView(rail);
		if (isAttachedToWindow()) observe();
	}

	private void nativeClick(Command command) {
		record(Kind.NATIVE_BUTTON, command, true, "requested");
		runCommand(command, KeyEvent.KEYCODE_DPAD_CENTER, false);
	}

	@Override protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		if (browser != null) observe();
	}
	private void observe() {
		if (observing) return;
		observing = true;
		config.read();
		config.prefs.registerOnSharedPreferenceChangeListener(prefListener);
		CalibrationSession.observe(sessionListener);
		showSession();
		pageFinished();
	}
	@Override protected void onDetachedFromWindow() {
		if (observing) {
			config.prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
			CalibrationSession.forget(sessionListener);
			observing = false;
			dashboard.clear();
			dashboard.disableWheel();
			dashboard.invalidate();
			removePractice();
			if (CalibrationSession.current != null) CalibrationSession.stop();
			resetGesture();
		}
		super.onDetachedFromWindow();
	}
	public void pageStarted() {
		if (dashboard != null) dashboard.invalidate();
		resetGesture();
	}
	public void pageFinished() {
		if (!observing) return;
		// Recreate the origin guard when the user changes the configured server.
		dashboard.invalidate();
		dashboard = new DashboardDom(browser, browser.getAddon().getHomeUrl(), false);
		if (config.profile != Profile.LEGACY) {
			dashboard.install(false, diagnostics());
			if (practice == null && !rail.hasFocus()) browser.requestFocus();
		}
	}
	private boolean diagnostics() { return config.prefs.getBoolean("diagnostics", false); }
	private boolean oemProfile() {
		return config.profile == Profile.BMW || config.profile == Profile.MERCEDES ||
				config.profile == Profile.AUTOMATIC;
	}
	private void resetGesture() { presses.reset(); detents.reset(); armedButton = null; nativePress = null; }
	private DashboardDom dom() { return practice != null ? practice : dashboard; }
	private boolean eligible() {
		if (!observing || !isShown() || !isAttachedToWindow()) return false;
		MainActivityDelegate d = MainActivityDelegate.get(getContext());
		return d.getActiveMenu() == null && !d.getAppActivity().isInputActive() &&
				(browser.getWebChromeClient() == null || !browser.getWebChromeClient().isFullScreen());
	}
	private void updateRail() {
		boolean testing = CalibrationSession.current != null && CalibrationSession.current.testing();
		rail.setVisibility((sheet == null ? config.rail() : testing) ? VISIBLE : GONE);
	}
	private Focus focusState() {
		if (sheet != null) return Focus.PRACTICE;
		View f = findFocus();
		return f == null ? Focus.NONE : browser.hasFocus() ? Focus.DASHBOARD : Focus.NATIVE;
	}

	@Override public boolean dispatchKeyEvent(KeyEvent e) {
		Boolean result = routeKey(e);
		return result == null ? super.dispatchKeyEvent(e) : result;
	}

	@Override public Boolean routeActivityKey(KeyEvent e) {
		Boolean result = routeKey(e);
		if (result != null || !eligible() || config.profile == Profile.LEGACY ||
				!learnable(e.getKeyCode()) || focusState() != Focus.NATIVE) return result;
		// A key unhandled by a focused native control belongs to the host, not Fermata's cursor.
		return false;
	}

	private Boolean routeKey(KeyEvent e) {
		int code = e.getKeyCode();
		if (!eligible() || e.isAltPressed() || e.isCtrlPressed() || e.isMetaPressed())
			return null;
		if (e.getAction() != KeyEvent.ACTION_DOWN && e.getAction() != KeyEvent.ACTION_UP) return null;
		Calibration cal = CalibrationSession.current;
		boolean release = e.getAction() == KeyEvent.ACTION_UP;
		boolean scanOnly = code == KeyEvent.KEYCODE_UNKNOWN && e.getScanCode() > 0;
		String token = scanOnly ? "s" + e.getScanCode() : keyToken(code, e.isShiftPressed());
		boolean vendor = scanOnly || code > KeyEvent.getMaxKeyCode();
		boolean learned = config.profile == Profile.CUSTOM && config.mapping.containsKey(token);
		if (!learnable(code) && !(vendor && (cal != null || learned))) {
			// Report unknown host codes, without interpreting them as commands.
			keyTrace(e, Command.PASS, false, "passed");
			return null;
		}
		if (cal != null && !cal.testing()) {
			if (trackPress(e, scanOnly, Command.CONFIRM)) {
				cal.learn(token);
				CalibrationSession.changed();
			}
			keyTrace(e, Command.PASS, true, "observed");
			return true;
		}
		Profile profile = cal == null ? config.profile : Profile.CUSTOM;
		var bindings = cal == null ? config.mapping : cal.learned;
		Command command = profile == Profile.CUSTOM && bindings.containsKey(token) ? bindings.get(token) :
				key(profile, bindings, code, e.isShiftPressed());
		if (command == Command.PASS || profile == Profile.LEGACY) {
			keyTrace(e, command, false, "passed"); return null;
		}
		// Native Back/Exit and optional focusable buttons keep ordinary View semantics.
		View nativeView = findFocus();
		boolean nativeControl = rail.hasFocus() || focusState() == Focus.NATIVE;
		if (nativeControl && command != Command.BACK && command != Command.CONFIRM) {
			if (oemProfile() && nativeView == findViewById(R.id.homeCarBackButton) &&
					(command == Command.RIGHT || command == Command.NEXT) && dashboard.ready()) {
				if (!release && e.getRepeatCount() == 0 && browser.requestFocus())
					runCommand(Command.NEXT, code, false);
				keyTrace(e, command, true, "requested");
				return true;
			}
			return null;
		}
		if (nativeControl && command == Command.CONFIRM) {
			if (nativeView == null || !nativeView.isClickable()) return null;
			if (!release && e.getRepeatCount() == 0) armedButton = nativeView;
			boolean click = trackPress(e, scanOnly, command);
			keyTrace(e, command, true, click ? "requested" : "held");
			if (click && armedButton == nativeView) nativeView.performClick();
			if (release) armedButton = null;
			return true;
		}
		if (command == Command.HOST) {
			dom().clear();
			resetGesture();
			keyTrace(e, command, false, "passed");
			return false;
		}
		// Back is navigation, not activation: do not wait for a matched host key-up.
		if (cal == null && oemProfile() && command == Command.BACK) {
			boolean fire = !release && e.getRepeatCount() == 0 && !e.isCanceled();
			keyTrace(e, command, true, fire ? "requested" : "held");
			if (fire) runCommand(Command.BACK, code, false);
			return true;
		}
		if (cal == null && !dashboard.ready() && command != Command.BACK) return null;
		if (!release && e.getRepeatCount() == 0 && command == Command.CONFIRM) {
			dom().arm();
			if (config.strategy == Strategy.NATIVE) nativePress = new KeyEvent(e);
		}
		boolean fire = trackPress(e, scanOnly, command);
		keyTrace(e, command, true, fire ? "requested" : "held");
		if (fire && command == Command.CONFIRM && config.strategy == Strategy.NATIVE) {
			if (nativePress != null && nativePress.getDeviceId() == e.getDeviceId() &&
					nativePress.getKeyCode() == code && nativePress.getScanCode() == e.getScanCode() &&
					nativePress.getDownTime() == e.getDownTime()) {
				dom().confirm(Strategy.NATIVE, code, true, nativePress, new KeyEvent(e),
						result -> outcome(command, result, cal));
			}
		} else if (fire) runCommand(command, code, true);
		if (release && command == Command.CONFIRM) nativePress = null;
		return true;
	}

	@Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
		return routeScroll(event) || super.dispatchGenericMotionEvent(event);
	}

	private boolean routeScroll(MotionEvent event) {
		if (!eligible() || event.getActionMasked() != MotionEvent.ACTION_SCROLL) return false;
		Calibration cal = CalibrationSession.current;
		// OEM rotation scrolls the page; directional tilt selects controls.
		if (cal == null && oemProfile()) return false;
		Profile profile = cal == null ? config.profile : Profile.CUSTOM;
		int axis = MotionEvent.AXIS_SCROLL;
		if (event.getAxisValue(axis) == 0) axis = MotionEvent.AXIS_VSCROLL;
		if (event.getAxisValue(axis) == 0) axis = MotionEvent.AXIS_HSCROLL;
		float delta = event.getAxisValue(axis);
		if (!wheel(profile, event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER),
				event.isFromSource(InputDevice.SOURCE_MOUSE) || axis == MotionEvent.AXIS_VSCROLL) ||
				(cal == null && (!dashboard.ready() || focusState() == Focus.NATIVE))) {
			ControllerTrace.add(config, Kind.SCROLL, 0, 0, event.getSource(), event.getAction(), 0, axis,
					Float.isFinite(delta) ? delta : 0, 0, Command.PASS, focusState(), false, "passed");
			return false;
		}
		if (delta == 0 || !Float.isFinite(delta)) return false;
		int count = detents.steps(event.getDeviceId(), event.getSource(), axis, delta, event.getEventTime());
		String token = "a" + axis + (delta > 0 ? "+" : "-");
		Command command = (delta > 0) == (axis == MotionEvent.AXIS_HSCROLL) ? Command.NEXT : Command.PREVIOUS;
		if (profile == Profile.CUSTOM) command = (cal == null ? config.mapping : cal.learned).getOrDefault(token, command);
		ControllerTrace.add(config, Kind.SCROLL, 0, 0, event.getSource(), event.getAction(), 0, axis, delta, count,
				command, focusState(), true, "observed");
		if (cal != null && !cal.testing()) {
			// Rotation can only bind navigation; never bind a wheel tick to an activation.
			if (count != 0 && cal.step < 4) {
				cal.learn(token);
				CalibrationSession.changed();
			}
		} else {
			for (int i = 0; i < Math.abs(count); i++) runCommand(command, 0, false);
		}
		return true;
	}

	private void runCommand(Command command, int code, boolean armed) {
		Calibration cal = CalibrationSession.current;
		if (cal != null && !cal.testing()) return;
		if (command == Command.BACK) {
			if (cal == null) {
				lastRawBack = SystemClock.uptimeMillis();
				if (lastRawBack - lastHostBack > 120) {
					record(Kind.RESULT, command, true, "back_requested");
					back.run();
				}
			}
			else { cal.feedback = R.string.controller_test_back; CalibrationSession.changed(); }
			return;
		}
		DashboardDom target = dom();
		if (command == Command.CONFIRM) {
			Strategy strategy = config.strategy;
			target.confirm(strategy, outputKey(strategy, code, config.customKey), armed, null, null,
					result -> outcome(command, result, cal));
		} else {
			target.move(command, result -> {
				outcome(command, result, cal);
				if ("edge".equals(result) && cal == null && eligible() && browser.hasFocus() &&
						(config.rail() || (oemProfile() && command == Command.LEFT))) {
					View exit = findViewById(R.id.homeCarBackButton);
					if (exit != null && exit.isShown() && exit.requestFocus()) target.clear();
				}
			});
		}
	}
	private void outcome(Command command, String result, Calibration cal) {
		record(Kind.RESULT, command, true, result);
		if (cal == null || sample == null || CalibrationSession.current != cal) return;
		// Only the embedded practice page has this counter. Never evaluate it on HA.
		sample.evaluateJavascript("[document.activeElement.id==='b',window.testB===1]", value -> {
			if (CalibrationSession.current != cal || value == null) return;
			if (value.startsWith("[true,")) cal.moved = true;
			if (command == Command.CONFIRM && cal.moved && value.endsWith(",true]")) cal.confirmed = true;
			CalibrationSession.changed();
		});
	}
	private boolean trackPress(KeyEvent e, boolean scanOnly, Command command) {
		int code = scanOnly ? -e.getScanCode() : e.getKeyCode();
		boolean release = e.getAction() == KeyEvent.ACTION_UP;
		boolean projected = (command == Command.BACK ||
				(command == Command.CONFIRM && config.strategy != Strategy.NATIVE)) &&
				e.getSource() == 0 && e.getScanCode() == 0;
		if (command == Command.CONFIRM && config.prefs.getBoolean("diagnostics", false)) {
			android.util.Log.d("HomeCarInput", "confirm action=" + e.getAction() +
					" device=" + e.getDeviceId() + " down=" + e.getDownTime() +
					" event=" + e.getEventTime() + " flags=" + e.getFlags() +
					" projected=" + projected);
		}
		if (projected) return presses.stepProjected(e.getDeviceId(), code, SystemClock.uptimeMillis(),
				release, e.getRepeatCount(), e.isCanceled(), ViewConfiguration.getLongPressTimeout(), command);
		return presses.step(e.getDeviceId(), code, e.getDownTime(), e.getEventTime(), release,
				e.getRepeatCount(), e.isCanceled(), ViewConfiguration.getLongPressTimeout(), command);
	}

	private void keyTrace(KeyEvent e, Command c, boolean consumed, String outcome) {
		ControllerTrace.add(config, Kind.KEY, e.getKeyCode(), e.getScanCode(), e.getSource(), e.getAction(),
				e.getRepeatCount(), 0, 0, 0, c, focusState(), consumed, outcome);
	}
	private void record(Kind kind, Command c, boolean consumed, String outcome) {
		ControllerTrace.add(config, kind, 0, 0, 0, 0, 0, 0, 0, 0, c, focusState(), consumed, outcome);
	}
	@Override public boolean captureHostBack() {
		if (!eligible()) return false;
		Calibration cal = CalibrationSession.current;
		if (cal == null && config.profile == Profile.LEGACY) return false;
		record(Kind.HOST_BACK, Command.BACK, true, "observed");
		if (cal == null) {
			lastHostBack = SystemClock.uptimeMillis();
			if (lastHostBack - lastRawBack > 120) {
				record(Kind.RESULT, Command.BACK, true, "back_requested");
				back.run();
			}
			return true;
		}
		if (!cal.testing() && Calibration.STEPS[cal.step] == Command.BACK) cal.learn("hostBack");
		CalibrationSession.changed();
		return true;
	}
	@Override public void onWindowFocusChanged(boolean focused) {
		super.onWindowFocusChanged(focused);
		if (!focused && dashboard != null) { dom().clear(); resetGesture(); }
	}
	@Override public boolean dispatchTouchEvent(MotionEvent e) {
		if (observing && e.getActionMasked() == MotionEvent.ACTION_DOWN) resetGesture();
		return super.dispatchTouchEvent(e);
	}

	@SuppressLint("SetJavaScriptEnabled")
	private void showSession() {
		Calibration cal = CalibrationSession.current;
		if (cal == null) {
			removePractice();
			updateRail();
			return;
		}
		if (sheet == null) {
			resetGesture();
			dashboard.clear();
			sheet = new LinearLayout(getContext()) {
				// Practice measures the controller. Touch cannot complete this exercise.
				@Override public boolean onInterceptTouchEvent(MotionEvent event) { return true; }
			};
			sheet.setOrientation(VERTICAL);
			sheet.setBackgroundColor(0xff172334);
			sheet.setClickable(true);
			sheet.setElevation(32 * getResources().getDisplayMetrics().density);
			prompt = new TextView(getContext());
			prompt.setTextColor(0xffffffff);
			prompt.setTextSize(20);
			sheet.addView(prompt);
			sample = new WebView(getContext());
			sample.getSettings().setJavaScriptEnabled(true);
			sample.getSettings().setAllowFileAccess(false);
			sample.getSettings().setAllowContentAccess(false);
			sample.getSettings().setBlockNetworkLoads(true);
			sheet.addView(sample, new LayoutParams(-1, 0, 1));
			practice = new DashboardDom(sample, null, true);
			sample.setWebViewClient(new WebViewClient() {
				@Override public void onPageFinished(WebView v, String url) {
					if (v == sample && practice != null) practice.install();
				}
			});
			getChildAt(0).setVisibility(GONE);
			addView(sheet, 1, new LayoutParams(-1, 0, 1));
			sample.loadDataWithBaseURL(null, "<meta name='viewport' content='width=device-width'>" +
				"<style>button{font:24px sans-serif;margin:12px;padding:12px}</style>" +
				"<button id='a'>Test A</button><button id='b'>Test B</button>" +
				"<script>window.testB=0;const b=document.getElementById('b');" +
				"b.onclick=()=>{window.testB++;b.textContent='Selected '+window.testB};" +
				"b.onpointerup=e=>{if(!e.isTrusted)b.click()};</script>", "text/html", "UTF-8", null);
			sample.setFocusableInTouchMode(true);
			sample.requestFocus();
		}
		prompt.setText(cal.prompt(getContext()));
		updateRail();
	}
	private void removePractice() {
		if (sheet == null) return;
		practice.invalidate();
		removeView(sheet);
		getChildAt(0).setVisibility(VISIBLE);
		sheet.removeView(sample);
		sample.destroy();
		sample = null;
		sheet = null;
		practice = null;
		resetGesture();
	}
}
