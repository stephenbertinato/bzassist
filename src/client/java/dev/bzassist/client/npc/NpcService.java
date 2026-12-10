package dev.bzassist.client.npc;

import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarQuery;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.chat.Chat;

/** Owns {@code /bzassist npc}: the top bazaar-to-NPC flips at current prices. */
public final class NpcService {
	private static final int TOP = 3;

	private NpcService() {
	}

	public static void request() {
		BazaarQuery.run(NpcService::print);
	}

	private static void print() {
		BazaarSnapshot snapshot = BazaarApi.snapshot();
		Map<String, Double> prices = NpcCatalog.prices();

		if (prices.isEmpty()) {
			Chat.error("The bundled NPC price catalog could not be loaded; check the game log.");
			return;
		}

		long limit = BazaarConfig.npcDailyLimit();
		List<NpcFlip> flips = NpcOptimizer.rank(snapshot, prices, PlayerState.purseKnown(),
				PlayerState.purse(), PlayerState.freeSlots(), limit, BazaarConfig.targetFillHours(),
				TOP);

		Chat.header("NPC flips", "prices " + Math.max(0L, snapshot.ageMillis() / 1000L)
				+ "s old · cap " + Coins.compact(limit) + "/day");

		if (flips.isEmpty()) {
			Chat.info("No profitable NPC flips at current prices.");
		} else {
			for (int i = 0; i < flips.size(); i++) {
				NpcChat.flip(i + 1, flips.get(i));
			}
		}

		Chat.hint("IB = instant buy, BO = buy order; ranked by profit/h after bazaar flow, book depth, "
				+ "free inventory, manual throughput and the NPC cap.");
		Chat.hint("NPC sales are untaxed; the cap resets at 00:00 UTC. Hover a row for both methods.");

		if (PlayerState.purseKnown()) {
			Chat.hint("Affordability checked against " + Coins.format(PlayerState.purse())
					+ " in the purse.");
		} else {
			Chat.hint("Purse not detected, so quantities were not capped by coins.");
		}
	}
}
