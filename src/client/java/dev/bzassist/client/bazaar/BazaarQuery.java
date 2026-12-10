package dev.bzassist.client.bazaar;

import dev.bzassist.client.chat.Chat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Runs a bazaar-only report once the snapshot is fresh, fetching first when it is stale or empty.
 *
 * <p>The forge command has its own wait because it also needs auction prices. NPC and craft flips
 * only need the bazaar book, so they share this smaller gate: answer immediately from a recent
 * snapshot, otherwise fetch once and answer as soon as the new {@code lastUpdated} arrives, with a
 * short grace period for a poll that lands on an unchanged timestamp.</p>
 */
public final class BazaarQuery {
	private static final long FRESH_MS = 10_000L;
	private static final long WAIT_MS = 15_000L;
	private static final long GRACE_MS = 1_500L;

	private static boolean registered;
	private static boolean pending;
	private static long requestedAt;
	private static long deadline;
	private static Runnable action;

	private BazaarQuery() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
	}

	/** Prints from a recent snapshot, or fetches and prints when the feed catches up. */
	public static void run(Runnable next) {
		if (next == null) {
			return;
		}

		BazaarSnapshot snapshot = BazaarApi.snapshot();
		long now = System.currentTimeMillis();

		if (!snapshot.isEmpty() && now - snapshot.fetchedAt() < FRESH_MS) {
			next.run();
			return;
		}

		action = next;
		pending = true;
		requestedAt = now;
		deadline = now + WAIT_MS;
		BazaarApi.refreshNow();
		Chat.info("Fetching bazaar prices...");
	}

	private static void tick() {
		if (!pending) {
			return;
		}

		BazaarSnapshot snapshot = BazaarApi.snapshot();
		long now = System.currentTimeMillis();

		if (!snapshot.isEmpty()
				&& (snapshot.fetchedAt() >= requestedAt || now - requestedAt > GRACE_MS)) {
			runAction();
		} else if (now > deadline) {
			if (snapshot.isEmpty()) {
				pending = false;
				action = null;
				String error = BazaarApi.lastError();
				Chat.error("Bazaar prices did not load" + (error.isEmpty() ? "." : ": " + error));
				Chat.hint("Open the Bazaar once, then try again.");
			} else {
				runAction();
			}
		}
	}

	private static void runAction() {
		pending = false;
		Runnable next = action;
		action = null;

		if (next != null) {
			next.run();
		}
	}
}
