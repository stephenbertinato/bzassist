package dev.bzassist.client.ui;

/**
 * Pure rectangle maths for the flip panel. Nothing here touches the game or the font.
 *
 * <p>The panel keeps a fixed header, tab strip, column header and footer, and fits as many 27-pixel
 * rows between them as the screen height allows. A 1080p window at GUI scale 2 shows twelve; a
 * 720p window at GUI scale 2 still shows six. Very short windows fall back to two rows rather than
 * pushing the footer off the screen.</p>
 */
public final class UiLayout {
	/** Everything except the rows: border, header, divider, tabs, column header, gaps and footer. */
	public static final int FIXED_HEIGHT = UiTheme.BORDER_WIDTH * 2
			+ UiTheme.HEADER_HEIGHT
			+ UiTheme.DIVIDER_HEIGHT
			+ UiTheme.TAB_HEIGHT
			+ UiTheme.COLUMN_HEADER_HEIGHT
			+ UiTheme.FOOTER_GAP
			+ UiTheme.FOOTER_HEIGHT
			+ UiTheme.BOTTOM_PADDING;

	public record Rect(int x, int y, int width, int height) {
		public int right() {
			return x + width;
		}

		public int bottom() {
			return y + height;
		}

		public boolean contains(double px, double py) {
			return px >= x && py >= y && px < right() && py < bottom();
		}

		public Rect inset(int dx, int dy) {
			return new Rect(x + dx, y + dy, Math.max(0, width - dx * 2), Math.max(0, height - dy * 2));
		}
	}

	private UiLayout() {
	}

	public static int panelWidth(int screenWidth) {
		int preferred = Math.max(UiTheme.MIN_PANEL_WIDTH,
				screenWidth * UiTheme.MAX_PANEL_WIDTH_PERCENT / 100);
		return Math.min(UiTheme.PANEL_WIDTH, preferred);
	}

	/** Rows that fit between the fixed blocks, at least two and at most twelve. */
	public static int rowCount(int screenHeight) {
		int available = screenHeight - UiTheme.SCREEN_MARGIN * 2 - FIXED_HEIGHT;
		return Math.max(UiTheme.MIN_ROWS,
				Math.min(UiTheme.MAX_ROWS, available / UiTheme.ROW_HEIGHT));
	}

	public static int panelHeight(int rows) {
		return FIXED_HEIGHT + rows * UiTheme.ROW_HEIGHT;
	}

	/** Keeps the whole panel on screen. */
	public static Rect clamp(Rect panel, int screenWidth, int screenHeight) {
		int x = Math.max(UiTheme.SCREEN_MARGIN,
				Math.min(panel.x(), screenWidth - panel.width() - UiTheme.SCREEN_MARGIN));
		int y = Math.max(UiTheme.SCREEN_MARGIN,
				Math.min(panel.y(), screenHeight - panel.height() - UiTheme.SCREEN_MARGIN));
		return new Rect(x, y, panel.width(), panel.height());
	}

	public static Rect panel(int screenWidth, int screenHeight, int x, int y) {
		return clamp(new Rect(x, y, panelWidth(screenWidth), panelHeight(rowCount(screenHeight))),
				screenWidth, screenHeight);
	}

	/** The panel inside its one-pixel border. */
	public static Rect inner(Rect panel) {
		return panel.inset(UiTheme.BORDER_WIDTH, UiTheme.BORDER_WIDTH);
	}

	/** Header block; the whole strip is the drag handle. */
	public static Rect titleBar(Rect panel) {
		Rect inner = inner(panel);
		return new Rect(inner.x(), inner.y(), inner.width(), UiTheme.HEADER_HEIGHT);
	}

	public static Rect brandTile(Rect panel) {
		UiLayout.Rect title = titleBar(panel);
		return new Rect(content(panel).x(), title.y() + (title.height() - UiTheme.BRAND_SIZE) / 2,
				UiTheme.BRAND_SIZE, UiTheme.BRAND_SIZE);
	}

	public static Rect closeButton(Rect panel) {
		Rect title = titleBar(panel);
		return new Rect(content(panel).right() - UiTheme.CLOSE_SIZE,
				title.y() + (title.height() - UiTheme.CLOSE_SIZE) / 2,
				UiTheme.CLOSE_SIZE, UiTheme.CLOSE_SIZE);
	}

	/** Horizontal content column, inset by the panel padding. */
	public static Rect content(Rect panel) {
		Rect inner = inner(panel);
		return new Rect(inner.x() + UiTheme.PADDING, inner.y(),
				Math.max(0, inner.width() - UiTheme.PADDING * 2), inner.height());
	}

	public static Rect divider(Rect panel) {
		Rect content = content(panel);
		return new Rect(content.x(), titleBar(panel).bottom(), content.width(), UiTheme.DIVIDER_HEIGHT);
	}

	/** Bazaar/Forge/NPC/Craft/Shop tab strip, directly below the header divider. */
	public static Rect tabBar(Rect panel) {
		Rect content = content(panel);
		return new Rect(content.x(), divider(panel).bottom(), content.width, UiTheme.TAB_HEIGHT);
	}

	/** The inset track the five segments sit in. */
	public static Rect tabTrack(Rect panel) {
		Rect bar = tabBar(panel);
		return new Rect(bar.x(), bar.y() + 3, bar.width(), bar.height - 6);
	}

	public static Rect tab(Rect panel, int index) {
		Rect track = tabTrack(panel);
		int count = PanelTab.values().length;
		int usable = track.width() - 4;
		int width = usable / count;
		int x = track.x() + 2 + index * width;
		int right = index == count - 1 ? track.x() + 2 + usable : x + width;
		return new Rect(x, track.y() + 2, Math.max(0, right - x), track.height() - 4);
	}

	/** The tab under the pointer, or {@code null}. The whole strip is clickable, not just the pills. */
	public static PanelTab tabAt(Rect panel, double mouseX, double mouseY) {
		Rect bar = tabBar(panel);

		if (!bar.contains(mouseX, mouseY)) {
			return null;
		}

		Rect track = tabTrack(panel);
		PanelTab[] tabs = PanelTab.values();
		double width = (track.width() - 4) / (double) tabs.length;
		int index = (int) ((mouseX - track.x() - 2) / Math.max(1.0, width));
		return tabs[Math.max(0, Math.min(tabs.length - 1, index))];
	}

	/** Column labels, between the tab strip and the first row. */
	public static Rect columnHeader(Rect panel) {
		Rect content = content(panel);
		return new Rect(content.x(), tabBar(panel).bottom(), content.width,
				UiTheme.COLUMN_HEADER_HEIGHT);
	}

	/** The scrollable viewport, from the column header down to the footer gap. */
	public static Rect list(Rect panel) {
		Rect header = columnHeader(panel);
		Rect footer = footer(panel);
		int height = Math.max(0, footer.y() - UiTheme.FOOTER_GAP - header.bottom());
		return new Rect(header.x(), header.bottom(), header.width, height);
	}

	/** Rounded card at the bottom with realized and pending profit. */
	public static Rect footer(Rect panel) {
		Rect content = content(panel);
		return new Rect(content.x(), panel.bottom() - UiTheme.BOTTOM_PADDING - UiTheme.FOOTER_HEIGHT,
				content.width, UiTheme.FOOTER_HEIGHT);
	}

	public static Rect footerHalf(Rect panel, int index) {
		Rect footer = footer(panel);
		int width = footer.width() / 2;
		return new Rect(footer.x() + index * width, footer.y(), width, footer.height());
	}

	/** The forge and craft tabs' full-width copy action inside the footer card. */
	public static Rect copyButton(Rect panel) {
		Rect footer = footer(panel);
		return new Rect(footer.x() + 8, footer.y() + 10, footer.width() - 16,
				UiTheme.COPY_BUTTON_HEIGHT);
	}

	public static Rect row(Rect list, int index) {
		return new Rect(list.x(), list.y() + index * UiTheme.ROW_HEIGHT, list.width,
				UiTheme.ROW_HEIGHT);
	}

	/** Named rows are narrowed so the scroll thumb never sits on text. */
	public static int rowWidth(Rect list) {
		return list.width() - UiTheme.SCROLLBAR_WIDTH - UiTheme.GRID;
	}

	/** Left edge shared by the column header and every row name. */
	public static float rowTextLeft(Rect list) {
		return list.x() + UiTheme.ROW_TEXT_INSET;
	}

	/** Right edge shared by the column header and every row value. */
	public static float rowTextRight(Rect list) {
		return list.x() + rowWidth(list) - UiTheme.ROW_TEXT_INSET;
	}

	public static Rect scrollTrack(Rect list) {
		int x = list.x() + rowWidth(list) + UiTheme.GRID;
		return new Rect(x, list.y() + 2, UiTheme.SCROLLBAR_WIDTH, Math.max(0, list.height() - 4));
	}

	public static Rect scrollThumb(Rect list, int first, int visible, int total) {
		Rect track = scrollTrack(list);
		int height = total <= visible ? track.height()
				: Math.max(UiTheme.SCROLLBAR_MIN_THUMB, track.height() * visible / total);
		height = Math.min(height, track.height());
		int travel = track.height() - height;
		int offset = total <= visible ? 0 : travel * first / Math.max(1, total - visible);
		return new Rect(track.x(), track.y() + offset, track.width(), height);
	}

	public static int visibleRows(Rect list) {
		return Math.max(1, list.height() / UiTheme.ROW_HEIGHT);
	}

	public static int maxFirst(Rect list, int total) {
		return Math.max(0, total - visibleRows(list));
	}

	/** Row index under the pointer, or -1. */
	public static int rowAt(Rect list, int first, int total, double mouseX, double mouseY) {
		if (!list.contains(mouseX, mouseY)) {
			return -1;
		}

		int index = first + (int) ((mouseY - list.y()) / UiTheme.ROW_HEIGHT);
		return index >= 0 && index < total ? index : -1;
	}
}
