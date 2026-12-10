package dev.bzassist.client.bazaar;

import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.bzassist.BzAssist;

/**
 * Current lowest BIN prices and recent sales volume for a small, fixed set of auction items.
 *
 * <p>Hypixel's own auction endpoint only exposes whole pages, so finding the lowest BIN for a handful
 * of items would mean walking tens of thousands of listings. SkyCofl's public API answers one item
 * per request with its ten lowest BINs; offers are fetched sequentially, cached for five minutes,
 * and the bits shop and auction-priced forge recipes share one queue.</p>
 *
 * <p>The same API reports how many of an item sold over the last week. That is the only honest
 * demand figure available for auction-only items, which have no order book: without it a 30-second
 * forge recipe looks like it can be repeated 840 times an hour. Volume changes slowly, so it is
 * cached for thirty minutes while prices keep their five-minute refresh.</p>
 */
public final class AuctionApi {
	private static final String BASE = "https://sky.coflnet.com/api/auctions/tag/";
	private static final String SUFFIX = "/active/bin";
	private static final String ANALYSIS = "https://sky.coflnet.com/api/item/price/";
	private static final int ANALYSIS_DAYS = 7;
	private static final long TTL_MS = 5L * 60L * 1000L;
	private static final long VOLUME_TTL_MS = 30L * 60L * 1000L;
	private static final long FAILED_TTL_MS = 60L * 1000L;
	/** Two requests per tag; 400 ms keeps the shared queue under 30 requests per 10 s. */
	private static final long REQUEST_GAP_MS = 400L;
	/** Volume that has not been read yet. Zero is a real "nothing sold this week". */
	public static final double UNKNOWN_VOLUME = -1.0;

	private static final Map<String, AuctionPrice> CACHE = new ConcurrentHashMap<>();
	private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
	private static final Set<String> PENDING_VOLUME = ConcurrentHashMap.newKeySet();
	private static final AtomicBoolean REFRESHING = new AtomicBoolean();
	private static volatile String lastError = "";

	/**
	 * @param salesPerDay units sold per day over the last week, or {@link #UNKNOWN_VOLUME}
	 * @param volumeAt    when the volume lookup finished; zero when it has never run
	 */
	public record AuctionPrice(double lowestBin, int listings, double salesPerDay, long fetchedAt,
			long volumeAt) {
		public boolean fresh(long now) {
			// Failed and empty lookups retry quickly; real prices stay cached for five minutes.
			return now - fetchedAt < (lowestBin <= 0.0 ? FAILED_TTL_MS : TTL_MS);
		}

		/** True when the volume lookup succeeded, so {@link #salesPerDay()} is a real figure. */
		public boolean volumeKnown() {
			return volumeAt > 0L && salesPerDay >= 0.0;
		}

		public boolean volumeFresh(long now) {
			return volumeAt > 0L && now - volumeAt < VOLUME_TTL_MS;
		}
	}

	private AuctionApi() {
	}

	public static Map<String, AuctionPrice> prices() {
		return Map.copyOf(CACHE);
	}

	public static String lastError() {
		return lastError;
	}

	public static boolean allFresh(Collection<String> tags) {
		long now = System.currentTimeMillis();

		for (String tag : tags) {
			AuctionPrice price = CACHE.get(tag);

			if (price == null || !price.fresh(now)) {
				return false;
			}
		}

		return true;
	}

	/** True when every tag has a volume figure, successful or already attempted. */
	public static boolean allVolumeFresh(Collection<String> tags) {
		long now = System.currentTimeMillis();

		for (String tag : tags) {
			AuctionPrice price = CACHE.get(tag);

			if (price == null || !price.volumeFresh(now)) {
				return false;
			}
		}

		return true;
	}

	/** Queues stale tags and fetches their lowest BINs sequentially on the bazaar worker thread. */
	public static void refresh(Collection<String> tags) {
		long now = System.currentTimeMillis();

		for (String tag : tags) {
			if (tag == null || tag.isBlank()) {
				continue;
			}

			AuctionPrice price = CACHE.get(tag);

			if (price == null || !price.fresh(now)) {
				PENDING.add(tag);
			}
		}

		pump();
	}

	/** Queues stale tags and fetches their weekly sales volume on the same worker thread. */
	public static void refreshVolume(Collection<String> tags) {
		long now = System.currentTimeMillis();

		for (String tag : tags) {
			if (tag == null || tag.isBlank()) {
				continue;
			}

			AuctionPrice price = CACHE.get(tag);

			if (price == null || !price.volumeFresh(now)) {
				PENDING_VOLUME.add(tag);
			}
		}

		pump();
	}

	private static void pump() {
		if (!REFRESHING.compareAndSet(false, true)) {
			return;
		}

		BazaarApi.executor().execute(() -> {
			try {
				lastError = "";

				while (true) {
					String priceTag = nextPending(PENDING);

					if (priceTag != null) {
						AuctionPrice cached = CACHE.get(priceTag);

						if (cached == null || !cached.fresh(System.currentTimeMillis())) {
							fetchPrice(priceTag);
							waitBetweenRequests();
						}

						continue;
					}

					String volumeTag = nextPending(PENDING_VOLUME);

					if (volumeTag == null) {
						break;
					}

					AuctionPrice cached = CACHE.get(volumeTag);

					if (cached == null || !cached.volumeFresh(System.currentTimeMillis())) {
						fetchVolume(volumeTag);
						waitBetweenRequests();
					}
				}
			} finally {
				REFRESHING.set(false);

				// A caller may have queued a tag after the worker saw an empty queue.
				if (!Thread.currentThread().isInterrupted()
						&& (!PENDING.isEmpty() || !PENDING_VOLUME.isEmpty())) {
					pump();
				}
			}
		});
	}

	private static void waitBetweenRequests() {
		try {
			Thread.sleep(REQUEST_GAP_MS);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	private static String nextPending(Set<String> pending) {
		Iterator<String> iterator = pending.iterator();

		if (!iterator.hasNext()) {
			return null;
		}

		String tag = iterator.next();
		iterator.remove();
		return tag;
	}

	private static void fetchPrice(String tag) {
		try {
			String json = BazaarApi.get(BASE + tag + SUFFIX);
			AuctionPrice price = parse(tag, json);
			putPrice(tag, price.lowestBin(), price.listings());
		} catch (Exception exception) {
			lastError = tag + ": " + exception.getClass().getSimpleName();
			putPrice(tag, 0.0, 0);
			BzAssist.LOGGER.warn("Lowest BIN fetch failed for {}: {}", tag, exception.toString());
		}
	}

	private static void fetchVolume(String tag) {
		try {
			String json = BazaarApi.get(ANALYSIS + tag + "/analysis?days=" + ANALYSIS_DAYS);
			putVolume(tag, parseSalesPerDay(json));
		} catch (Exception exception) {
			lastError = tag + ": " + exception.getClass().getSimpleName();
			// Keep the failure fresh for one volume window instead of retrying every queue pass.
			putVolume(tag, UNKNOWN_VOLUME);
			BzAssist.LOGGER.warn("Sales volume fetch failed for {}: {}", tag, exception.toString());
		}
	}

	private static void putPrice(String tag, double lowestBin, int listings) {
		long now = System.currentTimeMillis();
		CACHE.compute(tag, (key, old) -> new AuctionPrice(lowestBin, listings,
				old == null ? UNKNOWN_VOLUME : old.salesPerDay(), now,
				old == null ? 0L : old.volumeAt()));
	}

	private static void putVolume(String tag, double salesPerDay) {
		long now = System.currentTimeMillis();
		CACHE.compute(tag, (key, old) -> new AuctionPrice(old == null ? 0.0 : old.lowestBin(),
				old == null ? 0 : old.listings(), salesPerDay, old == null ? 0L : old.fetchedAt(),
				now));
	}

	private static AuctionPrice parse(String tag, String json) {
		JsonElement root = JsonParser.parseString(json);

		if (!root.isJsonArray()) {
			return new AuctionPrice(0.0, 0, UNKNOWN_VOLUME, System.currentTimeMillis(), 0L);
		}

		JsonArray array = root.getAsJsonArray();
		double lowest = Double.MAX_VALUE;
		int listings = 0;

		for (JsonElement element : array) {
			if (!element.isJsonObject()) {
				continue;
			}

			JsonObject auction = element.getAsJsonObject();

			if (auction.has("bin") && !auction.get("bin").getAsBoolean()) {
				continue;
			}

			double price = auction.has("startingBid") ? auction.get("startingBid").getAsDouble() : 0.0;

			if (price > 0.0) {
				lowest = Math.min(lowest, price);
				listings++;
			}
		}

		return new AuctionPrice(listings == 0 ? 0.0 : lowest, listings, UNKNOWN_VOLUME,
				System.currentTimeMillis(), 0L);
	}

	private static double parseSalesPerDay(String json) {
		JsonElement root = JsonParser.parseString(json);

		if (!root.isJsonObject()) {
			return UNKNOWN_VOLUME;
		}

		JsonObject analysis = root.getAsJsonObject();

		if (analysis.has("salesPerDay") && !analysis.get("salesPerDay").isJsonNull()) {
			double perDay = analysis.get("salesPerDay").getAsDouble();
			return Double.isFinite(perDay) ? Math.max(0.0, perDay) : UNKNOWN_VOLUME;
		}

		if (analysis.has("totalSales") && !analysis.get("totalSales").isJsonNull()) {
			double total = analysis.get("totalSales").getAsDouble();
			return Double.isFinite(total) ? Math.max(0.0, total / ANALYSIS_DAYS) : UNKNOWN_VOLUME;
		}

		return UNKNOWN_VOLUME;
	}
}
