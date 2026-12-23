package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.chat.Chat;
import dev.bzassist.client.npcbuy.NpcBuyCatalog;
import dev.bzassist.client.npcbuy.NpcBuyFlip;
import dev.bzassist.client.npcbuy.NpcBuyOffer;
import dev.bzassist.client.npcbuy.NpcBuyOptimizer;

/**
 * The SHOP tab's feed. It ranks fixed NPC shop offers against the live bazaar and caches the result
 * until the book, the catalog, the purse or a setting changes.
 */
public final class NpcBuyFlipSource implements FlipSource {
	private static final int TOP = UiTheme.MAX_ROWS;

	private BazaarSnapshot cachedSnapshot;
	private Map<String, List<NpcBuyOffer>> cachedOffers = Map.of();
	private double cachedTax = Double.NaN;
	private boolean cachedPurseKnown;
	private long cachedPurse = Long.MIN_VALUE;
	private int cachedFreeSlots = Integer.MIN_VALUE;
	private double cachedTarget = Double.NaN;
	private Snapshot cached;

	@Override
	public Snapshot snapshot() {
		BazaarSnapshot snapshot = BazaarApi.snapshot();
		Map<String, List<NpcBuyOffer>> offers = NpcBuyCatalog.offers();
		double tax = BazaarConfig.taxFraction();
		boolean purseKnown = PlayerState.purseKnown();
		long purse = PlayerState.purse();
		int freeSlots = PlayerState.freeSlots();
		double target = BazaarConfig.targetFillHours();

		if (snapshot == cachedSnapshot && offers == cachedOffers && tax == cachedTax
				&& purseKnown == cachedPurseKnown && purse == cachedPurse
				&& freeSlots == cachedFreeSlots && target == cachedTarget && cached != null) {
			return cached;
		}

		cachedSnapshot = snapshot;
		cachedOffers = offers;
		cachedTax = tax;
		cachedPurseKnown = purseKnown;
		cachedPurse = purse;
		cachedFreeSlots = freeSlots;
		cachedTarget = target;

		if (snapshot == null || snapshot.isEmpty()) {
			cached = Snapshot.loading();
			return cached;
		}

		if (offers.isEmpty()) {
			cached = Snapshot.error("NPC shop catalog unavailable");
			return cached;
		}

		List<NpcBuyFlip> flips = NpcBuyOptimizer.rank(snapshot, offers, tax, purseKnown, purse,
				freeSlots, target, TOP);

		if (flips.isEmpty()) {
			cached = Snapshot.empty();
			return cached;
		}

		List<FlipEntry> entries = new ArrayList<>(flips.size());

		for (NpcBuyFlip flip : flips) {
			NpcBuyFlip.Quote best = flip.best();
			List<String> notes = new ArrayList<>(7);
			notes.add("NPC " + price(best.npcPrice()) + " avg  ·  stock "
					+ Coins.compact(best.stockPerDay()) + "/day");
			notes.add("Offers  " + offerSummary(flip.offers()));
			notes.add("IS  " + quote(flip.instant()));
			notes.add("SO  " + quote(flip.sell()));
			notes.add("Best  " + best.exit() + "  ·  " + Chat.signed(best.profitPerItem())
					+ "/ea  ·  " + Chat.signed(best.profitPerHour()) + "/h");
			notes.add("Batch " + best.batch() + "  ·  flow " + number(best.itemsPerHour())
					+ "/h  ·  cap " + cap(best.hoursToStock()));

			if (best.sellFillHours() > 0.0) {
				notes.add("Fill " + Chat.duration(best.sellFillHours()));
			}

			if (best.bookUnits() > 0L) {
				notes.add("Book " + best.bookUnits() + " units");
			}

			entries.add(new FlipEntry(flip.name(),
					(int) Math.min(Integer.MAX_VALUE, best.batch()), best.npcPrice(),
					best.revenue() / Math.max(1L, best.batch()), best.profitPerHour(),
					best.profitPerItem(), !"stock".equals(best.constraint()), flip.tag(),
					flip.detail(), List.of(), true, false, notes));
		}

		cached = Snapshot.ready(entries);
		return cached;
	}

	private static String offerSummary(List<NpcBuyOffer> offers) {
		NpcBuyOffer first = offers.get(0);
		String text = first.npc() + " " + price(first.price()) + " x" + first.stock();

		if (offers.size() > 1) {
			text += "  + " + (offers.size() - 1) + " more";
		}

		return text;
	}

	private static String quote(NpcBuyFlip.Quote quote) {
		if (quote == null) {
			return "unavailable";
		}

		return quote.exit() + "  " + Chat.signed(quote.profitPerItem()) + "/ea  ·  "
				+ Chat.signed(quote.profitPerHour()) + "/h";
	}

	private static String price(double value) {
		if (Math.abs(value - Math.rint(value)) < 1.0E-6) {
			return Coins.compact(value);
		}

		return String.format(Locale.ROOT, "%,.1f", value);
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

	private static String cap(double hours) {
		if (!Double.isFinite(hours)) {
			return "never";
		}

		return Chat.duration(hours) + (hours > 24.0 ? " (reset first)" : "");
	}
}
