package dev.bzassist.client.npc;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.bzassist.BzAssist;

/**
 * NPC sell prices shipped with the mod, loaded once from {@code assets/bzassist/npc_prices.json}.
 *
 * <p>Hypixel's public item list carries {@code npc_sell_price} for every item a merchant buys, and
 * those prices only change when the game updates. Bundling them keeps the NPC tab usable without a
 * second network feed and makes the figures independent of the bazaar snapshot. Only products that
 * are also on the bazaar are included: an NPC flip has to start with a bazaar purchase.</p>
 */
public final class NpcCatalog {
	private static final String RESOURCE = "/assets/bzassist/npc_prices.json";
	private static Map<String, Double> prices;

	private NpcCatalog() {
	}

	/** Bazaar product id to the coins one unit sells for at an NPC. Never null. */
	public static synchronized Map<String, Double> prices() {
		if (prices == null) {
			prices = load();
		}

		return prices;
	}

	private static Map<String, Double> load() {
		try (InputStream stream = NpcCatalog.class.getResourceAsStream(RESOURCE)) {
			if (stream == null) {
				BzAssist.LOGGER.error("NPC price catalog {} is missing", RESOURCE);
				return Map.of();
			}

			String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			JsonObject object = root.getAsJsonObject("prices");

			if (object == null) {
				BzAssist.LOGGER.error("NPC price catalog {} has no prices object", RESOURCE);
				return Map.of();
			}

			Map<String, Double> loaded = new HashMap<>(object.size() * 2);

			for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
				try {
					double value = entry.getValue().getAsDouble();

					if (value > 0.0) {
						loaded.put(entry.getKey(), value);
					}
				} catch (RuntimeException ignored) {
					// One malformed price should not discard the whole catalog.
				}
			}

			BzAssist.LOGGER.info("NPC price catalog: {} bazaar products", loaded.size());
			return Map.copyOf(loaded);
		} catch (Exception exception) {
			BzAssist.LOGGER.error("Could not read the NPC price catalog {}", RESOURCE, exception);
			return Map.of();
		}
	}
}
