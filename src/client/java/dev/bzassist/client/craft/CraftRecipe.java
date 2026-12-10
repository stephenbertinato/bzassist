package dev.bzassist.client.craft;

import java.util.List;

/**
 * One crafting recipe from the bundled catalog.
 *
 * @param id     bazaar product id of the crafted output
 * @param count  output units one craft produces
 * @param inputs bazaar materials the craft consumes
 */
public record CraftRecipe(String id, int count, List<Input> inputs) {

	public CraftRecipe {
		inputs = List.copyOf(inputs);
	}

	public record Input(String id, int qty) {
	}
}
