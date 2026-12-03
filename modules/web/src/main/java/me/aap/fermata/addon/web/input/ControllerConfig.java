package me.aap.fermata.addon.web.input;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;
import java.util.HashMap;
import java.util.Map;
import static me.aap.fermata.addon.web.input.InputPolicy.*;

final class ControllerConfig {
	final SharedPreferences prefs;
	Profile profile;
	Strategy strategy;
	int customKey;
	final Map<String, Command> mapping = new HashMap<>();
	ControllerConfig(Context context) {
		prefs = context.getSharedPreferences("homecar_controller_v1", Context.MODE_PRIVATE);
		read();
	}
	void read() {
		profile = readEnum(Profile.AUTOMATIC, prefs.getString("profile", ""));
		strategy = readEnum(Strategy.DOM, prefs.getString("strategy", ""));
		customKey = prefs.getInt("output", KeyEvent.KEYCODE_ENTER);
		mapping.clear();
		for (Command command : Calibration.STEPS) {
			String token = prefs.getString("bind_" + command, null);
			if (token != null) mapping.put(token, command);
		}
	}
	static <E extends Enum<E>> E readEnum(E fallback, String text) {
		try { return Enum.valueOf(fallback.getDeclaringClass(), text); }
		catch (IllegalArgumentException e) { return fallback; }
	}
	boolean rail() {
		return profile != Profile.LEGACY && (prefs.getBoolean("rail", false) || profile == Profile.BMW);
	}
	void saveCalibration(Map<String, Command> learned) {
		var editor = prefs.edit();
		for (Command command : Calibration.STEPS) editor.remove("bind_" + command);
		learned.forEach((token, command) -> editor.putString("bind_" + command, token));
		editor.putString("profile", Profile.CUSTOM.name()).apply();
	}
}
