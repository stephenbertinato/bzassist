package dev.bzassist.client.ui;

/**
 * Eases a displayed number toward a higher target so a profit gain visibly counts up. Decreases
 * snap, so a reset never animates backwards.
 */
public final class AnimatedNumber {
	private static final long DURATION_NANOS = 700_000_000L;

	private boolean initialized;
	private boolean animating;
	private double from;
	private double to;
	private double display;
	private long startNanos;

	/** Returns the value to draw for {@code target} at {@code nowNanos}. */
	public double update(double target, long nowNanos) {
		if (!initialized) {
			initialized = true;
			from = target;
			to = target;
			display = target;
			return display;
		}

		if (!Double.isFinite(target)) {
			target = to;
		}

		if (target < to) {
			from = target;
			to = target;
			display = target;
			animating = false;
			return display;
		}

		if (target == to) {
			advance(nowNanos);
			return display;
		}

		from = display;
		to = target;
		startNanos = nowNanos;
		animating = true;
		advance(nowNanos);
		return display;
	}

	/** Jumps straight to {@code target}, used when the ledger is reset. */
	public double snap(double target) {
		initialized = true;
		from = target;
		to = target;
		display = target;
		animating = false;
		return display;
	}

	public boolean animating() {
		return animating;
	}

	private void advance(long nowNanos) {
		if (!animating) {
			return;
		}

		double progress = (nowNanos - startNanos) / (double) DURATION_NANOS;

		if (progress >= 1.0) {
			display = to;
			animating = false;
			return;
		}

		double eased = 1.0 - Math.pow(1.0 - Math.max(0.0, progress), 3.0);
		display = from + (to - from) * eased;
	}
}
