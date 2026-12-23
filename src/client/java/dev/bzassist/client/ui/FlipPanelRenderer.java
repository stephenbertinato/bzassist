package dev.bzassist.client.ui;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.ProfitTracker;
import dev.bzassist.client.font.FontRenderer;
import dev.bzassist.client.font.Fonts;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Paints the whole flip panel. The overlay and the standalone screen both call this. */
public final class FlipPanelRenderer {
	private static final String TITLE = "BzAssist";
	private static final String BAZAAR_SUBTITLE = "Live bazaar flips";
	private static final String FORGE_SUBTITLE = "Forge profit per hour";
	private static final String NPC_SUBTITLE = "Bazaar to NPC";
	private static final String CRAFT_SUBTITLE = "Craft, then sell";
	private static final String SHOP_SUBTITLE = "NPC shop to bazaar";
	private static final String COLUMN_ITEM = "ITEM";
	private static final String COLUMN_PROFIT_PER_CYCLE = "PROFIT / CYCLE";
	private static final String COLUMN_PROFIT_PER_HOUR = "PROFIT / H";
	private static final String TOTAL_LABEL = "TOTAL";
	private static final String PENDING_LABEL = "PENDING";
	private static final String COPY_LIST = "Copy shopping list";
	private static final String LOADING = "Loading live prices";
	private static final String LOADING_HINT = "The book refreshes every 20 seconds";
	private static final String EMPTY = "Nothing worth flipping";
	private static final String EMPTY_HINT = "Margins are too thin at these prices";
	private static final String ERROR = "Could not load flips";
	private static final String ERROR_HINT = "Run /bzassist refresh to retry";

	private static final int BRAND_ICON = 12;
	private static final int BRAND_ICON_INSET = 4;
	private static final int CLOSE_ICON = 9;
	private static final int CLOSE_ICON_INSET = 4;
	private static final int COLUMN_BASELINE = 13;
	private static final int COLUMN_TRACKING = 1;
	private static final int STAT_ICON = 11;
	private static final int STAT_ICON_INSET = 12;
	// Balanced inside the 56 px footer card: 13 px above the icon, 14 px below the value.
	private static final int STAT_ICON_TOP = 13;
	private static final int STAT_LABEL_X = 28;
	private static final int STAT_LABEL_BASELINE = 23;
	private static final int STAT_VALUE_BASELINE = 42;
	private static final int COPY_ICON = 12;
	private static final int COPY_GAP = 6;
	private static final int STATUS_ICON = 20;
	private static final float STATUS_COMPACT_HEIGHT = 96.0F;

	private static final AnimatedNumber TOTAL_ANIMATION = new AnimatedNumber();
	private static final AnimatedNumber PENDING_ANIMATION = new AnimatedNumber();
	private static long lastResetGeneration;

	private FlipPanelRenderer() {
	}

	public static void render(GuiGraphicsExtractor graphics, FontRenderer.Batch batch, UiLayout.Rect panel,
			PanelTab tab, FlipSource.Snapshot snapshot, FlipListWidget list, int mouseX, int mouseY,
			long nowNanos, boolean showClose) {
		UiLayout.Rect close = UiLayout.closeButton(panel);
		boolean closeHover = showClose && close.contains(mouseX, mouseY);

		drawShadow(graphics, panel);

		// One border pass, then the panel surface inside it: rounded at both radii.
		RoundedRenderer.fill(graphics, panel.x(), panel.y(), panel.width(), panel.height(),
				UiTheme.RADIUS, UiTheme.BORDER);
		RoundedRenderer.fill(graphics, panel.x() + UiTheme.BORDER_WIDTH,
				panel.y() + UiTheme.BORDER_WIDTH,
				panel.width() - UiTheme.BORDER_WIDTH * 2,
				panel.height() - UiTheme.BORDER_WIDTH * 2,
				UiTheme.RADIUS - UiTheme.BORDER_WIDTH, UiTheme.PANEL);

		FontRenderer.Batch icons = FontRenderer.batch(Fonts.lucide());
		batch.reset();
		drawHeader(graphics, batch, icons, panel, close, showClose, closeHover, tab);
		drawTabs(graphics, batch, panel, tab, mouseX, mouseY);
		drawColumns(graphics, batch, panel, tab);
		drawBody(graphics, batch, icons, panel, snapshot, list, mouseX, mouseY, nowNanos);
		drawFooter(graphics, batch, icons, panel, tab, list, mouseX, mouseY, nowNanos);
		// Drawn after the footer so a material card can float over the panel edge.
		list.renderMaterialTooltip(graphics, batch, UiLayout.list(panel), mouseX, mouseY);
		icons.submit(graphics);
		batch.submit(graphics);
	}

	/** Two layered rounded rects, cheap enough for every frame and soft enough to lift the panel. */
	private static void drawShadow(GuiGraphicsExtractor graphics, UiLayout.Rect panel) {
		RoundedRenderer.fill(graphics, panel.x() - 3, panel.y() + 3, panel.width() + 6,
				panel.height() + 6, UiTheme.RADIUS + 3, UiTheme.SHADOW_WIDE);
		RoundedRenderer.fill(graphics, panel.x() - 1, panel.y() + 2, panel.width() + 2,
				panel.height() + 2, UiTheme.RADIUS + 1, UiTheme.SHADOW);
	}

	private static void drawHeader(GuiGraphicsExtractor graphics, FontRenderer.Batch batch,
			FontRenderer.Batch icons, UiLayout.Rect panel, UiLayout.Rect close, boolean showClose,
			boolean closeHover, PanelTab tab) {
		UiLayout.Rect content = UiLayout.content(panel);
		UiLayout.Rect title = UiLayout.titleBar(panel);
		UiLayout.Rect brand = UiLayout.brandTile(panel);

		RoundedRenderer.fill(graphics, brand.x(), brand.y(), brand.width(), brand.height(),
				UiTheme.ROW_RADIUS, UiTheme.ACCENT_SOFT);
		Icons.draw(icons, Icons.CHART_NO_AXES_COLUMN, brand.x() + BRAND_ICON_INSET,
				brand.y() + BRAND_ICON_INSET, BRAND_ICON, UiTheme.ACCENT);

		float textX = content.x() + UiTheme.BRAND_SIZE + 8;
		batch.draw(TITLE, textX, title.y() + 22, UiTheme.TEXT_SIZE_TITLE, UiTheme.TEXT, 0.2F);
		batch.draw(subtitle(tab), textX, title.y() + 34, UiTheme.TEXT_SIZE_META, UiTheme.MUTED, 0.0F);

		if (showClose) {
			if (closeHover) {
				RoundedRenderer.fill(graphics, close.x(), close.y(), close.width(), close.height(),
						UiTheme.ROW_RADIUS, UiTheme.CLOSE_HOVER);
			}

			Icons.draw(icons, Icons.X, close.x() + CLOSE_ICON_INSET, close.y() + CLOSE_ICON_INSET,
					CLOSE_ICON, closeHover ? UiTheme.TEXT : UiTheme.MUTED);
		}

		UiLayout.Rect divider = UiLayout.divider(panel);
		graphics.fill(divider.x(), divider.y(), divider.right(), divider.bottom(),
				UiTheme.BORDER_SOFT);
	}

	private static String subtitle(PanelTab tab) {
		return switch (tab) {
			case FORGE -> FORGE_SUBTITLE;
			case NPC -> NPC_SUBTITLE;
			case CRAFT -> CRAFT_SUBTITLE;
			case SHOP -> SHOP_SUBTITLE;
			default -> BAZAAR_SUBTITLE;
		};
	}

	private static void drawTabs(GuiGraphicsExtractor graphics, FontRenderer.Batch batch,
			UiLayout.Rect panel, PanelTab active, int mouseX, int mouseY) {
		UiLayout.Rect track = UiLayout.tabTrack(panel);
		RoundedRenderer.fill(graphics, track.x(), track.y(), track.width(), track.height(),
				UiTheme.RADIUS - 1, UiTheme.PANEL_INSET);

		for (PanelTab tab : PanelTab.values()) {
			UiLayout.Rect segment = UiLayout.tab(panel, tab.ordinal());
			boolean selected = tab == active;
			boolean hovered = !selected && segment.contains(mouseX, mouseY);

			if (selected) {
				RoundedRenderer.fill(graphics, segment.x(), segment.y(), segment.width(),
						segment.height(), UiTheme.ROW_RADIUS, UiTheme.CARD_HOVER);
			} else if (hovered) {
				RoundedRenderer.fill(graphics, segment.x(), segment.y(), segment.width(),
						segment.height(), UiTheme.ROW_RADIUS, UiTheme.ROW_HOVER);
			}

			float width = FontRenderer.measure(tab.label(), UiTheme.TEXT_SIZE_BODY);
			batch.draw(tab.label(), segment.x() + (segment.width() - width) / 2.0F,
					segment.y() + UiTheme.TAB_TEXT_BASELINE, UiTheme.TEXT_SIZE_BODY,
					selected ? UiTheme.TEXT : hovered ? UiTheme.TEXT_SOFT : UiTheme.MUTED, 0.0F);
		}
	}

	private static void drawColumns(GuiGraphicsExtractor graphics, FontRenderer.Batch batch,
			UiLayout.Rect panel, PanelTab tab) {
		UiLayout.Rect header = UiLayout.columnHeader(panel);
		UiLayout.Rect list = UiLayout.list(panel);
		String profitLabel = tab == PanelTab.BAZAAR ? COLUMN_PROFIT_PER_CYCLE
				: COLUMN_PROFIT_PER_HOUR;
		float baseline = header.y() + COLUMN_BASELINE;
		float left = UiLayout.rowTextLeft(list);
		float profitRight = UiLayout.rowTextRight(list);

		batch.draw(COLUMN_ITEM, left, baseline, UiTheme.TEXT_SIZE_MICRO, UiTheme.MUTED,
				COLUMN_TRACKING);
		batch.draw(profitLabel, profitRight - FontRenderer.measure(profitLabel,
				UiTheme.TEXT_SIZE_MICRO, COLUMN_TRACKING), baseline, UiTheme.TEXT_SIZE_MICRO,
				UiTheme.MUTED, COLUMN_TRACKING);

		graphics.fill(list.x(), header.bottom() - 1, header.right(), header.bottom(),
				UiTheme.alpha(UiTheme.BORDER, 0.8F));
	}

	private static void drawBody(GuiGraphicsExtractor graphics, FontRenderer.Batch batch,
			FontRenderer.Batch icons, UiLayout.Rect panel, FlipSource.Snapshot snapshot,
			FlipListWidget list, int mouseX, int mouseY, long nowNanos) {
		UiLayout.Rect area = UiLayout.list(panel);

		if (snapshot.status() == FlipSource.Status.READY) {
			list.render(graphics, batch, area, mouseX, mouseY, nowNanos);
			return;
		}

		list.clearTooltip();
		String title;
		String hint;
		int icon;
		int color;
		boolean pulse = false;

		switch (snapshot.status()) {
			case LOADING -> {
				title = LOADING;
				hint = LOADING_HINT;
				icon = Icons.CLOCK;
				color = UiTheme.ACCENT;
				pulse = true;
			}
			case EMPTY -> {
				title = EMPTY;
				hint = EMPTY_HINT;
				icon = Icons.BOX;
				color = UiTheme.MUTED;
			}
			case ERROR -> {
				title = snapshot.message().isEmpty() ? ERROR : snapshot.message();
				hint = ERROR_HINT;
				icon = Icons.X;
				color = UiTheme.LOSS;
			}
			default -> {
				return;
			}
		}

		float centerX = area.x() + area.width() / 2.0F;
		float centerY = area.y() + area.height() / 2.0F;
		float alpha = pulse
				? 0.6F + 0.4F * (0.5F + 0.5F * (float) Math.sin(nowNanos / 3.6E8))
				: 1.0F;

		// The two-row list is only 54 px tall: shrink the block and pull it fully inside it.
		boolean compact = area.height() < STATUS_COMPACT_HEIGHT;
		float iconSize = compact ? 16.0F : STATUS_ICON;
		float iconTop = centerY - (compact ? 20.0F : 26.0F);
		float titleBaseline = iconTop + iconSize + (compact ? 10.0F : 14.0F);
		float hintBaseline = iconTop + iconSize + (compact ? 22.0F : 30.0F);

		Icons.draw(icons, icon, centerX - iconSize / 2.0F, iconTop, iconSize,
				UiTheme.alpha(color, alpha));

		drawCentered(batch, TextFit.fit(title, UiTheme.TEXT_SIZE_BODY, area.width() - 24), centerX,
				titleBaseline, UiTheme.TEXT_SIZE_BODY, UiTheme.TEXT_SOFT);
		drawCentered(batch, TextFit.fit(hint, UiTheme.TEXT_SIZE_META, area.width() - 24), centerX,
				hintBaseline, UiTheme.TEXT_SIZE_META, UiTheme.MUTED);
	}

	private static void drawCentered(FontRenderer.Batch batch, String text, float centerX,
			float baseline, float size, int color) {
		batch.draw(text, centerX - FontRenderer.measure(text, size) / 2.0F, baseline, size, color, 0.0F);
	}

	private static void drawFooter(GuiGraphicsExtractor graphics, FontRenderer.Batch batch,
			FontRenderer.Batch icons, UiLayout.Rect panel, PanelTab tab, FlipListWidget list,
			int mouseX, int mouseY, long nowNanos) {
		UiLayout.Rect footer = UiLayout.footer(panel);
		RoundedRenderer.fill(graphics, footer.x(), footer.y(), footer.width(), footer.height(),
				UiTheme.RADIUS, UiTheme.BORDER);
		RoundedRenderer.fill(graphics, footer.x() + 1, footer.y() + 1, footer.width() - 2,
				footer.height() - 2, UiTheme.RADIUS - 1, UiTheme.CARD);

		if (tab == PanelTab.FORGE || tab == PanelTab.CRAFT) {
			drawCopyFooter(graphics, batch, icons, panel, list, mouseX, mouseY);
			return;
		}

		int dividerX = footer.x() + footer.width() / 2;
		graphics.fill(dividerX, footer.y() + 13, dividerX + 1, footer.bottom() - 13,
				UiTheme.BORDER_SOFT);

		long resetGeneration = ProfitTracker.resetGeneration();

		if (resetGeneration != lastResetGeneration) {
			lastResetGeneration = resetGeneration;
			TOTAL_ANIMATION.snap(ProfitTracker.total());
			PENDING_ANIMATION.snap(ProfitTracker.pending());
		}

		double total = TOTAL_ANIMATION.update(ProfitTracker.total(), nowNanos);
		double pending = PENDING_ANIMATION.update(ProfitTracker.pending(), nowNanos);

		drawStat(batch, icons, UiLayout.footerHalf(panel, 0), Icons.TRENDING_UP, TOTAL_LABEL,
				total, TOTAL_ANIMATION.animating());
		drawStat(batch, icons, UiLayout.footerHalf(panel, 1), Icons.CLOCK, PENDING_LABEL,
				pending, PENDING_ANIMATION.animating());
	}

	private static void drawCopyFooter(GuiGraphicsExtractor graphics, FontRenderer.Batch batch,
			FontRenderer.Batch icons, UiLayout.Rect panel, FlipListWidget list, int mouseX,
			int mouseY) {
		UiLayout.Rect button = UiLayout.copyButton(panel);
		boolean enabled = list.hasShoppingList();
		boolean hover = enabled && button.contains(mouseX, mouseY);

		RoundedRenderer.fill(graphics, button.x(), button.y(), button.width(), button.height(),
				UiTheme.ROW_RADIUS, hover ? UiTheme.ACCENT_SOFT : UiTheme.PANEL_INSET);

		float textWidth = FontRenderer.measure(COPY_LIST, UiTheme.TEXT_SIZE_BODY);
		float groupWidth = COPY_ICON + COPY_GAP + textWidth;
		float startX = button.x() + (button.width() - groupWidth) / 2.0F;
		int color = enabled ? (hover ? UiTheme.ACCENT : UiTheme.TEXT) : UiTheme.MUTED_DIM;
		Icons.draw(icons, Icons.BOX, startX,
				button.y() + (button.height() - COPY_ICON) / 2.0F, COPY_ICON, color);
		batch.draw(COPY_LIST, startX + COPY_ICON + COPY_GAP,
				button.y() + (button.height() - UiTheme.TEXT_SIZE_BODY) / 2.0F + 7.0F,
				UiTheme.TEXT_SIZE_BODY, color, 0.0F);
	}

	private static void drawStat(FontRenderer.Batch batch, FontRenderer.Batch icons,
			UiLayout.Rect half, int icon, String label, double value, boolean flashing) {
		String amount = (value > 0.0 ? "+" : "") + Coins.compact(value);

		Icons.draw(icons, icon, half.x() + STAT_ICON_INSET, half.y() + STAT_ICON_TOP, STAT_ICON,
				UiTheme.MUTED);
		batch.draw(label, half.x() + STAT_LABEL_X, half.y() + STAT_LABEL_BASELINE,
				UiTheme.TEXT_SIZE_MICRO, UiTheme.MUTED, 1.0F);
		batch.draw(amount, half.x() + STAT_ICON_INSET, half.y() + STAT_VALUE_BASELINE,
				UiTheme.TEXT_SIZE_VALUE, profitColor(value, flashing), 0.0F);
	}

	private static int profitColor(double value, boolean flashing) {
		if (value > 0.0) {
			return flashing ? UiTheme.PROFIT_FLASH : UiTheme.PROFIT;
		}

		if (value < 0.0) {
			return flashing ? UiTheme.LOSS_FLASH : UiTheme.LOSS;
		}

		return UiTheme.MUTED;
	}

}
