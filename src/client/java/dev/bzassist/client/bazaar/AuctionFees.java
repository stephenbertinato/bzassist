package dev.bzassist.client.bazaar;

/** Hypixel Auction House fees for selling an item at its Buy It Now price. */
public final class AuctionFees {
	private static final double LOW_FEE = 0.01;
	private static final double MID_FEE = 0.02;
	private static final double HIGH_FEE = 0.025;
	private static final double CLAIM_FEE = 0.01;

	private AuctionFees() {
	}

	/** Coins kept after the tiered BIN listing fee and the claim tax. */
	public static double netProceeds(double price) {
		if (price <= 0.0) {
			return 0.0;
		}

		double listingRate = price > 100_000_000.0 ? HIGH_FEE
				: price > 10_000_000.0 ? MID_FEE : LOW_FEE;
		double listingFee = price * listingRate;
		double claimFee = price > 1_000_000.0
				? Math.min(price * CLAIM_FEE, price - 1_000_000.0)
				: 0.0;
		return price - listingFee - claimFee;
	}
}