package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.bzassist.client.bazaar.Coins;
import dev.bzassist.client.bazaar.Flip;
import dev.bzassist.client.bazaar.ItemNames;
import dev.bzassist.client.bazaar.OptimizerService;

/**
 * The live feed: the optimizer's ranked flips, mapped onto {@link FlipEntry}.
 *
 * <p>{@link OptimizerService#top()} swaps in a new list when a ranking pass finishes, so the built
 * snapshot is cached on that identity. The screen can ask every frame and only pays for a rebuild
 * when the book actually changed.</p>
 */
public final class OptimizerFlipSource implements FlipSource {
	private List<Flip> cachedFlips;
	private Snapshot cached;

	@Override
	public Snapshot snapshot() {
		List<Flip> flips = OptimizerService.top();

		if (flips == cachedFlips && cached != null) {
			return cached;
		}

		cachedFlips = flips;

		if (flips.isEmpty()) {
			String error = OptimizerService.error();
			cached = error.isEmpty() || error.startsWith("Waiting")
					? Snapshot.loading()
					: Snapshot.error(error);
			return cached;
		}

		List<FlipEntry> entries = new ArrayList<>(flips.size());

		for (Flip flip : flips) {
			List<String> notes = new ArrayList<>(4);
			notes.add("Buy order " + Coins.compact(flip.buyPrice()) + "  ·  sell offer "
					+ Coins.compact(flip.sellPrice()));
			notes.add("Fill " + flip.fillText() + "  ·  "
					+ String.format(Locale.ROOT, "%,d", flip.dailyVolume()) + " units/day");

			if (!flip.constraintTag().equals("-")) {
				notes.add("Capped by " + flip.constraintTag());
			}

			entries.add(new FlipEntry(ItemNames.name(flip.id()), flip.quantity(), flip.buyPrice(),
					flip.sellPrice(), flip.profitPerCycle(), flip.marginFraction(),
					flip.liquidityLimited(), flip.constraint(), "", List.of(), false, false, notes));
		}

		cached = Snapshot.ready(entries);
		return cached;
	}
}
