package dev.bzassist.client;

import java.util.List;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;

import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.Flip;
import dev.bzassist.client.bazaar.OptimizerService;
import dev.bzassist.client.bazaar.ProfitTracker;
import dev.bzassist.client.bits.BitsService;
import dev.bzassist.client.chat.Chat;
import dev.bzassist.client.craft.CraftService;
import dev.bzassist.client.forge.ForgeService;
import dev.bzassist.client.npc.NpcService;
import dev.bzassist.client.npcbuy.NpcBuyService;
import dev.bzassist.client.ui.BazaarPanelScreen;
import dev.bzassist.client.ui.FlipSource;
import dev.bzassist.client.ui.OptimizerFlipSource;
import dev.bzassist.client.ui.StubFlipSource;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** {@code /bzassist} — a chat fallback for the panel plus refresh and visibility. */
public final class BazaarCommands {
	private static Runnable pendingOpen;

	private BazaarCommands() {
	}

	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(
				ClientCommands.literal("bzassist")
						.executes(context -> help(context.getSource()))
						.then(ClientCommands.literal("best")
								.executes(context -> best(context.getSource(), OptimizerService.TOP_COUNT))
								.then(ClientCommands.argument("count",
												IntegerArgumentType.integer(1, OptimizerService.TOP_COUNT))
										.executes(context -> best(context.getSource(),
												IntegerArgumentType.getInteger(context, "count")))))
						.then(ClientCommands.literal("refresh")
								.executes(context -> refresh(context.getSource())))
						.then(ClientCommands.literal("panel")
								.executes(context -> panel(context.getSource(), false))
								.then(ClientCommands.literal("stub")
										.executes(context -> panel(context.getSource(), true))))
						.then(ClientCommands.literal("pending")
								.then(ClientCommands.literal("reset")
										.executes(context -> resetPending(context.getSource()))))
						.then(ClientCommands.literal("daily")
								.executes(context -> daily(context.getSource())))
						.then(ClientCommands.literal("profit")
								.executes(context -> profit(context.getSource()))
								.then(ClientCommands.literal("reset")
										.executes(context -> resetProfit(context.getSource()))))
						.then(ClientCommands.literal("autosign")
								.executes(context -> autoSign(context.getSource())))
						.then(ClientCommands.literal("tax")
								.then(ClientCommands.argument("percent",
												DoubleArgumentType.doubleArg(0.0, 50.0))
										.executes(context -> setTax(context.getSource(),
												DoubleArgumentType.getDouble(context, "percent")))))
						.then(ClientCommands.literal("forge")
								.executes(context -> forge(context.getSource()))
								.then(ClientCommands.literal("hotm")
										.then(ClientCommands.argument("level", IntegerArgumentType.integer(1, 10))
												.executes(context -> setForgeHotm(context.getSource(),
												IntegerArgumentType.getInteger(context, "level")))))
								.then(ClientCommands.literal("quickforge")
										.then(ClientCommands.argument("percent", IntegerArgumentType.integer(0, 30))
												.executes(context -> setQuickForge(context.getSource(),
														IntegerArgumentType.getInteger(context, "percent"))))))
						.then(ClientCommands.literal("npc")
								.executes(context -> npc(context.getSource())))
						.then(ClientCommands.literal("shop")
								.executes(context -> shop(context.getSource())))
						.then(ClientCommands.literal("craft")
								.executes(context -> craft(context.getSource())))
						.then(ClientCommands.literal("bits")
								.executes(context -> bits(context.getSource())))));

		// A screen opened by a chat command is removed in the same key press while ChatScreen
		// closes. Open it on the next tick, once the chat screen is gone.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (pendingOpen == null || client.gui.screen() != null) {
				return;
			}

			Runnable open = pendingOpen;
			pendingOpen = null;
			open.run();
		});
	}

	private static int help(FabricClientCommandSource source) {
		header(source, "BzAssist optimizer");
		send(source, "/bzassist best [n]", "top flips (default 20)");
		send(source, "/bzassist refresh", "fetch the bazaar now");
		send(source, "/bzassist panel [stub]", "open the flip panel on live flips, or on fake rows");
		send(source, "/bzassist daily", "realized profit today, yesterday and the last 24h");
		send(source, "/bzassist profit", "show realized and pending profit");
		send(source, "/bzassist profit reset", "reset total and pending to zero");
		send(source, "/bzassist pending reset", "clear pending sell offers only");
		send(source, "/bzassist autosign", "toggle opt-in sign prefill");
		send(source, "/bzassist tax <percent>", "set the bazaar sell tax (e.g. 1.25)");
		send(source, "/bzassist forge", "top 3 forge flips at your HOTM");
		send(source, "/bzassist forge hotm <1-10>", "set your Heart of the Mountain tier");
		send(source, "/bzassist forge quickforge <0-30>", "set your Quick Forge time reduction");
		send(source, "/bzassist npc", "top 3 bazaar -> NPC flips");
		send(source, "/bzassist shop", "top 3 NPC shop -> bazaar flips");
		send(source, "/bzassist craft", "top 3 bazaar crafting flips");
		send(source, "/bzassist bits", "best bits shop value per bit");
		return 1;
	}

	private static int bits(FabricClientCommandSource source) {
		BitsService.request();
		return 1;
	}

	private static int forge(FabricClientCommandSource source) {
		ForgeService.request();
		return 1;
	}

	private static int npc(FabricClientCommandSource source) {
		NpcService.request();
		return 1;
	}

	private static int shop(FabricClientCommandSource source) {
		NpcBuyService.request();
		return 1;
	}

	private static int craft(FabricClientCommandSource source) {
		CraftService.request();
		return 1;
	}

	private static int setForgeHotm(FabricClientCommandSource source, int level) {
		BazaarConfig.setForgeHotm(level);
		Chat.success("Forge HOTM set to " + level + ". Run /bzassist forge for the top 3.");
		return 1;
	}

	private static int setQuickForge(FabricClientCommandSource source, int percent) {
		BazaarConfig.setForgeTimeReduction(percent);
		Chat.success("Quick Forge reduction set to " + percent
				+ "%. Run /bzassist forge for updated times.");
		return 1;
	}

	private static int setTax(FabricClientCommandSource source, double percent) {
		BazaarConfig.setTaxPercent(percent);
		OptimizerService.requestRefresh();
		Chat.success("Bazaar tax set to " + BazaarConfig.taxPercent()
				+ "%. Rankings will use it on the next pass.");
		return 1;
	}

	private static int best(FabricClientCommandSource source, int count) {
		List<Flip> flips = OptimizerService.top(count);

		if (flips.isEmpty()) {
			error(source, "Open the Bazaar and wait for the book to load.");
			String error = OptimizerService.error();

			if (!error.isEmpty()) {
				error(source, error);
			}

			return 0;
		}

		header(source, "Top " + flips.size() + " — buy / sell / qty / profit/h / fill / limit");

		for (int i = 0; i < flips.size(); i++) {
			Flip flip = flips.get(i);
			Chat.line(Component.literal(flip.line(i + 1)).withStyle(ChatFormatting.WHITE),
					Component.literal(flip.tooltipText()).withStyle(ChatFormatting.GRAY));
		}

		Chat.hint("Limits: flow = book flow, cut = undercut before fill, inv = inventory, coin = purse, cap = notional, units = order cap.");
		return 1;
	}

	private static int refresh(FabricClientCommandSource source) {
		BazaarApi.refreshNow();
		OptimizerService.requestRefresh();
		source.sendFeedback(Component.literal("Refreshing the bazaar...").withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int panel(FabricClientCommandSource source, boolean stub) {
		FlipSource feed = stub ? new StubFlipSource() : new OptimizerFlipSource();
		pendingOpen = () -> Minecraft.getInstance().setScreenAndShow(new BazaarPanelScreen(feed));
		return 1;
	}

	private static int daily(FabricClientCommandSource source) {
		header(source, "Realized profit — days reset at 00:00 EST");
		dailyLine(source, "Today", ProfitTracker.today());
		dailyLine(source, "Yesterday", ProfitTracker.yesterday());
		dailyLine(source, "Last 24h", ProfitTracker.last24h());
		dailyLine(source, "Last 7 days", ProfitTracker.last7Days());
		return 1;
	}

	private static void dailyLine(FabricClientCommandSource source, String label, double amount) {
		ChatFormatting color = amount > 0.0 ? ChatFormatting.GREEN
				: amount < 0.0 ? ChatFormatting.RED : ChatFormatting.GRAY;
		source.sendFeedback(Component.literal(String.format("%-11s", label)).withStyle(ChatFormatting.GRAY)
				.append(Component.literal(signed(amount) + " coins")
						.withStyle(color)));
	}

	private static int resetPending(FabricClientCommandSource source) {
		double previous = ProfitTracker.resetPending();
		source.sendFeedback(Component.literal("Pending profit cleared (total unchanged)")
				.withStyle(ChatFormatting.GREEN));

		if (previous != 0.0) {
			source.sendFeedback(Component.literal("Was " + signed(previous) + " coins")
					.withStyle(ChatFormatting.GRAY));
		}

		return 1;
	}

	private static int profit(FabricClientCommandSource source) {
		double total = ProfitTracker.total();
		String amount = signed(total);
		ChatFormatting color = total > 0.0 ? ChatFormatting.GREEN
				: total < 0.0 ? ChatFormatting.RED : ChatFormatting.GRAY;
		source.sendFeedback(Component.literal("Total profit: ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(amount + " coins").withStyle(color)));
		double pending = ProfitTracker.pending();
		String pendingAmount = signed(pending);
		ChatFormatting pendingColor = pending > 0.0 ? ChatFormatting.GREEN
				: pending < 0.0 ? ChatFormatting.RED : ChatFormatting.GRAY;
		source.sendFeedback(Component.literal("Pending profit: ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(pendingAmount + " coins").withStyle(pendingColor)));
		source.sendFeedback(Component.literal("Realized when a sale is claimed; pending is profit on listed offers.")
				.withStyle(ChatFormatting.DARK_GRAY));
		return 1;
	}

	private static int resetProfit(FabricClientCommandSource source) {
		ProfitTracker.ResetResult previous = ProfitTracker.resetAll();
		source.sendFeedback(Component.literal("Profit reset to 0 (total and pending)")
				.withStyle(ChatFormatting.GREEN));

		if (previous.total() != 0.0 || previous.pending() != 0.0) {
			source.sendFeedback(Component.literal("Was " + signed(previous.total()) + " total, "
					+ signed(previous.pending()) + " pending")
					.withStyle(ChatFormatting.GRAY));
		}

		return 1;
	}

	private static int autoSign(FabricClientCommandSource source) {
		boolean enabled = !BazaarConfig.autoSign();
		BazaarConfig.setAutoSign(enabled);
		source.sendFeedback(Component.literal("Auto sign fill " + (enabled ? "enabled" : "disabled"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY));
		return 1;
	}

	private static String signed(double value) {
		return (value > 0.0 ? "+" : "") + Coins.compact(value);
	}

	private static void header(FabricClientCommandSource source, String title) {
		source.sendFeedback(Component.literal(title).withStyle(ChatFormatting.GOLD));
	}

	private static void send(FabricClientCommandSource source, String label, String value) {
		Component line = Component.literal(label).withStyle(ChatFormatting.GRAY);

		if (!value.isEmpty()) {
			line = line.copy().append(Component.literal("  " + value).withStyle(ChatFormatting.WHITE));
		}

		source.sendFeedback(line);
	}

	private static void error(FabricClientCommandSource source, String message) {
		source.sendError(Component.literal(message).withStyle(ChatFormatting.RED));
	}
}
