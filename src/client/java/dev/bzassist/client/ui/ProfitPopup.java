package dev.bzassist.client.ui;

import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;

/**
 * One floating gain, its one-second life and the numbers that drive its animation.
 *
 * <p>Minimal by design: a small number fades in just above the cursor, rises a couple of dozen
 * pixels and fades out. One small size is used for every gain; the colour carries the magnitude.
 * There is no ring, shake or overshoot. Kept free of client classes so the timing can be checked
 * without a running game; {@link ProfitPopupOverlay} draws it.</p>
 */
public final class ProfitPopup {
	/** How long a popup stays on screen. */
	public static final long LIFETIME_NANOS = 1_000_000_000L;
	/** Claims of one Click All Coins click arrive together; they share one number. */
	public static final long MERGE_NANOS = 200_000_000L;

	/** Baseline margin kept when the number starts near the top edge. */
	public static final float TOP_MARGIN = 12.0F;
	/** Upward travel: enough to feel alive, short enough to stay out of the way. Public so stack
	 * spacing can be derived from it instead of duplicating the number. */
	public static final float RISE = 26.0F;
	/** The number fades in over this fraction of its life and settles into place from 2.5 px below. */
	private static final float ENTER = 0.09F;
	private static final float ENTER_OFFSET = 2.5F;
	private static final float FADE_OUT = 0.62F;
	/** One small size for every gain; colour carries the magnitude, not size. */
	public static final float SIZE = 12.0F;
	/** Log scale for colour: gains below ~316 coins stay white; a million coins is full green. */
	private static final double LOG_FLOOR = 2.5;
	private static final double LOG_CEILING = 6.0;
	private static final int SMALL_COLOR = 0xFFF2F6FA;
	private static final int LARGE_COLOR = 0xFF7EE787;
	private static final int LOSS_COLOR = 0xFFFF7B72;

	private final long startNanos;
	private final float x;
	private final float y;
	private double amount;

	public ProfitPopup(double amount, float x, float y, long startNanos) {
		this.amount = amount;
		this.x = x;
		this.y = y;
		this.startNanos = startNanos;
	}

	public double amount() {
		return amount;
	}

	public float x() {
		return x;
	}

	public float y() {
		return y;
	}

	public long startNanos() {
		return startNanos;
	}

	/** Adds another claim made by the same click. */
	public void merge(double gain) {
		if (Double.isFinite(gain)) {
			amount += gain;
		}
	}

	public boolean expired(long nowNanos) {
		return nowNanos - startNanos >= LIFETIME_NANOS;
	}

	/** 0 at spawn, 1 when the popup is gone. */
	public float progress(long nowNanos) {
		return Math.max(0.0F, Math.min(1.0F, (nowNanos - startNanos) / (float) LIFETIME_NANOS));
	}

	/** Distance travelled upward, easing out so the number leaves fast and settles. */
	public float rise(long nowNanos) {
		float progress = progress(nowNanos);
		float remaining = 1.0F - progress;
		return RISE * (1.0F - remaining * remaining * remaining);
	}

	/** Pixels still to travel down into place at spawn; 0 once the entrance is over. */
	public float entryOffset(long nowNanos) {
		float progress = progress(nowNanos);

		if (progress >= ENTER) {
			return 0.0F;
		}

		return ENTER_OFFSET * (1.0F - smoothstep(progress / ENTER));
	}

	/** Fades in quickly, holds, then fades out over the last part of its life. */
	public float alpha(long nowNanos) {
		float progress = progress(nowNanos);

		if (progress < ENTER) {
			return smoothstep(progress / ENTER);
		}

		if (progress <= FADE_OUT) {
			return 1.0F;
		}

		return 1.0F - smoothstep((progress - FADE_OUT) / (1.0F - FADE_OUT));
	}

	public String label() {
		return labelFor(amount);
	}

	/** 0..1 on a log scale from a few hundred coins to a million. */
	public static float weight(double amount) {
		double magnitude = Math.abs(amount);

		if (!(magnitude > 1.0)) {
			return 0.0F;
		}

		double scale = (Math.log10(magnitude) - LOG_FLOOR) / (LOG_CEILING - LOG_FLOOR);
		return (float) Math.max(0.0, Math.min(1.0, scale));
	}

	/** White for a small gain, green for a big one, red for any loss. */
	public static int colorFor(double amount, float alpha) {
		float weight = weight(amount);
		// Hold white longer so only numbers that are actually large turn green; a loss is always red.
		float turn = amount < 0.0 ? 1.0F
				: (float) Math.max(0.0, Math.min(1.0, (weight - 0.25F) / 0.75F));
		int target = amount < 0.0 ? LOSS_COLOR : LARGE_COLOR;
		int red = blend((SMALL_COLOR >> 16) & 0xFF, (target >> 16) & 0xFF, turn);
		int green = blend((SMALL_COLOR >> 8) & 0xFF, (target >> 8) & 0xFF, turn);
		int blue = blend(SMALL_COLOR & 0xFF, target & 0xFF, turn);
		int channelAlpha = (int) Math.round(255.0 * Math.max(0.0F, Math.min(1.0F, alpha)));
		return (channelAlpha << 24) | (red << 16) | (green << 8) | blue;
	}

	/** {@code 2300000} to {@code "+2.3m"}. */
	public static String labelFor(double amount) {
		String size = Coins.compact(Math.abs(amount)).toLowerCase(Locale.ROOT);
		return (amount < 0.0 ? "-" : "+") + size;
	}

	private static int blend(int from, int to, float amount) {
		return Math.round(from + (to - from) * amount);
	}

	private static float smoothstep(float t) {
		float clamped = Math.max(0.0F, Math.min(1.0F, t));
		return clamped * clamped * (3.0F - 2.0F * clamped);
	}
}
