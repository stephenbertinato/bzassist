package dev.bzassist.client.ui;

import java.util.ArrayList;
import java.util.List;

/** Fake, stable rows. Replace with an adapter over {@code OptimizerService.top()} later. */
public final class StubFlipSource implements FlipSource {
	private static final String[] NAMES = {
			"Wither Catalyst",
			"Soulflow",
			"Enchanted Blaze Rod",
			"Hyperion Core",
			"Enchanted Ancient Claw",
			"Master Skull - Tier 5",
			"Scorched Topaz Gemstone",
			"Perfectly Cut Ruby",
			"Glacite Jewel",
			"Magma Lord Fragment",
			"Enchanted Packed Ice",
			"Sorrow",
			"Inferno Vertex",
			"Kuudra Key",
			"Heavy Pearl",
			"Enchanted Lapis Block",
			"Refined Mithril",
			"Golden Plate",
			"Corrupted Fragment",
			"Flawless Amethyst",
			"Bejeweled Handle",
			"Molten Powder",
			"Titanium Drill Engine",
			"Shard of the Shredded"
	};

	@Override
	public Snapshot snapshot() {
		List<FlipEntry> entries = new ArrayList<>(NAMES.length);

		for (int i = 0; i < NAMES.length; i++) {
			double buy = 1_000.0 + i * 31_750.0;
			double sell = buy * (1.06 + (i % 5) * 0.015);
			int quantity = 16 + (i % 7) * 8;
			double profit = (sell * 0.9875 - buy) * quantity;
			double margin = (sell * 0.9875 - buy) / buy;
			entries.add(new FlipEntry(NAMES[i], quantity, buy, sell, profit, margin));
		}

		return Snapshot.ready(entries);
	}
}
