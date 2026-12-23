package dev.bzassist.client.bazaar;

import java.util.Locale;

/**
 * One ranked bazaar flip: the two prices to place, the recommended quantity, and what the order is
 * expected to earn if it clears within the modelled fill time.
 *
 * @param id                 bazaar product id; the display name is resolved by the UI
 * @param buyPrice           buy-order price, one tick above the best bid
 * @param sellPrice          sell-offer price, one tick below the best ask
 * @param quantity           recommended units for this order
 * @param profitPerCycle     coins per completed cycle, after tax
 * @param profitPerHour      expected coins per hour after capping by market flow
 * @param rawProfitPerHour   uncapped {@code profitPerCycle / fillHours}
 * @param fillHours          expected buy-fill plus sell-fill plus click overhead
 * @param limitEfficiency    profit returned per daily-limit coin spent
 * @param dailyVolume        units per day that actually change hands through the book
 * @param flowPerHour        the slower side of the book's weekly flow, in units per hour
 * @param liquidityLimited   true when market flow reduced the profit-per-hour estimate
 * @param constraint         what limited the recommended order size
 */
public record Flip(
		String id,
		double buyPrice,
		double sellPrice,
		double marginPerUnit,
		double marginFraction,
		int quantity,
		double profitPerCycle,
		double profitPerHour,
		double rawProfitPerHour,
		double fillHours,
		double limitEfficiency,
		long dailyVolume,
		double flowPerHour,
		boolean liquidityLimited,
		String constraint) {

	/** Coins committed to the buy order at the recommended quantity. */
	public double orderCost() {
		return quantity * buyPrice;
	}

	/** Fill time as a short table cell: {@code 6m}, {@code 1.4h}. */
	public String fillText() {
		if (fillHours <= 0.0 || !Double.isFinite(fillHours)) {
			return "-";
		}

		if (fillHours < 1.0) {
			return Math.max(1L, Math.round(fillHours * 60.0)) + "m";
		}

		return String.format(Locale.ROOT, "%.1fh", fillHours);
	}

	/** One chat line: rank, item, prices, quantity, profit/h, fill and the sizing limit. */
	public String line(int index) {
		return String.format(Locale.ROOT, "%2d %-24s %8s %8s %5d %9s %6s %5s",
				index,
				trim(ItemNames.name(id), 24),
				Coins.compact(buyPrice),
				Coins.compact(sellPrice),
				quantity,
				Coins.compact(profitPerHour) + "/h",
				fillText(),
				constraintTag());
	}

	/** Compact label used by the chat line and the panel marker. */
	public String constraintTag() {
		if (constraint == null) {
			return "-";
		}

		return switch (constraint) {
			case "flow" -> "flow";
			case "inventory" -> "inv";
			case "purse" -> "coin";
			case "notional" -> "cap";
			case "undercut" -> "cut";
			case "unit cap" -> "units";
			default -> "-";
		};
	}

	/** Full hover detail, including the uncapped estimate when flow reduced it. */
	public String tooltipText() {
		StringBuilder text = new StringBuilder(ItemNames.name(id));
		text.append("\nBuy order ").append(Coins.format(buyPrice))
				.append("  ·  sell offer ").append(Coins.format(sellPrice));
		text.append("\nQuantity ").append(quantity).append("  ·  fill ").append(fillText());
		text.append("\nProfit ").append(Coins.format(profitPerCycle)).append(" per cycle  ·  ")
				.append(Coins.format(profitPerHour)).append("/h");

		if (liquidityLimited) {
			text.append("\nBook flow ").append(Coins.format(flowPerHour)).append("/h  ·  uncapped ")
					.append(Coins.format(rawProfitPerHour)).append("/h");
		}

		text.append("\nOrder size limited by ").append(constraint == null ? "unknown" : constraint)
				.append("  ·  daily volume ").append(dailyVolume).append("/day");
		return text.toString();
	}

	private static String trim(String text, int width) {
		return text.length() <= width ? text : text.substring(0, Math.max(0, width - 3)) + "...";
	}
}
