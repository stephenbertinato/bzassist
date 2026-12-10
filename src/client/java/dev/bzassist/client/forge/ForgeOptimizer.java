package dev.bzassist.client.forge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.AuctionApi;
import dev.bzassist.client.bazaar.AuctionFees;
import dev.bzassist.client.bazaar.BazaarProduct;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.OrderLevel;

/**
 * Prices every unlocked forge recipe and ranks the result. Pure: it reads one bazaar snapshot, the
 * cached auction prices and the numbers passed in, never the singleton API or the player.
 *
 * <p>Bazaar materials are costed two ways. The instant price walks the ask book so a recipe that
 * needs 160 enchanted mithril pays for the depth it actually consumes rather than pretending every
 * unit is available at the top price. The buy-order price is one tick above the best bid, which is
 * where an order you place would sit. Auction-only materials use their lowest Buy It Now price for
 * both methods, because there is no order book to place into.</p>
 *
 * <p>Bazaar outputs are valued by selling instantly into the bids, after bazaar tax. Auction-only
 * outputs are valued at their lowest BIN after the tiered AH listing fee and claim tax. Profit per
 * hour is capped by forge slots, by the product's weekly sell flow for bazaar outputs, and by the
 * item's observed sales per day for auction outputs. The Auction House has no order book and no
 * listing depth, so a 30-second recipe is only repeatable as often as the item actually sells; until
 * that volume lookup lands the cap falls back to one sale per day and the row says so.</p>
 *
 * <p>When the purse is known it is a hard limit. A recipe whose materials cost more than the player
 * holds is not recommended, and the number of crafts the purse can fund at once caps the pace, since
 * each craft pays for its materials before the output sells.</p>
 */
public final class ForgeOptimizer {
	private static final double TICK = 0.1;
	private static final int MAX_FORGE_SLOTS = 7;
	private static final double HOURS_PER_DAY = 24.0;
	private static final double HOURS_PER_WEEK = 7.0 * HOURS_PER_DAY;

	/** Used only while the Auction House volume lookup is still in flight. */
	public static final double ASSUMED_AH_SALES_PER_DAY = 1.0;

	private ForgeOptimizer() {
	}

	/**
	 * Forge slots by HOTM tier. The Forge unlocks at HOTM 2 with two slots, gains one per tier
	 * through HOTM 7, and stays at seven slots from HOTM 8 onward.
	 */
	public static int slotsForHotm(int hotm) {
		return hotm < 2 ? 0 : Math.min(MAX_FORGE_SLOTS, hotm);
	}

	/** Bazaar-only ranking, retained for callers that do not have auction prices. */
	public static List<ForgeFlip> rank(BazaarSnapshot snapshot, int hotm, double taxFraction,
			double timeReductionPercent, int limit) {
		return rank(snapshot, Map.of(), hotm, taxFraction, timeReductionPercent, limit, false, 0L);
	}

	public static List<ForgeFlip> rank(BazaarSnapshot snapshot,
			Map<String, AuctionApi.AuctionPrice> auctions, int hotm, double taxFraction,
			double timeReductionPercent, int limit) {
		return rank(snapshot, auctions, hotm, taxFraction, timeReductionPercent, limit, false, 0L);
	}

	public static List<ForgeFlip> rank(BazaarSnapshot snapshot,
			Map<String, AuctionApi.AuctionPrice> auctions, int hotm, double taxFraction,
			double timeReductionPercent, int limit, boolean purseKnown, long purse) {
		if (hotm <= 0 || limit <= 0) {
			return List.of();
		}

		int slots = slotsForHotm(hotm);

		if (slots <= 0) {
			return List.of();
		}

		BazaarSnapshot bazaar = snapshot == null ? BazaarSnapshot.empty() : snapshot;
		Map<String, AuctionApi.AuctionPrice> prices = auctions == null ? Map.of() : auctions;
		double reduction = Math.max(0.0, Math.min(80.0, timeReductionPercent)) / 100.0;
		List<ForgeFlip> flips = new ArrayList<>();

		for (ForgeRecipe recipe : ForgeCatalog.recipes()) {
			if (recipe.hotm() > hotm) {
				continue;
			}

			ForgeFlip flip = evaluate(recipe, bazaar, prices, taxFraction, reduction, slots,
					purseKnown, purse);

			if (flip != null) {
				flips.add(flip);
			}
		}

		flips.sort(Comparator.comparingDouble(ForgeFlip::profitPerHour).reversed());
		return flips.size() > limit ? new ArrayList<>(flips.subList(0, limit)) : flips;
	}

	/** Compatibility helper for callers that only model one slot. */
	public static ForgeFlip evaluate(ForgeRecipe recipe, BazaarSnapshot snapshot, double taxFraction,
			double reduction) {
		return evaluate(recipe, snapshot, Map.of(), taxFraction, reduction, 1, false, 0L);
	}

	public static ForgeFlip evaluate(ForgeRecipe recipe, BazaarSnapshot snapshot, double taxFraction,
			double reduction, int slots) {
		return evaluate(recipe, snapshot, Map.of(), taxFraction, reduction, slots, false, 0L);
	}

	public static ForgeFlip evaluate(ForgeRecipe recipe, BazaarSnapshot snapshot,
			Map<String, AuctionApi.AuctionPrice> auctions, double taxFraction, double reduction,
			int slots) {
		return evaluate(recipe, snapshot, auctions, taxFraction, reduction, slots, false, 0L);
	}

	public static ForgeFlip evaluate(ForgeRecipe recipe, BazaarSnapshot snapshot,
			Map<String, AuctionApi.AuctionPrice> auctions, double taxFraction, double reduction,
			int slots, boolean purseKnown, long purse) {
		if (recipe == null || recipe.inputs().isEmpty() || slots <= 0) {
			return null;
		}

		double hours = recipe.hours() * (1.0 - reduction);

		if (hours <= 0.0) {
			return null;
		}

		BazaarSnapshot bazaar = snapshot == null ? BazaarSnapshot.empty() : snapshot;
		Map<String, AuctionApi.AuctionPrice> prices = auctions == null ? Map.of() : auctions;
		double slotCraftsPerHour = slots / hours;
		double instaCost = recipe.coins();
		double orderCost = recipe.coins();
		double instaMaterialCap = Double.POSITIVE_INFINITY;
		double orderMaterialCap = Double.POSITIVE_INFINITY;
		String instaMaterial = "";
		String orderMaterial = "";

		for (ForgeRecipe.Input input : recipe.inputs()) {
			if (input.qty() <= 0) {
				return null;
			}

			if (input.auction()) {
				AuctionApi.AuctionPrice price = prices.get(input.id());

				if (price == null || price.lowestBin() <= 0.0) {
					return null;
				}

				// A BIN purchase has no order-book depth or buy-order alternative. The lowest
				// listing is the price paid for the whole quantity.
				double cost = price.lowestBin() * input.qty();
				instaCost += cost;
				orderCost += cost;

				// BIN-only materials are bought, not ordered: the recipe can only run as fast as
				// that item actually trades. Unknown volume leaves the cap to the output side.
				if (price.volumeKnown() && price.salesPerDay() > 0.0) {
					double cap = price.salesPerDay() / HOURS_PER_DAY / input.qty();

					if (cap < instaMaterialCap) {
						instaMaterialCap = cap;
						instaMaterial = input.name();
					}

					if (cap < orderMaterialCap) {
						orderMaterialCap = cap;
						orderMaterial = input.name();
					}
				}

				continue;
			}

			BazaarProduct product = bazaar.get(input.id());

			if (product == null) {
				return null;
			}

			double instant = walk(product.asks(), input.qty(), true);
			double bid = product.bestBid();

			if (instant < 0.0 || bid <= 0.0) {
				return null;
			}

			// A buy order priced through the best ask fills at the ask instead, so it can never cost
			// more per unit than buying instantly.
			double ask = product.bestAsk();
			double orderPrice = ask > 0.0 ? Math.min(ask, bid + TICK) : bid + TICK;

			instaCost += instant;
			orderCost += orderPrice * input.qty();

			double instaFlow = flowPerHour(product.buyMovingWeek());
			double orderFlow = flowPerHour(product.sellMovingWeek());
			double instaCap = instaFlow / input.qty();
			double orderCap = orderFlow / input.qty();

			if (instaCap < instaMaterialCap) {
				instaMaterialCap = instaCap;
				instaMaterial = input.name();
			}

			if (orderCap < orderMaterialCap) {
				orderMaterialCap = orderCap;
				orderMaterial = input.name();
			}
		}

		double revenue;
		double outputCraftsPerHour;
		double outputSalesPerDay = 0.0;
		boolean outputVolumeEstimated = false;
		String outputLabel = "output demand";

		if (recipe.auctionOutput()) {
			AuctionApi.AuctionPrice price = prices.get(recipe.id());

			if (price == null || price.lowestBin() <= 0.0) {
				return null;
			}

			revenue = AuctionFees.netProceeds(price.lowestBin());

			// The only demand figure the Auction House can support. A 30-second drill is not a
			// 1,200-crafts-per-hour flip when the market buys three of them a day.
			outputVolumeEstimated = !price.volumeKnown();
			double salesPerDay = outputVolumeEstimated
					? ASSUMED_AH_SALES_PER_DAY
					: price.salesPerDay();

			if (salesPerDay <= 0.0) {
				return null;
			}

			outputCraftsPerHour = salesPerDay / HOURS_PER_DAY;
			outputSalesPerDay = salesPerDay;
			outputLabel = outputVolumeEstimated ? "output demand (assumed)" : "output demand";
		} else {
			BazaarProduct output = bazaar.get(recipe.id());

			if (output == null) {
				return null;
			}

			revenue = walk(output.bids(), 1, false) * (1.0 - Math.max(0.0, Math.min(1.0, taxFraction)));
			outputCraftsPerHour = flowPerHour(output.sellMovingWeek());
		}

		if (revenue <= 0.0) {
			return null;
		}

		double instaProfit = revenue - instaCost;
		double orderProfit = revenue - orderCost;

		if (instaProfit <= 0.0 && orderProfit <= 0.0) {
			return null;
		}

		// Slots are a hard ceiling: market demand can never make six forges finish faster than the
		// recipe takes. Without this a popular 6-hour recipe looks like it runs 600 times an hour.
		double instaCap = Math.min(slotCraftsPerHour,
				Math.min(outputCraftsPerHour, instaMaterialCap));
		double orderCap = Math.min(slotCraftsPerHour,
				Math.min(outputCraftsPerHour, orderMaterialCap));
		double instaPurseCap = Double.POSITIVE_INFINITY;
		double orderPurseCap = Double.POSITIVE_INFINITY;

		if (purseKnown) {
			double coins = Math.max(0L, purse);
			instaPurseCap = purseCap(coins, instaCost, hours);
			orderPurseCap = purseCap(coins, orderCost, hours);
			instaCap = Math.min(instaCap, instaPurseCap);
			orderCap = Math.min(orderCap, orderPurseCap);
		}

		if (instaCap <= 0.0 && orderCap <= 0.0) {
			return null;
		}

		String instaConstraint = constraint(slotCraftsPerHour, outputCraftsPerHour,
				instaMaterialCap, instaMaterial, instaPurseCap, outputLabel);
		String orderConstraint = constraint(slotCraftsPerHour, outputCraftsPerHour,
				orderMaterialCap, orderMaterial, orderPurseCap, outputLabel);

		return new ForgeFlip(recipe, instaCost, orderCost, revenue, instaProfit, orderProfit, hours,
				new ForgeFlip.Liquidity(slots, slotCraftsPerHour, outputCraftsPerHour,
						outputSalesPerDay, outputVolumeEstimated, instaCap, orderCap,
						instaConstraint, orderConstraint));
	}

	/** Crafts per hour the purse can keep funded; zero when it cannot pay for a single craft. */
	private static double purseCap(double coins, double cost, double hours) {
		if (cost <= 0.0) {
			return Double.POSITIVE_INFINITY;
		}

		// Whole crafts only: coins left over after the last affordable set of materials buy nothing.
		double crafts = Math.floor(coins / cost);
		return crafts < 1.0 ? 0.0 : crafts / hours;
	}

	/** The smallest cap wins; name materials and the purse explicitly so the limit is actionable. */
	private static String constraint(double slotCrafts, double outputCrafts, double materialCap,
			String material, double purseCap, String outputLabel) {
		double marketCap = Math.min(slotCrafts, outputCrafts);

		if (materialCap < marketCap && materialCap <= purseCap) {
			return "materials: " + material;
		}

		if (purseCap < marketCap) {
			return "purse";
		}

		return outputCrafts < slotCrafts ? outputLabel : "slots";
	}

	private static double flowPerHour(long unitsPerWeek) {
		return Math.max(0L, unitsPerWeek) / HOURS_PER_WEEK;
	}

	/** Cost of buying {@code quantity} from an ask book, or -1 when the book is empty. */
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
			// The visible book ran out. Price the remainder at the worst visible level instead of
			// pretending it is free; the flip then has to clear that conservative number.
			if (last <= 0.0) {
				return -1.0;
			}

			total += left * last;
		}

		return total;
	}
}
