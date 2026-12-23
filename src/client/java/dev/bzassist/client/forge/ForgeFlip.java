package dev.bzassist.client.forge;

/**
 * A recipe priced against the live bazaar and/or Auction House.
 *
 * <p>Profit per hour is deliberately not {@code profit / hours}: a recipe can only run in the forge
 * slots its HOTM tier unlocks, the market only absorbs as many outputs as it actually trades, and
 * the player can only pay for the materials they can afford. {@link Liquidity} records every cap so
 * the UI can show the realistic figure and name the binding constraint. {@link #profitPerHour()}
 * takes the better of the insta-buy and buy-order methods, and that is the single figure the forge
 * list ranks by.</p>
 *
 * @param instaCost   materials bought at the best asks, walking depth
 * @param orderCost   materials bought by placing orders one tick above the best bids
 * @param revenue     output sold instantly into the bids after bazaar tax, or at lowest BIN after
 *                    Auction House fees when the recipe output is auction-only
 * @param hours       effective forge time, after the configured reduction
 * @param liquidity   slots and market flow caps applied to the per-craft profit
 */
public record ForgeFlip(ForgeRecipe recipe, double instaCost, double orderCost, double revenue,
		double instaProfit, double orderProfit, double hours, Liquidity liquidity) {

	public double instaPerHour() {
		return instaProfit * liquidity.instaCraftsPerHour();
	}

	public double orderPerHour() {
		return orderProfit * liquidity.orderCraftsPerHour();
	}

	/** The better of the two realistic buying methods; this is the single figure shown and ranked. */
	public double profitPerHour() {
		return bestIsOrder() ? orderPerHour() : instaPerHour();
	}

	public boolean bestIsOrder() {
		// Auction materials cost the same for both methods, so a tie should not claim buy orders won.
		return orderPerHour() > instaPerHour();
	}

	public String bestMethod() {
		return bestIsOrder() ? "BO" : "IB";
	}

	/** The material-buying label shown after {@code /h}. */
	public String methodLabel() {
		boolean auction = false;
		boolean bazaar = false;

		for (ForgeRecipe.Input input : recipe.inputs()) {
			if (input.auction()) {
				auction = true;
			} else {
				bazaar = true;
			}
		}

		return auction && !bazaar ? "BIN" : bestMethod();
	}

	/** The constraint for whichever method produced {@link #profitPerHour()}. */
	public String profitTag() {
		return bestIsOrder() ? orderTag() : instaTag();
	}

	/** What one recipe per unlocked slot would earn if output demand were unlimited. */
	public double slotInstaPerHour() {
		return instaProfit * liquidity.slotCraftsPerHour();
	}

	public double slotOrderPerHour() {
		return orderProfit * liquidity.slotCraftsPerHour();
	}

	/** Short row tag for the binding buy-order constraint. */
	public String orderTag() {
		return tag(liquidity.orderConstraint());
	}

	/** Short row tag for the binding insta-buy constraint. */
	public String instaTag() {
		return tag(liquidity.instaConstraint());
	}

	private static String tag(String constraint) {
		if (constraint == null) {
			return "slots";
		}

		if (constraint.startsWith("materials")) {
			return "mats";
		}

		if (constraint.startsWith("purse")) {
			return "purse";
		}

		if (constraint.startsWith("output")) {
			return "demand";
		}

		return "slots";
	}

	/**
	 * @param slots                 forge slots unlocked by the player's HOTM tier
	 * @param slotCraftsPerHour     throughput if every slot ran this recipe continuously
	 * @param outputCraftsPerHour   output units the market absorbs per hour
	 * @param outputSalesPerDay     Auction House sales per day, or the assumed figure; zero for
	 *                              bazaar outputs
	 * @param outputVolumeEstimated true when {@code outputSalesPerDay} is the fallback, not measured
	 * @param instaCraftsPerHour    realistic crafts/h using insta-bought materials
	 * @param orderCraftsPerHour    realistic crafts/h using buy-order materials
	 * @param instaConstraint       what limits the insta-buy pace
	 * @param orderConstraint       what limits the buy-order pace
	 */
	public record Liquidity(int slots, double slotCraftsPerHour, double outputCraftsPerHour,
			double outputSalesPerDay, boolean outputVolumeEstimated, double instaCraftsPerHour,
			double orderCraftsPerHour, String instaConstraint, String orderConstraint) {
	}
}
