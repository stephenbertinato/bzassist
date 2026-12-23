package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.bzassist.client.bazaar.AuctionApi;
import dev.bzassist.client.bazaar.BazaarApi;
import dev.bzassist.client.bazaar.BazaarConfig;
import dev.bzassist.client.bazaar.BazaarSnapshot;
import dev.bzassist.client.bazaar.PlayerState;
import dev.bzassist.client.chat.Chat;
import dev.bzassist.client.forge.ForgeCatalog;
import dev.bzassist.client.forge.ForgeFlip;
import dev.bzassist.client.forge.ForgeOptimizer;
import dev.bzassist.client.forge.ForgeRecipe;
import dev.bzassist.client.forge.ForgeService;

/**
 * The Forge tab's feed. It ranks the current bazaar snapshot with the player's saved HOTM tier and
 * caches the result until either the book or a forge setting changes.
 */
public final class ForgeFlipSource implements FlipSource {
	private static final int TOP = UiTheme.MAX_ROWS;

	private BazaarSnapshot cachedSnapshot;
	private int cachedHotm = Integer.MIN_VALUE;
	private double cachedTax = Double.NaN;
	private double cachedReduction = Double.NaN;
	private boolean cachedPurseKnown;
	private long cachedPurse = Long.MIN_VALUE;
	private Map<String, AuctionApi.AuctionPrice> cachedAuctions = Map.of();
	private Set<String> cachedAuctionTags = Set.of();
	private Snapshot cached;

	@Override
	public Snapshot snapshot() {
		BazaarSnapshot snapshot = BazaarApi.snapshot();
		int hotm = ForgeService.hotmLevel();
		double tax = BazaarConfig.taxFraction();
		double reduction = BazaarConfig.forgeTimeReduction();
		boolean purseKnown = PlayerState.purseKnown();
		long purse = PlayerState.purse();
		Set<String> auctionTags = ForgeCatalog.auctionTags();

		if (!AuctionApi.allFresh(auctionTags)) {
			AuctionApi.refresh(auctionTags);
		}

		AuctionApi.refreshVolume(auctionTags);

		Map<String, AuctionApi.AuctionPrice> auctions = AuctionApi.prices();

		if (snapshot == cachedSnapshot && hotm == cachedHotm && tax == cachedTax
				&& reduction == cachedReduction && purseKnown == cachedPurseKnown
				&& purse == cachedPurse && auctionTags.equals(cachedAuctionTags)
				&& auctions.equals(cachedAuctions) && cached != null) {
			return cached;
		}

		cachedSnapshot = snapshot;
		cachedHotm = hotm;
		cachedTax = tax;
		cachedReduction = reduction;
		cachedPurseKnown = purseKnown;
		cachedPurse = purse;
		cachedAuctions = auctions;
		cachedAuctionTags = auctionTags;

		if (snapshot == null || snapshot.isEmpty()) {
			cached = Snapshot.loading();
			return cached;
		}

		if (ForgeCatalog.recipes().isEmpty()) {
			cached = Snapshot.error("Forge catalog unavailable");
			return cached;
		}

		if (hotm < 2) {
			cached = Snapshot.error(hotm == 1
					? "Forge unlocks at HOTM 2"
					: "Set HOTM with /bzassist forge hotm <1-10>");
			return cached;
		}

		List<ForgeFlip> flips = ForgeOptimizer.rank(snapshot, auctions, hotm, tax, reduction, TOP,
				purseKnown, purse);

		if (flips.isEmpty()) {
			cached = Snapshot.empty();
			return cached;
		}

		List<FlipEntry> entries = new ArrayList<>(flips.size());

		for (ForgeFlip flip : flips) {
			ForgeRecipe recipe = flip.recipe();
			List<ForgeMaterial> materials = new ArrayList<>(recipe.inputs().size());

			for (ForgeRecipe.Input input : recipe.inputs()) {
				materials.add(new ForgeMaterial(input.id(), input.name(), input.qty(), input.auction()));
			}

			String tag = flip.profitTag();
			String detail = Chat.duration(flip.hours()) + (recipe.auctionOutput() ? " · AH" : "");
			entries.add(new FlipEntry(recipe.name(), 0, 0.0, 0.0, flip.profitPerHour(), 0.0,
					!"slots".equals(tag), tag, detail, materials, true, recipe.auctionOutput()));
		}

		cached = Snapshot.ready(entries);
		return cached;
	}
}
