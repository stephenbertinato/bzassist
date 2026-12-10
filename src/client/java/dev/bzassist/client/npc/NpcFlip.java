package dev.bzassist.client.npc;

import java.util.Locale;

import dev.bzassist.client.bazaar.ItemNames;

/**
 * One bazaar-to-NPC flip: buy a product on the bazaar, sell it to a merchant at the fixed NPC price.
 *
 * <p>NPC sales have no tax and the merchant buys any quantity, so the only limits are the bazaar
 * supply, the number of items a player can physically move, and the daily NPC sell cap. Each method
 * records its own pace and the time to exhaust the cap at that pace.</p>
 *
 * @param id        bazaar product id
 * @param npcPrice  coins one unit pays at an NPC
 * @param insta     buying at the ask book, or null when no depth is profitable
 * @param order     buying through a buy order, or null when the order price is not below the NPC price
 */
public record NpcFlip(String id, double npcPrice, Method insta, Method order) {

	public String name() {
		return ItemNames.name(id);
	}

	/** The method with the higher realistic profit per hour; instant buying wins ties. */
	public Method best() {
		if (insta == null) {
			return order;
		}

		if (order == null) {
			return insta;
		}

		return order.profitPerHour() > insta.profitPerHour() ? order : insta;
	}

	public double profitPerHour() {
		return best().profitPerHour();
	}

	/** Row detail: method and how long the daily NPC cap lasts at this pace. */
	public String detail() {
		return best().kind() + " · " + capText();
	}

	/** The daily-cap part on its own, for chat rows that already printed the method. */
	public String capText() {
		return "cap " + shortHours(best().hoursToLimit());
	}

	public String tag() {
		return best().tag();
	}

	/**
	 * @param kind           {@code IB} or {@code BO}
	 * @param price          average price paid for IB, order price for BO
	 * @param units          units the player can buy in one batch
	 * @param bookUnits      profitable ask depth visible in the book, zero for BO
	 * @param cost           coins the batch costs
	 * @param profitPerUnit  NPC price minus the price paid
	 * @param unitsPerHour   realistic sustainable units per hour
	 * @param profitPerHour  {@code profitPerUnit * unitsPerHour}
	 * @param hoursToLimit   hours to earn the daily NPC cap at this pace; may exceed 24
	 * @param flowPerDay     units the bazaar side trades per day
	 * @param constraint     what caps the pace: volume, npc, clicks, depth, purse or inventory
	 * @param fillHours      expected buy-order fill time; zero for an instant buy
	 */
	public record Method(String kind, double price, long units, long bookUnits, double cost,
			double profitPerUnit, double unitsPerHour, double profitPerHour, double hoursToLimit,
			long flowPerDay, String constraint, double fillHours) {

		/** Short row marker for the binding limit. */
		public String tag() {
			if (constraint == null) {
				return "";
			}

			return switch (constraint) {
				case "volume" -> "vol";
				case "npc" -> "npc";
				case "manual", "clicks" -> "click";
				case "depth" -> "depth";
				case "purse" -> "coin";
				case "inventory" -> "inv";
				default -> "";
			};
		}
	}

	/** {@code 4.2h}, {@code 12m}, or {@code 24h+} when the cap outlasts a reset. */
	private static String shortHours(double hours) {
		if (!Double.isFinite(hours) || hours <= 0.0) {
			return "?";
		}

		if (hours > 24.0) {
			return "24h+";
		}

		if (hours < 1.0) {
			return Math.max(1L, Math.round(hours * 60.0)) + "m";
		}

		if (hours < 10.0) {
			return String.format(Locale.ROOT, "%.1fh", hours);
		}

		return Math.round(hours) + "h";
	}
}
