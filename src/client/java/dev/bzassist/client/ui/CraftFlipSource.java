package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.ItemNames;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.chat.Chat;
import dev.bzassist.client.craft.CraftCatalog;
import dev.bzassist.client.craft.CraftFlip;
import dev.bzassist.client.craft.CraftOptimizer;
import dev.bzassist.client.craft.CraftRecipe;

/**
 * The Craft tab's feed. It ranks the bundled bazaar recipes and caches the result until the book,
 * the purse, the inventory or a setting changes.
 */
public final class CraftFlipSource implements FlipSource {
	private static final int TOP = UiTheme.MAX_ROWS;

	private BazaarSnapshot cachedSnapshot;
	private double cachedTax = Double.NaN;
	private boolean cachedPurseKnown;
	private long cachedPurse = Long.MIN_VALUE;
	private int cachedFreeSlots = Integer.MIN_VALUE;
	private double cachedTarget = Double.NaN;
	private Snapshot cached;

	@Override
	public Snapshot snapshot() {
		BazaarSnapshot snapshot = BazaarApi.snapshot();
		double tax = BazaarConfig.taxFraction();
		boolean purseKnown = PlayerState.purseKnown();
		long purse = PlayerState.purse();
		int freeSlots = PlayerState.freeSlots();
		double target = BazaarConfig.targetFillHours();

		if (snapshot == cachedSnapshot && tax == cachedTax && purseKnown == cachedPurseKnown
				&& purse == cachedPurse && freeSlots == cachedFreeSlots && target == cachedTarget
				&& cached != null) {
			return cached;
		}

		cachedSnapshot = snapshot;
		cachedTax = tax;
		cachedPurseKnown = purseKnown;
		cachedPurse = purse;
		cachedFreeSlots = freeSlots;
		cachedTarget = target;

		if (snapshot == null || snapshot.isEmpty()) {
			cached = Snapshot.loading();
			return cached;
		}

		if (CraftCatalog.recipes().isEmpty()) {
			cached = Snapshot.error("Crafting catalog unavailable");
			return cached;
		}

		List<CraftFlip> flips = CraftOptimizer.rank(snapshot, tax, purseKnown, purse, freeSlots,
				target, TOP);

		if (flips.isEmpty()) {
			cached = Snapshot.empty();
			return cached;
		}

		List<FlipEntry> entries = new ArrayList<>(flips.size());

		for (CraftFlip flip : flips) {
			CraftFlip.Quote best = flip.best();
			List<ForgeMaterial> materials = new ArrayList<>(flip.recipe().inputs().size());

			for (CraftRecipe.Input input : flip.recipe().inputs()) {
				materials.add(new ForgeMaterial(input.id(), ItemNames.name(input.id()), input.qty()));
			}

			List<String> notes = new ArrayList<>(5);
			notes.add("Profit " + Chat.signed(best.profitPerItem()) + "/item  ·  "
					+ Chat.signed(best.profitPerHour()) + "/h");
			notes.add("Best " + best.method() + "  ·  " + best.batchItems() + " items");

			for (CraftFlip.Quote quote : flip.quotes()) {
				notes.add(quote.method() + "  " + Chat.signed(quote.profitPerHour()) + "/h");
			}

			notes.add("Mats " + Coins.format(best.cost()) + "  ·  revenue "
					+ Coins.format(best.revenue()));
			notes.add("Flow " + number(best.materialFlow()) + "/h mats  ·  "
					+ number(best.demandFlow()) + "/h demand");
			entries.add(new FlipEntry(flip.name(),
					(int) Math.min(Integer.MAX_VALUE, best.batchItems()), best.cost(), best.revenue(),
					best.profitPerHour(), best.profitPerItem(), !"demand".equals(best.constraint()),
					flip.tag(), flip.detail(), materials, true, false, notes));
		}

		cached = Snapshot.ready(entries);
		return cached;
	}

	private static String number(double value) {
		if (value >= 100.0) {
			return String.format(Locale.ROOT, "%.0f", value);
		}

		if (value >= 10.0) {
			return String.format(Locale.ROOT, "%.1f", value);
		}

		return String.format(Locale.ROOT, "%.2f", value);
	}
}
