package dev.bzassist.client.forge;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.bzassist.BzAssist;

/**
 * The forge recipes shipped with the mod, loaded once from {@code assets/bzassist/forge.json}.
 *
 * <p>Recipes can be priced from the bazaar, the Auction House, or a mix of both. A recipe with
 * {@code "auction": true} is valued from its lowest BIN, and an input with the same flag is bought
 * at its lowest BIN. Durations are the base forge times; coin fees are included where the forge
 * charges one.</p>
 */
public final class ForgeCatalog {
	private static final String RESOURCE = "/assets/bzassist/forge.json";
	private static List<ForgeRecipe> recipes;

	private ForgeCatalog() {
	}

	public static synchronized List<ForgeRecipe> recipes() {
		if (recipes == null) {
			recipes = load();
		}

		return recipes;
	}

	/** Every item tag the forge needs from the Auction House, deduplicated. */
	public static Set<String> auctionTags() {
		Set<String> tags = new LinkedHashSet<>();

		for (ForgeRecipe recipe : recipes()) {
			if (recipe.auctionOutput()) {
				tags.add(recipe.id());
			}

			for (ForgeRecipe.Input input : recipe.inputs()) {
				if (input.auction()) {
					tags.add(input.id());
				}
			}
		}

		return Set.copyOf(tags);
	}

	private static List<ForgeRecipe> load() {
		try (InputStream stream = ForgeCatalog.class.getResourceAsStream(RESOURCE)) {
			if (stream == null) {
				BzAssist.LOGGER.error("Forge catalog {} is missing", RESOURCE);
				return List.of();
			}

			String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			JsonArray array = root.getAsJsonArray("recipes");

			if (array == null) {
				BzAssist.LOGGER.error("Forge catalog {} has no recipes array", RESOURCE);
				return List.of();
			}

			List<ForgeRecipe> loaded = new ArrayList<>(array.size());

			for (JsonElement element : array) {
				if (!element.isJsonObject()) {
					continue;
				}

				JsonObject recipe = element.getAsJsonObject();
				List<ForgeRecipe.Input> inputs = new ArrayList<>();
				JsonArray inputArray = recipe.getAsJsonArray("inputs");

				if (inputArray != null) {
					for (JsonElement inputElement : inputArray) {
						if (!inputElement.isJsonObject()) {
							continue;
						}

						JsonObject input = inputElement.getAsJsonObject();
						inputs.add(new ForgeRecipe.Input(input.get("id").getAsString(),
								input.get("name").getAsString(), input.get("qty").getAsInt(),
								flag(input, "auction")));
					}
				}

				loaded.add(new ForgeRecipe(recipe.get("id").getAsString(), recipe.get("name").getAsString(),
						recipe.get("hours").getAsDouble(), recipe.get("hotm").getAsInt(),
						recipe.has("coins") ? recipe.get("coins").getAsLong() : 0L, inputs,
						flag(recipe, "auction")));
			}

			long auction = loaded.stream().filter(ForgeRecipe::auctionOutput).count();
			BzAssist.LOGGER.info("Forge catalog: {} recipes ({} auction-priced outputs)", loaded.size(),
					auction);
			return List.copyOf(loaded);
		} catch (Exception exception) {
			BzAssist.LOGGER.error("Could not read the forge catalog {}", RESOURCE, exception);
			return List.of();
		}
	}

	private static boolean flag(JsonObject object, String key) {
		return object.has(key) && object.get(key).getAsBoolean();
	}
}
