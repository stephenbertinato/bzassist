package dev.bzassist.client.ui;

import java.util.List;

/**
 * Picks a free vertical anchor for a new popup so two numbers do not share the same space.
 *
 * <p>The step is deliberately larger than the popup's rise, so an older number can catch up to a
 * newer one without touching it. Placement depends only on the anchors of live popups, never on
 * their current frame, which keeps the same slot for the popup's whole life. The preferred side is
 * searched first, then the other side; only when both are full does it fall back to the base. Pure
 * and client-free, so the slots can be checked headlessly.</p>
 */
public final class PopupPlacement {
	/** Highest number of extra slots tried before falling back to the base anchor. */
	private static final int SLOTS = 4;

	private PopupPlacement() {
	}

	/**
	 * Returns {@code baseY}, or the nearest free slot above it (below it when there is no room
	 * above), at least {@code step} away from every live popup and inside {@code [minY, maxY]}.
	 */
	public static float place(float baseY, float step, float minY, float maxY, List<ProfitPopup> popups) {
		boolean upward = baseY - step >= minY;
		float preferred = scan(baseY, step, minY, maxY, popups, upward);

		if (!Float.isNaN(preferred)) {
			return preferred;
		}

		float opposite = scan(baseY, step, minY, maxY, popups, !upward);

		if (!Float.isNaN(opposite)) {
			return opposite;
		}

		return Math.max(minY, Math.min(maxY, baseY));
	}

	private static float scan(float baseY, float step, float minY, float maxY,
			List<ProfitPopup> popups, boolean upward) {
		for (int slot = 0; slot <= SLOTS; slot++) {
			float candidate = baseY + (upward ? -slot : slot) * step;

			if (candidate < minY || candidate > maxY) {
				continue;
			}

			boolean free = true;

			for (ProfitPopup popup : popups) {
				if (Math.abs(popup.y() - candidate) < step - 0.5F) {
					free = false;
					break;
				}
			}

			if (free) {
				return candidate;
			}
		}

		return Float.NaN;
	}
}
