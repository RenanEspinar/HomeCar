package me.aap.fermata.addon.web.input;

import android.os.Build;
import android.os.SystemClock;
import java.util.ArrayDeque;
import java.util.Set;
import me.aap.fermata.BuildConfig;
import static me.aap.fermata.addon.web.input.InputPolicy.*;

/** Memory only. No arbitrary strings from the renderer, IME, device or dashboard enter the trace. */
final class ControllerTrace {
	enum Kind { KEY, SCROLL, HOST_BACK, NATIVE_BUTTON, RESULT }
	enum Focus { DASHBOARD, NATIVE, NONE, PRACTICE }
	private static final Set<String> RESULTS = Set.of("observed", "passed", "held", "requested",
			"focused", "empty", "edge", "unfocused", "stale", "obscured", "click_sent", "pointer_sent",
			"key_sent", "key_unhandled", "inactive", "back_requested", "learned", "practice", "unavailable");
	private static final ArrayDeque<String> rows = new ArrayDeque<>();
	private static long start;
	static void clear() { rows.clear(); start = SystemClock.elapsedRealtime(); }
	static void add(ControllerConfig c, Kind kind, int key, int scan, int source, int action,
			int repeat, int axis, float delta, int steps, Command command, Focus focus, boolean consumed, String outcome) {
		if (!c.prefs.getBoolean("diagnostics", false)) return;
		if (rows.isEmpty()) start = SystemClock.elapsedRealtime();
		if (rows.size() == 256) rows.removeFirst();
		rows.addLast((SystemClock.elapsedRealtime()-start) + "," + kind + "," + key + "," + scan +
				"," + source + "," + action + "," + repeat + "," + axis + "," + delta + "," + steps + "," +
				command + "," + focus + "," + consumed + "," + c.profile + "," + c.strategy + "," +
				(RESULTS.contains(outcome) ? outcome : "unavailable"));
	}
	static String export() {
		return "HomeCar " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + "), Android API " +
				Build.VERSION.SDK_INT + "\nms,kind,key,scan,source,action,repeat,axis,delta,steps,command,focus,consumed,profile,strategy,result\n" +
				String.join("\n", rows) + "\n";
	}
}
