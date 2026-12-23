package dev.bzassist.client.npcbuy;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.bzassist.BzAssist;

/**
 * Fixed NPC shop buy prices shipped with the mod, loaded once from
 * {@code assets/bzassist/npc_buy_prices.json}.
 *
 * <p>This is deliberately separate from {@code npc_prices.json}. The Hypixel items API exposes
 * {@code npc_sell_price}, which is what a merchant pays the player; this catalog is what a merchant
 * <em>charges</em> for an item. The values come from the wiki's Bazaar/Profits NPC Buy Cost table,
 * which also lists the merchant and the daily stock. Several items have more than one offer (Iron
 * Ingot from the Mining Merchant and Iron Forger, for example), and the optimizer buys the cheapest
 * stock first.</p>
 */
public final class NpcBuyCatalog {
	private static final String RESOURCE = "/assets/bzassist/npc_buy_prices.json";
	private static Map<String, List<NpcBuyOffer>> offers;

	private NpcBuyCatalog() {
	}

	/** Bazaar product id to its merchant offers, cheapest first. Never null. */
	public static synchronized Map<String, List<NpcBuyOffer>> offers() {
		if (offers == null) {
			offers = load();
		}

		return offers;
	}

	private static Map<String, List<NpcBuyOffer>> load() {
		try (InputStream stream = NpcBuyCatalog.class.getResourceAsStream(RESOURCE)) {
			if (stream == null) {
				BzAssist.LOGGER.error("NPC shop catalog {} is missing", RESOURCE);
				return Map.of();
			}

			String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			JsonArray array = root.getAsJsonArray("offers");

			if (array == null) {
				BzAssist.LOGGER.error("NPC shop catalog {} has no offers array", RESOURCE);
				return Map.of();
			}

			Map<String, List<NpcBuyOffer>> grouped = new HashMap<>();

			for (JsonElement element : array) {
				if (!element.isJsonObject()) {
					continue;
				}

				JsonObject offer = element.getAsJsonObject();
				JsonElement item = offer.get("item");
				JsonElement npc = offer.get("npc");
				JsonElement price = offer.get("price");
				JsonElement stock = offer.get("stock");

				if (item == null || npc == null || price == null || stock == null) {
					continue;
				}

				try {
					double coins = price.getAsDouble();
					long units = stock.getAsLong();

					if (coins > 0.0 && units > 0L) {
						grouped.computeIfAbsent(item.getAsString(), key -> new ArrayList<>())
								.add(new NpcBuyOffer(npc.getAsString(), coins, units));
					}
				} catch (RuntimeException ignored) {
					// One malformed offer should not discard the whole catalog.
				}
			}

			int total = 0;
			Map<String, List<NpcBuyOffer>> loaded = new HashMap<>(grouped.size() * 2);

			for (Map.Entry<String, List<NpcBuyOffer>> entry : grouped.entrySet()) {
				List<NpcBuyOffer> sorted = new ArrayList<>(entry.getValue());
				sorted.sort(Comparator.comparingDouble(NpcBuyOffer::price)
						.thenComparing(Comparator.comparingLong(NpcBuyOffer::stock).reversed()));
				loaded.put(entry.getKey(), List.copyOf(sorted));
				total += sorted.size();
			}

			BzAssist.LOGGER.info("NPC shop catalog: {} items, {} offers", loaded.size(), total);
			return Map.copyOf(loaded);
		} catch (Exception exception) {
			BzAssist.LOGGER.error("Could not read the NPC shop catalog {}", RESOURCE, exception);
			return Map.of();
		}
	}
}
