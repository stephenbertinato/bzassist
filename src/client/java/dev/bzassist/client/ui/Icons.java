package dev.bzassist.client.ui;

import dev.bzassist.client.font.FontRenderer;
import dev.bzassist.client.font.Fonts;
import dev.bzassist.client.font.TtfFont;

import net.minecraft.client.Minecraft;

/**
 * The real Lucide icon set, drawn from the official {@code lucide-static} icon font.
 *
 * <p>Codepoints come from {@code lucide-static@1.79.0/font/codepoints.json}; the font itself is
 * bundled at {@code assets/bzassist/fonts/lucide.ttf} with its ISC licence next to it. Drawing goes
 * through the same FreeType path as the UI text, so an icon is rasterised at the exact device-pixel
 * size it is shown at — no bitmap scaled up, no hand-drawn approximation.</p>
 */
public final class Icons {
	public static final int CHART_NO_AXES_COLUMN = 0xE068;
	public static final int BOX = 0xE061;
	public static final int CHEVRON_UP = 0xE070;
	public static final int CLOCK = 0xE087;
	public static final int TRENDING_UP = 0xE191;
	public static final int X = 0xE1B2;

	private Icons() {
	}

	/**
	 * Draws {@code codepoint} centred in a {@code size × size} box whose top-left is {@code (x, y)}.
	 * The glyph's real bitmap metrics decide the offset, so icons sit optically centred even though
	 * their stroke bounds are not the full 24-unit Lucide grid.
	 */
	public static void draw(FontRenderer.Batch batch, int codepoint, float x, float y, float size,
			int color) {
		TtfFont font = Fonts.lucide();

		if (font == null || size <= 0.0F) {
			return;
		}

		int guiScale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
		TtfFont.Glyph glyph = font.atSize(Math.max(4, Math.round(size * guiScale))).glyph(codepoint);

		if (glyph == null) {
			return;
		}

		float toGui = 1.0F / guiScale;
		float width = glyph.width() * toGui;
		float height = glyph.height() * toGui;
		float baseline = y + size / 2.0F + glyph.top() * toGui - height / 2.0F;
		float penX = x + (size - width) / 2.0F - glyph.left() * toGui;

		batch.draw(Character.toString(codepoint), penX, baseline, size, color, 0.0F);
	}
}
