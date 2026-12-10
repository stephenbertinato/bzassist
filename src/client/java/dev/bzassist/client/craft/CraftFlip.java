package dev.bzassist.client.craft;

import java.util.List;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.ItemNames;

/**
 * One priced crafting recipe: the best of its four buy/sell combinations, plus every combination so
 * the tooltip can show the alternatives.
 *
 * <p>The four quotes are the real choices a player has. Materials can be bought instantly (IB) or
 * through buy orders (BO); the crafted output can be sold instantly (IS) or listed as sell offers
 * (SO). The best quote is ranked by realistic profit per hour, not by the headline margin.</p>
 *
 * @param recipe the catalog recipe
 * @param best   the quote with the highest realistic profit per hour
 * @param quotes every profitable quote, including {@code best}
 */
public record CraftFlip(CraftRecipe recipe, Quote best, List<Quote> quotes) {

	public CraftFlip {
		quotes = List.copyOf(quotes);
	}

	public String name() {
		return ItemNames.name(recipe.id());
	}

	public double profitPerHour() {
		return best.profitPerHour();
	}

	public double profitPerItem() {
		return best.profitPerItem();
	}

	/** Row detail: {@code BO->SO · 351}. */
	public String detail() {
		return best.method() + " · " + Coins.compact(best.batchItems());
	}

	public String tag() {
		return best.tag();
	}

	/**
	 * @param buy           {@code IB} or {@code BO}
	 * @param sell          {@code IS} or {@code SO}
	 * @param cost          materials for one craft
	 * @param revenue       after-tax proceeds from one craft
	 * @param profit        {@code revenue - cost}
	 * @param profitPerItem profit divided by the recipe's output count
	 * @param craftsPerHour market and click ceiling on crafts
	 * @param itemsPerHour  {@code craftsPerHour * output count}
	 * @param profitPerHour {@code profit * craftsPerHour}
	 * @param batchCrafts   crafts the purse, inventory and target window can support
	 * @param batchItems    {@code batchCrafts * output count}
	 * @param materialFlow  crafts/h the material books can feed
	 * @param demandFlow    crafts/h the output book can absorb
	 * @param sellFillHours hours for the batch to fill as sell offers; zero for an instant sell
	 * @param constraint    what limits the recommendation: mats, demand, clicks, purse or inventory
	 */
	public record Quote(String buy, String sell, double cost, double revenue, double profit,
			double profitPerItem, double craftsPerHour, double itemsPerHour, double profitPerHour,
			long batchCrafts, long batchItems, double materialFlow, double demandFlow,
			double sellFillHours, String constraint) {

		public String method() {
			return buy + "->" + sell;
		}

		/** Short row marker for the binding limit. */
		public String tag() {
			if (constraint == null) {
				return "";
			}

			return switch (constraint) {
				case "purse" -> "coin";
				case "inventory" -> "inv";
				case "clicks" -> "click";
				case "mats", "demand" -> constraint;
				default -> "";
			};
		}
	}
}
