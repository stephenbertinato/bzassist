package dev.bzassist.client.npcbuy;

import java.util.List;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.ItemNames;

/**
 * One NPC-shop-to-bazaar flip: buy fixed-price stock from merchants and sell the item on the bazaar.
 *
 * <p>The NPC side has no buy order or instant-buy choice; the only decisions are which merchant
 * offers to use and how much stock to take. The bazaar side has the usual two exits: instant sell
 * into the bid book ({@code IS}) or a sell offer under the best ask ({@code SO}).</p>
 *
 * @param id      bazaar product id
 * @param offers  merchant offers for that product, cheapest first
 * @param instant instant-sell quote, or null when it is not profitable
 * @param sell    sell-offer quote, or null when it is not profitable
 */
public record NpcBuyFlip(String id, List<NpcBuyOffer> offers, Quote instant, Quote sell) {

	public NpcBuyFlip {
		offers = List.copyOf(offers);
	}

	public String name() {
		return ItemNames.name(id);
	}

	/** The exit with the higher realistic profit per hour; instant selling wins ties. */
	public Quote best() {
		if (instant == null) {
			return sell;
		}

		if (sell == null) {
			return instant;
		}

		return sell.profitPerHour() > instant.profitPerHour() ? sell : instant;
	}

	public double profitPerHour() {
		return best().profitPerHour();
	}

	public double profitPerItem() {
		return best().profitPerItem();
	}

	/** Total units the listed merchants will sell per day. */
	public long stockPerDay() {
		long total = 0L;

		for (NpcBuyOffer offer : offers) {
			total = Math.min(Long.MAX_VALUE, total + offer.stock());
		}

		return total;
	}

	/** Row detail: exit and the daily shop stock. */
	public String detail() {
		return best().exit() + " · stock " + Coins.compact(stockPerDay());
	}

	public String tag() {
		return best().tag();
	}

	/**
	 * @param exit          {@code IS} or {@code SO}
	 * @param npcPrice      blended price paid per unit for this batch
	 * @param batch         units bought from the shops in this batch
	 * @param cost          coins the batch costs at the shops
	 * @param revenue       after-tax bazaar proceeds for the batch
	 * @param profitPerItem revenue minus cost, divided by the batch
	 * @param itemsPerHour  sustainable units per hour after stock, flow and inventory caps
	 * @param profitPerHour {@code profitPerItem * itemsPerHour}
	 * @param stockPerDay   total shop stock per day
	 * @param hoursToStock  hours to exhaust the combined daily stock at this pace
	 * @param sellFillHours hours for a sell offer batch to fill; zero for an instant sell
	 * @param bookUnits     profitable bid depth for an instant sell; zero for a sell offer
	 * @param constraint    what caps the pace: stock, sell, demand, depth, purse, inventory or clicks
	 */
	public record Quote(String exit, double npcPrice, long batch, double cost, double revenue,
			double profitPerItem, double itemsPerHour, double profitPerHour, long stockPerDay,
			double hoursToStock, double sellFillHours, long bookUnits, String constraint) {

		/** Short row marker for the binding limit. */
		public String tag() {
			if (constraint == null) {
				return "";
			}

			return switch (constraint) {
				case "stock" -> "stock";
				case "sell" -> "sell";
				case "demand" -> "demand";
				case "depth" -> "depth";
				case "purse" -> "coin";
				case "inventory" -> "inv";
				case "clicks" -> "click";
				default -> "";
			};
		}
	}
}
