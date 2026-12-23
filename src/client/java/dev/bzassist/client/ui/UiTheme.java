package dev.bzassist.client.ui;

/**
 * Palette and metrics for the flip panel.
 *
 * <p>A quiet dark surface, one accent and two semantic colours (profit, loss). Depth comes from a
 * single soft shadow and a slightly raised card, never from gradients or glows. Every colour and
 * distance the UI draws with is named here.</p>
 */
public final class UiTheme {
	// Surfaces.
	public static final int BACKGROUND = 0xFF090C11;
	public static final int PANEL = 0xFF11151C;
	public static final int PANEL_INSET = 0xFF0C1016;
	public static final int CARD = 0xFF171C25;
	public static final int CARD_HOVER = 0xFF1D2431;
	public static final int BORDER = 0xFF242C39;
	public static final int BORDER_SOFT = 0xFF1B222D;
	public static final int SHADOW = 0x38000000;
	public static final int SHADOW_WIDE = 0x1F000000;

	// Text.
	public static final int TEXT = 0xFFEDF2F8;
	public static final int TEXT_SOFT = 0xFFC9D2DF;
	public static final int MUTED = 0xFF8A95A6;
	public static final int MUTED_DIM = 0xFF77839A;
	public static final int ACCENT = 0xFF6C9EFF;
	public static final int ACCENT_SOFT = 0x2E6C9EFF;
	public static final int PROFIT = 0xFF3DDC97;
	public static final int PROFIT_FLASH = 0xFF82F2C0;
	public static final int WARNING = 0xFFE3B341;
	public static final int LOSS = 0xFFFF6B6B;
	public static final int LOSS_FLASH = 0xFFFFA0A0;

	// Transient fills.
	public static final int ROW_HOVER = 0x0DFFFFFF;
	public static final int ROW_SELECTED = 0x1F6C9EFF;
	public static final int CLOSE_HOVER = 0x1AFFFFFF;
	public static final int SCROLL_TRACK = 0x0AFFFFFF;
	public static final int SCROLL_THUMB = 0x45FFFFFF;

	// Grid.
	public static final int GRID = 4;
	public static final int PADDING = 12;
	public static final int ROW_TEXT_INSET = 10;
	public static final int BORDER_WIDTH = 1;
	public static final int SCROLLBAR_WIDTH = 3;
	public static final int SCROLLBAR_MIN_THUMB = 18;

	// Panel.
	public static final int PANEL_WIDTH = 304;
	public static final int MIN_PANEL_WIDTH = 216;
	public static final int MAX_PANEL_WIDTH_PERCENT = 34;
	public static final int HEADER_HEIGHT = 46;
	public static final int DIVIDER_HEIGHT = 1;
	public static final int TAB_HEIGHT = 30;
	public static final int COLUMN_HEADER_HEIGHT = 20;
	public static final int ROW_HEIGHT = 27;
	public static final int MAX_ROWS = 12;
	public static final int MIN_ROWS = 2;
	public static final int FOOTER_GAP = 8;
	public static final int FOOTER_HEIGHT = 56;
	public static final int BOTTOM_PADDING = 8;
	public static final int SCREEN_MARGIN = 8;
	public static final int CLOSE_SIZE = 18;
	public static final int BRAND_SIZE = 20;
	public static final int COPY_BUTTON_HEIGHT = 36;

	// Radii.
	public static final int RADIUS = 8;
	public static final int ROW_RADIUS = 6;
	public static final int BAR_RADIUS = 2;

	// Type: micro label, row name, row meta, value and title.
	public static final float TEXT_SIZE_MICRO = 7.0F;
	public static final float TEXT_SIZE_META = 7.5F;
	public static final float TEXT_SIZE_BODY = 8.0F;
	public static final float TEXT_SIZE_NAME = 9.0F;
	public static final float TEXT_SIZE_TITLE = 10.5F;
	public static final float TEXT_SIZE_VALUE = 11.5F;

	// Baselines measured from the top of their block.
	public static final float ROW_NAME_BASELINE = 12.5F;
	public static final float ROW_META_BASELINE = 22.5F;
	public static final int TAB_TEXT_BASELINE = 14;

	// Hover fade.
	public static final long HOVER_FADE_MS = 120L;

	private UiTheme() {
	}

	/** Multiplies the alpha channel of {@code color} by {@code factor} (0..1). */
	public static int alpha(int color, float factor) {
		int alpha = (int) (((color >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, factor)));
		return (alpha << 24) | (color & 0x00FFFFFF);
	}
}
