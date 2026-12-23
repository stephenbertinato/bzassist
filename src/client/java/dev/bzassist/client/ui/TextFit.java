package dev.bzassist.client.ui;

import dev.bzassist.client.font.FontRenderer;

/** Cuts a string with an ellipsis when it would run past its column. */
final class TextFit {
	private static Boolean ellipsisSupported;

	private TextFit() {
	}

	static String fit(String text, float size, float maxWidth) {
		if (text == null || maxWidth <= 0.0F) {
			return "";
		}

		if (FontRenderer.measure(text, size) <= maxWidth) {
			return text;
		}

		String ellipsis = ellipsis();
		float budget = maxWidth - FontRenderer.measure(ellipsis, size);
		int end = text.length();

		while (end > 0 && FontRenderer.measure(text.substring(0, end), size) > budget) {
			end--;
		}

		return text.substring(0, end).stripTrailing() + ellipsis;
	}

	/** The bundled font may not carry U+2026; fall back to three dots rather than a blank gap. */
	private static String ellipsis() {
		if (ellipsisSupported == null) {
			ellipsisSupported = FontRenderer.measure("…", UiTheme.TEXT_SIZE_NAME) > 0.0F;
		}

		return ellipsisSupported ? "…" : "...";
	}
}