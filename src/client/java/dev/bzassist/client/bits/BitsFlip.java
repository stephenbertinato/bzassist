package dev.bzassist.client.bits;

/**
 * A bits shop offer priced against the live market.
 *
 * @param gross       coins before bazaar tax or auction fees
 * @param net         coins the player actually receives
 * @param coinsPerBit net coins divided by the bits cost
 * @param listings    visible BIN listings for auction offers, 0 for bazaar offers
 */
public record BitsFlip(BitsOffer offer, double gross, double net, double coinsPerBit, int listings) {
}
