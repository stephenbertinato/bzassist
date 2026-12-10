package dev.bzassist.client.forge;

import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.chat.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Chat formatting for forge results. */
public final class ForgeChat {
	private ForgeChat() {
	}

	public static void flip(int rank, ForgeFlip flip) {
		MutableComponent line = Component.literal("#" + rank).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(" " + flip.recipe().name()).withStyle(ChatFormatting.WHITE))
				.append(Component.literal("  " + Chat.duration(flip.hours()))
						.withStyle(ChatFormatting.GRAY))
				.append(Component.literal("  "))
				.append(Chat.money(flip.instaProfit()))
				.append(Component.literal(" IB").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("  "))
				.append(Chat.money(flip.orderProfit()))
				.append(Component.literal(" BO").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("  " + Chat.signed(flip.profitPerHour()) + "/h "
						+ flip.methodLabel()).withStyle(ChatFormatting.YELLOW))
				.append(flip.recipe().auctionOutput()
						? Component.literal(" AH").withStyle(ChatFormatting.DARK_GRAY)
						: Component.literal(""))
				.append(Component.literal("  [" + flip.profitTag() + "]")
						.withStyle(ChatFormatting.GOLD));

		Chat.line(line, tooltip(flip));
	}

	private static Component tooltip(ForgeFlip flip) {
		ForgeRecipe recipe = flip.recipe();
		ForgeFlip.Liquidity liquidity = flip.liquidity();
		MutableComponent text = Component.literal(recipe.name()).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
				.append(Component.literal("\nHOTM " + recipe.hotm() + " · " + Chat.duration(flip.hours())
						+ " · " + liquidity.slots() + " slots")
						.withStyle(ChatFormatting.GRAY));

		for (ForgeRecipe.Input input : recipe.inputs()) {
			text.append(Component.literal("\n" + input.qty() + "x " + input.name()
					+ (input.auction() ? " [AH]" : ""))
					.withStyle(input.auction() ? ChatFormatting.YELLOW : ChatFormatting.WHITE));
		}

		if (recipe.coins() > 0L) {
			text.append(Component.literal("\n" + Coins.format(recipe.coins()) + " coins")
					.withStyle(ChatFormatting.WHITE));
		}

		text.append(Component.literal("\nMaterials  " + Coins.format(flip.instaCost()) + " insta-buy  ·  "
				+ Coins.format(flip.orderCost()) + " buy-order").withStyle(ChatFormatting.GRAY));
		text.append(Component.literal("\nRevenue    " + Coins.format(flip.revenue())
				+ (recipe.auctionOutput() ? " (lowest BIN, after AH fees)"
						: " (instant sell, after tax)"))
				.withStyle(ChatFormatting.GRAY));
		text.append(Component.literal("\nSlots      " + liquidity.slots() + " · "
				+ crafts(liquidity.slotCraftsPerHour()) + " crafts/h at full pace")
				.withStyle(ChatFormatting.GRAY));
		text.append(Component.literal("\nOutput     " + crafts(liquidity.outputCraftsPerHour())
				+ (recipe.auctionOutput()
						? String.format(Locale.ROOT, " crafts/h (%.2f AH sales/day%s)",
								liquidity.outputSalesPerDay(),
								liquidity.outputVolumeEstimated() ? ", assumed" : "")
						: " crafts/h (bazaar demand)"))
				.withStyle(ChatFormatting.GRAY));
		text.append(Component.literal("\nInsta cap  " + crafts(liquidity.instaCraftsPerHour())
				+ " crafts/h · " + liquidity.instaConstraint()).withStyle(ChatFormatting.YELLOW));
		text.append(Component.literal("\nOrder cap  " + crafts(liquidity.orderCraftsPerHour())
				+ " crafts/h · " + liquidity.orderConstraint()).withStyle(ChatFormatting.YELLOW));
		text.append(Component.literal("\nInsta-buy  " + Chat.signed(flip.instaProfit())
				+ " per craft  (" + Chat.signed(flip.instaPerHour()) + "/h)")
				.withStyle(ChatFormatting.GREEN));
		text.append(Component.literal("\nBuy-order  " + Chat.signed(flip.orderProfit())
				+ " per craft  (" + Chat.signed(flip.orderPerHour()) + "/h)")
				.withStyle(ChatFormatting.GREEN));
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
