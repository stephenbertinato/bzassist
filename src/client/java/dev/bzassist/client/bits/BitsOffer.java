package dev.bzassist.client.bits;

/**
 * One purchasable offer in Elizabeth's Bits Shop.
 *
 * @param id       bazaar product id, or auction item tag
 * @param name     display name
 * @param bits     bits paid for the offer
 * @param quantity units received per purchase
 * @param source   where the resulting item is sold
 */
public record BitsOffer(String id, String name, int bits, int quantity, Source source) {
	public enum Source {
		BAZAAR,
		AUCTION
	}

	public BitsOffer {
		quantity = Math.max(1, quantity);
	}
}
