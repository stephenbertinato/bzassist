package dev.bzassist.client.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds a readable, copyable material list from the forge rows currently in the panel. */
public final class ForgeShoppingList {
	private ForgeShoppingList() {
	}

	public static String build(List<FlipEntry> entries) {
		Map<String, ForgeMaterial> totals = new LinkedHashMap<>();

		for (FlipEntry entry : entries) {
			for (ForgeMaterial material : entry.materials()) {
				ForgeMaterial previous = totals.get(material.id());

				if (previous == null) {
					totals.put(material.id(), material);
				} else {
					totals.put(material.id(), new ForgeMaterial(material.id(), material.name(),
							previous.qty() + material.qty(),
							previous.auction() || material.auction()));
				}
			}
		}

		if (totals.isEmpty()) {
			return "";
		}

		StringBuilder text = new StringBuilder("Shopping list\nOne craft of each listed flip\n\n");

		for (ForgeMaterial material : totals.values()) {
			text.append(material.qty()).append("x ").append(material.name());

			if (material.auction()) {
				text.append(" (AH)");
			}

			text.append('\n');
		}

		return text.toString().stripTrailing();
	}
}
