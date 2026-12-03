package me.aap.fermata.addon.web.input;

import android.content.Context;
import me.aap.fermata.addon.web.R;
import java.util.LinkedHashMap;
import java.util.Map;
import static me.aap.fermata.addon.web.input.InputPolicy.Command;

/** One process, main thread only. The phone and projected surface share no Activity references. */
final class Calibration {
	static final Command[] STEPS = { Command.NEXT, Command.PREVIOUS, Command.LEFT,
			Command.RIGHT, Command.CONFIRM, Command.BACK };
	final Map<String, Command> learned = new LinkedHashMap<>();
	int step;
	boolean moved, confirmed;
	int feedback;
	boolean testing() { return step == STEPS.length; }
	boolean learn(String token) {
		if (testing()) return false;
		if (learned.containsKey(token)) {
			feedback = R.string.controller_duplicate;
			return false;
		}
		learned.put(token, STEPS[step++]);
		feedback = R.string.controller_received;
		return true;
	}
	String prompt(Context context) {
		String instruction;
		if (testing()) {
			instruction = context.getString(!moved ? R.string.controller_test_move :
					confirmed ? R.string.controller_test_pass : R.string.controller_test_select);
		} else {
			instruction = (step+1) + "/6  " + context.getResources().getStringArray(R.array.controller_steps)[step];
		}
		return feedback == 0 ? instruction : instruction + "\n" + context.getString(feedback);
	}
}
