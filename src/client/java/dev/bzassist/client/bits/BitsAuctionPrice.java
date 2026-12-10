package dev.bzassist.client.bits;

/**
 * @param lowestBin current lowest Buy It Now price
 * @param listings  how many BIN listings were visible (capped at 10 by the feed)
 */
public record BitsAuctionPrice(double lowestBin, int listings) {
}
