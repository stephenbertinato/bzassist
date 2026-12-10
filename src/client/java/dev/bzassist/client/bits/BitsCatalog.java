package dev.bzassist.client.bits;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.bzassist.BzAssist;

/**
 * The bits shop offers shipped with the mod. The catalog is deliberately limited to offers whose
 * output can be priced: untradeable sacks and cosmetic Abicase variants are not included.
 */
public final class BitsCatalog {
	private static final String RESOURCE = "/assets/bzassist/bits-shop.json";
	private static List<BitsOffer> offers;

	private BitsCatalog() {
	}

	public static synchronized List<BitsOffer> offers() {
		if (offers == null) {
			offers = load();
		}

		return offers;
	}

	private static List<BitsOffer> load() {
		try (InputStream stream = BitsCatalog.class.getResourceAsStream(RESOURCE)) {
			if (stream == null) {
				BzAssist.LOGGER.error("Bits shop catalog {} is missing", RESOURCE);
				return List.of();
			}

			String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			JsonArray array = root.getAsJsonArray("items");

			if (array == null) {
				BzAssist.LOGGER.error("Bits shop catalog {} has no items array", RESOURCE);
				return List.of();
			}

			List<BitsOffer> loaded = new ArrayList<>(array.size());

			for (JsonElement element : array) {
				if (!element.isJsonObject()) {
					continue;
				}

				JsonObject item = element.getAsJsonObject();

				try {
					BitsOffer.Source source = BitsOffer.Source.valueOf(
							item.get("source").getAsString().trim().toUpperCase(Locale.ROOT));
					int quantity = item.has("qty") ? item.get("qty").getAsInt() : 1;
					loaded.add(new BitsOffer(item.get("id").getAsString(), item.get("name").getAsString(),
							item.get("bits").getAsInt(), quantity, source));
				} catch (RuntimeException exception) {
					BzAssist.LOGGER.warn("Skipping malformed bits shop entry: {}", item);
				}
			}

			BzAssist.LOGGER.info("Bits shop catalog: {} offers", loaded.size());
			return List.copyOf(loaded);
		} catch (Exception exception) {
			BzAssist.LOGGER.error("Could not read the bits shop catalog {}", RESOURCE, exception);
			return List.of();
		}
	}
}
