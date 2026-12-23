package dev.bzassist.client.bits;

import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.chat.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Chat formatting for bits shop results. */
public final class BitsChat {
	private static final int NAME_WIDTH = 22;

	private BitsChat() {
	}

	public static void flip(int rank, BitsFlip flip) {
		BitsOffer offer = flip.offer();
		MutableComponent line = Component.literal("#" + rank).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(" " + trim(offer.name(), NAME_WIDTH))
						.withStyle(ChatFormatting.WHITE))
				.append(Component.literal("  " + bitsShort(offer.bits()) + " bits")
						.withStyle(ChatFormatting.GRAY))
				.append(Component.literal("  ->  ").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal(Coins.compact(flip.net())).withStyle(ChatFormatting.GREEN))
				.append(Component.literal("  \u00b7  " + perBit(flip.coinsPerBit()) + " c/b")
						.withStyle(ChatFormatting.YELLOW));

		Chat.line(line, tooltip(flip));
	}

	private static Component tooltip(BitsFlip flip) {
		BitsOffer offer = flip.offer();
		MutableComponent text = Component.literal(offer.name())
				.withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
				.append(Component.literal("\n" + bits(offer.bits()) + " bits -> "
						+ Coins.format(flip.gross()) + " coins").withStyle(ChatFormatting.GRAY));

		if (offer.source() == BitsOffer.Source.AUCTION) {
			String listings = flip.listings() >= 10 ? "10+ BIN listings"
					: Math.max(1, flip.listings()) + " BIN listing"
							+ (flip.listings() == 1 ? "" : "s");
			text.append(Component.literal("\nAH lowest BIN \u00b7 " + listings)
					.withStyle(ChatFormatting.GRAY));
			text.append(Component.literal("\nAH fees -" + Coins.format(flip.gross() - flip.net())
					+ " -> " + Coins.format(flip.net()) + " net").withStyle(ChatFormatting.GRAY));
		} else {
			text.append(Component.literal("\nBazaar instant sell"
					+ (offer.quantity() > 1 ? " (x" + offer.quantity() + ")" : ""))
					.withStyle(ChatFormatting.GRAY));
			text.append(Component.literal("\nBazaar tax -" + Coins.format(flip.gross() - flip.net())
					+ " -> " + Coins.format(flip.net()) + " net").withStyle(ChatFormatting.GRAY));
		}

		text.append(Component.literal("\n" + perBit(flip.coinsPerBit()) + " coins per bit")
				.withStyle(ChatFormatting.YELLOW));

		if (offer.quantity() > 1) {
			text.append(Component.literal("\n" + offer.quantity() + "x per purchase")
					.withStyle(ChatFormatting.DARK_GRAY));
		}

		return text;
	}

	private static String bitsShort(int bits) {
		if (bits < 1_000) {
			return Integer.toString(bits);
		}

		double thousands = bits / 1_000.0;
		String text = thousands >= 10.0 ? String.format(Locale.ROOT, "%.0fk", thousands)
				: String.format(Locale.ROOT, "%.1fk", thousands);
		return text.endsWith(".0k") ? text.substring(0, text.length() - 3) + "k" : text;
	}

	private static String bits(int bits) {
		return String.format(Locale.ROOT, "%,d", bits);
	}

	private static String perBit(double coins) {
		return coins >= 10.0 ? String.format(Locale.ROOT, "%,.0f", coins)
				: String.format(Locale.ROOT, "%,.2f", coins);
	}

	private static String trim(String text, int width) {
		return text.length() <= width ? text : text.substring(0, Math.max(0, width - 3)) + "...";
	}
}
