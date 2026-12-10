package dev.bzassist.client.craft;

import java.util.List;
import java.util.Locale;

import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarQuery;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.chat.Chat;

/** Owns {@code /bzassist craft}: the top bazaar crafting flips at current prices. */
public final class CraftService {
	private static final int TOP = 3;

	private CraftService() {
	}

	public static void request() {
		BazaarQuery.run(CraftService::print);
	}

	private static void print() {
		BazaarSnapshot snapshot = BazaarApi.snapshot();

		if (CraftCatalog.recipes().isEmpty()) {
			Chat.error("The bundled crafting catalog could not be loaded; check the game log.");
			return;
		}

		List<CraftFlip> flips = CraftOptimizer.rank(snapshot, BazaarConfig.taxFraction(),
				PlayerState.purseKnown(), PlayerState.purse(), PlayerState.freeSlots(),
				BazaarConfig.targetFillHours(), TOP);

		Chat.header("Craft flips", "prices " + Math.max(0L, snapshot.ageMillis() / 1000L)
				+ "s old · " + CraftCatalog.recipes().size() + " recipes · "
				+ String.format(Locale.ROOT, "%.2f%% tax", BazaarConfig.taxPercent()));

		if (flips.isEmpty()) {
			Chat.info("No profitable craft flips at current prices.");
		} else {
			for (int i = 0; i < flips.size(); i++) {
				CraftChat.flip(i + 1, flips.get(i));
			}
		}

		Chat.hint("IB/BO buy materials · IS/SO sell the output · ranked by profit/h after flow, "
				+ "clicks, purse and free inventory.");
		Chat.hint("Collection requirements are not checked; every material must be on the bazaar.");

		if (PlayerState.purseKnown()) {
			Chat.hint("Batch sized against " + Coins.format(PlayerState.purse()) + " in the purse.");
		} else {
			Chat.hint("Purse not detected, so batches were not capped by coins.");
		}
	}
}
