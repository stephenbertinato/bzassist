package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.font.FontRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The row list: twelve two-line rows, wheel scrolling, a hover fade, a rounded selection pill and a
 * slim scrollbar. It owns no screen state and no data loading.
 *
 * <p>The first line is the product and its value; the second is the context (order size and buy
 * price, or forge time) and a qualifier (margin or what capped the order). Two lines let the panel
 * show a real item name next to a readable profit instead of squeezing both into one eight-pixel
 * line.</p>
 *
 * <p>Forge rows carry materials. Hovering one draws a small material card beside the panel; clicking
 * a bazaar material opens {@code /bz <material>}, right-clicking copies that command, and clicking
 * an Auction House material copies its name for the auction search box. The card stays alive while
 * the pointer moves from the row into it, so its lines remain clickable.</p>
 */
public final class FlipListWidget {
	private static final float FADE_NANOS = UiTheme.HOVER_FADE_MS * 1_000_000.0F;
	/** Time the pointer must rest on a row before its card appears. */
	private static final long TOOLTIP_DELAY_NANOS = 350_000_000L;
	private static final int ACCENT_BAR_WIDTH = 2;
	private static final int ACCENT_BAR_X = 4;
	private static final int ACCENT_BAR_TOP = 9;
	private static final int ACCENT_BAR_HEIGHT = 11;

	private static final int TOOLTIP_PAD = 10;
	private static final int TOOLTIP_LINE_HEIGHT = 12;
	private static final int TOOLTIP_GAP = 8;
	private static final int TOOLTIP_MAX_WIDTH = 252;
	private static final int TOOLTIP_TITLE_GAP = 15;
	private static final int TOOLTIP_HINT_GAP = 17;
	private static final String MATERIAL_HINT = "Bazaar: /bz · AH: copy name · Right-click: copy";

	private List<FlipEntry> entries = List.of();
	private int first;
	private int selected = -1;
	private int hovered = -1;
	private long hoverStartNanos;
	private FlipEntry tooltipEntry;
	private MaterialLayout materialLayout;

	/** Replaces the rows while keeping the selected product and the scroll position where possible. */
	public void setEntries(List<FlipEntry> entries) {
		String selectedName = selected >= 0 && selected < this.entries.size()
				? this.entries.get(selected).name()
				: null;
		this.entries = entries == null ? List.of() : List.copyOf(entries);
		this.selected = selectedName == null ? -1 : indexOf(selectedName);
		this.first = Math.max(0, Math.min(first, Math.max(0, this.entries.size() - UiTheme.MAX_ROWS)));
		clearTooltip();
	}

	private int indexOf(String name) {
		for (int i = 0; i < entries.size(); i++) {
			if (entries.get(i).name().equals(name)) {
				return i;
			}
		}

		return -1;
	}

	public void clearTooltip() {
		tooltipEntry = null;
		materialLayout = null;
	}

	/** The material under the pointer in the currently drawn forge tooltip, or {@code null}. */
	public ForgeMaterial materialAt(double mouseX, double mouseY) {
		if (materialLayout == null) {
			return null;
		}

		for (MaterialHit hit : materialLayout.hits()) {
			if (hit.material() != null && hit.rect().contains(mouseX, mouseY)) {
				return hit.material();
			}
		}

		return null;
	}

	/** A copyable, quantity-aggregated list of the forge rows currently shown. */
	public String shoppingList() {
		return ForgeShoppingList.build(entries);
	}

	public boolean hasShoppingList() {
		for (FlipEntry entry : entries) {
			if (!entry.materials().isEmpty()) {
				return true;
			}
		}

		return false;
	}

	public void render(GuiGraphicsExtractor graphics, FontRenderer.Batch batch, UiLayout.Rect list,
			double mouseX, double mouseY, long nowNanos) {
		int visible = UiLayout.visibleRows(list);
		int total = entries.size();
		first = Math.max(0, Math.min(first, UiLayout.maxFirst(list, total)));

		int hover = UiLayout.rowAt(list, first, total, mouseX, mouseY);

		if (hover != hovered) {
			hovered = hover;
			hoverStartNanos = nowNanos;
		}

		float fade = Math.min(1.0F, (nowNanos - hoverStartNanos) / FADE_NANOS);
		boolean overCard = materialLayout != null && materialLayout.card().contains(mouseX, mouseY);

		if (hover >= 0) {
			FlipEntry candidate = entries.get(hover);
			boolean hasCard = !candidate.materials().isEmpty() || !candidate.notes().isEmpty();
			boolean dwelled = nowNanos - hoverStartNanos >= TOOLTIP_DELAY_NANOS;

			// A card the pointer already owns stays put, so moving into it is not a race with the
			// dwell timer; a fresh row waits until the pointer settles.
			if (hasCard && (dwelled || candidate.equals(tooltipEntry))) {
				tooltipEntry = candidate;
			} else if (!overCard) {
				clearTooltip();
			}
		}

		graphics.enableScissor(list.x(), list.y(), list.right(), list.bottom());

		for (int i = 0; i < visible; i++) {
			int index = first + i;

			if (index >= total) {
				break;
			}

			UiLayout.Rect row = UiLayout.row(list, i);
			int width = UiLayout.rowWidth(list);
			boolean rowHovered = index == hovered;
			boolean rowSelected = index == selected;

			if (rowHovered) {
				RoundedRenderer.fill(graphics, row.x() + 2, row.y() + 2, width - 4,
						UiTheme.ROW_HEIGHT - 4, UiTheme.ROW_RADIUS,
						UiTheme.alpha(UiTheme.ROW_HOVER, fade));
			}

			if (rowSelected) {
				RoundedRenderer.fill(graphics, row.x() + 2, row.y() + 2, width - 4,
						UiTheme.ROW_HEIGHT - 4, UiTheme.ROW_RADIUS, UiTheme.ROW_SELECTED);
			}

			FlipEntry entry = entries.get(index);

			if (rowHovered || rowSelected) {
				int barColor = rowSelected ? UiTheme.ACCENT
						: entry.profitable() ? UiTheme.PROFIT : UiTheme.LOSS;
				RoundedRenderer.fill(graphics, row.x() + ACCENT_BAR_X,
						row.y() + ACCENT_BAR_TOP, ACCENT_BAR_WIDTH, ACCENT_BAR_HEIGHT,
						UiTheme.BAR_RADIUS, UiTheme.alpha(barColor, rowSelected ? 0.9F : fade));
			}

			drawRow(batch, row, width, entry);
		}

		graphics.disableScissor();

		if (total > visible) {
			UiLayout.Rect track = UiLayout.scrollTrack(list);
			RoundedRenderer.fill(graphics, track.x(), track.y(), track.width(), track.height(),
					UiTheme.BAR_RADIUS, UiTheme.alpha(UiTheme.SCROLL_TRACK, 0.5F));
			UiLayout.Rect thumb = UiLayout.scrollThumb(list, first, visible, total);
			RoundedRenderer.fill(graphics, thumb.x(), thumb.y(), thumb.width(), thumb.height(),
					UiTheme.BAR_RADIUS, UiTheme.alpha(UiTheme.SCROLL_THUMB, 0.8F));
		}
	}

	/**
	 * Draws the hover card. Called after the panel footer so the card can float over the panel edge
	 * without being painted over.
	 */
	public void renderMaterialTooltip(GuiGraphicsExtractor graphics, FontRenderer.Batch batch,
			UiLayout.Rect list, double mouseX, double mouseY) {
		if (tooltipEntry == null
				|| (tooltipEntry.materials().isEmpty() && tooltipEntry.notes().isEmpty())) {
			materialLayout = null;
			return;
		}

		int index = entries.indexOf(tooltipEntry);
		int visible = UiLayout.visibleRows(list);

		if (index < first || index >= first + visible) {
			clearTooltip();
			return;
		}

		MaterialLayout layout = layoutMaterials(list, index);
		materialLayout = layout;
		boolean overCard = layout.card().contains(mouseX, mouseY);
		int hover = UiLayout.rowAt(list, first, entries.size(), mouseX, mouseY);
		boolean overRow = hover >= 0 && entries.get(hover).equals(tooltipEntry);

		if (!overCard && !overRow) {
			clearTooltip();
			return;
		}

		UiLayout.Rect card = layout.card();
		RoundedRenderer.fill(graphics, card.x() - 2, card.y() + 2, card.width() + 4,
				card.height() + 4, UiTheme.ROW_RADIUS + 3, UiTheme.SHADOW_WIDE);
		RoundedRenderer.fill(graphics, card.x() - 1, card.y() - 1, card.width() + 2,
				card.height() + 2, UiTheme.ROW_RADIUS + 1, UiTheme.BORDER);
		RoundedRenderer.fill(graphics, card.x(), card.y(), card.width(), card.height(),
				UiTheme.ROW_RADIUS, UiTheme.CARD);

		float textX = card.x() + TOOLTIP_PAD;
		float titleBaseline = card.y() + TOOLTIP_PAD + 9.0F;
		batch.draw(TextFit.fit(layout.title(), UiTheme.TEXT_SIZE_BODY, card.width() - TOOLTIP_PAD * 2.0F),
				textX, titleBaseline, UiTheme.TEXT_SIZE_BODY, UiTheme.TEXT, 0.0F);

		for (int i = 0; i < layout.hits().size(); i++) {
			MaterialHit hit = layout.hits().get(i);
			boolean lineHovered = hit.material() != null && hit.rect().contains(mouseX, mouseY);

			if (lineHovered) {
				RoundedRenderer.fill(graphics, hit.rect().x(), hit.rect().y(),
						hit.rect().width(), hit.rect().height(), UiTheme.BAR_RADIUS + 2,
						UiTheme.ROW_HOVER);
			}

			batch.draw(TextFit.fit(layout.lines().get(i), UiTheme.TEXT_SIZE_META,
							card.width() - TOOLTIP_PAD * 2.0F),
					textX, hit.rect().y() + 9.0F, UiTheme.TEXT_SIZE_META,
					lineHovered ? UiTheme.ACCENT
							: hit.material() == null ? UiTheme.MUTED : UiTheme.TEXT_SOFT,
					0.0F);
		}

		if (!layout.entry().materials().isEmpty()) {
			batch.draw(TextFit.fit(MATERIAL_HINT, UiTheme.TEXT_SIZE_MICRO,
							card.width() - TOOLTIP_PAD * 2.0F),
					textX, card.y() + card.height() - TOOLTIP_PAD - 3.0F, UiTheme.TEXT_SIZE_MICRO,
					UiTheme.MUTED_DIM, 0.0F);
		}
	}

	private MaterialLayout layoutMaterials(UiLayout.Rect list, int index) {
		FlipEntry entry = entries.get(index);
		String detail = entry.detail().isBlank() ? "" : " · " + entry.detail();
		String title = entry.name() + detail;
		List<String> lines = new ArrayList<>(entry.materials().size() + entry.notes().size());
		List<ForgeMaterial> lineMaterials = new ArrayList<>(entry.materials().size());
		float widest = FontRenderer.measure(title, UiTheme.TEXT_SIZE_BODY);

		if (!entry.materials().isEmpty()) {
			widest = Math.max(widest, FontRenderer.measure(MATERIAL_HINT, UiTheme.TEXT_SIZE_MICRO));
		}

		for (ForgeMaterial material : entry.materials()) {
			String line = material.qty() + "× " + material.name()
					+ (material.auction() ? " (AH)" : "");
			lines.add(line);
			lineMaterials.add(material);
			widest = Math.max(widest, FontRenderer.measure(line, UiTheme.TEXT_SIZE_META));
		}

		for (String note : entry.notes()) {
			lines.add(note);
			lineMaterials.add(null);
			widest = Math.max(widest, FontRenderer.measure(note, UiTheme.TEXT_SIZE_META));
		}

		int width = (int) Math.ceil(Math.min(TOOLTIP_MAX_WIDTH, widest) + TOOLTIP_PAD * 2.0F);
		boolean hasMaterials = !entry.materials().isEmpty();
		int height = TOOLTIP_PAD + 9 + TOOLTIP_TITLE_GAP
				+ Math.max(0, lines.size() - 1) * TOOLTIP_LINE_HEIGHT + 10
				+ (hasMaterials ? TOOLTIP_HINT_GAP : 0);
		Minecraft minecraft = Minecraft.getInstance();
		int screenWidth = minecraft.getWindow().getGuiScaledWidth();
		int screenHeight = minecraft.getWindow().getGuiScaledHeight();
		int rowY = list.y() + (index - first) * UiTheme.ROW_HEIGHT;
		int x = list.right() + TOOLTIP_GAP;

		if (x + width > screenWidth - 4) {
			x = list.x() - TOOLTIP_GAP - width;
		}

		x = Math.max(4, Math.min(x, screenWidth - width - 4));
		int y = Math.max(4, Math.min(rowY - 6, screenHeight - height - 4));
		UiLayout.Rect card = new UiLayout.Rect(x, y, width, height);
		List<MaterialHit> hits = new ArrayList<>(lines.size());

		for (int i = 0; i < lines.size(); i++) {
			float baseline = card.y() + TOOLTIP_PAD + 9.0F + TOOLTIP_TITLE_GAP
					+ i * TOOLTIP_LINE_HEIGHT;
			hits.add(new MaterialHit(lineMaterials.get(i),
					new UiLayout.Rect(card.x() + TOOLTIP_PAD - 4, (int) baseline - 9,
							card.width() - TOOLTIP_PAD * 2 + 8, TOOLTIP_LINE_HEIGHT)));
		}

		return new MaterialLayout(entry, card, title, lines, hits);
	}

	/** Selects the row under the pointer and returns it, or {@code null} when no row was hit. */
	public FlipEntry mouseClicked(UiLayout.Rect list, double mouseX, double mouseY, int button) {
		if (button != 0) {
			return null;
		}

		int index = UiLayout.rowAt(list, first, entries.size(), mouseX, mouseY);

		if (index < 0) {
			return null;
		}

		selected = index;
		return entries.get(index);
	}

	public boolean mouseScrolled(UiLayout.Rect list, double mouseX, double mouseY, double amount) {
		if (!list.contains(mouseX, mouseY) || entries.size() <= UiLayout.visibleRows(list)) {
			return false;
		}

		int step = amount == 0.0 ? 0 : (amount > 0.0 ? -1 : 1);
		first = Math.max(0, Math.min(first + step, UiLayout.maxFirst(list, entries.size())));
		return true;
	}

	private static void drawRow(FontRenderer.Batch batch, UiLayout.Rect row, int width, FlipEntry entry) {
		String profit = (entry.profitable() ? "+" : "") + Coins.compact(entry.profit());
		String tag = tag(entry);
		float right = row.x() + width - UiTheme.ROW_TEXT_INSET;
		float left = row.x() + UiTheme.ROW_TEXT_INSET;
		float nameBaseline = row.y() + UiTheme.ROW_NAME_BASELINE;
		float metaBaseline = row.y() + UiTheme.ROW_META_BASELINE;
		float profitWidth = FontRenderer.measure(profit, UiTheme.TEXT_SIZE_NAME);
		float profitX = right - profitWidth;
		float tagWidth = FontRenderer.measure(tag, UiTheme.TEXT_SIZE_META);
		float tagX = right - tagWidth;

		String name = TextFit.fit(entry.name(), UiTheme.TEXT_SIZE_NAME, profitX - 10.0F - left);
		String meta = TextFit.fit(meta(entry), UiTheme.TEXT_SIZE_META, tagX - 8.0F - left);

		batch.draw(name, left, nameBaseline, UiTheme.TEXT_SIZE_NAME, UiTheme.TEXT, 0.0F);
		batch.draw(meta, left, metaBaseline, UiTheme.TEXT_SIZE_META, UiTheme.MUTED, 0.0F);

		if (!tag.isEmpty()) {
			batch.draw(tag, tagX, metaBaseline, UiTheme.TEXT_SIZE_META, tagColor(entry), 0.0F);
		}

		batch.draw(profit, profitX, nameBaseline, UiTheme.TEXT_SIZE_NAME,
				entry.profitable() ? UiTheme.PROFIT : UiTheme.LOSS, 0.0F);
	}

	/** The second line's left half: what the order is, or how long the flip takes. */
	private static String meta(FlipEntry entry) {
		if (entry.hourly()) {
			return entry.detail();
		}

		if (entry.quantity() > 0) {
			return entry.quantity() + " @ " + Coins.compact(entry.buy());
		}

		return entry.detail();
	}

	/** The second line's right half: margin for an order, what capped it for a live flip. */
	private static String tag(FlipEntry entry) {
		if (!entry.hourly()) {
			return String.format(Locale.ROOT, "%.1f%%", entry.margin() * 100.0);
		}

		return entry.constraintTag();
	}

	private static int tagColor(FlipEntry entry) {
		if (!entry.hourly()) {
			return entry.margin() >= 0.0 ? UiTheme.MUTED : UiTheme.LOSS;
		}

		return entry.liquidityLimited() ? UiTheme.WARNING : UiTheme.MUTED_DIM;
	}

	private record MaterialHit(ForgeMaterial material, UiLayout.Rect rect) {
	}

	private record MaterialLayout(FlipEntry entry, UiLayout.Rect card, String title, List<String> lines,
			List<MaterialHit> hits) {
	}
}
