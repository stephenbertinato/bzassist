package dev.bzassist.client.bazaar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import dev.bzassist.BzAssist;
import dev.bzassist.client.chat.Chat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * A cumulative, persistent record of bazaar profit: the realized total, the expected profit on
 * listed sell offers, and the cost basis behind both.
 *
 * <p>Confirmed chat lines are turned into events by {@link ProfitChat} and applied to
 * {@link ProfitLedger}, which owns all of the arithmetic. A buy order only becomes a cost when it
 * fills or when its items are claimed with a {@code bought for} figure. Placing an order records an
 * open order, not a purchase. That keeps an unfilled or cancelled order from pricing older stock.</p>
 *
 * <p>A sell offer reserves claimed stock first, oldest lot first, then a filled buy order whose item
 * claim was not seen. The live market is never used as a cost. Units with no recorded cost stay
 * unpriced: they add nothing to pending and nothing to the total, never a fake loss. When the claim
 * arrives, its coins minus the reserved cost is the realized gain; a claim with no offer is priced
 * from recorded stock.</p>
 *
 * <p>The ledger is versioned on disk. Version 5 is the current real-cost model. A version 4 file is
 * copied to a versioned backup: it keeps its total, claimed basis, filled buy lots and gain history,
 * and its open unpriced orders and pending offers are cleared. A version 1-3 file also clears its
 * cost basis and keeps only a positive total, because the old market-priced basis cannot be
 * corrected. The reset waits for the first world load and prints a notice.</p>
 */
public final class ProfitTracker {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir()
			.resolve("bzassist").resolve("profit.tsv");
	private static final Path LOG = FabricLoader.getInstance().getGameDir()
			.resolve("logs").resolve("latest.log");
	private static final Path REPLAY = FILE.resolveSibling("replay.tsv");
	private static final long LIVE_MATCH_SECONDS = 10L;
	private static final int REPLAY_DONE_LIMIT = 5_000;
	private static final int REPLAY_LIVE_LIMIT = 500;

	/** The player's clock: a day runs 00:00 to 00:00 in New York, daylight saving included. */
	private static final ZoneId DAY_ZONE = ZoneId.of("America/New_York");

	private static final long PENDING_PRUNE_MS = 60_000L;
	private static final List<RealizedListener> REALIZED_LISTENERS = new ArrayList<>();
	private static ProfitLedger ledger = new ProfitLedger();
	private static volatile long resetGeneration;
	private static volatile boolean migrationNotice;
	private static volatile boolean migrationPending;
	private static volatile int migrationVersion;
	private static volatile String migrationBackup;
	private static double migrationTotal;
	private static volatile boolean recoveryNotice;
	private static volatile boolean recoveryNoticeShown;
	private static double recoveryTotal;
	private static String recoveredFrom;
	private static long lastPendingPrune;
	private static boolean migrationNoticeShown;
	private static boolean loaded;
	private static final Set<String> replayDone = new LinkedHashSet<>();
	private static final List<ProfitReplay.LiveClaim> replayLive = new ArrayList<>();
	private static boolean replayMarkerLoaded;
	private static volatile boolean replayRunning;
	private static Object replayPlayer;

	private ProfitTracker() {
	}

	public static void register() {
		load();
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				note(text(message));
			}
		});
		// Defer the untrusted v1 reset until a player exists, so the notice cannot be missed and
		// the old file is only replaced once there is a world to explain it in.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null) {
				return;
			}

			if (migrationPending) {
				finishMigration();
			}

			if (migrationNotice && !migrationNoticeShown) {
				migrationNoticeShown = true;
				migrationNotice = false;
				Chat.info("Profit calculation upgraded: total and pending now use real buy costs only. "
						+ "Old pending offers and open buy orders were cleared.");
				Chat.hint((migrationTotal != 0.0
						? "Your total of " + Coins.compact(migrationTotal) + " coins was kept. "
						: "The ledger starts at zero. ")
						+ (migrationBackup == null ? "The old file could not be backed up."
								: "The old file is at config/bzassist/" + migrationBackup + "."));
			}

			if (recoveryNotice && !recoveryNoticeShown) {
				recoveryNoticeShown = true;
				recoveryNotice = false;
				Chat.info("Restored the profit total saved before the update: "
						+ Coins.compact(recoveryTotal) + " coins.");
				Chat.hint("New sales are priced from the purchase the tracker saw, never from the "
						+ "live market.");
			}

			if (client.player != replayPlayer) {
				replayPlayer = client.player;
				startReplay(client);
			}
		});
	}

	/**
	 * Observes each sale claim that realizes a gain, so the client can float the amount over the
	 * click that claimed it. Listeners run on the client thread.
	 */
	@FunctionalInterface
	public interface RealizedListener {
		void onRealized(double gain);
	}

	/** Registers a callback for realized sale gains. */
	public static void addRealizedListener(RealizedListener listener) {
		if (listener != null) {
			REALIZED_LISTENERS.add(listener);
		}
	}

	/** The running realized total, in coins. */
	public static synchronized double total() {
		load();
		return ledger.total();
	}

	/** Realized profit since 00:00 today in New York, in coins. */
	public static synchronized double today() {
		load();
		return ledger.gainBetween(startOfDay(0), Long.MAX_VALUE);
	}

	/** Realized profit during the previous New York day, in coins. */
	public static synchronized double yesterday() {
		load();
		return ledger.gainBetween(startOfDay(1), startOfDay(0));
	}

	/** Realized profit over the trailing 24 hours, in coins. */
	public static synchronized double last24h() {
		load();
		return ledger.gainBetween(System.currentTimeMillis() - 24L * 60L * 60L * 1000L,
				Long.MAX_VALUE);
	}

	/** Realized profit over the last seven New York days, today included, in coins. */
	public static synchronized double last7Days() {
		load();
		return ledger.gainBetween(startOfDay(6), Long.MAX_VALUE);
	}

	/** Increments whenever a reset should snap the panel instead of animating. */
	public static long resetGeneration() {
		return resetGeneration;
	}

	/** Expected profit from sell offers that have been listed but not claimed yet, in coins. */
	public static synchronized double pending() {
		load();
		long now = System.currentTimeMillis();

		// Offers expire after seven days, but no chat line arrives to trigger a prune while the
		// panel is simply being read. Prune once a minute so stale pending cannot live forever.
		if (now - lastPendingPrune > PENDING_PRUNE_MS) {
			ledger.prune(now);
			lastPendingPrune = now;
		}

		return ledger.pending();
	}

	/**
	 * Clears the whole ledger: realized total, pending offers, cost basis and gain history. Use this
	 * when the player wants a fresh start; a later claim cannot resurrect old profit because there is
	 * no cost basis left to match it against.
	 *
	 * @return the total and pending figures before the reset
	 */
	public static synchronized ResetResult resetAll() {
		load();
		if (migrationPending) {
			finishMigration();
		}

		double previousTotal = ledger.total();
		double previousPending = ledger.pending();
		ledger = new ProfitLedger();
		recoveredFrom = "reset";
		recoveryNotice = false;
		lastPendingPrune = System.currentTimeMillis();
		save();
		resetGeneration++;
		return new ResetResult(previousTotal, previousPending);
	}

	/**
	 * Forgets every tracked sell offer and releases the priced units they had reserved, without
	 * touching the realized total or the cost basis of open buys.
	 *
	 * @return the pending figure before the reset
	 */
	public static synchronized double resetPending() {
		load();
		if (migrationPending) {
			finishMigration();
		}

		double previous = ledger.resetPending();
		save();
		resetGeneration++;
		return previous;
	}

	/** Feeds one system chat line through the bazaar confirmations. Anything else is ignored. */
	static synchronized void note(String line) {
		load();
		if (migrationPending) {
			finishMigration();
		}

		ProfitChat.Event event = ProfitChat.parse(line);

		if (event == null) {
			if (looksLikeCancel(line)) {
				BzAssist.LOGGER.warn("Unmatched bazaar cancel line, ledger unchanged: {}", line);
			}

			return;
		}

		long now = System.currentTimeMillis();
		double gain = 0.0;
		String eventKey = "?";
		ProfitChat.Claim liveClaim = null;

		if (event instanceof ProfitChat.BuyOrder order) {
			eventKey = key(order.name());
			ledger.buyPlaced(eventKey, order.units(), order.coins(), now);
		} else if (event instanceof ProfitChat.SellOffer offer) {
			eventKey = key(offer.name());
			ledger.sellOfferPlaced(eventKey, offer.units(), offer.net(), now);
		} else if (event instanceof ProfitChat.BuyFilled filled) {
			eventKey = key(filled.name());
			ledger.buyFilled(eventKey, filled.units(), now);
		} else if (event instanceof ProfitChat.InstantBuy bought) {
			eventKey = key(bought.name());
			ledger.instantBought(eventKey, bought.units(), bought.coins(), now);
		} else if (event instanceof ProfitChat.InstantSell sold) {
			eventKey = key(sold.name());
			gain = ledger.instantSold(eventKey, sold.units(), sold.coins(), now);

			if (gain == 0.0) {
				BzAssist.LOGGER.warn("Instant sale of {}x {} ({} coins) produced no gain; no cost was "
						+ "known", sold.units(), sold.name(), sold.coins());
			}
		} else if (event instanceof ProfitChat.Claim claim) {
			eventKey = key(claim.name());
			gain = ledger.claim(eventKey, claim.units(), claim.coins(), now);

			if (gain == 0.0) {
				BzAssist.LOGGER.warn("Claim for {}x {} ({} coins) produced no gain; no cost was known, "
						+ "or the margin was zero", claim.units(), claim.name(), claim.coins());
			}

			liveClaim = claim;
		} else if (event instanceof ProfitChat.ItemsClaimed items) {
			eventKey = key(items.name());
			ledger.itemsClaimed(eventKey, items.units(), items.paid(), now);
		} else if (event instanceof ProfitChat.BuyRefund refund) {
			eventKey = "buy refund";

			if (!ledger.buyRefunded(refund.coins(), now)) {
				BzAssist.LOGGER.warn("Buy refund of {} coins matched no open order; ledger unchanged",
						refund.coins());
			}
		} else if (event instanceof ProfitChat.Cancel cancel) {
			if (cancel.sellSide() == null) {
				BzAssist.LOGGER.warn("Bazaar cancel line does not name a side, ledger unchanged: {}",
						line);
				return;
			}

			eventKey = key(cancel.name());

			if (cancel.sellSide()) {
				ledger.sellOfferCancelled(eventKey, cancel.units(), now);
			} else {
				ledger.buyCancelled(eventKey, cancel.units(), now);
			}
		}

		boolean saved = save();

		if (liveClaim != null && saved) {
			markLiveClaim(liveClaim);
		}

		BzAssist.LOGGER.info("Bazaar {} [{}]: gain {} (total {}, pending {})",
				event.getClass().getSimpleName(), eventKey, gain, ledger.total(), ledger.pending());

		if (gain != 0.0) {
			notifyGain(gain);
		}
	}

	/** A cancel line with wording the parser does not know yet. Logged so it stops being a guess. */
	private static boolean looksLikeCancel(String line) {
		if (line == null) {
			return false;
		}

		String lower = ItemNames.strip(line).toLowerCase(Locale.ROOT);
		return lower.contains("bazaar") && lower.contains("cancel");
	}

	private static void notifyGain(double amount) {
		if (!Double.isFinite(amount) || amount == 0.0) {
			return;
		}

		for (RealizedListener listener : REALIZED_LISTENERS) {
			try {
				listener.onRealized(amount);
			} catch (RuntimeException exception) {
				BzAssist.LOGGER.warn("Realized-profit listener failed: {}", exception.toString());
			}
		}
	}

	/** Epoch millis for 00:00 New York time, {@code daysAgo} days back. */
	private static long startOfDay(int daysAgo) {
		return LocalDate.now(DAY_ZONE).minusDays(daysAgo).atStartOfDay(DAY_ZONE).toInstant().toEpochMilli();
	}

	private static String key(String name) {
		return ItemNames.strip(name).trim().toLowerCase(Locale.ROOT);
	}

	private static String text(Component message) {
		try {
			return message == null ? "" : message.getString();
		} catch (RuntimeException exception) {
			return "";
		}
	}

	private static synchronized void load() {
		if (loaded) {
			return;
		}

		loaded = true;

		if (!Files.exists(FILE)) {
			return;
		}

		try {
			List<String> lines = Files.readAllLines(FILE, StandardCharsets.UTF_8);
			int version = ProfitLedger.version(lines);
			ledger = ProfitLedger.read(lines, System.currentTimeMillis());

			for (String line : lines) {
				if (line != null && line.startsWith("recovered\t")) {
					recoveredFrom = line.substring(10).trim();
				}
			}

			if (version < ProfitLedger.VERSION) {
				migrationPending = true;
				migrationVersion = version;
				migrationTotal = oldTotal(lines);
				BzAssist.LOGGER.warn("Profit ledger version {} has untrusted open orders. They will be "
						+ "cleared when a world loads, after the old file is copied to profit.v{}.tsv.",
						version, version);
			} else if (recoveredFrom == null && ledger.isEmpty()) {
				// The old reset threw away the running total. The backup still has it, and the player
				// asked for that counter back, so restore it once and mark the file.
				recoverTotal();
			}
		} catch (IOException | RuntimeException exception) {
			BzAssist.LOGGER.warn("Could not read {}: {}", FILE, exception.toString());
		}
	}

	private static boolean save() {
		try {
			Files.createDirectories(FILE.getParent());
			List<String> lines = new ArrayList<>(ledger.write());

			if (recoveredFrom != null) {
				lines.add("recovered\t" + recoveredFrom);
			}

			Files.write(FILE, lines, StandardCharsets.UTF_8);
			return true;
		} catch (IOException exception) {
			BzAssist.LOGGER.warn("Could not write {}: {}", FILE, exception.toString());
			return false;
		}
	}

	/** Reads latest.log in the background, then applies matching claims on the client thread. */
	private static void startReplay(Minecraft client) {
		if (replayRunning) {
			return;
		}

		replayRunning = true;
		Thread thread = new Thread(() -> {
			try {
				List<ProfitReplay.LogClaim> claims = ProfitReplay.claims(LOG, message ->
						BzAssist.LOGGER.warn("Could not read {} for profit replay: {}", LOG, message));
				LocalDate day = ProfitReplay.day(LOG);
				Instant start = ProfitReplay.start(LOG);
				client.execute(() -> applyReplay(claims, day, start));
			} catch (RuntimeException exception) {
				replayRunning = false;
				BzAssist.LOGGER.warn("Profit replay could not start: {}", exception.toString());
			}
		}, "bzassist-profit-replay");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		thread.start();
	}

	/**
	 * Applies only claim lines that a recorded sell offer explains. A line is marked before it can
	 * match again, and a claim already seen live is skipped, so a restart or a second world join
	 * cannot count the same sale twice.
	 */
	private static synchronized void applyReplay(List<ProfitReplay.LogClaim> claims,
			LocalDate day, Instant sessionStart) {
		replayRunning = false;

		if (claims.isEmpty()) {
			BzAssist.LOGGER.info("Profit replay: no bazaar claim lines in {}", LOG);
			return;
		}

		load();

		if (migrationPending) {
			finishMigration();
		}

		loadReplayMarker();
		int recovered = 0;
		double gained = 0.0;
		boolean markerChanged = false;

		for (ProfitReplay.LogClaim entry : claims) {
			String key = key(entry.claim().name());
			String fingerprint = ProfitReplay.fingerprint(day, entry.line(), entry.raw());

			if (replayDone.contains(fingerprint)) {
				continue;
			}

			ProfitReplay.LiveClaim seen = ProfitReplay.matchingLive(replayLive, day, entry.time(), key,
					entry.claim().units(), entry.claim().coins(), LIVE_MATCH_SECONDS);

			if (seen != null) {
				replayLive.remove(seen);
				replayDone.add(fingerprint);
				markerChanged = true;
				continue;
			}

			long claimAt = ProfitReplay.claimInstant(day, entry.time(), sessionStart);
			ProfitLedger.ReplayResult result = ledger.claimRecorded(key, entry.claim().units(),
					entry.claim().coins(), claimAt);

			if (!result.applied()) {
				continue;
			}

			replayDone.add(fingerprint);
			markerChanged = true;
			recovered++;
			gained += result.gain();
		}

		boolean saved = recovered <= 0 || save();

		if (markerChanged && saved) {
			pruneReplayMarker();
			saveReplayMarker();
		}

		if (recovered > 0) {
			Chat.info("Recovered " + Coins.compact(gained) + " coins from " + recovered
					+ " bazaar claim" + (recovered == 1 ? "" : "s") + " in latest.log.");
		}

		BzAssist.LOGGER.info("Profit replay from {}: {} claim lines, {} recovered, {} coins",
				LOG, claims.size(), recovered, gained);
	}

	private static synchronized void loadReplayMarker() {
		if (replayMarkerLoaded) {
			return;
		}

		replayMarkerLoaded = true;

		if (!Files.exists(REPLAY)) {
			return;
		}

		try {
			for (String line : Files.readAllLines(REPLAY, StandardCharsets.UTF_8)) {
				String[] parts = line == null ? new String[0] : line.split("\t", -1);

				try {
					if (parts.length >= 2 && "done".equals(parts[0])) {
						replayDone.add(parts[1]);
					} else if (parts.length >= 6 && "live".equals(parts[0])) {
						double coins = Double.parseDouble(parts[5]);

						if (Double.isFinite(coins)) {
							replayLive.add(new ProfitReplay.LiveClaim(LocalDate.parse(parts[1]),
									LocalTime.parse(parts[2]), parts[3], Integer.parseInt(parts[4]),
									coins));
						}
					}
				} catch (RuntimeException ignored) {
					// One bad marker line must not hide the others.
				}
			}
		} catch (IOException exception) {
			BzAssist.LOGGER.warn("Could not read {}: {}", REPLAY, exception.toString());
		}

		pruneReplayMarker();
	}

	private static void pruneReplayMarker() {
		LocalDate cutoff = LocalDate.now().minusDays(2);
		replayLive.removeIf(claim -> claim.day().isBefore(cutoff));

		if (replayLive.size() > REPLAY_LIVE_LIMIT) {
			replayLive.subList(0, replayLive.size() - REPLAY_LIVE_LIMIT).clear();
		}

		int doneLimit = Math.max(0, REPLAY_DONE_LIMIT - replayLive.size());

		if (replayDone.size() > doneLimit) {
			Iterator<String> iterator = replayDone.iterator();
			int remove = replayDone.size() - doneLimit;

			while (iterator.hasNext() && remove > 0) {
				iterator.next();
				iterator.remove();
				remove--;
			}
		}
	}

	private static synchronized void saveReplayMarker() {
		try {
			Files.createDirectories(REPLAY.getParent());
			List<String> lines = new ArrayList<>();

			for (String done : replayDone) {
				lines.add("done\t" + done);
			}

			for (ProfitReplay.LiveClaim claim : replayLive) {
				lines.add("live\t" + claim.day() + "\t" + claim.time() + "\t"
						+ cleanReplayKey(claim.key()) + "\t" + claim.units() + "\t" + claim.coins());
			}

			Files.write(REPLAY, lines, StandardCharsets.UTF_8);
		} catch (IOException exception) {
			BzAssist.LOGGER.warn("Could not write {}: {}", REPLAY, exception.toString());
		}
	}

	private static String cleanReplayKey(String key) {
		return key.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
	}

	/**
	 * Remembers a claim that the live hook already applied. A replay of latest.log then skips that
	 * sale, including a partial claim that left units behind on the offer.
	 */
	private static synchronized void markLiveClaim(ProfitChat.Claim claim) {
		loadReplayMarker();
		ProfitReplay.LiveClaim marker = new ProfitReplay.LiveClaim(ProfitReplay.day(LOG),
				LocalTime.now(), key(claim.name()), claim.units(), claim.coins());
		replayLive.add(marker);
		pruneReplayMarker();
		appendReplayMarker(marker);
	}

	/** Appends one live marker, so a fast flip does not rewrite the whole marker file. */
	private static void appendReplayMarker(ProfitReplay.LiveClaim claim) {
		try {
			Files.createDirectories(REPLAY.getParent());
			String line = "live\t" + claim.day() + "\t" + claim.time() + "\t"
					+ cleanReplayKey(claim.key()) + "\t" + claim.units() + "\t" + claim.coins()
					+ System.lineSeparator();
			Files.writeString(REPLAY, line, StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException exception) {
			BzAssist.LOGGER.warn("Could not append {}: {}", REPLAY, exception.toString());
		}
	}

	/**
	 * Reads the total from the newest older backup and puts it back. The cost basis and pending
	 * offers were not restored: they were the part that could not be priced correctly. Only the
	 * player's running counter is kept.
	 */
	private static void recoverTotal() {
		for (int version = 4; version >= 1; version--) {
			Path backup = FILE.resolveSibling("profit.v" + version + ".tsv");

			if (!Files.exists(backup)) {
				continue;
			}

			try {
				double old = oldTotal(Files.readAllLines(backup, StandardCharsets.UTF_8));

				// Versions 1-3 can carry a fake negative total from the old market-priced model.
				// A version 4 negative total is a real loss, so it is restored as printed.
				if (old == 0.0 || (version < 4 && old < 0.0)) {
					continue;
				}

				ledger.restoreTotal(old);
				recoveredFrom = backup.getFileName().toString();
				recoveryTotal = old;
				recoveryNotice = true;
				save();
				BzAssist.LOGGER.warn("Restored the profit total {} from {}", old, backup);
				return;
			} catch (IOException | RuntimeException exception) {
				BzAssist.LOGGER.warn("Could not read the profit backup {}: {}", backup,
						exception.toString());
			}
		}
	}

	/** The {@code total} line of an older ledger file, or 0. */
	private static double oldTotal(List<String> lines) {
		for (String line : lines) {
			if (line == null || !line.startsWith("total\t")) {
				continue;
			}

			try {
				double value = Double.parseDouble(line.substring(6).trim());
				return Double.isFinite(value) ? value : 0.0;
			} catch (NumberFormatException ignored) {
				return 0.0;
			}
		}

		return 0.0;
	}

	/**
	 * Copies the untrusted older file, writes a fresh current-version ledger and queues the chat
	 * notice. If the backup fails, the reset still proceeds and the notice reports no backup.
	 */
	private static synchronized void finishMigration() {
		if (!migrationPending) {
			return;
		}

		migrationPending = false;
		recoveredFrom = "migration";
		// A negative total from versions 1-3 came from the old market-priced model. Keeping it would
		// make the new, correct claims look broken, so it starts at zero. A version 4 total came
		// from the real-cost model and can be a real loss, so it is kept as printed.
		migrationTotal = migrationVersion >= 4 ? migrationTotal : Math.max(0.0, migrationTotal);
		ledger.restoreTotal(migrationTotal);
		int oldVersion = Math.max(1, migrationVersion);
		Path backup = FILE.resolveSibling("profit.v" + oldVersion + ".tsv");

		try {
			Files.copy(FILE, backup, StandardCopyOption.REPLACE_EXISTING);
			migrationBackup = backup.getFileName().toString();
		} catch (IOException exception) {
			migrationBackup = null;
			BzAssist.LOGGER.warn("Could not back up {}: {}", FILE, exception.toString());
		}

		migrationNotice = true;

		if (migrationBackup == null) {
			BzAssist.LOGGER.warn("Profit ledger version {} is untrusted: the old cost basis and "
					+ "pending offers were reset, but the old file could not be backed up.",
					ProfitLedger.VERSION);
		} else {
			BzAssist.LOGGER.warn("Profit ledger upgraded to version {}: open buy orders and "
					+ "pending offers from the older parser were cleared. The positive total, claimed "
					+ "basis and gain history were kept. The old file is at {}.", ProfitLedger.VERSION,
					backup);
		}

		save();
	}

	/** The figures returned by a full reset. */
	public record ResetResult(double total, double pending) {
	}
}
