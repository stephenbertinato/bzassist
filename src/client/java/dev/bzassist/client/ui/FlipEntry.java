package dev.bzassist.client.ui;

import java.util.List;

/**
 * One row as the panel displays it. Bazaar rows use quantity and per-cycle profit; Forge, NPC,
 * Craft and Shop rows use detail (duration, cap time, method and batch) plus notes for the hover card.
 *
 * @param name             product display name, untruncated
 * @param quantity         recommended order size; zero when the row is not an order
 * @param buy              buy price per unit, or the material cost for a craft
 * @param sell             sell price per unit, or the after-tax revenue for a craft
 * @param profit           expected profit for a bazaar order, or profit per hour for the live tabs
 * @param margin           fraction of the buy price, or profit per item for a craft
 * @param liquidityLimited true when a market or throughput cap reduced the estimate
 * @param constraint       what limited the recommendation
 * @param detail           short row suffix: forge duration, NPC cap time or craft method and batch
 * @param materials        forge/craft inputs, empty for bazaar, NPC and Shop rows
 * @param hourly           true when {@code profit} is per hour
 * @param auctionOutput    true when a forge output is sold on the Auction House
 * @param notes            extra non-clickable hover lines, empty for bazaar rows
 */
public record FlipEntry(String name, int quantity, double buy, double sell, double profit,
		double margin, boolean liquidityLimited, String constraint, String detail,
		List<ForgeMaterial> materials, boolean hourly, boolean auctionOutput, List<String> notes) {

	public FlipEntry(String name, int quantity, double buy, double sell, double profit, double margin) {
		this(name, quantity, buy, sell, profit, margin, false, "", "", List.of(), false, false,
				List.of());
	}

	public FlipEntry(String name, int quantity, double buy, double sell, double profit, double margin,
			boolean liquidityLimited, String constraint) {
		this(name, quantity, buy, sell, profit, margin, liquidityLimited, constraint, "", List.of(),
				false, false, List.of());
	}

	public FlipEntry(String name, int quantity, double buy, double sell, double profit, double margin,
			boolean liquidityLimited, String constraint, String detail, List<ForgeMaterial> materials,
			boolean hourly) {
		this(name, quantity, buy, sell, profit, margin, liquidityLimited, constraint, detail, materials,
				hourly, false, List.of());
	}

	public FlipEntry(String name, int quantity, double buy, double sell, double profit, double margin,
			boolean liquidityLimited, String constraint, String detail, List<ForgeMaterial> materials,
			boolean hourly, boolean auctionOutput) {
		this(name, quantity, buy, sell, profit, margin, liquidityLimited, constraint, detail, materials,
				hourly, auctionOutput, List.of());
	}

	public FlipEntry {
		detail = detail == null ? "" : detail;
		materials = materials == null ? List.of() : List.copyOf(materials);
		notes = notes == null ? List.of() : List.copyOf(notes);
	}

	public boolean profitable() {
		return profit >= 0.0;
	}

	/** Compact sizing limit shown after the profit column. */
	public String constraintTag() {
		if (constraint == null) {
			return "";
		}

		return switch (constraint) {
			case "flow" -> "flow";
			case "vol" -> "volume";
			case "inventory" -> "inventory";
			case "purse", "coin" -> "purse";
			case "notional" -> "cap";
			case "undercut" -> "undercut";
			case "unit cap" -> "unit cap";
			case "demand", "mats", "slots", "npc", "depth", "stock", "sell" -> constraint;
			case "click", "clicks", "manual" -> "clicks";
			default -> "";
		};
	}
}
