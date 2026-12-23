package dev.bzassist.client.npcbuy;

/**
 * One fixed-price offer in an NPC shop.
 *
 * @param npc   merchant that sells the item
 * @param price coins the merchant charges for one unit
 * @param stock units the merchant will sell per day
 */
public record NpcBuyOffer(String npc, double price, long stock) {
}
