package dev.bzassist.client.npcbuy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarProduct;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.OrderLevel;

/**
 * Prices NPC-shop-to-bazaar flips against the live bazaar.
 *
 * <p>NPC shops have a fixed price and a daily stock. That makes the NPC side simple but the bazaar
 * side has to carry the realism: the tab only promises what the current bid book or ask book and
 * the product's traded volume can absorb. A flip's pace is capped by</p>
 *
 * <ul>
 *     <li>the combined shop stock per day,</li>
 *     <li>the bazaar flow of the chosen exit,</li>
 *     <li>the profitable bid depth for an instant sell,</li>
 *     <li>one inventory load per {@value #CYCLE_HOURS}-hour bazaar cycle,</li>
 *     <li>the purse (when known), and</li>
 *     <li>a manual clicking ceiling.</li>
 * </ul>
 *
 * <p>Each merchant offer is kept separate because the same item can be sold by several NPCs at
 * different prices and stocks; the cheaper stock is consumed first. Purchases are untaxed, while
 * bazaar proceeds pay the normal tax. A sell offer is priced one tick under the best ask.</p>
 */
public final class NpcBuyOptimizer {
	private static final double HOURS_PER_DAY = 24.0;
	private static final double CYCLE_HOURS = 0.05;
	private static final double MANUAL_ITEMS_PER_HOUR = 60_000.0;
	private static final double TICK = 0.1;
	private static final double EPSILON = 1.0E-9;
	private static final double MIN_PRICE_RATIO = 0.5;
	private static final double MAX_PRICE_RATIO = 2.0;

	private NpcBuyOptimizer() {
	}

	public static List<NpcBuyFlip> rank(BazaarSnapshot snapshot, Map<String, List<NpcBuyOffer>> offers,
			double tax, boolean purseKnown, long purse, int freeSlots, double targetHours, int limit) {
		if (snapshot == null || snapshot.isEmpty() || offers == null || offers.isEmpty()) {
			return List.of();
		}

		long capacity = Math.max(0, freeSlots) * 64L;

		if (capacity <= 0L) {
			return List.of();
		}

		double effectiveTax = Math.max(0.0, Math.min(0.99, tax));
		double target = Math.max(0.01, targetHours);
		List<NpcBuyFlip> flips = new ArrayList<>();

		for (Map.Entry<String, List<NpcBuyOffer>> entry : offers.entrySet()) {
			BazaarProduct product = snapshot.get(entry.getKey());

			if (product == null) {
				continue;
			}

			List<NpcBuyOffer> sorted = new ArrayList<>(entry.getValue());
			sorted.sort(Comparator.comparingDouble(NpcBuyOffer::price)
					.thenComparing(Comparator.comparingLong(NpcBuyOffer::stock).reversed()));

			long stock = totalStock(sorted);

			if (stock <= 0L) {
				continue;
			}

			long affordable = purseKnown ? affordableUnits(sorted, purse) : stock;
			NpcBuyFlip.Quote instant = quote(product, sorted, stock, capacity, affordable,
					effectiveTax, target, false);
			NpcBuyFlip.Quote sell = quote(product, sorted, stock, capacity, affordable,
					effectiveTax, target, true);

			if (instant != null || sell != null) {
				flips.add(new NpcBuyFlip(entry.getKey(), sorted, instant, sell));
			}
		}

		flips.sort(Comparator.comparingDouble(NpcBuyFlip::profitPerHour).reversed()
				.thenComparing(Comparator.comparingDouble(NpcBuyFlip::profitPerItem).reversed())
				.thenComparing(Comparator.comparingLong(NpcBuyFlip::stockPerDay).reversed()));

		if (limit > 0 && flips.size() > limit) {
			return List.copyOf(flips.subList(0, limit));
		}

		return List.copyOf(flips);
	}

	private static NpcBuyFlip.Quote quote(BazaarProduct product, List<NpcBuyOffer> offers, long stock,
			long capacity, long affordable, double tax, double targetHours, boolean sellOrder) {
		double top = sellOrder ? product.bestAsk() : product.bestBid();

		if (top <= 0.0) {
			return null;
		}

		if (sellOrder) {
			if (!sane(top, product.apiBuyPrice())) {
				return null;
			}
		} else if (!sane(top, product.apiSellPrice())) {
			return null;
		}

		double cheapest = offers.get(0).price();
		long bookUnits = 0L;

		if (sellOrder) {
			double sellPrice = round(Math.max(TICK, top - TICK));

			if (sellPrice * (1.0 - tax) <= cheapest + EPSILON) {
				return null;
			}
		} else {
			if (top * (1.0 - tax) <= cheapest + EPSILON) {
				return null;
			}

			double threshold = cheapest / (1.0 - tax);

			for (OrderLevel level : product.bids()) {
				if (level.amount() > 0 && level.pricePerUnit() > threshold + EPSILON) {
					bookUnits += level.amount();
				}
			}

			if (bookUnits <= 0L) {
				return null;
			}
		}

		long maxUnits = Math.min(stock, Math.min(capacity, affordable));

		if (!sellOrder) {
			maxUnits = Math.min(maxUnits, bookUnits);
		}

		if (maxUnits <= 0L) {
			return null;
		}

		double exitFlow = (sellOrder ? product.buyMovingWeek() : product.sellMovingWeek())
				/ 7.0 / HOURS_PER_DAY;

		if (exitFlow <= 0.0) {
			return null;
		}

		double supplyRate = stock / HOURS_PER_DAY;
		double batchRate = maxUnits / CYCLE_HOURS;
		double rate = Math.min(Math.min(exitFlow, supplyRate), Math.min(batchRate, MANUAL_ITEMS_PER_HOUR));

		if (rate <= 0.0 || !Double.isFinite(rate)) {
			return null;
		}

		long batch = (long) Math.floor(exitFlow * targetHours);
		batch = Math.max(1L, Math.min(maxUnits, batch));

		double cost = costFor(offers, batch);

		if (cost < 0.0) {
			return null;
		}

		double revenue;

		if (sellOrder) {
			double sellPrice = round(Math.max(TICK, top - TICK));
			revenue = sellPrice * batch * (1.0 - tax);
		} else {
			revenue = walk(product.bids(), batch);

			if (revenue < 0.0) {
				return null;
			}

			revenue *= 1.0 - tax;
		}

		double profit = revenue - cost;

		if (profit <= EPSILON) {
			return null;
		}

		double perItem = profit / batch;
		double perHour = perItem * rate;

		if (perHour <= 0.0 || !Double.isFinite(perHour)) {
			return null;
		}

		double hoursToStock = stock / rate;
		double fillHours = sellOrder ? batch / exitFlow : 0.0;
		double targetBatch = exitFlow * targetHours;
		String constraint = constraint(rate, supplyRate, exitFlow, batchRate, targetBatch, maxUnits,
				stock, bookUnits, capacity, affordable, sellOrder);

		return new NpcBuyFlip.Quote(sellOrder ? "SO" : "IS", cost / batch, batch, cost, revenue,
				perItem, rate, perHour, stock, hoursToStock, fillHours, bookUnits, constraint);
	}

	private static long totalStock(List<NpcBuyOffer> offers) {
		long total = 0L;

		for (NpcBuyOffer offer : offers) {
			total = Math.min(Long.MAX_VALUE, total + offer.stock());
		}

		return total;
	}

	/** Units the purse alone could buy, walking the merchant offers cheapest first. */
	private static long affordableUnits(List<NpcBuyOffer> offers, long purse) {
		if (purse <= 0L) {
			return 0L;
		}

		long units = 0L;
		long remaining = purse;

		for (NpcBuyOffer offer : offers) {
			long can = (long) Math.floor(remaining / offer.price());
			long take = Math.min(offer.stock(), can);
			units += take;
			remaining = Math.max(0L, remaining - (long) Math.ceil(take * offer.price()));

			if (take < offer.stock()) {
				break;
			}
		}

		return units;
	}

	/** Coins for the cheapest {@code units}; -1 when the shops cannot supply them. */
	private static double costFor(List<NpcBuyOffer> offers, long units) {
		long remaining = units;
		double cost = 0.0;

		for (NpcBuyOffer offer : offers) {
			if (remaining <= 0L) {
				break;
			}

			long take = Math.min(remaining, offer.stock());
			cost += take * offer.price();
			remaining -= take;
		}

		return remaining > 0L ? -1.0 : cost;
	}

	/** After-tax proceeds from walking the bid book for {@code wanted} units; -1 if it is too thin. */
	private static double walk(List<OrderLevel> bids, long wanted) {
		List<OrderLevel> sorted = new ArrayList<>(bids);
		sorted.sort(Comparator.comparingDouble(OrderLevel::pricePerUnit).reversed());
		long remaining = wanted;
		double total = 0.0;

		for (OrderLevel level : sorted) {
			if (level.amount() <= 0 || level.pricePerUnit() <= 0.0) {
				continue;
			}

			long take = Math.min(remaining, level.amount());
			total += take * level.pricePerUnit();
			remaining -= take;

			if (remaining <= 0L) {
				return total;
			}
		}

		return -1.0;
	}

	private static String constraint(double rate, double supplyRate, double exitFlow, double batchRate,
			double targetBatch, long limited, long stock, long bookUnits, long capacity,
			long affordable, boolean sellOrder) {
		// When the target window wants more units than the batch can hold, the batch bound is the
		// useful answer: purse and inventory are about how much you can act on, not just pace.
		if (limited < targetBatch - EPSILON) {
			if (limited == stock) {
				return "stock";
			}

			if (!sellOrder && limited == bookUnits) {
				return "depth";
			}

			if (limited == capacity) {
				return "inventory";
			}

			if (limited == affordable) {
				return "purse";
			}
		}

		if (near(rate, supplyRate)) {
			return "stock";
		}

		if (near(rate, exitFlow)) {
			return sellOrder ? "demand" : "sell";
		}

		if (near(rate, batchRate)) {
			if (limited == stock) {
				return "stock";
			}

			if (!sellOrder && limited == bookUnits) {
				return "depth";
			}

			if (limited == capacity) {
				return "inventory";
			}

			if (limited == affordable) {
				return "purse";
			}

			return "stock";
		}

		return "clicks";
	}

	private static boolean near(double first, double second) {
		double scale = Math.max(1.0, Math.max(Math.abs(first), Math.abs(second)));
		return Math.abs(first - second) <= scale * 1.0E-9;
	}

	private static boolean sane(double price, double reference) {
		if (price <= 0.0) {
			return false;
		}

		if (reference <= 0.0) {
			return true;
		}

		return price >= reference * MIN_PRICE_RATIO && price <= reference * MAX_PRICE_RATIO;
	}

	private static double round(double value) {
		return Math.round(value * 10.0) / 10.0;
	}
}
