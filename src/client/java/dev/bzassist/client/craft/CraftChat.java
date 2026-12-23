package dev.bzassist.client.craft;

import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.ItemNames;
import dev.bzassist.client.chat.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Chat formatting for craft flips. */
public final class CraftChat {
	private CraftChat() {
	}

	public static void flip(int rank, CraftFlip flip) {
		CraftFlip.Quote best = flip.best();
		MutableComponent line = Component.literal("#" + rank).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(" " + flip.name()).withStyle(ChatFormatting.WHITE))
				.append(Component.literal("  " + best.method()).withStyle(ChatFormatting.GRAY))
				.append(Component.literal("  "))
				.append(Chat.money(best.profitPerItem()))
				.append(Component.literal("/item").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("  " + Chat.signed(best.profitPerHour()) + "/h")
						.withStyle(ChatFormatting.YELLOW))
				.append(Component.literal("  [" + flip.tag() + "]").withStyle(ChatFormatting.GOLD))
				.append(Component.literal("  " + Coins.compact(best.batchItems()) + " items")
						.withStyle(ChatFormatting.DARK_GRAY));

		Chat.line(line, tooltip(flip));
	}

	private static Component tooltip(CraftFlip flip) {
		CraftRecipe recipe = flip.recipe();
		CraftFlip.Quote best = flip.best();
		MutableComponent text = Component.literal(flip.name())
				.withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
				.append(Component.literal("\n" + recipe.count() + " per craft  ·  "
						+ recipe.inputs().size() + " material" + (recipe.inputs().size() == 1 ? "" : "s"))
						.withStyle(ChatFormatting.GRAY));

		for (CraftFlip.Quote quote : flip.quotes()) {
			text.append(Component.literal("\n" + quote.method() + "  "
							+ Chat.signed(quote.profitPerItem()) + "/item  ·  "
							+ Chat.signed(quote.profitPerHour()) + "/h  ·  " + quote.constraint())
					.withStyle(quote.equals(best) ? ChatFormatting.WHITE : ChatFormatting.GRAY));
		}

		text.append(Component.literal("\nBest  materials " + Coins.format(best.cost())
						+ "  ·  revenue " + Coins.format(best.revenue()))
				.withStyle(ChatFormatting.GRAY));
		text.append(Component.literal("\nBatch  " + best.batchItems() + " items  ·  "
						+ best.batchCrafts() + " crafts  ·  " + crafts(best.craftsPerHour())
						+ " crafts/h")
				.withStyle(ChatFormatting.GRAY));
		text.append(Component.literal("\nFlow  mats " + crafts(best.materialFlow()) + "/h  ·  demand "
						+ crafts(best.demandFlow()) + "/h"
						+ (best.sellFillHours() > 0.0
								? "  ·  sells in " + Chat.duration(best.sellFillHours()) : ""))
				.withStyle(ChatFormatting.GRAY));

		for (CraftRecipe.Input input : recipe.inputs()) {
			text.append(Component.literal("\n" + input.qty() + "x " + ItemNames.name(input.id()))
					.withStyle(ChatFormatting.DARK_GRAY));
		}

		return text;
	}

	private static String crafts(double value) {
		if (value >= 100.0) {
			return String.format(Locale.ROOT, "%.0f", value);
		}

		if (value >= 10.0) {
			return String.format(Locale.ROOT, "%.1f", value);
		}

		return String.format(Locale.ROOT, "%.2f", value);
	}
}
