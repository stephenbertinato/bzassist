package dev.bzassist.client.bits;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarProduct;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.OrderLevel;
import dev.bzassist.client.bazaar.AuctionFees;

/**
 * Prices every bits shop offer and ranks it by net coins per bit.
 *
 * <p>Bazaar offers are valued by selling the full quantity instantly into the bid book, walking
 * depth and applying the configured bazaar tax. Auction offers use the current lowest BIN and deduct
 * Hypixel's tiered listing fee plus the claim tax, so the result is the amount the seller keeps.</p>
 */
public final class BitsOptimizer {
	private BitsOptimizer() {
	}

	public static List<BitsFlip> priceAll(List<BitsOffer> offers, BazaarSnapshot snapshot,
			Map<String, BitsAuctionPrice> auctions, double bazaarTaxFraction) {
		List<BitsFlip> flips = new ArrayList<>();
		double tax = Math.max(0.0, Math.min(1.0, bazaarTaxFraction));

		for (BitsOffer offer : offers) {
			if (offer.bits() <= 0) {
				continue;
			}

			if (offer.source() == BitsOffer.Source.BAZAAR) {
				BazaarProduct product = snapshot == null ? null : snapshot.get(offer.id());

				if (product == null) {
					continue;
				}

				double gross = sellRevenue(product, offer.quantity());

				if (gross <= 0.0) {
					continue;
				}

				double net = gross * (1.0 - tax);
				flips.add(new BitsFlip(offer, gross, net, net / offer.bits(), 0));
			} else {
				BitsAuctionPrice price = auctions == null ? null : auctions.get(offer.id());

				if (price == null || price.lowestBin() <= 0.0) {
					continue;
				}

				double net = auctionNet(price.lowestBin());
				flips.add(new BitsFlip(offer, price.lowestBin(), net, net / offer.bits(),
						price.listings()));
			}
		}

		flips.sort(Comparator.comparingDouble(BitsFlip::coinsPerBit).reversed());
		return flips;
	}

	/** Coins kept after the BIN listing fee and the claim tax. */
	public static double auctionNet(double price) {
		return AuctionFees.netProceeds(price);
	}

	/** Instant-sale value of the whole quantity, walking bids from highest to lowest. */
	private static double sellRevenue(BazaarProduct product, int quantity) {
		List<OrderLevel> bids = new ArrayList<>(product.bids());
		bids.sort(Comparator.comparingDouble(OrderLevel::pricePerUnit).reversed());

		long left = Math.max(1, quantity);
		double total = 0.0;
		double last = 0.0;

		for (OrderLevel level : bids) {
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
				return 0.0;
			}

			// The visible book ran out; price the rest at the worst visible bid so the estimate is
			// conservative rather than pretending the depth is unlimited.
			total += left * last;
		}

		return total;
	}
}
