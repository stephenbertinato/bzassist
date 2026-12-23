package dev.bzassist.client.craft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarProduct;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.OrderLevel;

/**
 * Prices every bundled crafting recipe against the live bazaar and ranks the result.
 *
 * <p>Only recipes whose output and every material are bazaar products are in the catalog, so a flip
 * never needs an Auction House purchase. Each recipe is quoted four ways:</p>
 *
 * <ul>
 *     <li><strong>IB</strong> buys materials by walking the ask book, paying for the depth the craft
 *     actually consumes. <strong>BO</strong> buys through orders one tick above the best bid, capped
 *     at the best ask so an order can never cost more than an instant buy.</li>
 *     <li><strong>IS</strong> sells the output instantly into the bid book, after bazaar tax.
 *     <strong>SO</strong> lists it one tick under the best ask, also after tax.</li>
 * </ul>
 *
 * <p>Profit per hour is not {@code profit / one craft}. It is capped by the slower side's weekly
 * flow, by a manual click ceiling, and by the batch the purse, free inventory and target fill window
 * can support. Walking the books means a recipe that needs 160 units pays for the depth it consumes.
 * The quote also keeps profit per item and the expected batch, because those are the numbers a
 * player actually compares before opening the crafting grid.</p>
 */
public final class CraftOptimizer {
	/** Crafts a player can complete in an hour, including buying materials and claiming output. */
	public static final double CRAFTS_PER_HOUR = 600.0;

	private static final double HOURS_PER_WEEK = 7.0 * 24.0;
	private static final double TICK = 0.1;
	private static final double MIN_PRICE_RATIO = 0.5;
	private static final double MAX_PRICE_RATIO = 2.0;
	private static final double EPSILON = 1.0E-6;
	private static final double MIN_TARGET_HOURS = 0.25;

	private CraftOptimizer() {
	}

	public static List<CraftFlip> rank(BazaarSnapshot snapshot, double taxFraction,
			boolean purseKnown, long purse, int freeSlots, double targetFillHours, int limit) {
		if (snapshot == null || snapshot.isEmpty() || limit <= 0) {
			return List.of();
		}

		double tax = Math.max(0.0, Math.min(1.0, taxFraction));
		int slots = Math.max(0, freeSlots);
		double targetHours = Math.max(MIN_TARGET_HOURS, targetFillHours);
		Map<String, CraftFlip> best = new HashMap<>();

		for (CraftRecipe recipe : CraftCatalog.recipes()) {
			CraftFlip flip = evaluate(recipe, snapshot, tax, purseKnown, purse, slots, targetHours);

			if (flip != null) {
				best.merge(recipe.id(), flip,
						(left, right) -> left.profitPerHour() >= right.profitPerHour() ? left : right);
			}
		}

		List<CraftFlip> flips = new ArrayList<>(best.values());
		flips.sort(Comparator.comparingDouble(CraftFlip::profitPerHour).reversed());
		return flips.size() > limit ? new ArrayList<>(flips.subList(0, limit)) : flips;
	}

	/** Every profitable quote for one recipe, or null when none of the four combinations works. */
	public static CraftFlip evaluate(CraftRecipe recipe, BazaarSnapshot snapshot, double taxFraction,
			boolean purseKnown, long purse, int freeSlots, double targetFillHours) {
		if (recipe == null || recipe.count() <= 0 || recipe.inputs().isEmpty()) {
			return null;
		}

		BazaarProduct output = snapshot.get(recipe.id());

		if (output == null) {
			return null;
		}

		double tax = Math.max(0.0, Math.min(1.0, taxFraction));
		double targetHours = Math.max(MIN_TARGET_HOURS, targetFillHours);
		List<CraftFlip.Quote> quotes = new ArrayList<>(4);

		for (int mask = 0; mask < 4; mask++) {
			CraftFlip.Quote quote = quote(recipe, output, snapshot, (mask & 1) != 0, (mask & 2) != 0,
					tax, purseKnown, purse, freeSlots, targetHours);

			if (quote != null) {
				quotes.add(quote);
			}
		}

		if (quotes.isEmpty()) {
			return null;
		}

		CraftFlip.Quote best = quotes.stream()
				.max(Comparator.comparingDouble(CraftFlip.Quote::profitPerHour))
				.orElseThrow();
		return new CraftFlip(recipe, best, quotes);
	}

	private static CraftFlip.Quote quote(CraftRecipe recipe, BazaarProduct output,
			BazaarSnapshot snapshot, boolean buyOrder, boolean sellOrder, double tax,
			boolean purseKnown, long purse, int freeSlots, double targetHours) {
		double buyCost = 0.0;
		double materialFlow = Double.POSITIVE_INFINITY;

		for (CraftRecipe.Input input : recipe.inputs()) {
			if (input.qty() <= 0) {
				return null;
			}

			BazaarProduct product = snapshot.get(input.id());

			if (product == null) {
				return null;
			}

			if (buyOrder) {
				double bid = product.bestBid();
				double ask = product.bestAsk();

				if (bid <= 0.0) {
					return null;
				}

				double price = round(ask > 0.0 ? Math.min(ask, bid + TICK) : bid + TICK);

				if (price <= 0.0) {
					return null;
				}

				buyCost += price * input.qty();
				materialFlow = Math.min(materialFlow,
						weeklyFlow(product.sellMovingWeek()) / input.qty());
			} else {
				double instant = walk(product.asks(), input.qty(), true);

				if (instant < 0.0) {
					return null;
				}

				buyCost += instant;
				materialFlow = Math.min(materialFlow,
						weeklyFlow(product.buyMovingWeek()) / input.qty());
			}
		}

		if (buyCost <= 0.0) {
			return null;
		}

		double revenue;
		double demandFlow;

		if (sellOrder) {
			double ask = output.bestAsk();
			double smoothed = output.apiBuyPrice();

			if (ask <= 0.2 || smoothed <= 0.0
					|| ask < smoothed * MIN_PRICE_RATIO || ask > smoothed * MAX_PRICE_RATIO) {
				return null;
			}

			double price = round(ask - TICK);

			if (price <= 0.0) {
				return null;
			}

			revenue = price * recipe.count() * (1.0 - tax);
			demandFlow = weeklyFlow(output.buyMovingWeek()) / recipe.count();
		} else {
			double bid = output.bestBid();
			double smoothed = output.apiSellPrice();

			if (bid <= 0.0 || smoothed <= 0.0
					|| bid < smoothed * MIN_PRICE_RATIO || bid > smoothed * MAX_PRICE_RATIO) {
				return null;
			}

			revenue = walk(output.bids(), recipe.count(), false) * (1.0 - tax);
			demandFlow = weeklyFlow(output.sellMovingWeek()) / recipe.count();
		}

		double profit = revenue - buyCost;

		if (profit <= EPSILON) {
			return null;
		}

		double crafts = Math.min(Math.min(materialFlow, demandFlow), CRAFTS_PER_HOUR);

		if (crafts <= 0.0) {
			return null;
		}

		long purseCrafts = purseKnown ? (long) Math.floor(Math.max(0L, purse) / buyCost)
				: Long.MAX_VALUE;

		if (purseCrafts < 1L) {
			return null;
		}

		long inventoryCrafts = (long) Math.floor(freeSlots * 64.0 / recipe.count());

		if (inventoryCrafts < 1L) {
			return null;
		}

		long flowCrafts = Math.max(1L, (long) Math.floor(crafts * targetHours));
		long batch = Math.min(Math.min(flowCrafts, purseCrafts), inventoryCrafts);

		if (batch < 1L) {
			return null;
		}

		String constraint = constraint(crafts, materialFlow, demandFlow, purseCrafts,
				inventoryCrafts, flowCrafts, purseKnown);
		double sellFillHours = sellOrder ? batch / demandFlow : 0.0;

		return new CraftFlip.Quote(
				buyOrder ? "BO" : "IB",
				sellOrder ? "SO" : "IS",
				buyCost,
				revenue,
				profit,
				profit / recipe.count(),
				crafts,
				crafts * recipe.count(),
				profit * crafts,
				batch,
				batch * recipe.count(),
				materialFlow,
				demandFlow,
				sellFillHours,
				constraint);
	}

	/** What binds the recommendation: the market, the click ceiling, the purse or free inventory. */
	private static String constraint(double crafts, double materialFlow, double demandFlow,
			long purseCrafts, long inventoryCrafts, long flowCrafts, boolean purseKnown) {
		if (purseKnown && purseCrafts < flowCrafts && purseCrafts <= inventoryCrafts) {
			return "purse";
		}

		if (inventoryCrafts < flowCrafts && inventoryCrafts < purseCrafts) {
			return "inventory";
		}

		if (Math.abs(crafts - CRAFTS_PER_HOUR) <= EPSILON) {
			return "clicks";
		}

		return materialFlow <= demandFlow ? "mats" : "demand";
	}

	private static double weeklyFlow(long unitsPerWeek) {
		return Math.max(0L, unitsPerWeek) / HOURS_PER_WEEK;
	}

	/** Cost of buying {@code quantity} from a book, or -1 when the book is empty. */
	private static double walk(List<OrderLevel> levels, int quantity, boolean ascending) {
		List<OrderLevel> sorted = new ArrayList<>(levels);
		sorted.sort(ascending
				? Comparator.comparingDouble(OrderLevel::pricePerUnit)
				: Comparator.comparingDouble(OrderLevel::pricePerUnit).reversed());

		long left = quantity;
		double total = 0.0;
		double last = 0.0;

		for (OrderLevel level : sorted) {
			if (left <= 0L) {
				break;
			}

			long take = Math.min(left, level.amount());

			if (take <= 0L) {
				continue;
			}

			total += take * level.pricePerUnit();
			left -= take;
			last = level.pricePerUnit();
		}

		if (left > 0L) {
			if (last <= 0.0) {
				return -1.0;
			}

			// The visible book ran out; price the remainder at the worst visible level so a thin
			// book cannot make a craft look cheap.
			total += left * last;
		}

		return total;
	}

	private static double round(double value) {
		return Math.round(value * 10.0) / 10.0;
	}
}
