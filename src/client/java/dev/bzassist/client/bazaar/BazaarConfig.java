package dev.bzassist.client.bazaar;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import dev.bzassist.BzAssist;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Settings in {@code config/bzassist.properties}.
 *
 * <p>The optimizer has no live GUI to read tax from any more, so the tax rate is a setting. Target
 * fill time is the main sizing knob; the hard maximum only rejects orders that the book makes
 * implausibly slow.</p>
 */
public final class BazaarConfig {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("bzassist.properties");
	private static boolean loaded;
	private static int pollIntervalMs = 20_000;
	private static double taxPercent = 1.25;
	private static double targetFillHours = 1.0;
	private static double maxFillHours = 6.0;
	private static boolean autoSign;
	private static int panelX = -1;
	private static int panelY = -1;
	private static int forgeHotm;
	private static double forgeTimeReduction;
	private static long npcDailyLimit = 500_000_000L;
	private static String hypixelApiKey = "";

	private BazaarConfig() {
	}

	public static int pollIntervalMs() {
		load();
		return pollIntervalMs;
	}

	/** Bazaar sales tax in percent: 1.25 without Bazaar Flipper, 1.125 at I, 1.0 at II. */
	public static double taxPercent() {
		load();
		return taxPercent;
	}

	public static double taxFraction() {
		return taxPercent() / 100.0;
	}

	/** Sets the bazaar sell tax in percent; 0-50 keeps the persisted property valid. */
	public static void setTaxPercent(double percent) {
		load();
		taxPercent = clamp(percent, 0.0, 50.0);
		save();
	}

	/** Target fill time for the whole buy-plus-sell cycle, in hours. */
	public static double targetFillHours() {
		load();
		return targetFillHours;
	}

	/** Orders expected to take longer than this are rejected instead of recommended. */
	public static double maxFillHours() {
		load();
		return maxFillHours;
	}

	/** Opt-in sign prefill; off unless the player enables it with {@code /bzassist autosign}. */
	public static boolean autoSign() {
		load();
		return autoSign;
	}

	public static void setAutoSign(boolean enabled) {
		load();
		autoSign = enabled;
		save();
	}

	/** Saved overlay left edge in GUI pixels, or -1 when it has never been dragged. */
	public static int panelX() {
		load();
		return panelX;
	}

	/** Saved overlay top edge in GUI pixels, or -1 when it has never been dragged. */
	public static int panelY() {
		load();
		return panelY;
	}

	public static void setPanelPosition(int x, int y) {
		load();
		panelX = x;
		panelY = y;
		save();
	}

	/** Heart of the Mountain tier used for forge flips; 0 until the player sets it. */
	public static int forgeHotm() {
		load();
		return forgeHotm;
	}

	public static void setForgeHotm(int level) {
		load();
		forgeHotm = (int) clamp(level, 0.0, 10.0);
		save();
	}

	/** Quick Forge time reduction in percent; 0 for none, up to 30 at Quick Forge XX. */
	public static double forgeTimeReduction() {
		load();
		return forgeTimeReduction;
	}

	/** Sets the Quick Forge reduction in percent, matching the 0-30 in-game range. */
	public static void setForgeTimeReduction(double percent) {
		load();
		forgeTimeReduction = clamp(percent, 0.0, 30.0);
		save();
	}

	/** Coins the profile can earn from NPC sales per day; 500M for normal profiles. */
	public static long npcDailyLimit() {
		load();
		return npcDailyLimit;
	}

	public static void setNpcDailyLimit(long coins) {
		load();
		npcDailyLimit = Math.round(clamp(coins, 0.0, 10_000_000_000.0));
		save();
	}

	/** Optional Hypixel API key; only used to try reading HOTM from the player's profile. */
	public static String hypixelApiKey() {
		load();
		return hypixelApiKey;
	}

	public static synchronized void reload() {
		loaded = false;
		load();
	}

	private static void save() {
		Properties properties = new Properties();
		properties.setProperty("poll_interval_ms", Integer.toString(pollIntervalMs));
		properties.setProperty("tax_percent", Double.toString(taxPercent));
		properties.setProperty("target_fill_hours", Double.toString(targetFillHours));
		properties.setProperty("max_fill_hours", Double.toString(maxFillHours));
		properties.setProperty("auto_sign", Boolean.toString(autoSign));
		properties.setProperty("panel_x", Integer.toString(panelX));
		properties.setProperty("panel_y", Integer.toString(panelY));
		properties.setProperty("forge_hotm", Integer.toString(forgeHotm));
		properties.setProperty("forge_time_reduction", Double.toString(forgeTimeReduction));
		properties.setProperty("npc_daily_limit", Long.toString(npcDailyLimit));
		properties.setProperty("hypixel_api_key", hypixelApiKey);
		write(properties);
	}

	private static synchronized void load() {
		if (loaded) {
			return;
		}

		loaded = true;
		Properties properties = new Properties();

		if (Files.exists(FILE)) {
			try (InputStream in = Files.newInputStream(FILE)) {
				properties.load(in);
			} catch (IOException e) {
				BzAssist.LOGGER.warn("Could not read {}: {}", FILE, e.toString());
			}
		}

		pollIntervalMs = (int) clamp(number(properties, "poll_interval_ms", pollIntervalMs), 5_000.0, 600_000.0);
		taxPercent = clamp(number(properties, "tax_percent", taxPercent), 0.0, 50.0);
		targetFillHours = clamp(number(properties, "target_fill_hours", targetFillHours), 0.25, 72.0);
		maxFillHours = clamp(number(properties, "max_fill_hours", maxFillHours), 0.25, 720.0);
		maxFillHours = Math.max(maxFillHours, targetFillHours);
		autoSign = Boolean.parseBoolean(properties.getProperty("auto_sign", Boolean.toString(autoSign)));
		panelX = (int) Math.round(clamp(number(properties, "panel_x", panelX), -1.0, 100_000.0));
		panelY = (int) Math.round(clamp(number(properties, "panel_y", panelY), -1.0, 100_000.0));
		forgeHotm = (int) Math.round(clamp(number(properties, "forge_hotm", forgeHotm), 0.0, 10.0));
		forgeTimeReduction = clamp(number(properties, "forge_time_reduction", forgeTimeReduction), 0.0, 80.0);
		npcDailyLimit = Math.round(clamp(number(properties, "npc_daily_limit", npcDailyLimit),
				0.0, 10_000_000_000.0));
		hypixelApiKey = properties.getProperty("hypixel_api_key", hypixelApiKey).trim();
		save();
	}

	private static void write(Properties properties) {
		try {
			Files.createDirectories(FILE.getParent());
			try (OutputStream out = Files.newOutputStream(FILE)) {
				properties.store(out, """
						BzAssist optimizer settings.
						poll_interval_ms     how often to fetch while the Bazaar is open (API changes ~20s).
						tax_percent          bazaar sell tax: 1.25 default, 1.125 at Bazaar Flipper I, 1.0 at II.
						target_fill_hours    expected fill time for the whole buy-plus-sell cycle.
						max_fill_hours       reject orders expected to take longer than this.
						auto_sign            pre-fill custom amount/price signs (off by default).
						panel_x, panel_y     overlay position in GUI pixels (-1 = beside the Bazaar).
						forge_hotm           Heart of the Mountain tier for /bzassist forge (0 = not set).
						forge_time_reduction Quick Forge time reduction in percent (0-30 typical).
						npc_daily_limit      coins the profile can earn from NPC sales per day (500M default).
						hypixel_api_key      optional key used only to try reading HOTM from your profile.
						""");
			}
		} catch (IOException e) {
			BzAssist.LOGGER.warn("Could not write {}: {}", FILE, e.toString());
		}
	}

	private static double number(Properties properties, String key, double fallback) {
		try {
			return Double.parseDouble(properties.getProperty(key, Double.toString(fallback)).trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}
}
