package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;

import dev.bzassist.client.bazaar.ProfitTracker;
import dev.bzassist.client.font.FontRenderer;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * Floats the profit a bazaar claim paid out, from the cursor, for one second.
 *
 * <p>The ledger only calls back when a claim matches a recorded buy, so unpriceable sales stay
 * silent. One Claim All Coins click sends a line per product; those lines arrive together and are
 * summed into a single number. Everything is drawn over the open screen, where the claim was
 * clicked.</p>
 */
public final class ProfitPopupOverlay {
	private static final float EDGE_MARGIN = 40.0F;
	private static final float TOP_EDGE = ProfitPopup.TOP_MARGIN + ProfitPopup.SIZE;
	private static final float CURSOR_GAP = 6.0F;
	/** One rise plus one line, so a newer number can never catch an older one. */
	private static final float STACK_STEP = ProfitPopup.RISE + ProfitPopup.SIZE + 4.0F;
	private static final float SHADOW_ALPHA = 0.65F;

	private static final List<ProfitPopup> POPUPS = new ArrayList<>();
	private static final FontRenderer.Batch BATCH = FontRenderer.batch();
	private static float anchorX = Float.NaN;
	private static float anchorY = Float.NaN;

	private ProfitPopupOverlay() {
	}

	public static void register() {
		ProfitTracker.addRealizedListener(ProfitPopupOverlay::spawn);

		// Registered after the flip panel's screen events, so the gain draws above it.
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
				ScreenEvents.afterExtract(screen).register(ProfitPopupOverlay::afterExtract));
	}

	private static void afterExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			float partialTick) {
		// The claim arrives a tick or two after the click, so the cursor sits on the claim button.
		anchorX = mouseX;
		anchorY = mouseY;

		if (POPUPS.isEmpty()) {
			return;
		}

		long now = System.nanoTime();
		POPUPS.removeIf(popup -> popup.expired(now));

		if (POPUPS.isEmpty()) {
			return;
		}

		BATCH.reset();

		for (ProfitPopup popup : POPUPS) {
			draw(popup, now);
		}

		BATCH.submit(graphics);
	}

	private static void spawn(double gain) {
		if (!Double.isFinite(gain) || Math.abs(gain) < 0.5) {
			return;
		}

		long now = System.nanoTime();
		POPUPS.removeIf(popup -> popup.expired(now));

		if (!POPUPS.isEmpty()) {
			ProfitPopup last = POPUPS.get(POPUPS.size() - 1);

			if (now - last.startNanos() < ProfitPopup.MERGE_NANOS) {
				last.merge(gain);
				return;
			}
		}

		Minecraft minecraft = Minecraft.getInstance();
		float screenWidth = minecraft.getWindow().getGuiScaledWidth();
		float screenHeight = minecraft.getWindow().getGuiScaledHeight();
		// Sit right above the pointer, centred on it; a second number takes the nearest free slot.
		float x = Float.isNaN(anchorX) ? screenWidth / 2.0F : anchorX;
		float y = Float.isNaN(anchorY) ? screenHeight / 2.0F : anchorY;
		x = Math.max(EDGE_MARGIN, Math.min(screenWidth - EDGE_MARGIN, x));
		y = Math.max(TOP_EDGE, Math.min(screenHeight - TOP_EDGE, y - CURSOR_GAP));
		y = PopupPlacement.place(y, STACK_STEP, TOP_EDGE, screenHeight - TOP_EDGE, POPUPS);
		POPUPS.add(new ProfitPopup(gain, x, y, now));
	}

	private static void draw(ProfitPopup popup, long now) {
		String label = popup.label();
		float size = ProfitPopup.SIZE;
		float width = FontRenderer.measure(label, size);
		// Near the top of the screen the number keeps a margin instead of rising off-screen.
		float rise = Math.min(popup.rise(now), Math.max(0.0F, popup.y() - ProfitPopup.TOP_MARGIN));
		float baseline = popup.y() + popup.entryOffset(now) - rise;
		float x = popup.x() - width / 2.0F;
		float alpha = popup.alpha(now);
		int shadow = Math.round(255.0F * alpha * SHADOW_ALPHA) << 24;
		int color = ProfitPopup.colorFor(popup.amount(), alpha);

		// One rasterised size, on whole device pixels: the number stays crisp as it rises.
		float snappedX = snap(x);
		float snappedY = snap(baseline);
		BATCH.draw(label, snappedX + 1.0F, snappedY + 1.0F, size, shadow, 0.0F);
		BATCH.draw(label, snappedX, snappedY, size, color, 0.0F);
	}

	private static float snap(float guiPixels) {
		int guiScale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
		return Math.round(guiPixels * guiScale) / (float) guiScale;
	}
}
