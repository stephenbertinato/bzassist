# Bazaar optimizer

How BzAssist reads the bazaar, how it ranks and sizes a flip, and what the model does not know.

## Measured API facts

| Fact | Value |
| --- | --- |
| Endpoint | `GET api.hypixel.net/v2/skyblock/bazaar` |
| API key | none |
| Response | 3.65 MB JSON, ~504 KB gzipped |
| Products | 2,207 |
| Refresh | ~20 seconds (`lastUpdated`) |
| Book depth | 30 levels per side, not reliably sorted |

The feed is active only while the Bazaar screen is open. It polls at `poll_interval_ms` (default 20 s),
skips parsing when `lastUpdated` has not moved, and backs off on failures.

## Price semantics

Hypixel names the summary arrays from the order placer's side:

- `buy_summary` = sell offers (asks). The cheapest ask is what you pay to buy instantly.
- `sell_summary` = buy orders (bids). The highest bid is what you receive selling instantly.
- `quick_status.buyPrice` / `sellPrice` are smoothed averages, not the top of the book.

The arrays are not sorted, so `BazaarProduct.bestAsk()` / `bestBid()` scan for the minimum / maximum.
Both sides are checked against the smoothed weekly average; a top of book more than 2× away is treated
as a stale or rogue order.

## Ranking

The engine builds a buy order one tick above the best bid and a sell offer one tick below the best
ask:

```
buyPrice  = bestBid + 0.1
sellPrice = bestAsk - 0.1
margin    = sellPrice × (1 − tax) − buyPrice
```

It rejects a product when any of these fails:

- both prices exist and the spread is positive after tax;
- each side trades at least 0.05 units/day and at least 5m coins/week;
- each side has at least two distinct orders in its five best levels;
- the top of the book is within 0.5×–2× of the 7-day average;
- the spread is at most 500%;
- profit per daily-limit coin is at least 4%.

Survivors are sorted by expected profit per hour. The list is cached by snapshot `lastUpdated` and by
the player/settings context; ranking runs on the bazaar worker thread and the overlay only reads the
published list.

## Order size

The recommendation is the largest order that still clears inside the target fill time and before the
next undercut:

```
buyFlowPerHour  = sellMovingWeek / 7 / 24
sellFlowPerHour = buyMovingWeek / 7 / 24
buyUndercut     = 1 / (1 + buyOrders / 8)          (clamped to 0.1–2 h)
sellUndercut    = 1 / (1 + sellOrders / 8)         (clamped to 0.1–2 h)
fillBeforeCut   = min(
    buyFlowPerHour × buyUndercut − queueAheadBuy,
    sellFlowPerHour × sellUndercut − queueAheadSell
)
capacity        = freeInventorySlots × 64          (essence: 10,000,000)
notional        = 60,000,000 / (buyPrice + sellPrice)

quantity = floor(min(
    purse / buyPrice,
    capacity,
    target_fill_hours / (1 / buyFlowPerHour + 1 / sellFlowPerHour),
    fillBeforeCut,
    notional,
    2,240                            (essence: 71,680)
))
```

`target_fill_hours` defaults to 1 hour for the whole buy-plus-sell cycle. The expected fill is then:

```
hours = (queueAheadBuy + quantity) / buyFlowPerHour
      + (queueAheadSell + quantity) / sellFlowPerHour
      + 0.033 hours of click overhead
```

The order is rejected if that exceeds `max_fill_hours` (default 6 h). This is a cap, not an interior
optimum: under the model, profit per hour rises with quantity, so the useful question is how much can
be placed before the order becomes slow. `target_fill_hours` is the knob for that trade-off.

`fillBeforeCut` is how much can trade through your price before someone improves it. An order larger
than that sits behind the cheaper price, and the remainder only fills after relisting, which spends
daily limit and usually loses the race. Capping at that flow keeps the order quick and leaves the
limit for other flips; an item with many competing orders gets a smaller recommendation, while a thin
book is still governed by the target fill time. If it limits the order, the row's tag is `cut`.
Because the capped order is smaller, it also fills faster, so profit per hour stays close to the
target-fill estimate instead of falling with the order size.

The old 2× top-of-book cap is deliberately gone. When you improve the top price by one tick, the
units standing at the old best price are behind you, not ahead; using their depth as a cap suppressed
good flips without modelling fill.

Profit per hour is also capped by the slower side of the book's weekly flow:

```
flowPerHour = min(sellMovingWeek, buyMovingWeek) / 7 / 24
flowCap    = flowPerHour × margin
profit/h   = min(profitPerCycle / hours, flowCap)
```

If the raw estimate is higher than `flowCap`, the row is flow-capped. `/bzassist best` appends the
sizing tag (`flow`, `cut`, `inv`, `coin`, `cap` or `units`) to each line and its hover shows the
capped and uncapped figures. The panel shows the same tag; a yellow `flow` tag means the flow cap
actually reduced the estimate. This is a floor on realism, not a claim that a player will capture
all of the market's weekly flow.

## Sign prefill

When the Bazaar opens its `Custom Amount` sign, BzAssist writes the recommended quantity into its
first line. `Custom Price` gets the buy-order price on the `How much do you want to pay?` screen and
the sell-offer price on the `At what price are you selling?` screen. The value comes from the top-20
row for the product shown on that page; products outside the list are left blank. The screen still
closes normally and sends its own sign update, so this is prefill only, not an automatic order.

## Total profit tracker

`ProfitTracker` parses the confirmation lines Hypixel already prints:

```
[Bazaar] Buy Order Setup! 64x Cobblestone for 115.2 coins.
[Bazaar] Your Buy Order for 64x Cobblestone was filled! [Go To Orders]
[Bazaar] Claimed 46x Enchanted Sponge worth 748,563 coins bought for 16,273 each!
[Bazaar] Claimed 6x Null Atom worth 123,456 coins bought for 120,000 coins.
[Bazaar] Bought 1x Small Storage for 3,999.5 coins!
[Bazaar] Sold 1x Coal for 4.2 coins!
[Bazaar] Sell Offer Setup! 64x Cobblestone for 113.8 coins.
[Bazaar] Claimed 113.8 coins from selling 64x Cobblestone at 1.8 each!
[Bazaar] Cancelled! Refunded 27,318,270 coins from cancelling Buy Order!
```

The parser removes the clickable `[Go To Orders]` suffix and a repeated-message counter such as
`(×3)` before matching, because the log copy and the live chat line do not always carry the same
suffixes. An item claim can print its cost per unit (`bought for 16,273 each`) or as one total
(`bought for 120,000 coins`); the per-unit form is multiplied by the claimed unit count.

A `Buy Order Setup` line records an **open order**, not a purchase: no cost basis exists until items
actually arrive. Items claimed out of an order create basis at the `bought for` figure (or at the
order's own cost when that figure is absent); a filled buy order that is flipped straight into a
sell offer uses the order's cost. That distinction is what keeps an unfilled or cancelled order
from giving older stock a made-up cost and turning the whole sale into "profit". A cancelled buy
order refunds coins, not items, so the ledger closes the one unfilled order whose own escrow equals
the refund. A filled order is never removed by a refund.

A sell-offer setup reserves real stock first: the units of a filled buy order (the usual flip) and
then claimed cost basis. Claimed lots are consumed oldest first, each at its own cost; after that, a
filled buy order whose item claim was not seen can price the sale. The live market is never used as
a cost, and an unfilled buy order is never used as a cost. Every offer keeps its whole after-tax sale value, and its cost covers the
units that could be priced, so `PENDING` counts the priced units' sale value minus their cost. Units
with no recorded cost add nothing rather than a market guess. An instant buy is a real purchase at
the printed total, so it creates basis; an instant sell is a real sale with no listed offer and is
priced from recorded stock. A claim carries
its units and after-tax coins, so it is matched to the offer with that quantity and price before
anything else; claiming two offers of the same product out of order therefore takes each one's own
cost. A combined claim is accepted when the oldest-first prefix of offers accounts for both its
units and its proceeds, and each consumed offer contributes its own cost and net. When no offer fits
exactly, the closest offer is consumed so a sale cannot be lost to rounding or a missed setup line;
costs may swap between offers of the same product, but the total over all claims stays exact. A claim
with no recorded offer is priced from claimed stock and filled buys, so an old or untracked sale is
not dropped. Units with no known cost add no pending profit and no fake loss; they are not counted
at all. A one-decimal offer is matched to a whole-coin claim within 1.5 coins. An inexact claim
realizes only the consumed offer's own net, so a mismatch cannot invent revenue. When the sale is
claimed, the reservation is released and the gain is realized from the priced share of the claim;
`TOTAL` and the popup show that gain. A cancelled
sell offer returns its priced stock and cost to basis. A cancelled buy order only
removes the open order. Filled units outlive the seven-day order window, so a late claim still has
its cost; a listed offer older than seven days is treated as expired and its priced stock returns to
basis.

On each world join, `ProfitTracker` also reads `logs/latest.log` in the background. It keeps only
`Claimed ... from selling` lines. A line is applied only when a recorded pending sell offer matches
its units and coins with the exact offer matcher; a claim whose setup line was never seen is skipped.
Applied lines are fingerprinted by session date, line number and text and stored in
`config/bzassist/replay.tsv`, together with recent live claims, so a restart or a second world join
cannot count the same sale twice. A claim is applied at its log line's time, so the daily totals
credit the day it happened, and an offer listed after that time is ignored. An offer with unpriced
units is left pending; a replay never prices it, so it cannot consume it for zero.
A chat notice reports the recovered amount. Only the current `latest.log` is read; rotated older logs
are not. The version 5 upgrade clears offers listed before it, so a claim for one of those older
offers is not recovered.

The total, open orders, pending offers and remaining cost basis are written to
`config/bzassist/profit.tsv` after each confirmation. The file is
versioned: when a version 1-3 file is replaced, its cost basis and pending offers are discarded
because the old market-priced basis cannot be corrected; a positive running total is kept from the
old file, and a negative total starts at zero. A version 4 file keeps its total (even a real loss),
claimed basis, filled buy lots and gain history. Its unfilled orders and pending offers are dropped:
that version was written by a parser that never saw a buy fill or a per-unit item-claim cost. A
priced offer returns its reserved cost to stock, so a later claim or relist is still priced. The reset waits for a world: the old file is copied to
`config/bzassist/profit.v<old>.tsv` (for example, `profit.v1.tsv`), then the fresh ledger is written
and a one-time chat notice explains it. If an older build already reset a version 1 or 2 file, a
positive total is restored from that backup once on the next load. `/bzassist profit reset` clears the whole ledger
(total, pending offers, cost basis and history); `/bzassist pending reset` clears only pending sell
offers and returns their reserved units to basis, so a later sale is still priced correctly.

## What the model does not know

- **Observed fills.** Weekly volume is an average over everyone. The model has no per-product fill
  history and no measured probability of being undercut.
- **Undercut timing.** The undercut estimate comes from the number of orders on each side and the
  observed flow, not from a measured race for the top of the book. A crowded item can still be
  undercut sooner than the model expects.
- **Your own open orders.** The ranking is stateless; it does not subtract your existing orders from
  the queue. An item you already have an order on can still appear. The profit tracker follows
  sell-offer confirmations for its pending figure, but ranking does not use them.
- **Several open orders for one product.** Hypixel's fill line names the product and quantity but not
  the price. A fill is matched to an order with exactly that quantity first, then the highest bid,
  then the oldest; if the real fill was a different order, the cost can be off until a claim states
  it. A claim line has no offer id either: two offers at the same price are told apart by an exact
  quantity match, so if their costs differ their claim and pending figures can be swapped until the
  second claim arrives, though the total over both is correct.
- **Partial fills.** Only the confirmed full-fill line is parsed. A partial-fill message is ignored
  until its exact wording and quantity are confirmed, rather than risk marking the whole order as
  bought.
- **Tax tier per item.** Tax is one setting; lower it if you have Bazaar Flipper.
- **Purse when the scoreboard is hidden.** The panel says `PURSE UNKNOWN` and uses a 1m fallback.
- **Price history.** There is no "is this spread normal?" baseline beyond the API's smoothed weekly
  average.
- **Profit history outside the tracker.** The total only includes confirmed bazaar orders and
  claims seen while BzAssist is running, plus the total carried over from an older file. A sale from
  untracked stock adds no cost and no profit; only its priced share is counted.

## Live verification

The 2.0 rewrite compiles and produces the jar, but has not been visually verified in-game in the
build environment. In particular, check the panel placement at GUI scale 2/3/4, the direct
`/bz <item>` product screen trigger, and the purse warning with the scoreboard hidden.
