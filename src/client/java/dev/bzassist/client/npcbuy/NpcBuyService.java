package dev.bzassist.client.npcbuy;

import java.util.List;
import java.util.Map;

import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarQuery;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.chat.Chat;

/** Owns {@code /bzassist shop}: the top NPC-shop-to-bazaar flips at current prices. */
public final class NpcBuyService {
	private static final int TOP = 3;

	private NpcBuyService() {
	}

	public static void request() {
		BazaarQuery.run(NpcBuyService::print);
	}

	private static void print() {
		BazaarSnapshot snapshot = BazaarApi.snapshot();
		Map<String, List<NpcBuyOffer>> offers = NpcBuyCatalog.offers();

		if (offers.isEmpty()) {
			Chat.error("The bundled NPC shop catalog could not be loaded; check the game log.");
			return;
		}

		int offerCount = offers.values().stream().mapToInt(List::size).sum();
		List<NpcBuyFlip> flips = NpcBuyOptimizer.rank(snapshot, offers,
				BazaarConfig.taxFraction(), PlayerState.purseKnown(), PlayerState.purse(),
				PlayerState.freeSlots(), BazaarConfig.targetFillHours(), TOP);

		Chat.header("NPC shop flips", "prices " + Math.max(0L, snapshot.ageMillis() / 1000L)
				+ "s old · " + offers.size() + " items · " + offerCount + " offers");

		if (flips.isEmpty()) {
			Chat.info("No profitable NPC shop flips at current prices.");
		} else {
			for (int i = 0; i < flips.size(); i++) {
				NpcBuyChat.flip(i + 1, flips.get(i));
			}
		}

		Chat.hint("Buy at fixed NPC shop prices, then sell IS or SO on the bazaar; stock is per "
				+ "merchant per day and the cheapest offer is used first.");
		Chat.hint("This is the opposite of /bzassist npc: those prices are what merchants pay, "
				+ "not what they charge. Purchases are untaxed; bazaar sales pay the tax.");
		Chat.hint("Ranked by profit/h after stock, bazaar flow, profitable depth, free inventory, "
				+ "purse and manual throughput. Hover a row for every merchant offer.");

		if (PlayerState.purseKnown()) {
			Chat.hint("Affordability checked against " + Coins.format(PlayerState.purse())
					+ " in the purse.");
		} else {
			Chat.hint("Purse not detected, so quantities were not capped by coins.");
		}
	}
}
