package me.aap.fermata.addon.web.input;

import android.view.KeyEvent;
import static android.view.KeyEvent.*;

import java.util.Map;

/** No Android services or views. Constants are the public Android event ABI. */
final class InputPolicy {
	enum Profile { AUTOMATIC, BMW, MERCEDES, ROTARY, DPAD, CUSTOM, LEGACY }
	enum Strategy { DOM, NATIVE, CENTER, ENTER, SPACE, POINTER, CUSTOM_KEY }
	enum Command { NEXT, PREVIOUS, LEFT, RIGHT, UP, DOWN, CONFIRM, BACK, HOST, PASS }

	static boolean learnable(int code) {
		return switch (code) {
			case KEYCODE_DPAD_CENTER, KEYCODE_ENTER, KEYCODE_NUMPAD_ENTER, KEYCODE_SPACE,
					KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN,
					KEYCODE_TAB, KEYCODE_BACK, KEYCODE_NAVIGATE_NEXT, KEYCODE_NAVIGATE_PREVIOUS,
					KEYCODE_NAVIGATE_IN, KEYCODE_NAVIGATE_OUT -> true;
			default -> (code >= KEYCODE_BUTTON_A && code <= KEYCODE_BUTTON_MODE)
					|| (code >= KEYCODE_BUTTON_1 && code <= KEYCODE_BUTTON_16);
		};
	}

	static String keyToken(int code, boolean shift) {
		return "k" + code + (code == KEYCODE_TAB && shift ? "s" : "");
	}

	static Command key(Profile profile, Map<String, Command> mapping, int code, boolean shift) {
		if (profile == Profile.LEGACY) return Command.PASS;
		if (profile == Profile.CUSTOM) {
			Command mapped = mapping.get(keyToken(code, shift));
			if (mapped != null) return mapped;
		}
		return switch (code) {
			case KEYCODE_TAB -> shift ? Command.PREVIOUS : Command.NEXT;
			case KEYCODE_NAVIGATE_NEXT -> Command.NEXT;
			case KEYCODE_NAVIGATE_PREVIOUS -> Command.PREVIOUS;
			case KEYCODE_NAVIGATE_IN, KEYCODE_NAVIGATE_OUT -> Command.HOST;
			case KEYCODE_DPAD_CENTER, KEYCODE_ENTER, KEYCODE_NUMPAD_ENTER, KEYCODE_SPACE -> Command.CONFIRM;
			case KEYCODE_BACK -> Command.BACK;
			case KEYCODE_DPAD_UP -> profile == Profile.BMW ? Command.HOST :
					profile == Profile.MERCEDES ? Command.PREVIOUS : Command.UP;
			case KEYCODE_DPAD_DOWN -> profile == Profile.BMW ? Command.HOST :
					profile == Profile.MERCEDES ? Command.NEXT : Command.DOWN;
			case KEYCODE_DPAD_LEFT -> profile == Profile.BMW ? Command.HOST : Command.LEFT;
			case KEYCODE_DPAD_RIGHT -> profile == Profile.BMW ? Command.HOST : Command.RIGHT;
			default -> Command.PASS;
		};
	}

	static boolean wheel(Profile profile, boolean rotary, boolean mouse) {
		if (profile == Profile.LEGACY || profile == Profile.DPAD) return false;
		return rotary || (mouse && (profile == Profile.AUTOMATIC || profile == Profile.ROTARY || profile == Profile.CUSTOM));
	}

	static int outputKey(Strategy strategy, int received, int custom) {
		return switch (strategy) {
			case NATIVE -> received;
			case CENTER -> KeyEvent.KEYCODE_DPAD_CENTER;
			case ENTER -> KeyEvent.KEYCODE_ENTER;
			case SPACE -> KeyEvent.KEYCODE_SPACE;
			case CUSTOM_KEY -> custom;
			default -> 0;
		};
	}
}
