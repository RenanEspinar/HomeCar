package me.aap.fermata.addon.web.input;

import java.util.HashMap;
import java.util.Map;

import static me.aap.fermata.addon.web.input.InputPolicy.Command;

/** Own a whole key gesture. Navigation may repeat. Activation needs a matching short release. */
final class PressTracker {
	private static final class Press {
		final long down;
		final Command command;
		long last;
		boolean repeated;
		Press(long down, long last, Command command) {
			this.down = down;
			this.last = last;
			this.command = command;
		}
	}
	private final Map<Long, Press> active = new HashMap<>();
	private long activationDown = Long.MIN_VALUE;
	private int activationDevice;

	boolean step(int device, int code, long down, long now, boolean release, int repeats,
			boolean cancelled, int longPressMs, Command command) {
		long id = ((long) device << 32) | (code & 0xffffffffL);
		Press p = active.get(id);
		boolean single = command == Command.CONFIRM || command == Command.BACK;
		if (cancelled) {
			if (p != null && p.down == down) active.remove(id);
			return false;
		}
		if (release) {
			if (p == null || p.down != down) return false;
			active.remove(id);
			if (!single || p.command != command || p.repeated
					|| now - down >= longPressMs) return false;
			// Aliases from the same device/gesture sometimes share a downTime.
			if (activationDevice == device && activationDown == down) return false;
			activationDevice = device;
			activationDown = down;
			return true;
		}
		if (repeats == 0) {
			if (p != null && p.down == down) return false;
			active.put(id, new Press(down, now, command));
			return !single;
		}
		if (p == null || p.down != down) return false;
		p.repeated = true;
		if (single || now - p.last < 100) return false;
		p.last = now;
		return true;
	}

	void reset() {
		active.clear();
	}
}
