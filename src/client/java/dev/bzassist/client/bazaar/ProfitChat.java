package dev.bzassist.client.bazaar;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The bazaar confirmation lines, as typed events. Kept free of Minecraft and Fabric classes so the
 * exact wording can be replayed in a headless check.
 *
 * <p>Confirmed against the live game:</p>
 *
 * <pre>
 * [Bazaar] Buy Order Setup! 64x Magical Mushroom Soup for 2,937.6 coins.
 * [Bazaar] Sell Offer Setup! 64x Cobblestone for 113.8 coins.
 * [Bazaar] Your Buy Order for 30,000x Enchanted Snow Block was filled! [Go To Orders]
 * [Bazaar] Bought 1x Small Storage for 3,999.5 coins!
 * [Bazaar] Sold 1x Coal for 4.2 coins!
 * [Bazaar] Claimed 113.8 coins from selling 64x Cobblestone at 1.8 each!
 * [Bazaar] Claimed 46x Enchanted Sponge worth 748,563 coins bought for 16,273 each!
 * [Bazaar] Claimed 6x Null Atom worth 123,456 coins bought for 120,000 coins.
 * [Bazaar] Cancelled! Refunded 89x Null Atom from cancelling Sell Offer!
 * [Bazaar] Cancelled! Refunded 27,318,270 coins from cancelling Buy Order!
 * </pre>
 *
 * <p>Live lines can carry a clickable {@code [Go To Orders]} suffix and a repeated-message counter
 * such as {@code (×3)}. Both are removed before matching. An item claim can price its units with
 * {@code bought for 16,273 each} or with one total {@code bought for 120,000 coins}; the first is
 * multiplied by the unit count. A cancelled buy order refunds coins, not items, so it is a separate
 * event that the ledger uses to close the matching open order.</p>
 *
 * <p>A sell offer's setup figure is what the player earns after tax (the confirm screen's
 * {@code You earn}), and the claim figure is the same after-tax amount. The ledger never applies tax
 * a second time.</p>
 */
public final class ProfitChat {
	/** One parsed confirmation line. */
	public sealed interface Event permits BuyOrder, SellOffer, BuyFilled, InstantBuy, InstantSell, Claim,
			ItemsClaimed, Cancel, BuyRefund {
	}

	/** A buy order was accepted: units, name and total coins escrowed. Nothing has been bought. */
	public record BuyOrder(int units, String name, double coins) implements Event {
	}

	/** A sell offer was accepted: units, name and total after-tax proceeds when it sells. */
	public record SellOffer(int units, String name, double net) implements Event {
	}

	/**
	 * A buy order filled. The units are ready to claim or to flip into a sell offer. Only the
	 * confirmed full-fill wording is parsed; a partial-fill line is ignored until its exact
	 * quantity is confirmed.
	 */
	public record BuyFilled(int units, String name) implements Event {
	}

	/** Items bought instantly: units, name and the total coins paid. */
	public record InstantBuy(int units, String name, double coins) implements Event {
	}

	/** Items sold instantly: units, name and the after-tax coins received. */
	public record InstantSell(int units, String name, double coins) implements Event {
	}

	/** Coins were claimed from a completed sale: units, name and after-tax coins. */
	public record Claim(int units, String name, double coins) implements Event {
	}

	/** Items were claimed out of a buy order. {@code paid} is the exact cost, or 0 if not printed. */
	public record ItemsClaimed(int units, String name, double paid) implements Event {
	}

	/** An order was cancelled. {@code sellSide} is null when the line does not name the side. */
	public record Cancel(Boolean sellSide, int units, String name) implements Event {
	}

	/** A buy order was cancelled and its unspent escrow coins were refunded. */
	public record BuyRefund(double coins) implements Event {
	}

	private static final Pattern ORDER_SETUP = Pattern.compile(
			"(?i)\\[bazaar]\\s+(buy order|sell offer)\\s+setup!\\s+([\\d,]+)\\s*x\\s+(.+?)\\s+for\\s+"
					+ "([\\d,]+(?:\\.\\d+)?)\\s*coins?\\.?\\s*$");
	// Only the confirmed full-fill wording. A "partially filled" line is left unparsed until its
	// exact quantity is confirmed, so it cannot mark a whole order as bought.
	private static final Pattern BUY_FILLED = Pattern.compile(
			"(?i)\\[bazaar]\\s+your\\s+buy\\s+order\\s+for\\s+([\\d,]+)\\s*x\\s+(.+?)\\s+"
					+ "(?:was|has\\s+been)\\s+filled[.!]?\\s*$");
	// Instant buy and instant sell, confirmed against live logs. "Sold" can have two spaces.
	private static final Pattern INSTANT = Pattern.compile(
			"(?i)\\[bazaar]\\s+(bought|sold)\\s+([\\d,]+)\\s*x\\s+(.+?)\\s+for\\s+"
					+ "([\\d,]+(?:\\.\\d+)?)\\s*coins?[!.]?\\s*$");
	private static final Pattern CLAIM = Pattern.compile(
			"(?i)\\[bazaar]\\s+claimed\\s+([\\d,]+(?:\\.\\d+)?)\\s*coins?\\s+from\\s+selling\\s+"
					+ "([\\d,]+)\\s*x\\s+(.+?)"
					+ "(?:\\s+at\\s+([\\d,]+(?:\\.\\d+)?)(?:\\s*coins?)?(?:\\s*each)?)?[.!]?\\s*$");
	private static final Pattern ITEMS_CLAIMED = Pattern.compile(
			"(?i)\\[bazaar]\\s+claimed\\s+([\\d,]+)\\s*x\\s+(.+?)"
					+ "(?:\\s*,?\\s+worth\\s+([\\d,]+(?:\\.\\d+)?)\\s*(?:coins?)?)?"
					+ "(?:\\s*,?\\s+bought\\s+for\\s+([\\d,]+(?:\\.\\d+)?)\\s*(each|coins?)?)?[.!]?\\s*$");
	private static final Pattern CANCELLED = Pattern.compile(
			"(?i)\\[bazaar]\\s+(?:you\\s+)?(?:order\\s+)?cancell?ed[!.]?\\s*(?:refunded\\s+)?"
					+ "([\\d,]+)\\s*x\\s+(.+?)(?:\\s+from\\s+cancell?ing\\s+(sell\\s+offer|buy\\s+order))?[.!]?\\s*$");
	private static final Pattern BUY_REFUND = Pattern.compile(
			"(?i)\\[bazaar]\\s+(?:you\\s+)?(?:order\\s+)?cancell?ed[!.]?\\s*(?:refunded\\s+)?"
					+ "([\\d,]+(?:\\.\\d+)?)\\s*coins?\\s+from\\s+cancell?ing\\s+buy\\s+order[.!]?\\s*$");

	private ProfitChat() {
	}

	/** Parses one system chat line, or returns null when it is not a bazaar confirmation. */
	public static Event parse(String line) {
		String text = normalize(line == null ? "" : ItemNames.strip(line));

		if (text.isEmpty()) {
			return null;
		}

		Matcher order = ORDER_SETUP.matcher(text);

		if (order.find()) {
			boolean sellSide = order.group(1).toLowerCase(Locale.ROOT).startsWith("sell");
			int units = whole(order.group(2));
			String name = order.group(3).trim();
			double coins = Coins.parse(order.group(4));

			if (units <= 0 || name.isEmpty() || coins <= 0.0) {
				return null;
			}

			return sellSide ? new SellOffer(units, name, coins) : new BuyOrder(units, name, coins);
		}

		Matcher filled = BUY_FILLED.matcher(text);

		if (filled.find()) {
			int units = whole(filled.group(1));
			String name = filled.group(2).trim();

			if (units <= 0 || name.isEmpty()) {
				return null;
			}

			return new BuyFilled(units, name);
		}

		Matcher instant = INSTANT.matcher(text);

		if (instant.find()) {
			int units = whole(instant.group(2));
			String name = instant.group(3).trim();
			double coins = Coins.parse(instant.group(4));

			if (units <= 0 || name.isEmpty() || coins <= 0.0) {
				return null;
			}

			return instant.group(1).equalsIgnoreCase("bought")
					? new InstantBuy(units, name, coins)
					: new InstantSell(units, name, coins);
		}

		Matcher claim = CLAIM.matcher(text);

		if (claim.find()) {
			double coins = Coins.parse(claim.group(1));
			int units = whole(claim.group(2));
			String name = claim.group(3).trim();

			if (coins <= 0.0 || units <= 0 || name.isEmpty()) {
				return null;
			}

			return new Claim(units, name, coins);
		}

		Matcher items = ITEMS_CLAIMED.matcher(text);

		if (items.find()) {
			int units = whole(items.group(1));
			String name = items.group(2).trim();

			if (units <= 0 || name.isEmpty() || isCoinLine(name)) {
				return null;
			}

			double amount = items.group(4) == null ? 0.0 : Coins.parse(items.group(4));
			boolean each = items.group(5) != null
					&& items.group(5).toLowerCase(Locale.ROOT).startsWith("each");
			double paid = each ? amount * units : amount;
			return new ItemsClaimed(units, name, Math.max(0.0, paid));
		}

		Matcher refund = BUY_REFUND.matcher(text);

		if (refund.find()) {
			double coins = Coins.parse(refund.group(1));
			return coins <= 0.0 ? null : new BuyRefund(coins);
		}

		Matcher cancelled = CANCELLED.matcher(text);

		if (cancelled.find()) {
			int units = whole(cancelled.group(1));
			String name = refundName(cancelled.group(2));
			String side = cancelled.group(3);

			if (units <= 0 || name.isEmpty()) {
				return null;
			}

			Boolean sellSide = side == null ? null
					: side.toLowerCase(Locale.ROOT).startsWith("sell");
			return new Cancel(sellSide, units, name);
		}

		return null;
	}

	/**
	 * Removes the clickable {@code [Go To Orders]} suffix and a repeated-message counter such as
	 * {@code (×3)}. The live chat event and the log copy do not always agree on these suffixes, so
	 * both are dropped before any pattern sees the line.
	 */
	private static String normalize(String raw) {
		String text = raw.trim();

		if (!text.toLowerCase(Locale.ROOT).contains("[bazaar]")) {
			return text;
		}

		String previous;

		do {
			previous = text;
			text = text.replaceFirst("(?i)\\s*[\\[(][x×]\\d+[\\])]\\s*$", "");
			text = text.replaceFirst("(?i)\\s*\\[go\\s+to\\s+orders]\\s*$", "");
		} while (!text.equals(previous));

		return text.trim();
	}

	/** A refund line may end with "to your stash"; that is not part of the item name. */
	private static String refundName(String text) {
		return text.replaceAll("(?i)\\s+(?:to|into)\\s+your\\s+(?:inventory|stash).*$", "").trim();
	}

	/** Guards the item-claim pattern against the coins-from-selling wording. */
	private static boolean isCoinLine(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		return lower.contains(" coins") || lower.startsWith("coins");
	}

	private static int whole(String text) {
		try {
			return Integer.parseInt(text.replace(",", "").trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
