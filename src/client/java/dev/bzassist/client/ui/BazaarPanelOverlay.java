package dev.bzassist.client.ui;

import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarScreenTracker;
import dev.bzassist.client.font.FontRenderer;
import dev.bzassist.client.mixin.AbstractContainerScreenAccessor;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * The panel while the Bazaar GUI is open: same renderer as {@link BazaarPanelScreen}, placed beside
 * the container, with title-bar dragging and wheel scrolling.
 */
public final class BazaarPanelOverlay {
	private static final int GAP = 12;

	private static final FlipListWidget LIST = new FlipListWidget();
	private static final OptimizerFlipSource SOURCE = new OptimizerFlipSource();
	private static final ForgeFlipSource FORGE_SOURCE = new ForgeFlipSource();
	private static final NpcFlipSource NPC_SOURCE = new NpcFlipSource();
	private static final CraftFlipSource CRAFT_SOURCE = new CraftFlipSource();
	private static final NpcBuyFlipSource SHOP_SOURCE = new NpcBuyFlipSource();
	private static final FontRenderer.Batch BATCH = FontRenderer.batch();

	private static FlipSource.Snapshot snapshot = FlipSource.Snapshot.loading();
	private static PanelTab tab = PanelTab.BAZAAR;
	private static PanelTab shownTab = PanelTab.BAZAAR;
	private static int panelX = UiTheme.SCREEN_MARGIN;
	private static int panelY = UiTheme.SCREEN_MARGIN;
	private static boolean moved;
	private static boolean positionLoaded;
	private static boolean dragging;
	private static int dragOffsetX;
	private static int dragOffsetY;

	private BazaarPanelOverlay() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?>)) {
				return;
			}

			ScreenEvents.afterExtract(screen).register(BazaarPanelOverlay::afterExtract);
			// "allow" events: true lets the screen process the input, false cancels it. Only the
			// input the panel actually consumed may be cancelled, or every other click dies.
			ScreenMouseEvents.allowMouseClick(screen).register(
					(ignored, event) -> !onClick(event));
			ScreenMouseEvents.allowMouseRelease(screen).register(
					(ignored, event) -> !release());
			ScreenMouseEvents.allowMouseScroll(screen).register(
					(ignored, mouseX, mouseY, scrollX, scrollY) -> !scroll(mouseX, mouseY, scrollY));
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (!BazaarScreenTracker.isOpen()) {
				dragging = false;
			}
		});
	}

	private static void afterExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			float delta) {
		if (!BazaarScreenTracker.isOpen() || !FontRenderer.isReady()) {
			return;
		}

		refresh();
		loadSavedPosition();

		if (screen instanceof AbstractContainerScreen<?> container && !moved) {
			placeBeside(container);
		}

		if (dragging) {
			panelX = mouseX - dragOffsetX;
			panelY = mouseY - dragOffsetY;
		}

		FlipPanelRenderer.render(graphics, BATCH, panel(), tab, snapshot, LIST, mouseX, mouseY,
				System.nanoTime(), false);
	}

	/** A dragged position survives closing the Bazaar and restarting the client. */
	private static void loadSavedPosition() {
		if (positionLoaded) {
			return;
		}

		positionLoaded = true;
		int savedX = BazaarConfig.panelX();
		int savedY = BazaarConfig.panelY();

		if (savedX >= 0 && savedY >= 0) {
			panelX = savedX;
			panelY = savedY;
			moved = true;
		}
	}

	private static void placeBeside(AbstractContainerScreen<?> container) {
		AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) (Object) container;
		int screenWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
		int width = UiLayout.panelWidth(screenWidth);
		int right = accessor.bzassist$leftPos() + accessor.bzassist$imageWidth() + GAP;
		int x = right + width <= screenWidth - UiTheme.SCREEN_MARGIN
				? right
				: accessor.bzassist$leftPos() - GAP - width;
		panelX = Math.max(UiTheme.SCREEN_MARGIN, x);
		panelY = Math.max(UiTheme.SCREEN_MARGIN, accessor.bzassist$topPos());
	}

	private static boolean onClick(MouseButtonEvent event) {
		if (!BazaarScreenTracker.isOpen() || (event.button() != 0 && event.button() != 1)) {
			return false;
		}

		UiLayout.Rect panel = panel();
		ForgeMaterial material = LIST.materialAt(event.x(), event.y());

		if (material != null) {
			if (material.auction()) {
				PanelActions.copyName(material.name());
			} else if (event.button() == 1) {
				PanelActions.copyCommand(material.name());
			} else {
				PanelActions.openBazaar(material.name());
			}

			return true;
		}

		if (event.button() == 0) {
			PanelTab clickedTab = UiLayout.tabAt(panel, event.x(), event.y());

			if (clickedTab != null) {
				setTab(clickedTab);
				return true;
			}

			if ((tab == PanelTab.FORGE || tab == PanelTab.CRAFT)
					&& UiLayout.copyButton(panel).contains(event.x(), event.y())) {
				PanelActions.copyShoppingList(LIST.shoppingList());
				return true;
			}

			if (UiLayout.titleBar(panel).contains(event.x(), event.y())) {
				dragging = true;
				moved = true;
				dragOffsetX = (int) (event.x() - panel.x());
				dragOffsetY = (int) (event.y() - panel.y());
				return true;
			}

			FlipEntry clicked = LIST.mouseClicked(UiLayout.list(panel), event.x(), event.y(), event.button());

			if (clicked != null) {
				if (clicked.auctionOutput()) {
					PanelActions.copyName(clicked.name());
				} else {
					PanelActions.openBazaar(clicked.name());
				}

				return true;
			}
		}

		// The panel is opaque: a click on its background must not fall through to the container.
		return panel.contains(event.x(), event.y());
	}

	private static void setTab(PanelTab next) {
		if (tab == next) {
			return;
		}

		tab = next;
		refresh();
	}

	private static boolean release() {
		if (!dragging) {
			return false;
		}

		dragging = false;
		UiLayout.Rect panel = panel();
		panelX = panel.x();
		panelY = panel.y();
		BazaarConfig.setPanelPosition(panelX, panelY);
		return true;
	}

	private static boolean scroll(double mouseX, double mouseY, double amount) {
		if (!BazaarScreenTracker.isOpen()) {
			return false;
		}

		return LIST.mouseScrolled(UiLayout.list(panel()), mouseX, mouseY, amount);
	}

	private static void refresh() {
		FlipSource.Snapshot next = switch (tab) {
			case FORGE -> FORGE_SOURCE.snapshot();
			case NPC -> NPC_SOURCE.snapshot();
			case CRAFT -> CRAFT_SOURCE.snapshot();
			case SHOP -> SHOP_SOURCE.snapshot();
			default -> SOURCE.snapshot();
		};

		if (shownTab == tab && next.equals(snapshot)) {
			return;
		}

		shownTab = tab;
		snapshot = next;
		LIST.setEntries(next.entries());
	}

	private static UiLayout.Rect panel() {
		Minecraft minecraft = Minecraft.getInstance();
		return UiLayout.panel(minecraft.getWindow().getGuiScaledWidth(),
				minecraft.getWindow().getGuiScaledHeight(), panelX, panelY);
	}
}
