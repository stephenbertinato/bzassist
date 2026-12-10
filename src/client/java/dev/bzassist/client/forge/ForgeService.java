package dev.bzassist.client.forge;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import dev.bzassist.client.bazaar.AuctionApi;
import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.bazaar.ProfileApi;
import dev.bzassist.client.chat.Chat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Owns {@code /bzassist forge}: waits for a usable bazaar snapshot if the feed is cold, then prints
 * the top three forge flips for the player's HOTM tier.
 *
 * <p>HOTM is read from the profile API when Hypixel exposes it, and otherwise from
 * {@code /bzassist forge hotm} (Hypixel removed HOTM from the public profile endpoint in 2025).</p>
 */
public final class ForgeService {
	private static final int TOP = 3;
	private static final long FRESH_MS = 5L * 60L * 1000L;
	private static final long WAIT_MS = 15_000L;
	private static final long GRACE_MS = 1_500L;

	private static boolean pending;
	private static long requestedAt;
	private static long deadline;
	private static int requestedHotm;
	private static Set<String> auctionTags = Set.of();

	private ForgeService() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
	}

	/** Entry point for {@code /bzassist forge}. */
	public static void request() {
		ProfileApi.refreshIfStale();
		int hotm = hotmLevel();

		if (hotm <= 0) {
			printSetup();
			return;
		}

		BazaarSnapshot snapshot = BazaarApi.snapshot();
		auctionTags = ForgeCatalog.auctionTags();
		AuctionApi.refreshVolume(auctionTags);
		boolean bazaarFresh = !snapshot.isEmpty()
				&& System.currentTimeMillis() - snapshot.fetchedAt() < FRESH_MS;
		boolean auctionsFresh = AuctionApi.allFresh(auctionTags);

		if (bazaarFresh && auctionsFresh) {
			print(snapshot, hotm);
			return;
		}

		pending = true;
		requestedAt = System.currentTimeMillis();
		deadline = requestedAt + WAIT_MS;
		requestedHotm = hotm;
		if (!bazaarFresh) {
			BazaarApi.refreshNow();
		}

		if (!auctionsFresh) {
			AuctionApi.refresh(auctionTags);
		}

		Chat.info(!bazaarFresh && !auctionsFresh ? "Fetching bazaar and auction prices..."
				: !bazaarFresh ? "Fetching bazaar prices..." : "Fetching auction prices...");
	}

	private static void tick() {
		if (!pending) {
			return;
		}

		BazaarSnapshot snapshot = BazaarApi.snapshot();
		long now = System.currentTimeMillis();
		boolean auctionsSettled = AuctionApi.allFresh(auctionTags);

		// A poll that finds an unchanged lastUpdated keeps the old snapshot; after a short grace the
		// existing snapshot is still good enough to answer with.
		if (!snapshot.isEmpty() && auctionsSettled
				&& (snapshot.fetchedAt() >= requestedAt || now - requestedAt > GRACE_MS)) {
			pending = false;
			print(snapshot, requestedHotm);
		} else if (now > deadline) {
			pending = false;

			if (snapshot.isEmpty()) {
				String error = BazaarApi.lastError();
				Chat.error("Bazaar prices did not load" + (error.isEmpty() ? "." : ": " + error));
				Chat.hint("Open the Bazaar once, then try /bzassist forge again.");
			} else {
				print(snapshot, requestedHotm);
			}
		}
	}

	/** Profile HOTM when it exists, otherwise the level saved by the player. */
	public static int hotmLevel() {
		int fromProfile = ProfileApi.hotm();
		return fromProfile > 0 ? fromProfile : BazaarConfig.forgeHotm();
	}

	private static void printSetup() {
		Chat.header("Forge flips", "HOTM needed");
		Chat.info("Set your Heart of the Mountain tier once:");
		Chat.hint("/bzassist forge hotm <1-10>");
		Chat.hint("Hypixel removed HOTM from the profile API in 2025, so it cannot be read automatically.");
	}

	private static void print(BazaarSnapshot snapshot, int hotm) {
		List<ForgeRecipe> catalog = ForgeCatalog.recipes();

		if (catalog.isEmpty()) {
			Chat.error("The bundled forge catalog could not be loaded; check the game log.");
			return;
		}

		int slots = ForgeOptimizer.slotsForHotm(hotm);
		Map<String, AuctionApi.AuctionPrice> auctions = AuctionApi.prices();
		List<ForgeFlip> flips = ForgeOptimizer.rank(snapshot, auctions, hotm,
				BazaarConfig.taxFraction(), BazaarConfig.forgeTimeReduction(), TOP,
				PlayerState.purseKnown(), PlayerState.purse());
		long unlocked = catalog.stream().filter(recipe -> recipe.hotm() <= hotm).count();

		Chat.header("Forge flips", "HOTM " + hotm + " · " + slots + " slots · " + unlocked
				+ " recipes · prices " + Math.max(0L, snapshot.ageMillis() / 1000L) + "s old");

		if (slots <= 0) {
			Chat.info("The Forge unlocks at HOTM 2.");
			return;
		}

		if (unlocked == 0L) {
			Chat.info("No forge recipes are unlocked at HOTM " + hotm + ".");
			return;
		}

		if (flips.isEmpty()) {
			Chat.info(PlayerState.purseKnown()
					? "No profitable forge flips you can afford at current prices."
					: "No profitable forge flips at current prices.");
		} else {
			for (int i = 0; i < flips.size(); i++) {
				ForgeChat.flip(i + 1, flips.get(i));
			}
		}

		double reduction = BazaarConfig.forgeTimeReduction();
		Chat.hint("IB insta-buy · BO buy-order · BIN all-auction materials · ranked by best profit/h"
				+ (reduction > 0.0
						? String.format(Locale.ROOT, " · %.0f%% faster forge", reduction)
						: ""));
		Chat.hint("Profit/h uses " + slots
				+ " slots, bazaar flow and Auction House sales/day; hover a row for the binding limit.");
		Chat.hint("Auction outputs use lowest BIN after AH fees; AH materials use lowest BIN.");

		if (PlayerState.purseKnown()) {
			Chat.hint("Affordability checked against " + Coins.format(PlayerState.purse())
					+ " in the purse.");
		} else {
			Chat.hint("Purse not detected, so affordability was not checked.");
		}

		if (!AuctionApi.allVolumeFresh(auctionTags)) {
			Chat.hint("Auction sales volume is still loading, so those recipes use 1 sale/day for now.");
		}

		long missingAuctions = auctionTags.stream().filter(tag -> {
			AuctionApi.AuctionPrice price = auctions.get(tag);
			return price == null || price.lowestBin() <= 0.0;
		}).count();

		if (missingAuctions > 0L) {
			Chat.hint(missingAuctions + " auction items have no active BIN; recipes using them are hidden.");
		}

		Chat.hint("Collection requirements are not checked; hover a row for the full breakdown.");
	}
}
