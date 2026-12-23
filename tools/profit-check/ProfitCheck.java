/**
 * Headless checks for the bazaar profit ledger and the chat parser. No game or GPU needed.
 *
 * <pre>
 * ./gradlew build --console=plain
 * JAVA_HOME=".../jdk-25" CP="build/classes/java/client;build/classes/java/main;build/resources/main;build/forge-check/gson.jar"
 * "$JAVA_HOME/bin/javac" -cp "$CP" -d build/profit-check tools/profit-check/ProfitCheck.java
 * "$JAVA_HOME/bin/java" -cp "build/profit-check;$CP" ProfitCheck
 * </pre>
 */
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import dev.bzassist.client.bazaar.ProfitChat;
import dev.bzassist.client.bazaar.ProfitLedger;
import dev.bzassist.client.bazaar.ProfitReplay;

public final class ProfitCheck {
	private static final long T = 1_700_000_000_000L;
	private static final long SECOND = 1_000L;
	private static final long DAY = 24L * 60L * 60L * SECOND;
	private static int checks;

	public static void main(String[] args) {
		parser();
		completeFlip();
		fillPricesOfferWithoutItemClaim();
		unfilledOrderIsNotCost();
		cancelledBuyIsNotCost();
		coinRefundClearsBuyOrder();
		mixedPriceUsesOldestStockFirst();
		unclaimedFillDoesNotRaiseOldStockCost();
		oneExpensiveUnitDoesNotPriceTheWholeOffer();
		unknownStockIsNeverAFakeLoss();
		knownLossStillCounts();
		claimWithoutOfferUsesStock();
		instantSellUsesStock();
		claimWithoutAnyCostIsZero();
		partialClaim();
		cancelledOfferReturnsStock();
		combinedClaimUsesBothOffers();
		claimPicksExactUnits();
		nearMissUsesClosestOffer();
		duplicateClaimIsIgnored();
		fractionalClaim();
		repeatedProfitableFlipsStayPositive();
		unknownCostNeverDragsTheTotalDown();
		persistenceRoundTrip();
		versionThreeIsReset();
		versionFourDropsBrokenOrders();
		versionFourKeepsPurchasedStock();
		ordersExpire();
		filledOrderOutlivesTheSetup();
		fillPicksHighestBid();
		fillPicksExactUnits();
		sellOfferPrefersClaimedStock();
		ordinaryBuyOrderFlipEndToEnd();
		printedClaimRounding();
		replayClaimNeedsPendingOffer();
		replayUnpricedOfferIsNotApplied();
		replayClaimUsesItsTime();
		replayLogClaims();
		replayMarkerMatchesLiveClaim();
		System.out.println("ProfitCheck OK (" + checks + " checks)");
	}

	private static void parser() {
		Object order = ProfitChat.parse(
				"[Bazaar] Buy Order Setup! 64x Magical Mushroom Soup for 2,937.6 coins.");
		check(order instanceof ProfitChat.BuyOrder buy && buy.units() == 64
				&& buy.name().equals("Magical Mushroom Soup"), "buy order setup: " + order);
		near(((ProfitChat.BuyOrder) order).coins(), 2937.6, "buy order coins");

		Object sell = ProfitChat.parse(
				"[Bazaar] Sell Offer Setup! 64x Cobblestone for 113.8 coins.");
		check(sell instanceof ProfitChat.SellOffer offer && offer.units() == 64
				&& offer.name().equals("Cobblestone"), "sell offer setup: " + sell);
		near(((ProfitChat.SellOffer) sell).net(), 113.8, "sell offer net");

		Object filled = ProfitChat.parse(
				"[Bazaar] Your Buy Order for 30,000x Enchanted Snow Block was filled!");
		check(filled instanceof ProfitChat.BuyFilled buy && buy.units() == 30_000
				&& buy.name().equals("Enchanted Snow Block"), "buy filled: " + filled);

		Object filledLong = ProfitChat.parse(
				"[Bazaar] Your Buy Order for 6x Null Atom has been filled.");
		check(filledLong instanceof ProfitChat.BuyFilled bought && bought.units() == 6,
				"buy filled wording: " + filledLong);

		// Exact wording from the user's latest.log: colour codes and a clickable suffix.
		Object liveFilled = ProfitChat.parse(
				"§6[Bazaar] §eYour §aBuy Order §efor §a18§7x §6Glistening Scale §ewas filled! [Go To Orders]");
		check(liveFilled instanceof ProfitChat.BuyFilled liveBuy && liveBuy.units() == 18
				&& liveBuy.name().equals("Glistening Scale"),
				"live buy fill with [Go To Orders]: " + liveFilled);

		check(ProfitChat.parse(
				"[Bazaar] Your Buy Order for 64x Cobblestone was partially filled!") == null,
				"unconfirmed partial fill is ignored");

		Object claim = ProfitChat.parse(
				"[Bazaar] Claimed 113.8 coins from selling 64x Cobblestone at 1.8 each!");
		check(claim instanceof ProfitChat.Claim claimed && claimed.units() == 64
				&& claimed.name().equals("Cobblestone"), "claim: " + claim);
		near(((ProfitChat.Claim) claim).coins(), 113.8, "claim coins");

		Object items = ProfitChat.parse(
				"[Bazaar] Claimed 6x Null Atom worth 123,456 coins bought for 120,000 coins.");
		check(items instanceof ProfitChat.ItemsClaimed claimed && claimed.units() == 6
				&& claimed.name().equals("Null Atom"), "items claimed: " + items);
		near(((ProfitChat.ItemsClaimed) items).paid(), 120_000, "items claimed cost");

		Object itemsNoCost = ProfitChat.parse("[Bazaar] Claimed 6x Null Atom.");
		check(itemsNoCost instanceof ProfitChat.ItemsClaimed claimed && claimed.paid() == 0.0,
				"items claimed without a cost: " + itemsNoCost);

		Object itemsComma = ProfitChat.parse(
				"[Bazaar] Claimed 64x Cobblestone worth 115.2 coins, bought for 64 coins.");
		check(itemsComma instanceof ProfitChat.ItemsClaimed claimed && claimed.units() == 64,
				"items claimed with a comma: " + itemsComma);
		near(((ProfitChat.ItemsClaimed) itemsComma).paid(), 64, "comma item claim cost");

		// Exact wording from the user's latest.log: the cost is printed per unit, not in total.
		Object liveItems = ProfitChat.parse(
				"[Bazaar] Claimed 46x Enchanted Sponge worth 748,563 coins bought for 16,273 each!");
		check(liveItems instanceof ProfitChat.ItemsClaimed liveClaimed && liveClaimed.units() == 46
				&& liveClaimed.name().equals("Enchanted Sponge"),
				"live item claim with an each price: " + liveItems);
		near(((ProfitChat.ItemsClaimed) liveItems).paid(), 748_558, "live item claim total cost");

		Object cancelled = ProfitChat.parse(
				"[Bazaar] Cancelled! Refunded 89x Null Atom from cancelling Sell Offer!");
		check(cancelled instanceof ProfitChat.Cancel cancel && cancel.units() == 89
				&& Boolean.TRUE.equals(cancel.sellSide())
				&& cancel.name().equals("Null Atom"), "sell cancel: " + cancelled);

		Object buyCancelled = ProfitChat.parse(
				"[Bazaar] Cancelled! Refunded 89x Null Atom from cancelling Buy Order!");
		check(buyCancelled instanceof ProfitChat.Cancel cancel && Boolean.FALSE.equals(cancel.sellSide()),
				"buy cancel: " + buyCancelled);

		// A cancelled buy order returns coins, not items. The old parser rejected this line.
		Object buyRefund = ProfitChat.parse(
				"[Bazaar] Cancelled! Refunded 27,318,270 coins from cancelling Buy Order!");
		check(buyRefund instanceof ProfitChat.BuyRefund refunded
				&& Math.abs(refunded.coins() - 27_318_270) < 0.01,
				"buy cancel coin refund: " + buyRefund);
		check(ProfitChat.parse(
				"[Bazaar] Apparently, this order is already cancelled! Weird!") == null,
				"already-cancelled notice is ignored");

		Object stash = ProfitChat.parse(
				"[Bazaar] Cancelled! Refunded 12x Enchanted Bone to your stash.");
		check(stash instanceof ProfitChat.Cancel cancel && cancel.name().equals("Enchanted Bone")
				&& cancel.sellSide() == null, "stash cancel: " + stash);

		Object bought = ProfitChat.parse("[Bazaar] Bought 1x Small Storage for 3,999.5 coins!");
		check(bought instanceof ProfitChat.InstantBuy instantBuy && instantBuy.units() == 1
				&& instantBuy.name().equals("Small Storage"), "instant buy: " + bought);
		near(((ProfitChat.InstantBuy) bought).coins(), 3_999.5, "instant buy coins");

		Object sold = ProfitChat.parse("[Bazaar] Sold  1x Coal for 4.2 coins!");
		check(sold instanceof ProfitChat.InstantSell instantSell && instantSell.units() == 1
				&& instantSell.name().equals("Coal"), "instant sell: " + sold);
		near(((ProfitChat.InstantSell) sold).coins(), 4.2, "instant sell coins");

		check(ProfitChat.parse("[Bazaar] Claimed 113.8 coins from selling 64x Cobblestone")
				instanceof ProfitChat.Claim, "claim without the at-price suffix");
		Object perUnit = ProfitChat.parse(
				"[Bazaar] Claimed 64 coins from selling 64x Cobblestone at 1.0.");
		check(perUnit instanceof ProfitChat.Claim claimAt && claimAt.name().equals("Cobblestone"),
				"claim with a per-unit price but no each: " + perUnit);
		// The log copy can keep the chat counter that a live component does not have.
		Object repeated = ProfitChat.parse(
				"[02:44:03] [Render thread/INFO]: [CHAT] [Bazaar] Claimed 2,165,360 coins from selling 3x Figstone at 729,999 each! (×2)");
		check(repeated instanceof ProfitChat.Claim repeatedClaim && repeatedClaim.units() == 3
				&& repeatedClaim.name().equals("Figstone"), "repeated claim line: " + repeated);
		Object repeatedCancel = ProfitChat.parse(
				"[02:44:04] [Render thread/INFO]: [CHAT] [Bazaar] Cancelled! Refunded 11x Glistening Scale from cancelling Sell Offer! (×3)");
		check(repeatedCancel instanceof ProfitChat.Cancel repeatedSell
				&& Boolean.TRUE.equals(repeatedSell.sellSide()) && repeatedSell.units() == 11,
				"repeated sell cancel line: " + repeatedCancel);
		check(ProfitChat.parse("You joined SkyBlock!") == null, "unrelated line");
		check(ProfitChat.parse("[Bazaar] Claimed 6x Null Atom worth 1 coins bought for 2 coins.")
				instanceof ProfitChat.ItemsClaimed, "comma-free item claim");
	}

	private static void completeFlip() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("cobble", 64, 64, T);
		check(ledger.basisUnits("cobble") == 0, "placing an order is not a purchase");
		check(ledger.openBuyUnits("cobble") == 64, "open buy tracked");

		ledger.buyFilled("cobble", 64, T + SECOND);
		check(ledger.basisUnits("cobble") == 0, "a fill alone is not claimed stock");
		check(ledger.openBuyUnits("cobble") == 64, "filled order stays available");

		ledger.itemsClaimed("cobble", 64, 64, T + 2 * SECOND);
		check(ledger.basisUnits("cobble") == 64, "claimed stock is basis");
		near(ledger.basisCost("cobble"), 64, "claimed cost");
		check(ledger.openBuyUnits("cobble") == 0, "claim consumes the open order");

		ledger.sellOfferPlaced("cobble", 64, 128, T + 3 * SECOND);
		check(ledger.basisUnits("cobble") == 0, "offer reserves the cost");
		near(ledger.pending(), 64, "pending profit");
		check(ledger.pendingUnits("cobble") == 64, "pending units");

		double gain = ledger.claim("cobble", 64, 128, T + 4 * SECOND);
		near(gain, 64, "realized gain");
		near(ledger.total(), 64, "total");
		near(ledger.pending(), 0, "pending cleared");
		check(ledger.basisUnits("cobble") == 0, "sold stock leaves basis");
	}

	private static void fillPricesOfferWithoutItemClaim() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("cobble", 64, 64, T);
		ledger.buyFilled("cobble", 64, T + SECOND);
		ledger.sellOfferPlaced("cobble", 64, 128, T + 2 * SECOND);
		near(ledger.pending(), 64, "a filled order prices the offer even without an item claim");
		near(ledger.claim("cobble", 64, 128, T + 3 * SECOND), 64, "the sale realizes");
		near(ledger.total(), 64, "total");
	}

	private static void unfilledOrderIsNotCost() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("cobble", 64, 64, T);
		ledger.sellOfferPlaced("cobble", 64, 128, T + SECOND);
		near(ledger.pending(), 0, "an unfilled order is not a purchase");
		near(ledger.claim("cobble", 64, 128, T + 2 * SECOND), 0,
				"an unknown cost is not turned into a loss");
		near(ledger.total(), 0, "no fake loss");
		check(ledger.openBuyUnits("cobble") == 64, "the order is still open");
	}

	private static void cancelledBuyIsNotCost() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("cobble", 64, 64, T);
		ledger.buyCancelled("cobble", 64, T + SECOND);
		check(ledger.openBuyUnits("cobble") == 0, "cancel removes the open order");
		ledger.sellOfferPlaced("cobble", 64, 128, T + 2 * SECOND);
		near(ledger.pending(), 0, "a cancelled buy cannot price a sale");
		near(ledger.claim("cobble", 64, 128, T + 3 * SECOND), 0, "and cannot create a loss");
	}

	private static void coinRefundClearsBuyOrder() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("figstone", 42, 27_318_278, T);
		ledger.buyPlaced("glistening scale", 10, 7_000_116, T + SECOND);
		check(ledger.buyRefunded(27_318_270, T + 2 * SECOND),
				"a coin refund closes the order with that escrow");
		check(ledger.openBuyUnits("figstone") == 0, "the refunded order is gone");
		check(ledger.openBuyUnits("glistening scale") == 10, "the other order stays open");
		ledger.sellOfferPlaced("figstone", 42, 28_000_000, T + 3 * SECOND);
		near(ledger.pending(), 0, "the refunded order cannot price a sale");

		ProfitLedger partial = new ProfitLedger();
		partial.buyPlaced("plasma", 10, 1_000, T);
		partial.buyFilled("plasma", 4, T + SECOND);
		check(partial.buyRefunded(600, T + 2 * SECOND),
				"a partial fill leaves a remainder that its refund closes");
		check(partial.openBuyUnits("plasma") == 4, "only the filled part remains");

		ProfitLedger filled = new ProfitLedger();
		filled.buyPlaced("plasma", 8, 800, T);
		filled.buyFilled("plasma", 8, T + SECOND);
		check(!filled.buyRefunded(800, T + 2 * SECOND), "a filled order cannot be cancelled");
		check(filled.openBuyUnits("plasma") == 8, "the filled stock is untouched");
	}

	private static void mixedPriceUsesOldestStockFirst() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.instantBought("x", 64, 64_000, T);
		ledger.instantBought("x", 64, 640_000, T + SECOND);
		ledger.sellOfferPlaced("x", 64, 128_000, T + 2 * SECOND);
		near(ledger.pending(), 64_000, "the oldest cheap lot is sold first");
		near(ledger.claim("x", 64, 128_000, T + 3 * SECOND), 64_000, "the cheap lot realizes");
		check(ledger.basisUnits("x") == 64, "the expensive lot remains");
		near(ledger.basisCost("x"), 640_000, "at its own cost");

		ProfitLedger read = ProfitLedger.read(ledger.write(), T + 4 * SECOND);
		check(read.basisUnits("x") == 64, "lot units round trip");
		near(read.basisCost("x"), 640_000, "lot cost round trip");
	}

	private static void unclaimedFillDoesNotRaiseOldStockCost() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("y", 64, 64_000, T);
		ledger.itemsClaimed("y", 64, 64_000, T + SECOND);
		ledger.buyPlaced("y", 64, 640_000, T + 2 * SECOND);
		ledger.buyFilled("y", 64, T + 3 * SECOND);
		ledger.sellOfferPlaced("y", 64, 128_000, T + 4 * SECOND);
		near(ledger.pending(), 64_000, "claimed old stock is sold, not the new fill");
		check(ledger.basisUnits("y") == 0, "old stock consumed");
		check(ledger.openBuyUnits("y") == 64, "the unclaimed fill remains");
		near(ledger.claim("y", 64, 128_000, T + 5 * SECOND), 64_000, "the old stock's real profit");
	}

	private static void oneExpensiveUnitDoesNotPriceTheWholeOffer() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.instantBought("z", 1, 1_000_000, T);
		ledger.sellOfferPlaced("z", 64, 640_000, T + SECOND);
		near(ledger.pending(), -990_000, "only the one recorded unit is priced");
		near(ledger.claim("z", 64, 640_000, T + 2 * SECOND), -990_000,
				"the other 63 units add no fake cost");
		check(ledger.basisUnits("z") == 0, "the expensive unit was sold");
	}

	private static void unknownStockIsNeverAFakeLoss() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.sellOfferPlaced("unknown", 10, 100, T);
		near(ledger.pending(), 0, "an unpriced offer adds no pending profit");
		near(ledger.claim("unknown", 10, 100, T + SECOND), 0,
				"an unpriced sale is not a loss");
		near(ledger.total(), 0, "the total does not move down");
	}

	private static void knownLossStillCounts() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("e", 64, 128, T);
		ledger.itemsClaimed("e", 64, 128, T + SECOND);
		ledger.sellOfferPlaced("e", 64, 113.8, T + 2 * SECOND);
		near(ledger.pending(), -14.2, "a real loss is still shown");
		near(ledger.claim("e", 64, 113.8, T + 3 * SECOND), -14.2, "the loss is realized");
		near(ledger.total(), -14.2, "total includes the real loss");
	}

	private static void claimWithoutOfferUsesStock() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("j", 64, 640, T);
		ledger.itemsClaimed("j", 64, 640, T + SECOND);
		near(ledger.claim("j", 64, 128, T + 2 * SECOND), -512,
				"a sale with no offer is priced from its real stock");
		check(ledger.basisUnits("j") == 0, "the stock is consumed");
		near(ledger.basisCost("j"), 0, "the cost is consumed");
		near(ledger.total(), -512, "the old sale still counts");
	}

	private static void instantSellUsesStock() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.instantBought("coal", 64, 64, T);
		near(ledger.instantSold("coal", 64, 113.8, T + SECOND), 49.8,
				"an instant sell uses the instant buy cost");
		near(ledger.total(), 49.8, "the instant sale is counted");
	}

	private static void claimWithoutAnyCostIsZero() {
		ProfitLedger ledger = new ProfitLedger();
		near(ledger.claim("none", 8, 2_951_309, T), 0,
				"a sale with no cost is not counted as full profit");
		near(ledger.total(), 0, "nothing is invented");
	}

	private static void partialClaim() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("b", 64, 64, T);
		ledger.itemsClaimed("b", 64, 64, T + SECOND);
		ledger.sellOfferPlaced("b", 64, 128, T + 2 * SECOND);
		near(ledger.pending(), 64, "pending before the first claim");

		near(ledger.claim("b", 32, 64, T + 3 * SECOND), 32, "first half");
		near(ledger.pending(), 32, "pending after the first half");
		check(ledger.pendingUnits("b") == 32, "half the offer remains");

		near(ledger.claim("b", 32, 64, T + 4 * SECOND), 32, "second half");
		near(ledger.pending(), 0, "pending cleared");
		near(ledger.total(), 64, "total");
	}

	private static void cancelledOfferReturnsStock() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("c", 64, 64, T);
		ledger.itemsClaimed("c", 64, 64, T + SECOND);
		ledger.sellOfferPlaced("c", 64, 128, T + 2 * SECOND);
		near(ledger.pending(), 64, "pending");

		check(ledger.sellOfferCancelled("c", 64, T + 3 * SECOND), "cancel matched");
		near(ledger.pending(), 0, "pending cleared");
		check(ledger.basisUnits("c") == 64, "stock returned");
		near(ledger.basisCost("c"), 64, "cost returned");

		ledger.sellOfferPlaced("c", 64, 128, T + 4 * SECOND);
		near(ledger.pending(), 64, "relisted");
		near(ledger.claim("c", 64, 128, T + 5 * SECOND), 64, "sale still realizes");
	}

	private static void combinedClaimUsesBothOffers() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("q", 32, 32, T);
		ledger.itemsClaimed("q", 32, 32, T + SECOND);
		ledger.sellOfferPlaced("q", 32, 64, T + 2 * SECOND);
		ledger.buyPlaced("q", 32, 64, T + 3 * SECOND);
		ledger.itemsClaimed("q", 32, 64, T + 4 * SECOND);
		ledger.sellOfferPlaced("q", 32, 128, T + 5 * SECOND);
		near(ledger.pending(), 96, "both offers pending");
		near(ledger.claim("q", 64, 192, T + 6 * SECOND), 96, "a combined claim totals both");
		near(ledger.pending(), 0, "combined claim clears pending");
	}

	private static void claimPicksExactUnits() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("x", 128, 128, T);
		ledger.itemsClaimed("x", 128, 128, T + SECOND);
		ledger.sellOfferPlaced("x", 128, 256, T + 2 * SECOND);
		ledger.buyPlaced("x", 64, 128, T + 3 * SECOND);
		ledger.itemsClaimed("x", 64, 128, T + 4 * SECOND);
		ledger.sellOfferPlaced("x", 64, 128, T + 5 * SECOND);
		near(ledger.pending(), 128, "the larger offer's profit is pending");
		near(ledger.claim("x", 64, 128, T + 6 * SECOND), 0,
				"the exact-size offer is the claim's, so its cost equals its proceeds");
		near(ledger.pending(), 128, "the larger offer is untouched");
		near(ledger.total(), 0, "no profit on the matching sale");
	}

	private static void nearMissUsesClosestOffer() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("w", 64, 64, T);
		ledger.itemsClaimed("w", 64, 64, T + SECOND);
		ledger.sellOfferPlaced("w", 64, 128, T + 2 * SECOND);
		near(ledger.claim("w", 64, 200, T + 3 * SECOND), 64,
				"an inexact claim realizes only the consumed offer's own profit");
		near(ledger.pending(), 0, "the offer does not stay pending forever");
		near(ledger.total(), 64, "the offer's profit is counted, not the excess claim");
		check(ledger.pendingUnits("w") == 0, "the offer was consumed");
	}

	private static void duplicateClaimIsIgnored() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("g", 64, 64, T);
		ledger.itemsClaimed("g", 64, 64, T + SECOND);
		ledger.sellOfferPlaced("g", 64, 128, T + 2 * SECOND);
		near(ledger.claim("g", 64, 128, T + 3 * SECOND), 64, "first claim");
		near(ledger.claim("g", 64, 128, T + 4 * SECOND), 0, "duplicate claim");
		near(ledger.total(), 64, "no double count");
	}

	private static void fractionalClaim() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("z", 16, 16, T);
		ledger.itemsClaimed("z", 16, 16, T + SECOND);
		ledger.sellOfferPlaced("z", 64, 128, T + 2 * SECOND);
		near(ledger.pending(), 16, "only the recorded stock is priced");
		near(ledger.claim("z", 1, 2, T + 3 * SECOND), 1,
				"one unit's share of the offer is realized");
		near(ledger.pending(), 15, "the rest of the offer stays pending");

		ProfitLedger read = ProfitLedger.read(ledger.write(), T + 4 * SECOND);
		near(read.pending(), 15, "fractional money round trip");
		check(read.pendingUnits("z") == 63, "fractional units round trip");
	}

	private static void repeatedProfitableFlipsStayPositive() {
		ProfitLedger ledger = new ProfitLedger();

		for (int i = 0; i < 5; i++) {
			long at = T + i * 10L * SECOND;
			ledger.buyPlaced("enchanted ink sac", 8, 2_400_000, at);
			ledger.buyFilled("enchanted ink sac", 8, at + SECOND);
			ledger.itemsClaimed("enchanted ink sac", 8, 2_400_000, at + 2 * SECOND);
			ledger.sellOfferPlaced("enchanted ink sac", 8, 2_951_309.3, at + 3 * SECOND);
			ledger.claim("enchanted ink sac", 8, 2_951_309, at + 4 * SECOND);
		}

		near(ledger.total(), 5 * 551_309, "each profitable flip adds its full margin");
		check(ledger.total() > 0.0, "the total stays positive");
		near(ledger.pending(), 0, "no pending offer is left behind");
	}

	private static void unknownCostNeverDragsTheTotalDown() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("ink", 8, 2_400_000, T);
		ledger.buyFilled("ink", 8, T + SECOND);
		ledger.itemsClaimed("ink", 8, 2_400_000, T + 2 * SECOND);
		ledger.sellOfferPlaced("ink", 8, 2_951_309.3, T + 3 * SECOND);
		ledger.claim("ink", 8, 2_951_309, T + 4 * SECOND);
		near(ledger.total(), 551_309, "the known flip counts");

		near(ledger.claim("mystery", 64, 1_000_000, T + 5 * SECOND), 0,
				"an unknown-cost sale adds nothing");
		near(ledger.total(), 551_309, "and subtracts nothing");
	}

	private static void persistenceRoundTrip() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("enchanted snow block", 64, 128, T);
		ledger.itemsClaimed("enchanted snow block", 32, 64, T + SECOND);
		ledger.buyPlaced("null atom", 32, 96, T + 2 * SECOND);
		ledger.buyFilled("null atom", 32, T + 3 * SECOND);
		ledger.buyPlaced("unfilled", 8, 24, T + 3 * SECOND + 1);
		ledger.sellOfferPlaced("enchanted snow block", 16, 40, T + 4 * SECOND);
		near(ledger.claim("enchanted snow block", 8, 20, T + 5 * SECOND), 4, "gain before save");

		List<String> lines = ledger.write();
		ProfitLedger read = ProfitLedger.read(lines, T + 6 * SECOND);
		near(read.total(), ledger.total(), "total round trip");
		near(read.pending(), ledger.pending(), "pending round trip");
		check(read.basisUnits("enchanted snow block") == ledger.basisUnits("enchanted snow block"),
				"basis units round trip");
		near(read.basisCost("enchanted snow block"), ledger.basisCost("enchanted snow block"),
				"basis cost round trip");
		check(read.openBuyUnits("null atom") == 32, "open buy round trip");
		check(read.openBuyUnits("unfilled") == 8, "unfilled order round trip");
		check(read.pendingUnits("enchanted snow block") == 8, "pending units round trip");
		near(read.gainBetween(T, T + 6 * SECOND), ledger.gainBetween(T, T + 6 * SECOND),
				"gain history round trip");
	}

	private static void versionThreeIsReset() {
		List<String> lines = new ArrayList<>();
		lines.add("version\t3");
		lines.add("total\t-17_900_000.0");
		lines.add("basis\tcobble\t64\t64.0");
		lines.add("pending\tcobble\t64\t64\t128\t64\t" + T);
		lines.add("gain\t" + T + "\t123.5");
		ProfitLedger ledger = ProfitLedger.read(lines, T + SECOND);
		near(ledger.total(), 0, "an old market-priced total is not read");
		near(ledger.pending(), 0, "old pending is reset");
		check(ledger.basisUnits("cobble") == 0, "old basis is reset");
		near(ledger.gainBetween(T - 1, T + 1), 0, "old gain history is reset");
	}

	private static void versionFourDropsBrokenOrders() {
		List<String> lines = new ArrayList<>();
		lines.add("version\t4");
		lines.add("total\t500.0");
		lines.add("basis\tcobble\t64\t64.0");
		lines.add("gain\t" + T + "\t10.0");
		lines.add("openbuy\tcobble\t64\t128.0\t0\t" + T);
		lines.add("offer\tcobble\t64\t0\t128.0\t0.0\t" + T);
		ProfitLedger ledger = ProfitLedger.read(lines, T + SECOND);
		near(ledger.total(), 500, "a v4 total is kept");
		near(ledger.gainBetween(T - 1, T + 1), 10, "v4 gain history is kept");
		check(ledger.basisUnits("cobble") == 64, "v4 claimed basis is kept");
		check(ledger.openBuyUnits("cobble") == 0, "v4 open orders from the broken parser are dropped");
		near(ledger.pending(), 0, "v4 pending offers are dropped");
		check(ledger.pendingUnits("cobble") == 0, "v4 offer units are dropped");
	}

	private static void versionFourKeepsPurchasedStock() {
		List<String> lines = new ArrayList<>();
		lines.add("version\t4");
		lines.add("total\t-50.0");
		lines.add("openbuy\treal\t64\t640.0\t1\t" + T);
		lines.add("openbuy\tfake\t64\t64.0\t0\t" + T);
		lines.add("offer\tsold\t32\t32\t64.0\t32.0\t" + T);
		ProfitLedger ledger = ProfitLedger.read(lines, T + SECOND);
		near(ledger.total(), -50, "a v4 real loss is not reset by the reader");
		check(ledger.openBuyUnits("real") == 64, "a filled v4 purchase is kept");
		check(ledger.openBuyUnits("fake") == 0, "an unfilled v4 order is dropped");
		near(ledger.pending(), 0, "the v4 pending offer is cleared");
		check(ledger.basisUnits("sold") == 32, "a priced v4 offer returns its cost to stock");
		near(ledger.basisCost("sold"), 32, "at the offer's own cost");
		near(ledger.claim("sold", 32, 64, T + 2 * SECOND), 32,
				"a claim after the migration is priced, not zero");
	}

	private static void ordersExpire() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("old", 64, 64, T);
		ledger.prune(T + 8 * DAY);
		check(ledger.openBuyUnits("old") == 0, "an order expires after seven days");
		ledger.sellOfferPlaced("old", 64, 128, T + 8 * DAY);
		near(ledger.pending(), 0, "an expired order cannot price stock");

		ProfitLedger offer = new ProfitLedger();
		offer.buyPlaced("old", 64, 64, T);
		offer.itemsClaimed("old", 64, 64, T + SECOND);
		offer.sellOfferPlaced("old", 64, 128, T + 2 * SECOND);
		offer.prune(T + 9 * DAY);
		near(offer.pending(), 0, "expired offer clears pending");
		check(offer.basisUnits("old") == 64, "expired offer returns its stock");
	}

	private static void filledOrderOutlivesTheSetup() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("late", 64, 64, T);
		ledger.buyFilled("late", 64, T + 6 * DAY);
		ledger.prune(T + 8 * DAY);
		check(ledger.openBuyUnits("late") == 64, "a filled order keeps its cost");
		ledger.itemsClaimed("late", 64, 64, T + 8 * DAY + SECOND);
		ledger.sellOfferPlaced("late", 64, 128, T + 8 * DAY + 2 * SECOND);
		near(ledger.claim("late", 64, 128, T + 8 * DAY + 3 * SECOND), 64, "late fill still prices");
	}

	private static void fillPicksHighestBid() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("u", 64, 64, T);
		ledger.buyPlaced("u", 64, 640, T + SECOND);
		ledger.buyFilled("u", 64, T + 2 * SECOND);
		ledger.sellOfferPlaced("u", 64, 1280, T + 3 * SECOND);
		near(ledger.pending(), 640, "the 10/unit bid fills first");
		check(ledger.openBuyUnits("u") == 64, "the 1/unit order stays open");
	}

	private static void fillPicksExactUnits() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("v", 64, 640, T);
		ledger.buyPlaced("v", 32, 32, T + SECOND);
		ledger.buyFilled("v", 32, T + 2 * SECOND);
		ledger.sellOfferPlaced("v", 32, 64, T + 3 * SECOND);
		near(ledger.pending(), 32, "the exact-size order fills, even at a lower price");
		check(ledger.openBuyUnits("v") == 64, "the larger order stays open");
	}

	private static void sellOfferPrefersClaimedStock() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("t", 64, 64, T);
		ledger.itemsClaimed("t", 64, 64, T + SECOND);
		ledger.buyPlaced("t", 64, 640, T + 2 * SECOND);
		ledger.buyFilled("t", 64, T + 3 * SECOND);
		ledger.sellOfferPlaced("t", 64, 1280, T + 4 * SECOND);
		near(ledger.pending(), 1216, "claimed stock is sold before an unclaimed fill");
		check(ledger.basisUnits("t") == 0, "the claimed stock is consumed");
		check(ledger.openBuyUnits("t") == 64, "the filled lot stays available");
		near(ledger.claim("t", 64, 1280, T + 5 * SECOND), 1216, "the old stock's gain");
		near(ledger.total(), 1216, "total");

		ledger.sellOfferPlaced("t", 64, 1280, T + 6 * SECOND);
		near(ledger.pending(), 640, "the filled lot prices the next offer");
		check(ledger.openBuyUnits("t") == 0, "the filled lot is consumed");
	}

	private static void ordinaryBuyOrderFlipEndToEnd() {
		ProfitChat.Event buy = ProfitChat.parse(
				"[Bazaar] Buy Order Setup! 8x Enchanted Ink Sac for 2,400,000 coins.");
		ProfitChat.Event fill = ProfitChat.parse(
				"§6[Bazaar] §eYour §aBuy Order §efor §a8§7x §6Enchanted Ink Sac §ewas filled! [Go To Orders]");
		ProfitChat.Event items = ProfitChat.parse(
				"[Bazaar] Claimed 8x Enchanted Ink Sac worth 2,951,309 coins bought for 300,000 each!");
		ProfitChat.Event sell = ProfitChat.parse(
				"[Bazaar] Sell Offer Setup! 8x Enchanted Ink Sac for 2,951,309.3 coins.");
		ProfitChat.Event claim = ProfitChat.parse(
				"[Bazaar] Claimed 2,951,309 coins from selling 8x Enchanted Ink Sac at 373,111 each!");

		check(buy instanceof ProfitChat.BuyOrder placed && placed.units() == 8,
				"ordinary buy line: " + buy);
		check(fill instanceof ProfitChat.BuyFilled filled && filled.units() == 8,
				"ordinary fill line: " + fill);
		check(items instanceof ProfitChat.ItemsClaimed claimedItems && claimedItems.units() == 8,
				"ordinary item claim: " + items);
		check(sell instanceof ProfitChat.SellOffer offer && offer.units() == 8,
				"ordinary sell line: " + sell);
		check(claim instanceof ProfitChat.Claim claimed && claimed.units() == 8,
				"ordinary claim line: " + claim);

		String key = "enchanted ink sac";
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced(key, ((ProfitChat.BuyOrder) buy).units(),
				((ProfitChat.BuyOrder) buy).coins(), T);
		ledger.buyFilled(key, ((ProfitChat.BuyFilled) fill).units(), T + SECOND);
		ledger.itemsClaimed(key, ((ProfitChat.ItemsClaimed) items).units(),
				((ProfitChat.ItemsClaimed) items).paid(), T + 2 * SECOND);
		ledger.sellOfferPlaced(key, ((ProfitChat.SellOffer) sell).units(),
				((ProfitChat.SellOffer) sell).net(), T + 3 * SECOND);
		near(ledger.pending(), 551_309.3, "ordinary flip pending profit");
		near(ledger.claim(key, ((ProfitChat.Claim) claim).units(),
				((ProfitChat.Claim) claim).coins(), T + 4 * SECOND), 551_309,
				"the ordinary buy-order flip adds its profit");
		near(ledger.total(), 551_309, "total after the ordinary claim");
		near(ledger.pending(), 0, "the ordinary claim clears pending");
	}

	private static void printedClaimRounding() {
		Object offer = ProfitChat.parse(
				"[Bazaar] Sell Offer Setup! 8x Enchanted Ink Sac for 2,951,309.3 coins.");
		check(offer instanceof ProfitChat.SellOffer placed && placed.units() == 8,
				"ink sac offer: " + offer);
		near(((ProfitChat.SellOffer) offer).net(), 2_951_309.3, "ink sac offer net");

		Object claim = ProfitChat.parse(
				"[Bazaar] Claimed 2,951,309 coins from selling 8x Enchanted Ink Sac at 373,111 each!");
		check(claim instanceof ProfitChat.Claim claimed && claimed.units() == 8
				&& claimed.name().equals("Enchanted Ink Sac"), "ink sac claim: " + claim);
		near(((ProfitChat.Claim) claim).coins(), 2_951_309, "ink sac claim coins");

		ProfitLedger ledger = new ProfitLedger();
		ledger.instantBought("enchanted ink sac", 8, 2_400_000, T);
		ledger.sellOfferPlaced("enchanted ink sac", 8, 2_951_309.3, T + SECOND);
		near(ledger.claim("enchanted ink sac", 8, 2_951_309, T + 2 * SECOND), 551_309,
				"a one-decimal offer matches the whole-coin claim");
	}

	private static void replayClaimNeedsPendingOffer() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("enchanted ink sac", 8, 2_400_000, T);
		ledger.buyFilled("enchanted ink sac", 8, T + SECOND);
		ledger.sellOfferPlaced("enchanted ink sac", 8, 2_951_309.3, T + 2 * SECOND);

		ProfitLedger.ReplayResult result = ledger.claimRecorded("enchanted ink sac", 8,
				2_951_309, T + 3 * SECOND);
		check(result.applied(), "a log claim matches a pending offer");
		near(result.gain(), 551_309, "the replayed claim adds its profit");
		near(ledger.total(), 551_309, "total after replay");
		near(ledger.pending(), 0, "replay clears pending");

		ProfitLedger noOffer = new ProfitLedger();
		check(!noOffer.claimRecorded("enchanted ink sac", 8, 2_951_309, T).applied(),
				"a claim with no pending offer is not replayed");

		ProfitLedger mismatch = new ProfitLedger();
		mismatch.sellOfferPlaced("cobblestone", 64, 100.0, T);
		check(!mismatch.claimRecorded("cobblestone", 64, 50.0, T + SECOND).applied(),
				"a claim that does not fit the offer is not replayed");
	}

	private static void replayUnpricedOfferIsNotApplied() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.sellOfferPlaced("cobblestone", 64, 100.0, T);
		check(!ledger.claimRecorded("cobblestone", 64, 100.0, T + SECOND).applied(),
				"an offer with no cost is not replayed");
		check(ledger.pendingUnits("cobblestone") == 64, "the unpriced offer is not consumed");

		ledger.instantBought("cobblestone", 64, 64, T + SECOND);
		check(!ledger.claimRecorded("cobblestone", 64, 100.0, T + 2 * SECOND).applied(),
				"stock added after the offer does not retroactively price it");
		check(ledger.pendingUnits("cobblestone") == 64, "the offer stays pending");
	}

	private static void replayClaimUsesItsTime() {
		ProfitLedger ledger = new ProfitLedger();
		ledger.buyPlaced("enchanted ink sac", 8, 2_400_000, T);
		ledger.buyFilled("enchanted ink sac", 8, T + SECOND);
		ledger.sellOfferPlaced("enchanted ink sac", 8, 2_951_309.3, T + 2 * SECOND);
		long claimAt = T + 3 * SECOND;
		ProfitLedger.ReplayResult result = ledger.claimRecorded("enchanted ink sac", 8,
				2_951_309, claimAt);
		check(result.applied(), "a replay claim inside the offer window applies");
		near(ledger.gainBetween(claimAt, claimAt + 1), 551_309,
				"the replay gain uses the claim time");
		near(ledger.gainBetween(T, claimAt), 0,
				"the replay gain is not credited to the replay time");

		ProfitLedger newer = new ProfitLedger();
		newer.sellOfferPlaced("enchanted ink sac", 8, 2_951_309.3, T + 2 * SECOND);
		check(!newer.claimRecorded("enchanted ink sac", 8, 2_951_309, T).applied(),
				"a claim older than the offer does not apply");

		LocalDate sessionDay = LocalDate.of(2026, 12, 9);
		Instant sessionStart = sessionDay.atTime(23, 0).atZone(ZoneId.systemDefault()).toInstant();
		long beforeMidnight = ProfitReplay.claimInstant(sessionDay, LocalTime.of(23, 30),
				sessionStart);
		long afterMidnight = ProfitReplay.claimInstant(sessionDay, LocalTime.of(0, 30),
				sessionStart);
		check(afterMidnight - beforeMidnight == 60L * 60L * 1000L,
				"a claim after midnight moves to the next day");
	}

	private static void replayLogClaims() {
		Path log = null;

		try {
			log = Files.createTempFile("bzassist-replay", ".log");
			Files.write(log, List.of(
					"[12:00:00] [Render thread/INFO]: [CHAT] [Bazaar] Claimed 2,951,309 coins from selling 8x Enchanted Ink Sac at 373,111 each!",
					"[12:00:01] [Render thread/INFO]: [CHAT] [Bazaar] Claimed 113.8 coins from selling 64x Cobblestone at 1.8 each!",
					"[12:00:02] [Render thread/INFO]: [CHAT] You joined SkyBlock!"),
					StandardCharsets.UTF_8);

			List<ProfitReplay.LogClaim> claims = ProfitReplay.claims(log);
			check(claims.size() == 2, "two claim lines are read from the log");
			check(claims.get(0).line() == 1, "first log line number");
			check(claims.get(0).time().equals(LocalTime.of(12, 0, 0)), "first log time");
			check(claims.get(0).claim().name().equals("Enchanted Ink Sac"), "first log item");
			check(claims.get(1).claim().units() == 64, "second log units");
			near(claims.get(1).claim().coins(), 113.8, "second log coins");

			LocalDate day = LocalDate.of(2026, 12, 9);
			String first = ProfitReplay.fingerprint(day, 1, claims.get(0).raw());
			check(first.equals(ProfitReplay.fingerprint(day, 1, claims.get(0).raw())),
					"a line fingerprint is stable");
			check(!first.equals(ProfitReplay.fingerprint(day, 2, claims.get(0).raw())),
					"a line fingerprint includes its line number");

			ProfitLedger ledger = new ProfitLedger();
			ledger.buyPlaced("enchanted ink sac", 8, 2_400_000, T);
			ledger.buyFilled("enchanted ink sac", 8, T + SECOND);
			ledger.sellOfferPlaced("enchanted ink sac", 8, 2_951_309.3, T + 2 * SECOND);
			ProfitLedger.ReplayResult replayed = ledger.claimRecorded("enchanted ink sac",
					claims.get(0).claim().units(), claims.get(0).claim().coins(), T + 3 * SECOND);
			check(replayed.applied(), "a parsed log claim is applied");
			near(replayed.gain(), 551_309, "parsed log claim gain");
		} catch (IOException exception) {
			throw new AssertionError("could not build a test log", exception);
		} finally {
			if (log != null) {
				try {
					Files.deleteIfExists(log);
				} catch (IOException ignored) {
				}
			}
		}
	}

	private static void replayMarkerMatchesLiveClaim() {
		LocalDate day = LocalDate.of(2026, 12, 9);
		List<ProfitReplay.LiveClaim> live = List.of(new ProfitReplay.LiveClaim(day,
				LocalTime.of(12, 0, 0), "enchanted ink sac", 8, 2_951_309));
		check(ProfitReplay.countedLive(live, day, LocalTime.of(12, 0, 30),
				"enchanted ink sac", 8, 2_951_309, 120), "a live claim is found again");
		check(!ProfitReplay.countedLive(live, day, LocalTime.of(12, 5, 0),
				"enchanted ink sac", 8, 2_951_309, 120), "an old live claim does not match");
		check(!ProfitReplay.countedLive(live, day, LocalTime.of(12, 0, 30),
				"enchanted ink sac", 4, 2_951_309, 120), "a different unit count does not match");
		check(!ProfitReplay.countedLive(live, day, LocalTime.of(12, 0, 30),
				"enchanted ink sac", 8, 2_900_000, 120), "a different coin amount does not match");
		check(!ProfitReplay.countedLive(live, day.minusDays(1), LocalTime.of(12, 0, 30),
				"enchanted ink sac", 8, 2_951_309, 120), "a different day does not match");

		List<ProfitReplay.LiveClaim> mutable = new ArrayList<>(live);
		ProfitReplay.LiveClaim found = ProfitReplay.matchingLive(mutable, day,
				LocalTime.of(12, 0, 30), "enchanted ink sac", 8, 2_951_309, 120);
		check(found != null, "a live marker is found for consumption");
		mutable.remove(found);
		check(!ProfitReplay.countedLive(mutable, day, LocalTime.of(12, 1, 0),
				"enchanted ink sac", 8, 2_951_309, 120),
				"a consumed live marker cannot hide a second claim");
	}

	private static void near(double actual, double expected, String what) {
		checks++;
		double tolerance = Math.max(1.0E-6, Math.abs(expected) * 1.0E-9);

		if (!Double.isFinite(actual) || Math.abs(actual - expected) > tolerance) {
			throw new AssertionError(what + ": expected " + expected + ", got " + actual);
		}
	}

	private static void check(boolean condition, String what) {
		checks++;

		if (!condition) {
			throw new AssertionError(what);
		}
	}
}
