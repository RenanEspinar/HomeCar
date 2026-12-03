package me.aap.fermata.addon.web.input;

/** Retain fractional detents only within a continuous stream from one device/source/axis. */
final class Detents {
	private int device, source, axis;
	private long time;
	private float remainder;
	int steps(int device, int source, int axis, float delta, long now) {
		if (device != this.device || source != this.source || axis != this.axis || now - time > 350)
			remainder = 0;
		this.device = device;
		this.source = source;
		this.axis = axis;
		time = now;
		if (!Float.isFinite(delta)) return 0;
		remainder += Math.max(-8f, Math.min(8f, delta));
		int count = (int) remainder;
		remainder -= count;
		return count;
	}
	void reset() { remainder = 0; }
}
