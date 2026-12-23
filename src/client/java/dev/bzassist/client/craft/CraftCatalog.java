package dev.bzassist.client.craft;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.bzassist.BzAssist;

/**
 * Crafting recipes shipped with the mod, loaded once from {@code assets/bzassist/crafting.json}.
 *
 * <p>The catalog is generated from the community NEU item repository and filtered to recipes whose
 * output and every input are bazaar products, so a craft flip never needs an Auction House purchase.
 * Recipes that produce more than one item keep their output count. An output can have more than one
 * recipe (for example, the six log variants used by Enchanted Charcoal); the optimizer prices them
 * all and keeps the best.</p>
 */
public final class CraftCatalog {
	private static final String RESOURCE = "/assets/bzassist/crafting.json";
	private static List<CraftRecipe> recipes;

	private CraftCatalog() {
	}

	public static synchronized List<CraftRecipe> recipes() {
		if (recipes == null) {
			recipes = load();
		}

		return recipes;
	}

	private static List<CraftRecipe> load() {
		try (InputStream stream = CraftCatalog.class.getResourceAsStream(RESOURCE)) {
			if (stream == null) {
				BzAssist.LOGGER.error("Crafting catalog {} is missing", RESOURCE);
				return List.of();
			}

			String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			JsonArray array = root.getAsJsonArray("recipes");

			if (array == null) {
				BzAssist.LOGGER.error("Crafting catalog {} has no recipes array", RESOURCE);
				return List.of();
			}

			List<CraftRecipe> loaded = new ArrayList<>(array.size());

			for (JsonElement element : array) {
				if (!element.isJsonObject()) {
					continue;
				}

				JsonObject recipe = element.getAsJsonObject();
				JsonElement id = recipe.get("id");
				JsonElement count = recipe.get("count");
				JsonArray inputArray = recipe.getAsJsonArray("inputs");

				if (id == null || count == null || inputArray == null) {
					continue;
				}

				int output = count.getAsInt();

				if (output <= 0 || inputArray.isEmpty()) {
					continue;
				}

				List<CraftRecipe.Input> inputs = new ArrayList<>(inputArray.size());

				for (JsonElement inputElement : inputArray) {
					if (!inputElement.isJsonObject()) {
						continue;
					}

					JsonObject input = inputElement.getAsJsonObject();
					JsonElement inputId = input.get("id");
					JsonElement qty = input.get("qty");

					if (inputId == null || qty == null || qty.getAsInt() <= 0) {
						continue;
					}

					inputs.add(new CraftRecipe.Input(inputId.getAsString(), qty.getAsInt()));
				}

				if (inputs.isEmpty()) {
					continue;
				}

				loaded.add(new CraftRecipe(id.getAsString(), output, inputs));
			}

			BzAssist.LOGGER.info("Crafting catalog: {} recipes ({} outputs)", loaded.size(),
					loaded.stream().map(CraftRecipe::id).distinct().count());
			return List.copyOf(loaded);
		} catch (Exception exception) {
			BzAssist.LOGGER.error("Could not read the crafting catalog {}", RESOURCE, exception);
			return List.of();
		}
	}
}
