package dev.bzassist.client.forge;

import java.util.List;

/**
 * One forge recipe from the bundled catalog.
 *
 * @param id     bazaar product id or Auction House item tag of the output
 * @param name   display name of the output
 * @param hours  base forge time, before any Quick Forge reduction
 * @param hotm   minimum Heart of the Mountain tier
 * @param coins  coin cost paid to the forge, if any
 * @param inputs materials bought from the bazaar or the Auction House
 * @param auctionOutput true when the output is priced from its lowest BIN
 */
public record ForgeRecipe(String id, String name, double hours, int hotm, long coins, List<Input> inputs,
		boolean auctionOutput) {
	public record Input(String id, String name, int qty, boolean auction) {
		public Input(String id, String name, int qty) {
			this(id, name, qty, false);
		}
	}

	public ForgeRecipe {
		inputs = List.copyOf(inputs);
	}

	public ForgeRecipe(String id, String name, double hours, int hotm, long coins, List<Input> inputs) {
		this(id, name, hours, hotm, coins, inputs, false);
	}
}
