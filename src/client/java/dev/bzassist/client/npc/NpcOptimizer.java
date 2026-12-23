package dev.bzassist.client.npc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarProduct;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.OrderLevel;

/**
 * Prices every bazaar product that an NPC buys, and ranks the result by realistic profit per hour.
 *
 * <p>This is the exact mirror of a forge or bazaar flip: the NPC side has fixed demand and no tax,
 * so the interesting question is how fast the bazaar can supply the item and how long the daily NPC
 * cap lasts.</p>
 *
 * <p><strong>Instant buy.</strong> The ask book is walked from the cheapest offer upward and only
 * levels priced below the NPC price are taken. That is the quantity the player can buy before the
 * next unit stops being profitable; the walk stops at the first level at or above the NPC price.
 * The pace is capped by the bazaar's buy-side flow, the visible depth (cycled every three minutes),
 * a manual throughput ceiling and the NPC daily cap. The purse truncates the batch, not the
 * sustainable rate, because selling to the NPC returns the coins immediately.</p>
 *
 * <p><strong>Buy order.</strong> The order sits one tick above the best bid. It can never be priced
 * above the best ask, because that would be an instant buy. Its pace is capped by the bazaar's
 * sell-side flow (units that fill bids), the same manual and NPC ceilings, and the size of the
 * order the player can fund. A tiny order cannot claim a large hourly rate: the batch is also
 * treated as one cycle every three minutes.</p>
 *
 * <p>The daily cap is Hypixel's 500M coins per profile per day, resetting at 00:00 UTC. It is
 * configurable because new profiles start with a lower cap.</p>
 */
public final class NpcOptimizer {
	/** Items a player can realistically buy and sell to an NPC in an hour, travel included. */
	public static final double MANUAL_ITEMS_PER_HOUR = 60_000.0;

	private static final double HOURS_PER_DAY = 24.0;
	private static final double HOURS_PER_WEEK = 7.0 * HOURS_PER_DAY;
	private static final double DEPTH_CYCLE_HOURS = 0.05;
	private static final double TICK = 0.1;
	private static final double EPSILON = 1.0E-6;
	private static final double MIN_HOURS = 0.25;

	private NpcOptimizer() {
	}

	public static List<NpcFlip> rank(BazaarSnapshot snapshot, Map<String, Double> npcPrices,
			boolean purseKnown, long purse, int freeSlots, long dailyLimitCoins,
			double targetFillHours, int limit) {
		if (snapshot == null || snapshot.isEmpty() || npcPrices == null || npcPrices.isEmpty()
				|| limit <= 0) {
			return List.of();
		}

		double limitCoins = Math.max(0L, dailyLimitCoins);

		if (limitCoins <= 0.0) {
			return List.of();
		}

		double budget = purseKnown ? Math.max(0L, purse) : Double.POSITIVE_INFINITY;
		int capacity = Math.max(0, freeSlots) * 64;
		double targetHours = Math.max(MIN_HOURS, targetFillHours);
		List<NpcFlip> flips = new ArrayList<>();

		for (Map.Entry<String, Double> entry : npcPrices.entrySet()) {
			double npcPrice = entry.getValue() == null ? 0.0 : entry.getValue();

			if (npcPrice <= 0.0) {
				continue;
			}

			BazaarProduct product = snapshot.get(entry.getKey());

			if (product == null) {
				continue;
			}

			NpcFlip.Method insta = insta(product, npcPrice, budget, purseKnown, capacity, limitCoins);
			NpcFlip.Method order = order(product, npcPrice, budget, purseKnown, capacity, limitCoins,
					targetHours);

			if (insta != null || order != null) {
				flips.add(new NpcFlip(product.id(), npcPrice, insta, order));
			}
		}

		flips.sort(Comparator.comparingDouble(NpcFlip::profitPerHour).reversed()
				.thenComparingDouble(flip -> flip.best().hoursToLimit()));
		return flips.size() > limit ? new ArrayList<>(flips.subList(0, limit)) : flips;
	}

	private static NpcFlip.Method insta(BazaarProduct product, double npcPrice, double budget,
			boolean purseKnown, int capacity, double limitCoins) {
		List<OrderLevel> asks = new ArrayList<>(product.asks());
		asks.sort(Comparator.comparingDouble(OrderLevel::pricePerUnit));
		long bookUnits = 0L;
		long units = 0L;
		double cost = 0.0;
		boolean purseStopped = false;
		boolean spaceStopped = false;

		for (OrderLevel level : asks) {
			double price = level.pricePerUnit();
			long amount = level.amount();

			if (price <= 0.0 || amount <= 0L) {
				continue;
			}

			if (price >= npcPrice) {
				break;
			}

			bookUnits += amount;

			long room = capacity - units;

			if (room <= 0L) {
				spaceStopped = true;
				continue;
			}

			long affordable = purseKnown
					? (long) Math.floor(Math.max(0.0, budget - cost) / price)
					: Long.MAX_VALUE;
			long take = Math.min(amount, Math.min(affordable, room));

			if (take > 0L) {
				units += take;
				cost += price * take;
			}

			if (take < amount) {
				if (affordable <= room) {
					purseStopped = true;
				}

				if (room <= affordable) {
					spaceStopped = true;
				}
			}
		}

		if (bookUnits <= 0L || units <= 0L) {
			return null;
		}

		double average = cost / units;
		double perUnit = npcPrice - average;

		if (perUnit <= EPSILON) {
			return null;
		}

		double limitUnits = limitCoins / npcPrice;
		double flowPerDay = Math.max(0L, product.buyMovingWeek()) / 7.0;
		double flowPerHour = flowPerDay / HOURS_PER_DAY;
		double limitPerHour = limitUnits / HOURS_PER_DAY;
		double depthPerHour = bookUnits / DEPTH_CYCLE_HOURS;
		double batchRate = units / DEPTH_CYCLE_HOURS;
		double effectiveDepth = Math.min(depthPerHour, batchRate);
		double rate = Math.min(Math.min(flowPerHour, limitPerHour),
				Math.min(effectiveDepth, MANUAL_ITEMS_PER_HOUR));

		if (rate <= 0.0) {
			return null;
		}

		String constraint = bound(rate, flowPerHour, limitPerHour, effectiveDepth);

		// The book was deeper than one inventory load (or one purse) could fund.
		if ("depth".equals(constraint) && batchRate < depthPerHour) {
			constraint = spaceStopped && (!purseStopped || capacity <= units) ? "inventory" : "purse";
		}

		return new NpcFlip.Method("IB", average, units, bookUnits, cost, perUnit, rate,
				perUnit * rate, limitUnits / rate, Math.round(flowPerDay), constraint, 0.0);
	}

	private static NpcFlip.Method order(BazaarProduct product, double npcPrice, double budget,
			boolean purseKnown, int capacity, double limitCoins, double targetHours) {
		double bid = product.bestBid();

		if (bid <= 0.0) {
			return null;
		}

		double ask = product.bestAsk();
		double price = round(ask > 0.0 ? Math.min(ask, bid + TICK) : bid + TICK);
		double perUnit = npcPrice - price;

		if (price <= 0.0 || perUnit <= EPSILON) {
			return null;
		}

		double limitUnits = limitCoins / npcPrice;
		double flowPerDay = Math.max(0L, product.sellMovingWeek()) / 7.0;
		double flowPerHour = flowPerDay / HOURS_PER_DAY;
		double limitPerHour = limitUnits / HOURS_PER_DAY;
		double wanted = flowPerHour * targetHours;
		double affordable = purseKnown ? budget / price : Double.POSITIVE_INFINITY;
		long units = (long) Math.floor(Math.min(Math.min(wanted, affordable), capacity));

		if (units < 1L) {
			return null;
		}

		double cycleRate = units / DEPTH_CYCLE_HOURS;
		double rate = Math.min(Math.min(flowPerHour, limitPerHour),
				Math.min(cycleRate, MANUAL_ITEMS_PER_HOUR));

		if (rate <= 0.0) {
			return null;
		}

		double queued = queuedBids(product.bids(), price);
		double fillHours = flowPerHour > 0.0 ? (queued + units) / flowPerHour : 0.0;
		String constraint = bound(rate, flowPerHour, limitPerHour, cycleRate);

		// When the batch is small, say why: the purse or the free inventory, not an invisible cap.
		if ("depth".equals(constraint) && flowPerHour > cycleRate) {
			if (purseKnown && affordable < wanted && affordable <= capacity) {
				constraint = "purse";
			} else if (capacity < wanted) {
				constraint = "inventory";
			}
		}

		return new NpcFlip.Method("BO", price, units, 0L, units * price, perUnit, rate,
				perUnit * rate, limitUnits / rate, Math.round(flowPerDay), constraint, fillHours);
	}

	/** The smallest of the four pace caps, named so the tooltip can explain the row. */
	private static String bound(double rate, double flow, double limit, double depth) {
		if (near(rate, MANUAL_ITEMS_PER_HOUR)) {
			return "clicks";
		}

		if (near(rate, limit)) {
			return "npc";
		}

		if (near(rate, depth)) {
			return "depth";
		}

		return "volume";
	}

	private static double queuedBids(List<OrderLevel> bids, double price) {
		double total = 0.0;

		for (OrderLevel level : bids) {
			if (level.pricePerUnit() >= price - EPSILON) {
				total += level.amount();
			}
		}

		return total;
	}

	private static boolean near(double left, double right) {
		return Math.abs(left - right) <= Math.max(EPSILON, Math.abs(right) * 1.0E-9);
	}

	private static double round(double value) {
		return Math.round(value * 10.0) / 10.0;
	}
}
