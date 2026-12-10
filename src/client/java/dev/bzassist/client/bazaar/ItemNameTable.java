package dev.bzassist.client.bazaar;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Pure naming rules for bazaar products: read the bundled table, look an id up, fall back to a
 * readable derivation. No game classes and no logging, so the rules can be checked without a client.
 *
 * <p>A name found in the table is used verbatim, except for GUI category labels such as "Gemstone",
 * which are rejected outright: those are screens in the Bazaar, not products.</p>
 */
public final class ItemNameTable {
	/**
	 * GUI category labels that must never be shown as a product, whatever a source claims. Kept in
	 * step with the generator's REJECTED set so a stale table cannot leak a screen name.
	 */
	private static final Set<String> CATEGORY_LABELS = Set.of("gemstone", "gemstones", "mining",
			"farming", "combat", "woods & fishes", "oddities", "enchanting", "enchantments",
			"enchantment");

	/** Initialisms that stay capitalised when an id is turned into a readable name. */
	private static final Set<String> ACRONYMS = Set.of("NPC", "HOTM", "AH", "XP", "HP", "MP");

	private ItemNameTable() {
	}

	/** Reads {@code { "PRODUCT_ID": "Name" }} from {@code stream}. */
	public static Map<String, String> read(InputStream stream) throws IOException {
		String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		Map<String, String> names = new HashMap<>(root.size() * 2);

		for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
			if (!entry.getValue().isJsonPrimitive()) {
				continue;
			}

			String value = strip(entry.getValue().getAsString());

			if (!value.isEmpty()) {
				names.put(entry.getKey(), value);
			}
		}

		return Map.copyOf(names);
	}

	/** The best display name for {@code id}; never null. */
	public static String display(Map<String, String> table, String id) {
		if (id == null || id.isEmpty()) {
			return "?";
		}

		String known = table.get(id);

		if (known != null && !CATEGORY_LABELS.contains(known.trim().toLowerCase(Locale.ROOT))) {
			return strip(known);
		}

		return strip(derived(id));
	}

	/** Removes legacy formatting codes and control characters. */
	public static String strip(String text) {
		if (text == null) {
			return "";
		}

		StringBuilder builder = new StringBuilder(text.length());
		boolean skip = false;

		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);

			if (skip) {
				skip = false;
				continue;
			}

			if (c == '\u00a7') {
				skip = true;
				continue;
			}

			if (c >= 0x20 || c == '\n') {
				builder.append(c);
			}
		}

		return builder.toString();
	}

	private static String derived(String id) {
		if (id.startsWith("ENCHANTMENT_")) {
			return enchantment(id.substring("ENCHANTMENT_".length()));
		}

		if (id.startsWith("ESSENCE_")) {
			return titleCase(id.substring("ESSENCE_".length())) + " Essence";
		}

		if (id.startsWith("SHARD_")) {
			return titleCase(id.substring("SHARD_".length())) + " Shard";
		}

		if (id.startsWith("FACTION_")) {
			return titleCase(id.substring("FACTION_".length()));
		}

		return titleCase(id.replace(':', '_'));
	}

	private static String enchantment(String rest) {
		int split = rest.lastIndexOf('_');

		if (split <= 0) {
			return titleCase(rest);
		}

		String base = titleCase(rest.substring(0, split));
		String level = rest.substring(split + 1);
		return base + " " + (level.matches("\\d+") ? roman(Integer.parseInt(level))
				: titleCase(level));
	}

	private static String roman(int value) {
		if (value < 1 || value > 40) {
			return Integer.toString(value);
		}

		int[] numbers = {10, 9, 5, 4, 1};
		String[] symbols = {"X", "IX", "V", "IV", "I"};
		StringBuilder builder = new StringBuilder();
		int remaining = value;

		for (int i = 0; i < numbers.length; i++) {
			while (remaining >= numbers[i]) {
				builder.append(symbols[i]);
				remaining -= numbers[i];
			}
		}

		return builder.toString();
	}

	private static String titleCase(String text) {
		String[] words = text.split("[_\\s]+");
		StringBuilder builder = new StringBuilder();

		for (int i = 0; i < words.length; i++) {
			if (words[i].isEmpty()) {
				continue;
			}

			if (!builder.isEmpty()) {
				builder.append(' ');
			}

			builder.append(i > 0 && isMinorWord(words[i]) ? words[i].toLowerCase(Locale.ROOT)
					: word(words[i]));
		}

		return builder.toString();
	}

	/** Capitalises an id token; ids are upper case, so a plain copy would read as shouting. */
	private static String word(String token) {
		if (token.isEmpty()) {
			return token;
		}

		String upper = token.toUpperCase(Locale.ROOT);

		if (ACRONYMS.contains(upper)) {
			return upper;
		}

		return Character.toUpperCase(token.charAt(0)) + token.substring(1).toLowerCase(Locale.ROOT);
	}

	private static boolean isMinorWord(String token) {
		return switch (token.toLowerCase(Locale.ROOT)) {
			case "of", "the", "and", "for", "in", "on", "to", "with", "per" -> true;
			default -> false;
		};
	}
}
