package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.chat.Chat;
import dev.bzassist.client.npc.NpcCatalog;
import dev.bzassist.client.npc.NpcFlip;
import dev.bzassist.client.npc.NpcOptimizer;

/**
 * The NPC tab's feed. It ranks the current bazaar snapshot against the bundled NPC prices and caches
 * the result until the book, the purse or a setting changes.
 */
public final class NpcFlipSource implements FlipSource {
	private static final int TOP = UiTheme.MAX_ROWS;

	private BazaarSnapshot cachedSnapshot;
	private Map<String, Double> cachedPrices = Map.of();
	private boolean cachedPurseKnown;
	private long cachedPurse = Long.MIN_VALUE;
	private int cachedFreeSlots = Integer.MIN_VALUE;
	private long cachedLimit = Long.MIN_VALUE;
	private double cachedTarget = Double.NaN;
	private Snapshot cached;

	@Override
	public Snapshot snapshot() {
		BazaarSnapshot snapshot = BazaarApi.snapshot();
		Map<String, Double> prices = NpcCatalog.prices();
		boolean purseKnown = PlayerState.purseKnown();
		long purse = PlayerState.purse();
		int freeSlots = PlayerState.freeSlots();
		long limit = BazaarConfig.npcDailyLimit();
		double target = BazaarConfig.targetFillHours();

		if (snapshot == cachedSnapshot && prices == cachedPrices && purseKnown == cachedPurseKnown
				&& purse == cachedPurse && freeSlots == cachedFreeSlots && limit == cachedLimit
				&& target == cachedTarget && cached != null) {
			return cached;
		}

		cachedSnapshot = snapshot;
		cachedPrices = prices;
		cachedPurseKnown = purseKnown;
		cachedPurse = purse;
		cachedFreeSlots = freeSlots;
		cachedLimit = limit;
		cachedTarget = target;

		if (snapshot == null || snapshot.isEmpty()) {
			cached = Snapshot.loading();
			return cached;
		}

		if (prices.isEmpty()) {
			cached = Snapshot.error("NPC price catalog unavailable");
			return cached;
		}

		List<NpcFlip> flips = NpcOptimizer.rank(snapshot, prices, purseKnown, purse, freeSlots,
				limit, target, TOP);

		if (flips.isEmpty()) {
			cached = Snapshot.empty();
			return cached;
		}

		List<FlipEntry> entries = new ArrayList<>(flips.size());

		for (NpcFlip flip : flips) {
			NpcFlip.Method best = flip.best();
			List<String> notes = new ArrayList<>(5);
			notes.add("NPC " + Coins.format(flip.npcPrice()) + "  ·  no tax");
			notes.add("IB  " + method(flip.insta(), "avg"));
			notes.add("BO  " + method(flip.order(), "order"));
			notes.add("Best  " + best.kind() + "  ·  " + Chat.signed(best.profitPerUnit())
					+ "/ea  ·  " + Chat.signed(best.profitPerHour()) + "/h");
			notes.add("Flow " + best.flowPerDay() + "/day  ·  cap in " + cap(best.hoursToLimit()));
			entries.add(new FlipEntry(flip.name(),
					(int) Math.min(Integer.MAX_VALUE, best.units()), best.price(), flip.npcPrice(),
					best.profitPerHour(), 0.0, !"volume".equals(best.constraint()), flip.tag(),
					flip.detail(), List.of(), true, false, notes));
		}

		cached = Snapshot.ready(entries);
		return cached;
	}

	private static String method(NpcFlip.Method method, String priceLabel) {
		if (method == null) {
			return "unavailable";
		}

		return Coins.format(method.price()) + " " + priceLabel + "  ·  " + method.units()
				+ " units" + ("avg".equals(priceLabel) && method.bookUnits() > method.units()
						? " (book " + method.bookUnits() + ")" : "");
	}

	private static String cap(double hours) {
		if (!Double.isFinite(hours)) {
			return "never";
		}

		return Chat.duration(hours) + (hours > 24.0 ? " (reset first)" : "");
	}
}
