package dev.bzassist.client.ui;

import dev.bzassist.client.bazaar.BazaarScreenTracker;
import dev.bzassist.client.font.FontRenderer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The standalone panel, opened with {@code /bzassist panel}. Dragged by its title bar, closed by the
 * title-bar button. The overlay draws the same panel beside the Bazaar GUI.
 */
public final class BazaarPanelScreen extends Screen {
	private final FlipSource bazaarSource;
	private final FlipSource forgeSource = new ForgeFlipSource();
	private final FlipSource npcSource = new NpcFlipSource();
	private final FlipSource craftSource = new CraftFlipSource();
	private final FlipSource shopSource = new NpcBuyFlipSource();
	private final FlipListWidget list = new FlipListWidget();
	private final FontRenderer.Batch batch = FontRenderer.batch();

	private PanelTab tab = PanelTab.BAZAAR;
	private PanelTab shownTab = PanelTab.BAZAAR;
	private int panelX = UiTheme.SCREEN_MARGIN * 3;
	private int panelY = UiTheme.SCREEN_MARGIN * 3;
	private boolean dragging;
	private int dragOffsetX;
	private int dragOffsetY;
	private FlipSource.Snapshot snapshot = FlipSource.Snapshot.loading();

	public BazaarPanelScreen(FlipSource source) {
		super(Component.literal("BzAssist"));
		this.bazaarSource = source;
	}

	@Override
	protected void init() {
		refresh(true);
		clampPanel();
	}

	@Override
	public void added() {
		super.added();
		BazaarScreenTracker.setPanelOpen(true);
	}

	@Override
	public void removed() {
		BazaarScreenTracker.setPanelOpen(false);
		super.removed();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		refresh(false);
		graphics.fill(0, 0, width, height, UiTheme.BACKGROUND);
		FlipPanelRenderer.render(graphics, batch, panel(), tab, snapshot, list, mouseX, mouseY,
				System.nanoTime(), true);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int button = event.button();

		if (button != 0 && button != 1) {
			return false;
		}

		double mouseX = event.x();
		double mouseY = event.y();
		UiLayout.Rect panel = panel();

		ForgeMaterial material = list.materialAt(mouseX, mouseY);

		if (material != null) {
			if (material.auction()) {
				PanelActions.copyName(material.name());
			} else if (button == 1) {
				PanelActions.copyCommand(material.name());
			} else {
				onClose();
				PanelActions.openBazaar(material.name());
			}

			return true;
		}

		if (button == 0) {
			PanelTab clickedTab = UiLayout.tabAt(panel, mouseX, mouseY);

			if (clickedTab != null) {
				setTab(clickedTab);
				return true;
			}

			if ((tab == PanelTab.FORGE || tab == PanelTab.CRAFT)
					&& UiLayout.copyButton(panel).contains(mouseX, mouseY)) {
				PanelActions.copyShoppingList(list.shoppingList());
				return true;
			}
		}

		if (button != 0) {
			return false;
		}

		if (UiLayout.closeButton(panel).contains(mouseX, mouseY)) {
			onClose();
			return true;
		}

		if (UiLayout.titleBar(panel).contains(mouseX, mouseY)) {
			dragging = true;
			setDragging(true);
			dragOffsetX = (int) (mouseX - panel.x());
			dragOffsetY = (int) (mouseY - panel.y());
			return true;
		}

		FlipEntry clicked = list.mouseClicked(UiLayout.list(panel), mouseX, mouseY, button);

		if (clicked != null) {
			if (clicked.auctionOutput()) {
				PanelActions.copyName(clicked.name());
			} else {
				onClose();
				PanelActions.openBazaar(clicked.name());
			}

			return true;
		}

		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (!dragging) {
			return super.mouseDragged(event, dragX, dragY);
		}

		panelX = (int) event.x() - dragOffsetX;
		panelY = (int) event.y() - dragOffsetY;
		clampPanel();
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging) {
			dragging = false;
			setDragging(false);
			return true;
		}

		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return list.mouseScrolled(UiLayout.list(panel()), mouseX, mouseY, scrollY)
				|| super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private void setTab(PanelTab next) {
		if (tab == next) {
			return;
		}

		tab = next;
		refresh(true);
	}

	/** Picks up a new ranking pass without losing the scroll position or the selected product. */
	private void refresh(boolean force) {
		FlipSource.Snapshot next = activeSource().snapshot();

		if (!force && shownTab == tab && next.equals(snapshot)) {
			return;
		}

		shownTab = tab;
		snapshot = next;
		list.setEntries(next.entries());
	}

	private FlipSource activeSource() {
		return switch (tab) {
			case FORGE -> forgeSource;
			case NPC -> npcSource;
			case CRAFT -> craftSource;
			case SHOP -> shopSource;
			default -> bazaarSource;
		};
	}

	private UiLayout.Rect panel() {
		return UiLayout.panel(width, height, panelX, panelY);
	}

	private void clampPanel() {
		UiLayout.Rect panel = panel();
		panelX = panel.x();
		panelY = panel.y();
	}
}
