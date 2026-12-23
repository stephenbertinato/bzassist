package dev.bzassist.client.bazaar;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The bazaar profit ledger: what stock was actually acquired, what it cost, which sell offers are
 * still waiting, and what has been realized.
 *
 	 * <p><strong>Only a real purchase creates a cost.</strong> A {@code Buy Order Setup} line records
	 * an order; it does not buy anything. The cost appears when the order fills (the order's own price
	 * becomes the known purchase price) or when items are claimed with a {@code bought for} figure
	 * (the parser turns {@code bought for 16,273 each} into the total cost of the claimed units).
 * An unfilled or cancelled order is never used as the cost of a sale.</p>
 *
 * <p><strong>The live market never prices stock.</strong> The old model used the best bid plus one
 * tick whenever it did not know a cost. That estimate could be higher than the after-tax sale
 * proceeds, so a profitable flip could be reported as a loss. This ledger uses recorded purchases
 * only. A sell offer consumes claimed stock oldest first, then a filled buy order whose item claim
 * was not seen. A unit with no recorded cost stays unpriced: it adds nothing to pending and nothing
 * to realized profit. It is never counted as a fake loss, and it is never counted as free profit.</p>
 *
 * <p><strong>Every completed flip counts.</strong> A sell offer reserves the cost of its units when
 * it is listed. When the claim arrives, the gain is the claimed coins minus that reserved cost. A
 * claim with no matching offer is priced from remaining stock, so an old or missed offer does not
 * drop the sale. A real loss still shows as a negative gain.</p>
 *
 * <p>All amounts are coins and already net of the bazaar tax on the sell side. Chat parsing lives in
 * {@link ProfitChat}; this class only owns the accounting state and its line format, so the same
 * arithmetic can be replayed in a headless check.</p>
 */
public final class ProfitLedger {
	/**
	 * Version 5. Versions 1-3 priced unknown stock from the live market, so none of their state is
	 * read. Version 4 was written by a parser that never saw a buy fill or an item-claim cost, so its
	 * open orders and pending offers are untrusted. Version 4's total, claimed basis and gain
	 * history are kept; they did not depend on those missing lines.
	 */
	public static final int VERSION = 5;

	/** A bazaar order expires after seven days; anything older can no longer be open. */
	private static final long ORDER_LIFETIME_MS = 7L * 24L * 60L * 60L * 1000L;
	/** Completed gains are kept this long so daily and rolling totals can be recomputed. */
	private static final long GAIN_HISTORY_MS = 60L * 24L * 60L * 60L * 1000L;
	private static final double EPSILON = 1.0E-9;
	/**
	 * Rounding slack between the offer setup (one decimal) and the claim (a whole coin). The claim
	 * is printed as an integer while the setup can end in .1, so the same sale can differ by about
	 * one coin before any real mismatch.
	 */
	private static final double CLAIM_TOLERANCE = 1.5;
	/**
	 * A log timestamp has whole seconds, so a claim read from the log can look up to one second
	 * older than the offer it belongs to. Do not reject an offer inside that second.
	 */
	private static final long CLAIM_TIME_SLACK_MS = 1_000L;

	/** One realized gain, for the daily windows and the claim popup. */
	public record Gain(long at, double amount) {
	}

	/** One claimed batch of stock. Lots are consumed oldest first, each at its own cost. */
	private static final class StockLot {
		private int units;
		private double cost;

		private StockLot(int units, double cost) {
			this.units = units;
			this.cost = cost;
		}
	}

	private static final class Buy {
		private int units;
		private double cost;
		private boolean filled;
		private final long at;

		private Buy(int units, double cost, boolean filled, long at) {
			this.units = units;
			this.cost = cost;
			this.filled = filled;
			this.at = at;
		}
	}

	private static final class Offer {
		private int units;
		/** The whole after-tax proceeds of the offer, for all remaining units. */
		private double net;
		/** The cost of the {@link #priced} units only, not of every remaining unit. */
		private double cost;
		/** How many of the remaining units have a cost in {@link #cost}. */
		private int priced;
		private final long at;

		private Offer(int units, double net, double cost, int priced, long at) {
			this.units = units;
			this.net = net;
			this.cost = cost;
			this.priced = Math.max(0, Math.min(priced, units));
			this.at = at;
		}

		/** The after-tax proceeds of the units that have a cost. */
		private double pricedNet() {
			return units <= 0 || priced <= 0 ? 0.0 : net * priced / units;
		}
	}

	/** The part of an offer consumed by a claim or a cancel. */
	private record Take(double cost, double net, int units, int priced) {
	}

	/** A whole or partial offer in a combined claim. */
	private record Part(Offer offer, int units) {
	}

	/** Stock consumed for a claim or an instant sale: the cost and the units it covered. */
	private record Stock(double cost, int units) {
	}

	private final Map<String, List<StockLot>> basis = new LinkedHashMap<>();
	private final Map<String, List<Buy>> buys = new LinkedHashMap<>();
	private final Map<String, List<Offer>> offers = new LinkedHashMap<>();
	private final List<Gain> gains = new ArrayList<>();
	private double total;

	/** A buy order was accepted. It is an open order, not a purchase, so no basis is created. */
	public void buyPlaced(String key, int units, double coins, long now) {
		if (!usable(key, units) || !positive(coins)) {
			return;
		}

		buys.computeIfAbsent(key, ignored -> new ArrayList<>())
				.add(new Buy(units, coins, false, now));
		prune(now);
	}

	/**
	 * A buy order filled. The fill line names the product and quantity but not the price, so prefer
	 * an order with exactly that quantity, then the highest bid (the one most likely to fill), then
	 * the oldest. The fill records the order's real price as the latest purchase price. The units
	 * stay available for an item claim or for a sell offer placed from the filled order.
	 */
	public void buyFilled(String key, int units, long now) {
		List<Buy> lots = buys.get(key);

		if (lots == null || units <= 0) {
			return;
		}

		int left = units;

		while (left > 0) {
			Buy best = null;

			for (Buy lot : lots) {
				if (lot.filled || lot.units <= 0) {
					continue;
				}

				boolean exact = lot.units == left;
				boolean bestExact = best != null && best.units == left;
				double price = lot.cost / lot.units;
				double bestPrice = best == null ? 0.0 : best.cost / best.units;

				if (best == null || (exact && !bestExact)
						|| (exact == bestExact && price > bestPrice + EPSILON)
						|| (exact == bestExact && Math.abs(price - bestPrice) <= EPSILON
								&& lot.at < best.at)) {
					best = lot;
				}
			}

			if (best == null) {
				break;
			}

			int take = Math.min(left, best.units);

			if (take >= best.units) {
				best.filled = true;
				left -= take;
			} else {
				double share = best.cost * take / best.units;
				best.units -= take;
				best.cost = Math.max(0.0, best.cost - share);
				lots.add(lots.indexOf(best), new Buy(take, share, true, best.at));
				left -= take;
			}
		}

		prune(now);
	}

	/**
	 * Items were taken out of a buy order. The {@code bought for} figure, when printed, is the exact
	 * cost of these units; without it the order's own cost is used. Consuming the open order first
	 * keeps a new purchase from being merged into unrelated leftover basis.
	 */
	public void itemsClaimed(String key, int units, double paid, long now) {
		if (!usable(key, units)) {
			return;
		}

		int left = units;
		int covered = 0;
		double lotCost = 0.0;
		List<Buy> lots = buys.get(key);

		if (lots != null) {
			// A claim can only come out of a filled order, so consume those first. Otherwise an
			// older unfilled order (or one whose fill notice was missed) could leave a filled lot
			// behind to price the same units a second time.
			for (boolean filled : new boolean[] {true, false}) {
				Iterator<Buy> iterator = lots.iterator();

				while (iterator.hasNext() && left > 0) {
					Buy lot = iterator.next();

					if (lot.filled != filled) {
						continue;
					}

					int take = Math.min(left, lot.units);

					if (take <= 0) {
						continue;
					}

					double share = lot.cost * take / lot.units;
					lot.units -= take;
					lot.cost = Math.max(0.0, lot.cost - share);
					covered += take;
					lotCost += share;
					left -= take;

					if (lot.units <= 0) {
						iterator.remove();
					}
				}

				if (left <= 0) {
					break;
				}
			}

			if (lots.isEmpty()) {
				buys.remove(key);
			}
		}

		if (positive(paid)) {
			addBasis(key, units, paid);
		} else if (covered > 0 && positive(lotCost)) {
			addBasis(key, covered, lotCost);
		}

		prune(now);
	}

	/**
	 * A buy order was cancelled and its unused escrow was refunded in coins. The cancel line does not
	 * name the item, so the one unfilled order whose own cost equals the refund is closed. A filled
	 * order is never removed. When no order matches, nothing is removed and the caller can report it.
	 *
	 * @return true when one open order was closed
	 */
	public boolean buyRefunded(double coins, long now) {
		if (!positive(coins)) {
			return false;
		}

		String matchKey = null;
		Buy match = null;
		double tolerance = Math.max(CLAIM_TOLERANCE, coins * 1.0E-6);
		double bestError = Double.MAX_VALUE;

		for (Map.Entry<String, List<Buy>> entry : buys.entrySet()) {
			for (Buy lot : entry.getValue()) {
				if (lot.filled || lot.units <= 0) {
					continue;
				}

				double error = Math.abs(lot.cost - coins);

				if (error > tolerance) {
					continue;
				}

				if (match == null || error < bestError
						|| (error == bestError && lot.at < match.at)) {
					match = lot;
					matchKey = entry.getKey();
					bestError = error;
				}
			}
		}

		if (match == null) {
			return false;
		}

		List<Buy> lots = buys.get(matchKey);
		lots.remove(match);

		if (lots.isEmpty()) {
			buys.remove(matchKey);
		}

		prune(now);
		return true;
	}

	/** A buy order was cancelled. Remove the refunded units; nothing was bought, so no basis moves. */
	public void buyCancelled(String key, int units, long now) {
		if (!usable(key, units)) {
			return;
		}

		List<Buy> lots = buys.get(key);

		if (lots == null) {
			return;
		}

		remove(lots, units);

		if (lots.isEmpty()) {
			buys.remove(key);
		}

		prune(now);
	}

	/**
	 * A sell offer was listed. Reserve claimed stock first, oldest lot first, then a filled buy order
	 * whose item claim was not seen. Units with no recorded cost stay unpriced: they add nothing to
	 * pending and are never charged a market estimate.
	 */
	public void sellOfferPlaced(String key, int units, double net, long now) {
		if (!usable(key, units) || !positive(net)) {
			return;
		}

		Stock stock = consumeStock(key, units);
		double cost = stock.cost();
		int priced = stock.units();

		offers.computeIfAbsent(key, ignored -> new ArrayList<>())
				.add(new Offer(units, net, cost, priced, now));
		prune(now);
	}

	/** Items were bought instantly at the printed total: a real purchase, so it creates basis. */
	public void instantBought(String key, int units, double coins, long now) {
		if (!usable(key, units) || !positive(coins)) {
			return;
		}

		addBasis(key, units, coins);
		prune(now);
	}

	/**
	 * Items were sold instantly, with no sell offer. The sale is priced from claimed stock and filled
	 * buys, so it counts like a claimed sale. A unit with no recorded cost adds no revenue and no
	 * loss.
	 *
	 * @return the realized gain, or 0 when no cost is known
	 */
	public double instantSold(String key, int units, double coins, long now) {
		if (!usable(key, units) || !positive(coins)) {
			return 0.0;
		}

		return realizeUnlisted(key, units, coins, now);
	}

	/** A sell offer was cancelled: the priced units and their cost go back to the basis. */
	public boolean sellOfferCancelled(String key, int units, long now) {
		List<Offer> list = offers.get(key);

		if (list == null || list.isEmpty() || units <= 0) {
			return false;
		}

		Offer exact = null;

		for (Offer offer : list) {
			if (offer.units == units) {
				exact = offer;
				break;
			}
		}

		if (exact != null) {
			list.remove(exact);
			addBasis(key, exact.priced, exact.cost);
		} else {
			int left = units;
			Iterator<Offer> iterator = list.iterator();

			while (iterator.hasNext() && left > 0) {
				Offer offer = iterator.next();
				int take = Math.min(left, offer.units);
				Take part = split(offer, take);
				addBasis(key, part.priced(), part.cost());
				left -= take;

				if (offer.units <= 0) {
					iterator.remove();
				}
			}
		}

		if (list.isEmpty()) {
			offers.remove(key);
		}

		prune(now);
		return true;
	}

	/** The result of replaying one claim against the offers already on disk. */
	public record ReplayResult(boolean applied, double gain) {
	}

	/**
	 * Applies a claim only when a recorded sell offer explains it. Used by the log replay so a claim
	 * for an offer the ledger never saw cannot consume unrelated stock or invent profit. An offer
	 * listed after the claim is ignored. An offer with no cost is left pending unless the ledger has
	 * a real purchase price for the item at that time.
	 */
	public ReplayResult claimRecorded(String key, int units, double coins, long claimAt) {
		if (!usable(key, units) || !positive(coins)) {
			return new ReplayResult(false, 0.0);
		}

		List<Offer> list = offers.get(key);

		if (list == null || list.isEmpty()) {
			return new ReplayResult(false, 0.0);
		}

		Offer matched = match(list, units, coins, claimAt);
		List<Part> prefix = matched == null ? combinedPrefix(list, units, coins, claimAt) : null;

		if (matched == null && prefix == null) {
			return new ReplayResult(false, 0.0);
		}

		if (!fullyPriced(matched, prefix, units)) {
			return new ReplayResult(false, 0.0);
		}

		return new ReplayResult(true, claim(key, units, coins, claimAt));
	}

	/** True when every unit the claim would consume already has a recorded cost. */
	private static boolean fullyPriced(Offer matched, List<Part> prefix, int units) {
		if (matched != null) {
			return takeFullyPriced(matched, Math.min(units, matched.units));
		}

		for (Part part : prefix) {
			if (!takeFullyPriced(part.offer(), part.units())) {
				return false;
			}
		}

		return true;
	}

	private static boolean takeFullyPriced(Offer offer, int units) {
		return units <= 0 || (units <= offer.units && offer.priced >= units);
	}

	/**
	 * Coins were claimed from a sale. A claim is matched to the offer its units and after-tax coins
	 * describe, preferring an exact quantity and then an offer that can cover it. A combined claim
	 * with no single match is accepted when its oldest-first prefix accounts for both the units and
	 * the proceeds. When no offer fits exactly, the closest offer is consumed so the sale is not
	 * lost to rounding or a missed setup line; an inexact claim is capped at that offer's own net,
	 * so a mismatch cannot invent revenue.
	 *
	 * <p>Only units with a recorded cost add cost to the gain. If an offer has unpriced units, their
	 * share of the claim is left out entirely. They never create a loss.</p>
	 */
	public double claim(String key, int units, double coins, long now) {
		if (!usable(key, units) || !positive(coins)) {
			return 0.0;
		}

		List<Offer> list = offers.get(key);

		if (list == null || list.isEmpty()) {
			return realizeUnlisted(key, units, coins, now);
		}

		double cost = 0.0;
		int covered = 0;
		int offerCovered = 0;
		int offerPriced = 0;
		boolean exact = true;
		boolean capped = false;
		double cappedNet = 0.0;
		Offer matched = match(list, units, coins, now);

		if (matched == null) {
			List<Part> prefix = combinedPrefix(list, units, coins, now);

			if (prefix != null) {
				for (Part part : prefix) {
					Take taken = split(part.offer(), part.units());
					cost += taken.cost();
					covered += taken.units();
					offerCovered += taken.units();
					offerPriced += taken.priced();

					if (part.offer().units <= 0) {
						list.remove(part.offer());
					}
				}
			} else {
				matched = closest(list, units, coins, now);
				exact = false;
			}
		}

		if (matched != null) {
			int take = Math.min(units, matched.units);
			Take part = split(matched, take);
			cost += part.cost();
			covered += take;
			offerCovered += take;
			offerPriced += part.priced();

			if (matched.units <= 0) {
				list.remove(matched);
			}

			if (!exact) {
				// The closest offer explains the claim, but only up to its own after-tax proceeds.
				capped = true;
				cappedNet = part.net();
			}
		}

		if (list.isEmpty()) {
			offers.remove(key);
		}

		if (covered <= 0) {
			return realizeUnlisted(key, units, coins, now);
		}

		int pricedCovered = offerPriced;

		if (exact) {
			// A claim can cover more units than the offer. Use real stock for the rest.
			int left = units - covered;

			if (left > 0) {
				Stock extra = consumeStock(key, left);
				cost += extra.cost();
				covered += extra.units();
				pricedCovered += extra.units();
			}
		} else {
			// An inexact match is anchored to one offer. Do not take extra revenue from the claim
			// or consume unrelated basis: realize only the offer's own priced share.
			covered = offerCovered;
			pricedCovered = offerPriced;
		}

		double realized;

		if (capped) {
			realized = offerCovered <= 0 ? 0.0
					: cappedNet * Math.min(1.0, (double) offerPriced / offerCovered);
		} else {
			realized = coins * Math.min(pricedCovered, units) / units;
		}

		double gain = realized - cost;

		if (!Double.isFinite(gain) || Math.abs(gain) < EPSILON) {
			return 0.0;
		}

		total += gain;
		gains.add(new Gain(now, gain));
		prune(now);
		return gain;
	}

	/**
	 * The offer a claim describes, or null when no single offer does. An exact quantity wins, then
	 * an offer that can cover the claim, then the closest proceeds. If no offer covers the claim and
	 * more than one offer has its price, the claim is combined rather than anchored to one offer.
	 */
	private static Offer match(List<Offer> list, int units, double coins, long claimAt) {
		Offer best = null;
		double bestError = Double.MAX_VALUE;
		int matches = 0;

		for (Offer offer : list) {
			if (offer.at > claimAt + CLAIM_TIME_SLACK_MS || offer.units <= 0 || offer.net <= 0.0) {
				continue;
			}

			double expected = offer.net * units / offer.units;
			double error = Math.abs(expected - coins);

			if (error > Math.max(CLAIM_TOLERANCE, Math.abs(expected) * 1.0E-9)) {
				continue;
			}

			matches++;
			boolean exact = offer.units == units;
			boolean bestExact = best != null && best.units == units;
			boolean covers = offer.units >= units;
			boolean bestCovers = best != null && best.units >= units;

			if (best == null || (exact && !bestExact)
					|| (exact == bestExact && covers && !bestCovers)
					|| (exact == bestExact && covers == bestCovers && (error < bestError
							|| (error == bestError && offer.units > best.units)))) {
				best = offer;
				bestError = error;
			}
		}

		if (best == null) {
			return null;
		}

		return best.units >= units || matches == 1 ? best : null;
	}

	/**
	 * The oldest-first prefix of offers whose full proceeds and units account for the claim. A
	 * combined claim must not consume an offer whose own sale price cannot explain the coins.
	 */
	private static List<Part> combinedPrefix(List<Offer> list, int units, double coins, long claimAt) {
		List<Part> parts = new ArrayList<>();
		int left = units;
		double fullNet = 0.0;

		for (Offer offer : list) {
			if (left <= 0) {
				break;
			}

			if (offer.at > claimAt + CLAIM_TIME_SLACK_MS) {
				continue;
			}

			if (offer.units <= 0 || offer.net <= 0.0) {
				return null;
			}

			int take = Math.min(left, offer.units);
			fullNet += offer.net * take / offer.units;
			parts.add(new Part(offer, take));
			left -= take;
		}

		if (left > 0) {
			return null;
		}

		int slack = Math.max(1, parts.size());
		return Math.abs(fullNet - coins) <= Math.max(CLAIM_TOLERANCE * slack,
				Math.abs(coins) * 1.0E-9) ? parts : null;
	}

	/** Prices a claim with no matching offer from filled stock, claimed basis, then a real buy. */
	private double realizeUnlisted(String key, int units, double coins, long now) {
		Stock stock = consumeStock(key, units);
		double cost = stock.cost();
		int priced = stock.units();

		if (priced <= 0) {
			return 0.0;
		}

		double realized = coins * Math.min(priced, units) / units;
		double gain = realized - cost;

		if (!Double.isFinite(gain) || Math.abs(gain) < EPSILON) {
			return 0.0;
		}

		total += gain;
		gains.add(new Gain(now, gain));
		prune(now);
		return gain;
	}

	/**
	 * Takes cost from claimed stock first, then from filled buy lots whose item claim was not seen.
	 * Stock lots are consumed oldest first, so an old cheap batch is not averaged with a newer
	 * expensive one. Unfilled orders are not stock.
	 */
	private Stock consumeStock(String key, int units) {
		double cost = 0.0;
		int covered = 0;
		List<StockLot> stock = basis.get(key);

		if (stock != null) {
			Iterator<StockLot> iterator = stock.iterator();

			while (iterator.hasNext() && covered < units) {
				StockLot lot = iterator.next();
				int take = Math.min(units - covered, lot.units);
				double share = lot.cost * take / lot.units;
				lot.units -= take;
				lot.cost = Math.max(0.0, lot.cost - share);
				cost += share;
				covered += take;

				if (lot.units <= 0) {
					iterator.remove();
				}
			}

			if (stock.isEmpty()) {
				basis.remove(key);
			}
		}

		List<Buy> lots = buys.get(key);

		if (covered < units && lots != null) {
			Iterator<Buy> iterator = lots.iterator();

			while (iterator.hasNext() && covered < units) {
				Buy lot = iterator.next();

				if (!lot.filled || lot.units <= 0) {
					continue;
				}

				int take = Math.min(units - covered, lot.units);
				double share = lot.cost * take / lot.units;
				lot.units -= take;
				lot.cost = Math.max(0.0, lot.cost - share);
				cost += share;
				covered += take;

				if (lot.units <= 0) {
					iterator.remove();
				}
			}

			if (lots.isEmpty()) {
				buys.remove(key);
			}
		}

		return new Stock(cost, covered);
	}

	/** The offer a claim most likely belongs to when no single offer or prefix fits exactly. */
	private static Offer closest(List<Offer> list, int units, double coins, long claimAt) {
		Offer best = null;
		double bestError = Double.MAX_VALUE;

		for (Offer offer : list) {
			if (offer.at > claimAt + CLAIM_TIME_SLACK_MS || offer.units <= 0 || offer.net <= 0.0) {
				continue;
			}

			int take = Math.min(units, offer.units);
			double expected = offer.net * take / offer.units;
			double error = Math.abs(expected - coins);
			boolean exact = offer.units == units;
			boolean bestExact = best != null && best.units == units;
			boolean covers = offer.units >= units;
			boolean bestCovers = best != null && best.units >= units;

			if (best == null || (exact && !bestExact)
					|| (exact == bestExact && covers && !bestCovers)
					|| (exact == bestExact && covers == bestCovers && error < bestError)
					|| (exact == bestExact && covers == bestCovers && error == bestError
							&& offer.units > best.units)) {
				best = offer;
				bestError = error;
			}
		}

		return best;
	}

	/** Expected profit on listed offers: the priced units' proceeds minus their cost. */
	public double pending() {
		double sum = 0.0;

		for (List<Offer> list : offers.values()) {
			for (Offer offer : list) {
				sum += offer.pricedNet() - offer.cost;
			}
		}

		return sum;
	}

	public double total() {
		return total;
	}

	/** True when nothing is recorded: no total, stock, open order, offer or gain. */
	public boolean isEmpty() {
		return total == 0.0 && basis.isEmpty() && buys.isEmpty() && offers.isEmpty()
				&& gains.isEmpty();
	}

	/** Restores a total read from an older file, without touching the accounting state. */
	public void restoreTotal(double value) {
		if (Double.isFinite(value)) {
			total = value;
		}
	}

	/** Realized gains in {@code [fromInclusive, toExclusive)}. */
	public double gainBetween(long fromInclusive, long toExclusive) {
		double sum = 0.0;

		for (Gain gain : gains) {
			if (gain.at() >= fromInclusive && gain.at() < toExclusive) {
				sum += gain.amount();
			}
		}

		return sum;
	}

	public int basisUnits(String key) {
		List<StockLot> lots = basis.get(key);

		if (lots == null) {
			return 0;
		}

		int units = 0;

		for (StockLot lot : lots) {
			units += lot.units;
		}

		return units;
	}

	public double basisCost(String key) {
		List<StockLot> lots = basis.get(key);

		if (lots == null) {
			return 0.0;
		}

		double cost = 0.0;

		for (StockLot lot : lots) {
			cost += lot.cost;
		}

		return cost;
	}

	public int openBuyUnits(String key) {
		List<Buy> lots = buys.get(key);

		if (lots == null) {
			return 0;
		}

		int units = 0;

		for (Buy lot : lots) {
			units += lot.units;
		}

		return units;
	}

	public int pendingUnits(String key) {
		List<Offer> list = offers.get(key);

		if (list == null) {
			return 0;
		}

		int units = 0;

		for (Offer offer : list) {
			units += offer.units;
		}

		return units;
	}

	/** Clears listed offers and returns their priced units to basis. */
	public double resetPending() {
		double previous = pending();

		for (Map.Entry<String, List<Offer>> entry : offers.entrySet()) {
			for (Offer offer : entry.getValue()) {
				addBasis(entry.getKey(), offer.priced, offer.cost);
			}
		}

		offers.clear();
		return previous;
	}

	/** Drops orders and offers that cannot still be live, and gains outside the daily window. */
	public void prune(long now) {
		// Unfilled orders expire after seven days. Filled units are already bought: they stay in
		// stock until a claim or a sell offer consumes them, however late that happens.
		buys.entrySet().removeIf(entry -> {
			entry.getValue().removeIf(lot -> lot.units <= 0
					|| (!lot.filled && expired(lot.at, now, ORDER_LIFETIME_MS)));
			return entry.getValue().isEmpty();
		});

		offers.entrySet().removeIf(entry -> {
			Iterator<Offer> iterator = entry.getValue().iterator();

			while (iterator.hasNext()) {
				Offer offer = iterator.next();

				if (offer.units <= 0 || expired(offer.at, now, ORDER_LIFETIME_MS)) {
					addBasis(entry.getKey(), offer.priced, offer.cost);
					iterator.remove();
				}
			}

			return entry.getValue().isEmpty();
		});

		gains.removeIf(gain -> expired(gain.at(), now, GAIN_HISTORY_MS));
	}

	/** Serializes the whole ledger, version line first. */
	public List<String> write() {
		List<String> lines = new ArrayList<>();
		lines.add("version\t" + VERSION);
		lines.add("total\t" + total);

		for (Map.Entry<String, List<StockLot>> entry : basis.entrySet()) {
			for (StockLot lot : entry.getValue()) {
				if (lot.units > 0) {
					lines.add("basis\t" + clean(entry.getKey()) + "\t" + lot.units + "\t"
							+ lot.cost);
				}
			}
		}

		for (Map.Entry<String, List<Buy>> entry : buys.entrySet()) {
			for (Buy lot : entry.getValue()) {
				if (lot.units > 0) {
					lines.add("openbuy\t" + clean(entry.getKey()) + "\t" + lot.units + "\t"
							+ lot.cost + "\t" + (lot.filled ? 1 : 0) + "\t" + lot.at);
				}
			}
		}

		for (Map.Entry<String, List<Offer>> entry : offers.entrySet()) {
			for (Offer offer : entry.getValue()) {
				if (offer.units > 0) {
					lines.add("offer\t" + clean(entry.getKey()) + "\t" + offer.units + "\t"
							+ offer.priced + "\t" + offer.net + "\t" + offer.cost + "\t" + offer.at);
				}
			}
		}

		for (Gain gain : gains) {
			lines.add("gain\t" + gain.at() + "\t" + gain.amount());
		}

		return lines;
	}

	/**
	 * Reads a ledger. Version 5 is trusted in full. Version 4 keeps its total, claimed basis, filled
	 * buy lots and gains. Its unpriced offers are dropped, and a priced offer returns its cost to
	 * stock, because a later claim or relist must still be priced. Its unfilled orders are dropped:
	 * the broken v4 parser never closed cancelled orders. Versions 1-3 priced stock from the live
	 * market, so their state is not read at all.
	 */
	public static ProfitLedger read(List<String> lines, long now) {
		ProfitLedger ledger = new ProfitLedger();
		int version = version(lines);

		if (version != VERSION && version != 4) {
			return ledger;
		}

		boolean trustedOrders = version == VERSION;

		for (String line : lines) {
			if (line == null || line.isBlank() || line.startsWith("#")) {
				continue;
			}

			String[] parts = line.split("\t", -1);

			try {
				switch (parts[0]) {
					case "total" -> {
						if (parts.length >= 2) {
							double value = Double.parseDouble(parts[1]);

							if (Double.isFinite(value)) {
								ledger.total = value;
							}
						}
					}
					case "gain" -> {
						if (parts.length >= 3) {
							long at = Long.parseLong(parts[1]);
							double amount = Double.parseDouble(parts[2]);

							if (at > 0L && Double.isFinite(amount) && Math.abs(amount) >= EPSILON) {
								ledger.gains.add(new Gain(at, amount));
							}
						}
					}
					case "basis" -> {
						if (parts.length >= 4) {
							ledger.addBasis(parts[1], Integer.parseInt(parts[2]),
									Double.parseDouble(parts[3]));
						}
					}
					case "openbuy" -> {
						if (parts.length >= 6) {
							int units = Integer.parseInt(parts[2]);
							double cost = Double.parseDouble(parts[3]);
							boolean filled = "1".equals(parts[4]);
							long at = Long.parseLong(parts[5]);

							// A filled lot is real purchased stock, so a v4 file may keep it. An unfilled
							// v4 order is untrusted: the broken v4 parser never closed cancelled orders.
							if ((trustedOrders || filled) && units > 0 && at > 0L
									&& Double.isFinite(cost) && cost > 0.0) {
								ledger.buys.computeIfAbsent(parts[1], ignored -> new ArrayList<>())
										.add(new Buy(units, cost, filled, at));
							}
						}
					}
					case "offer" -> {
						if (parts.length >= 7) {
							int units = Integer.parseInt(parts[2]);
							int priced = Integer.parseInt(parts[3]);
							double net = Double.parseDouble(parts[4]);
							double cost = Double.parseDouble(parts[5]);
							long at = Long.parseLong(parts[6]);

							if (units > 0 && priced >= 0 && priced <= units && at > 0L
									&& Double.isFinite(net) && net > 0.0
									&& Double.isFinite(cost) && cost >= 0.0) {
								if (trustedOrders) {
									ledger.offers.computeIfAbsent(parts[1], ignored -> new ArrayList<>())
											.add(new Offer(units, net, cost, priced, at));
								} else {
									// The offer is cleared, but its priced units were a real purchase. Put
									// their cost back into stock so a later claim or relist is not free.
									ledger.addBasis(parts[1], priced, cost);
								}
							}
						}
					}
					default -> {
					}
				}
			} catch (RuntimeException ignored) {
				// A corrupt line must not take the rest of the ledger with it.
			}
		}

		ledger.prune(now);
		return ledger;
	}

	/** The version line of a ledger file, or 1 for the old format that had none. */
	public static int version(List<String> lines) {
		for (String line : lines) {
			if (line != null && line.startsWith("version\t")) {
				try {
					return Integer.parseInt(line.substring(8).trim());
				} catch (NumberFormatException ignored) {
					return 1;
				}
			}
		}

		return 1;
	}

	private static Take split(Offer offer, int units) {
		if (units >= offer.units) {
			Take whole = new Take(offer.cost, offer.net, offer.units, offer.priced);
			offer.units = 0;
			offer.cost = 0.0;
			offer.net = 0.0;
			offer.priced = 0;
			return whole;
		}

		double net = offer.net * units / offer.units;
		int priced = Math.min(units, offer.priced);
		double cost = offer.priced <= 0 ? 0.0 : offer.cost * priced / offer.priced;
		offer.units -= units;
		offer.net = Math.max(0.0, offer.net - net);
		offer.priced -= priced;
		offer.cost = Math.max(0.0, offer.cost - cost);
		return new Take(cost, net, units, priced);
	}

	/** Removes refunded units from unfilled orders only: a fill cannot be cancelled. */
	private static void remove(List<Buy> lots, int units) {
		int left = units;
		Iterator<Buy> iterator = lots.iterator();

		while (iterator.hasNext() && left > 0) {
			Buy lot = iterator.next();

			if (lot.filled) {
				continue;
			}

			int take = Math.min(left, lot.units);
			double share = lot.cost * take / lot.units;
			lot.units -= take;
			lot.cost = Math.max(0.0, lot.cost - share);
			left -= take;

			if (lot.units <= 0) {
				iterator.remove();
			}
		}
	}

	private void addBasis(String key, int units, double cost) {
		if (units <= 0 || !positive(cost)) {
			return;
		}

		basis.computeIfAbsent(key, ignored -> new ArrayList<>())
				.add(new StockLot(units, cost));
	}

	private static boolean usable(String key, int units) {
		return key != null && !key.isBlank() && units > 0;
	}

	private static boolean positive(double value) {
		return Double.isFinite(value) && value > 0.0;
	}

	private static boolean expired(long at, long now, long maxAge) {
		return at > 0L && now - at > maxAge;
	}

	private static String clean(String key) {
		return key.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
	}
}
