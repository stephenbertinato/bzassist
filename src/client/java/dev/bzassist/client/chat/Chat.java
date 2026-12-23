package dev.bzassist.client.chat;

import dev.bzassist.BzAssist;
import dev.bzassist.client.bazaar.Coins;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Every message BzAssist prints goes through here, so chat always reads as one product: a two-tone
 * {@code [bzassist]} prefix, one accent colour per kind of line, and hover text for detail instead
 * of walls of chat.
 */
public final class Chat {
	private static final String NAME = "bzassist";

	private Chat() {
	}

	public static MutableComponent prefix() {
		return Component.literal("[").withStyle(ChatFormatting.DARK_AQUA)
				.append(Component.literal(NAME).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
				.append(Component.literal("] ").withStyle(ChatFormatting.DARK_AQUA));
	}

	public static void send(Component body) {
		raw(prefix().copy().append(body));
	}

	/** One line with hover text. */
	public static void line(Component body, Component tooltip) {
		raw(prefix().copy().append(body.copy().withStyle(Style.EMPTY
				.withHoverEvent(new HoverEvent.ShowText(tooltip)))));
	}

	public static void raw(Component message) {
		Minecraft minecraft = Minecraft.getInstance();

		if (minecraft.player == null) {
			BzAssist.LOGGER.info("[{}] {}", NAME, message.getString());
			return;
		}

		minecraft.player.sendSystemMessage(message);
	}

	public static void header(String title, String meta) {
		MutableComponent line = Component.literal(title).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD);

		if (meta != null && !meta.isEmpty()) {
			line.append(Component.literal("  " + meta).withStyle(ChatFormatting.GRAY));
		}

		send(line);
	}

	public static void info(String text) {
		send(Component.literal(text).withStyle(ChatFormatting.GRAY));
	}

	public static void success(String text) {
		send(Component.literal(text).withStyle(ChatFormatting.GREEN));
	}

	public static void error(String text) {
		send(Component.literal(text).withStyle(ChatFormatting.RED));
	}

	public static void hint(String text) {
		send(Component.literal(text).withStyle(ChatFormatting.DARK_GRAY));
	}

	public static Component money(double value) {
		return Component.literal(signed(value))
				.withStyle(value >= 0.0 ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	public static String signed(double value) {
		if (Math.abs(value) < 0.0005) {
			value = 0.0;
		}

		return (value > 0.0 ? "+" : "") + Coins.compact(value);
	}

	/** {@code 30s}, {@code 6h}, {@code 1d 12h}. */
	public static String duration(double hours) {
		if (hours <= 0.0 || !Double.isFinite(hours)) {
			return "-";
		}

		long seconds = Math.max(1L, Math.round(hours * 3_600.0));

		if (seconds < 60L) {
			return seconds + "s";
		}

		long minutes = Math.max(1L, Math.round(seconds / 60.0));

		if (minutes < 60L) {
			return minutes + "m";
		}

		long wholeHours = minutes / 60L;
		long rest = minutes % 60L;

		if (wholeHours < 24L) {
			return rest == 0L ? wholeHours + "h" : wholeHours + "h " + rest + "m";
		}

		long days = wholeHours / 24L;
		long dayHours = wholeHours % 24L;
		return dayHours == 0L ? days + "d" : days + "d " + dayHours + "h";
	}
}
