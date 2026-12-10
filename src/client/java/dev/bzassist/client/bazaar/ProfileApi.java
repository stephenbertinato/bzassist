package dev.bzassist.client.bazaar;

import java.util.concurrent.atomic.AtomicBoolean;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.bzassist.BzAssist;

import net.minecraft.client.Minecraft;

/**
 * Reads the player's SkyBlock profile from {@code /v2/skyblock/profiles}.
 *
 * <p>Hypixel removed the Heart of the Mountain tree from this endpoint in 2025, so in practice
 * {@code mining_core.experience} is absent and the forge system falls back to the tier the player
 * sets with {@code /bzassist forge hotm}. The lookup is kept because it costs nothing while the key
 * is unset, and it starts working again for free if Hypixel restores the field.</p>
 *
 * <p>The request needs an {@code API-Key} header; the key is read from the config and never sent
 * anywhere else.</p>
 */
public final class ProfileApi {
	private static final String PROFILES_URL = "https://api.hypixel.net/v2/skyblock/profiles?uuid=";
	private static final long RETRY_MS = 10L * 60L * 1000L;
	private static final double[] HOTM_XP = {
			0.0, 3_000.0, 12_000.0, 37_000.0, 97_000.0, 197_000.0, 347_000.0, 557_000.0, 847_000.0,
			1_247_000.0
	};

	private static final AtomicBoolean FETCHING = new AtomicBoolean();
	private static volatile int hotm = -1;
	private static volatile String status = "not fetched";
	private static volatile long fetchedAt;

	private ProfileApi() {
	}

	/** HOTM tier read from the profile, or -1 when the API did not provide one. */
	public static int hotm() {
		return hotm;
	}

	public static String status() {
		return status;
	}

	/** Kicks off a lookup when a key is configured and the last attempt is stale. */
	public static void refreshIfStale() {
		String key = BazaarConfig.hypixelApiKey();

		if (key.isEmpty()) {
			status = "no API key";
			return;
		}

		if (FETCHING.get() || System.currentTimeMillis() - fetchedAt < RETRY_MS) {
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();

		if (minecraft.player == null) {
			return;
		}

		String uuid = minecraft.player.getUUID().toString().replace("-", "");
		FETCHING.set(true);
		fetchedAt = System.currentTimeMillis();
		BazaarApi.executor().execute(() -> fetch(key, uuid));
	}

	private static void fetch(String key, String uuid) {
		try {
			String json = BazaarApi.get(PROFILES_URL + uuid, key);
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();

			if (!root.has("success") || !root.get("success").getAsBoolean()) {
				status = "profile request rejected";
				return;
			}

			JsonArray profiles = root.getAsJsonArray("profiles");

			if (profiles == null || profiles.isEmpty()) {
				status = "no SkyBlock profile";
				return;
			}

			JsonObject chosen = null;

			for (JsonElement element : profiles) {
				if (!element.isJsonObject()) {
					continue;
				}

				JsonObject profile = element.getAsJsonObject();

				if (profile.has("selected") && profile.get("selected").getAsBoolean()) {
					chosen = profile;
					break;
				}

				if (chosen == null) {
					chosen = profile;
				}
			}

			if (chosen == null) {
				status = "no SkyBlock profile";
				return;
			}

			JsonObject members = chosen.getAsJsonObject("members");

			if (members == null || !members.has(uuid) || !members.get(uuid).isJsonObject()) {
				status = "profile has no member entry";
				return;
			}

			JsonObject member = members.getAsJsonObject(uuid);
			JsonObject mining = member.getAsJsonObject("mining_core");

			if (mining == null || !mining.has("experience")) {
				hotm = -1;
				status = "HOTM not exposed by Hypixel";
				return;
			}

			double experience = mining.get("experience").getAsDouble();
			hotm = levelFor(experience);
			status = "profile";
			BzAssist.LOGGER.info("Profile HOTM: {} ({} XP)", hotm, Math.round(experience));
		} catch (Exception exception) {
			status = exception.getClass().getSimpleName();
			BzAssist.LOGGER.warn("Profile lookup failed: {}", exception.toString());
		} finally {
			FETCHING.set(false);
		}
	}

	private static int levelFor(double experience) {
		int level = 0;

		for (int i = 0; i < HOTM_XP.length; i++) {
			if (experience >= HOTM_XP[i]) {
				level = i + 1;
			}
		}

		return level;
	}
}
