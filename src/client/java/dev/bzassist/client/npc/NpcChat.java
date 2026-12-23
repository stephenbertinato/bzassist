package dev.bzassist.client.npc;

import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.chat.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Chat formatting for bazaar-to-NPC flips. */
public final class NpcChat {
	private NpcChat() {
	}

	public static void flip(int rank, NpcFlip flip) {
		NpcFlip.Method best = flip.best();
		MutableComponent line = Component.literal("#" + rank).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(" " + flip.name()).withStyle(ChatFormatting.WHITE))
				.append(Component.literal("  " + price(flip.npcPrice()) + " NPC")
						.withStyle(ChatFormatting.GRAY))
				.append(Component.literal("  "))
				.append(Chat.money(best.profitPerUnit()))
				.append(Component.literal("/ea").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("  " + Chat.signed(best.profitPerHour()) + "/h "
						+ best.kind()).withStyle(ChatFormatting.YELLOW))
				.append(Component.literal("  [" + flip.tag() + "]").withStyle(ChatFormatting.GOLD))
				.append(Component.literal("  " + flip.capText()).withStyle(ChatFormatting.DARK_GRAY));

		Chat.line(line, tooltip(flip));
	}

	private static Component tooltip(NpcFlip flip) {
		MutableComponent text = Component.literal(flip.name())
				.withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
				.append(Component.literal("\nNPC pays " + Coins.format(flip.npcPrice())
						+ "  ·  no tax").withStyle(ChatFormatting.GRAY));
		append(text, "IB", flip.insta());
		append(text, "BO", flip.order());
		return text;
	}

	private static void append(MutableComponent text, String label, NpcFlip.Method method) {
		if (method == null) {
			text.append(Component.literal("\n" + label + "  unavailable")
					.withStyle(ChatFormatting.DARK_GRAY));
			return;
		}

		String priceLabel = "BO".equals(label) ? "order" : "avg";
		text.append(Component.literal("\n" + label + "  " + Coins.format(method.price()) + " "
						+ priceLabel + "  ·  " + method.units() + " units"
						+ ("IB".equals(label) && method.bookUnits() > method.units()
								? " (book " + method.bookUnits() + ")" : ""))
				.withStyle(ChatFormatting.WHITE));
		text.append(Component.literal("\n     " + Chat.signed(method.profitPerUnit()) + "/ea  ·  "
						+ Chat.signed(method.profitPerHour()) + "/h  ·  " + method.constraint())
				.withStyle(ChatFormatting.GREEN));
		text.append(Component.literal("\n     flow " + method.flowPerDay() + "/day  ·  NPC cap in "
						+ cap(method.hoursToLimit()))
				.withStyle(ChatFormatting.GRAY));

		if (method.fillHours() > 0.0) {
			text.append(Component.literal("  ·  fill " + Chat.duration(method.fillHours()))
					.withStyle(ChatFormatting.GRAY));
		}
	}

	/** Whole prices stay compact; fractional prices such as Wheat's 2.5 keep their decimal. */
	private static String price(double value) {
		if (Math.abs(value - Math.rint(value)) < 1.0E-6) {
			return Coins.compact(value);
		}

		return String.format(Locale.ROOT, "%,.1f", value);
	}

	private static String cap(double hours) {
		if (!Double.isFinite(hours)) {
			return "never";
		}

		return Chat.duration(hours) + (hours > 24.0 ? " (reset first)" : "");
	}
}
