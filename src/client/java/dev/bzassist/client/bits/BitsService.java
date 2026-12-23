package dev.bzassist.client.bits;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import dev.bzassist.client.bazaar.AuctionApi;
import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.chat.Chat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Owns {@code /bzassist bits}: refreshes the bazaar when needed, starts the auction lowest-BIN
 * refresh, and prints the best coins-per-bit offers once both sources have answered.
 */
public final class BitsService {
	private static final int TOP = 10;
	private static final long FRESH_MS = 5L * 60L * 1000L;
	private static final long WAIT_MS = 30_000L;
	private static final long GRACE_MS = 1_500L;

	private static boolean pending;
	private static long requestedAt;
	private static long deadline;
	private static List<BitsOffer> offers = List.of();
	private static Set<String> auctionTags = Set.of();

	private BitsService() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
	}

	public static void request() {
		offers = BitsCatalog.offers();

		if (offers.isEmpty()) {
			Chat.error("The bundled bits shop catalog could not be loaded; check the game log.");
			return;
		}

		auctionTags = offers.stream().filter(offer -> offer.source() == BitsOffer.Source.AUCTION)
				.map(BitsOffer::id).collect(Collectors.toUnmodifiableSet());

		BazaarSnapshot snapshot = BazaarApi.snapshot();
		boolean bazaarFresh = !snapshot.isEmpty()
				&& System.currentTimeMillis() - snapshot.fetchedAt() < FRESH_MS;
		boolean auctionsFresh = AuctionApi.allFresh(auctionTags);

		if (bazaarFresh && auctionsFresh) {
			print(snapshot);
			return;
		}

		pending = true;
		requestedAt = System.currentTimeMillis();
		deadline = requestedAt + WAIT_MS;

		if (!bazaarFresh) {
			BazaarApi.refreshNow();
		}

		if (!auctionsFresh) {
			AuctionApi.refresh(auctionTags);
		}

		Chat.info("Fetching bits shop prices...");
	}

	private static void tick() {
		if (!pending) {
			return;
		}

		long now = System.currentTimeMillis();
		BazaarSnapshot snapshot = BazaarApi.snapshot();
		boolean bazaarSettled = snapshot.fetchedAt() >= requestedAt || now - requestedAt > GRACE_MS;
		boolean auctionsSettled = AuctionApi.allFresh(auctionTags);

		if (bazaarSettled && auctionsSettled) {
			pending = false;
			print(snapshot);
		} else if (now > deadline) {
			pending = false;
			print(snapshot);
		}
	}

	private static void print(BazaarSnapshot snapshot) {
		Map<String, BitsAuctionPrice> auctionPrices = new HashMap<>();
		AuctionApi.prices().forEach((tag, price) -> auctionPrices.put(tag,
				new BitsAuctionPrice(price.lowestBin(), price.listings())));

		List<BitsFlip> flips = BitsOptimizer.priceAll(offers, snapshot, auctionPrices,
				BazaarConfig.taxFraction());

		Chat.header("Bits shop", flips.size() + " priced \u00b7 ranked by coins per bit");

		if (flips.isEmpty()) {
			Chat.info("No bits shop prices are available yet.");
			Chat.hint("Open the Bazaar once and retry; auction prices need an internet connection.");
			return;
		}

		for (int i = 0; i < Math.min(TOP, flips.size()); i++) {
			BitsChat.flip(i + 1, flips.get(i));
		}

		int unpriced = offers.size() - flips.size();

		if (snapshot.isEmpty()) {
			Chat.hint("Bazaar prices are unavailable; showing auction offers only.");
		}

		if (unpriced > 0) {
			Chat.hint(unpriced + " offers have no active buy price right now.");
		}

		boolean auctionGap = auctionPrices.values().stream()
				.anyMatch(price -> price.lowestBin() <= 0.0);

		if (auctionGap && !AuctionApi.lastError().isEmpty()) {
			Chat.hint("Some Auction House prices could not be fetched; showing priced offers.");
		}

		Chat.hint("AH lowest BIN after fees \u00b7 bazaar instant sell after tax");
		Chat.hint("Auction data: SkyCofl");
	}
}
