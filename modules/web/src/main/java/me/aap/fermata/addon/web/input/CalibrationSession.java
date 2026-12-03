package me.aap.fermata.addon.web.input;

import android.os.Handler;
import android.os.Looper;
import java.util.LinkedHashSet;
import java.util.Set;

final class CalibrationSession {
	private static final Handler handler = new Handler(Looper.getMainLooper());
	private static final Set<Runnable> listeners = new LinkedHashSet<>();
	private static final Runnable expire = CalibrationSession::stop;
	static Calibration current;
	static void begin() {
		current = new Calibration();
		handler.removeCallbacks(expire);
		handler.postDelayed(expire, 5 * 60_000L);
		changed();
	}
	static void stop() {
		current = null;
		handler.removeCallbacks(expire);
		changed();
	}
	static void changed() { for (Runnable listener : listeners.toArray(new Runnable[0])) listener.run(); }
	static void observe(Runnable listener) { listeners.add(listener); }
	static void forget(Runnable listener) { listeners.remove(listener); }
}
