package dev.bzassist.client.npcbuy;

import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.chat.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Chat formatting for NPC-shop-to-bazaar flips. */
public final class NpcBuyChat {
	private NpcBuyChat() {
	}

	public static void flip(int rank, NpcBuyFlip flip) {
		NpcBuyFlip.Quote best = flip.best();
		MutableComponent line = Component.literal("#" + rank).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(" " + flip.name()).withStyle(ChatFormatting.WHITE))
				.append(Component.literal("  " + price(best.npcPrice()) + " NPC")
						.withStyle(ChatFormatting.GRAY))
				.append(Component.literal("  "))
				.append(Chat.money(best.profitPerItem()))
				.append(Component.literal("/ea").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("  " + Chat.signed(best.profitPerHour()) + "/h "
						+ best.exit()).withStyle(ChatFormatting.YELLOW))
				.append(Component.literal("  [" + flip.tag() + "]").withStyle(ChatFormatting.GOLD))
				.append(Component.literal("  " + Coins.compact(best.stockPerDay()) + "/day")
						.withStyle(ChatFormatting.DARK_GRAY));

		Chat.line(line, tooltip(flip));
	}

	private static Component tooltip(NpcBuyFlip flip) {
		NpcBuyFlip.Quote best = flip.best();
		MutableComponent text = Component.literal(flip.name())
				.withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
				.append(Component.literal("\nNPC shop " + price(best.npcPrice())
						+ " avg  ·  stock " + Coins.compact(best.stockPerDay())
						+ "/day  ·  purchases untaxed").withStyle(ChatFormatting.GRAY));

		for (NpcBuyOffer offer : flip.offers()) {
			text.append(Component.literal("\n  " + offer.npc() + "  " + price(offer.price())
					+ "  x" + offer.stock()).withStyle(ChatFormatting.GRAY));
		}

		append(text, "IS", flip.instant());
		append(text, "SO", flip.sell());
		text.append(Component.literal("\nBest " + best.exit() + "  ·  batch " + best.batch()
				+ "  ·  stock " + Coins.compact(best.stockPerDay()) + "/day")
				.withStyle(ChatFormatting.WHITE));
		return text;
	}

	private static void append(MutableComponent text, String label, NpcBuyFlip.Quote quote) {
		if (quote == null) {
			text.append(Component.literal("\n" + label + "  unavailable")
					.withStyle(ChatFormatting.DARK_GRAY));
			return;
		}

		text.append(Component.literal("\n" + label + "  " + Chat.signed(quote.profitPerItem())
				+ "/ea  ·  " + Chat.signed(quote.profitPerHour()) + "/h  ·  "
				+ quote.constraint()).withStyle(ChatFormatting.GREEN));
		text.append(Component.literal("\n     batch " + quote.batch() + "  ·  flow "
				+ number(quote.itemsPerHour()) + "/h  ·  cap " + cap(quote.hoursToStock()))
				.withStyle(ChatFormatting.GRAY));

		if (quote.bookUnits() > 0L) {
			text.append(Component.literal("\n     book " + quote.bookUnits() + " units")
					.withStyle(ChatFormatting.GRAY));
		}

		if (quote.sellFillHours() > 0.0) {
			text.append(Component.literal("\n     sells in " + Chat.duration(quote.sellFillHours()))
					.withStyle(ChatFormatting.GRAY));
		}
	}

	/** Whole prices stay compact; fractional prices such as Wheat's 2.33 keep their decimal. */
	private static String price(double value) {
		if (Math.abs(value - Math.rint(value)) < 1.0E-6) {
			return Coins.compact(value);
		}

		return String.format(Locale.ROOT, "%,.1f", value);
	}

	private static String number(double value) {
		if (value >= 100.0) {
			return String.format(Locale.ROOT, "%.0f", value);
		}

		if (value >= 10.0) {
			return String.format(Locale.ROOT, "%.1f", value);
		}

		return String.format(Locale.ROOT, "%.2f", value);
	}

	private static String cap(double hours) {
		if (!Double.isFinite(hours)) {
			return "never";
		}

		return Chat.duration(hours) + (hours > 24.0 ? " (reset first)" : "");
	}
}
