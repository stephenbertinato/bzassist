# BzAssist

A client-side **Hypixel SkyBlock bazaar optimizer** for Fabric. `/bzassist panel` opens the live top
20 flips with their buy-order and sell-offer prices, expected profit and margin, plus chat commands
for the realized-profit ledger. `/bzassist forge` prices the forge recipes your Heart of the Mountain
tier unlocks, including drills and equipment whose output or materials are auction-only, and prints
the three best flips with their material costs and profit per hour. `/bzassist npc` prices buying on
the bazaar and selling to merchants, `/bzassist shop` prices buying from NPC shops and selling on the
bazaar, and `/bzassist craft` prices recipes whose materials and output are all on the bazaar.

There is no slot highlighting, no step-by-step guide, no flipping session and no chat prefill. The
mod reads the public bazaar API and SkyCofl's auction lowest-BIN feed, draws a panel, and pre-fills the
Bazaar's own Custom Amount/Custom Price sign for the item you opened, and opens that product in the
Bazaar when you click a panel row.

* Minecraft 26.2 · Fabric Loader 0.20.1+ · Fabric API · Java 25 · client side only

## What it does

- **Ranks the live book** by expected profit per hour, using one-tick pricing, tax-aware margins, flow
  and book-quality filters, and a profit-per-limit-coin gate. Profit/h is capped by the slower side's
  market flow, and each row shows what limited its order size
  (`flow`, `cut`, `inv`, `coin`, `cap`, `units`).
- **Sizes each order** from your purse, free inventory, the product's market flow, a target fill
  time, the flow that can fill before the next undercut, and hard notional/unit caps. The panel
  shows the resulting quantity, not a generic "buy a stack".
- **Sits beside the Bazaar and stands alone.** While a Bazaar screen is open the panel is drawn next
  to the GUI, scrollable and draggable by its title bar; `/bzassist panel` opens the same panel on its
  own, and `/bzassist panel stub` opens it on fixed fake rows for layout work.
- **Refreshes only when useful.** The API is polled while the Bazaar is open or the panel is up, at
  the API's own ~20 s cadence. Closing both stops the feed.
- **Pre-fills the two custom signs.** Clicking `Custom Amount` fills the amount recommendation for the
  product you opened; `Custom Price` fills its buy or sell price. This only applies to products in the
  current top 20 after the book has loaded.
- **Tracks total and pending profit.** Confirmed bazaar sales and instant sells add to a small
  cumulative total in the panel footer. Listed sell offers show their expected profit directly below
  it until the sale is claimed. Cost comes only from real purchases: a filled buy order, a claimed
  `bought for` figure, or an instant buy. A sell offer uses claimed stock first, oldest lot first,
  then a filled buy order whose item claim was not seen; units with no recorded cost stay unpriced.
  The live market never prices cost, so it cannot turn a recorded purchase into a fake loss. Both figures persist
  across restarts; `/bzassist profit reset` clears the whole ledger (total, pending, cost basis and
  history), while `/bzassist pending reset` clears pending only.
- **Recovers claims from the log.** On each world join, the tracker reads `logs/latest.log` in the
  background and applies claim lines that match a pending sell offer. A marker in
  `config/bzassist/replay.tsv` stops a line from counting twice, and a claim already seen live is
  skipped. A chat notice reports the recovered amount.
- **Floats the profit from each claim.** When a bazaar sale is claimed, a small `+2.3m` fades in
  just above the cursor, settles into place, rises a short way and fades out over one second.
  Bigger gains turn green and losses red; there is no ring, shake or overshoot. A
  `Claim All Coins` click that pays several products at once is summed into one popup.
- **Drags by the title bar.** The panel stays inside the window bounds and keeps its position while
  it is open, and the position is saved to the config file.
- **Never clicks a slot or places an order.** A row click only sends `/bz <item>` to open that
  product; the only other input it writes is the recommendation into a bazaar sign you opened.
- **Prices forge flips from the bazaar and Auction House.** `/bzassist forge` walks bazaar material
  books for the instant-buy cost, quotes the buy-order cost one tick above the best bid, and uses the
  lowest BIN for auction-only materials. Bazaar outputs are valued at the instant-sell price after
  tax; auction-only outputs use the lowest BIN after AH fees. Rows are ranked by the best profit per
  hour after slot and flow caps.
- **Prices bazaar-to-NPC flips.** `/bzassist npc` walks the ask book only while the asking price is
  below the merchant price, so the list stops exactly where the flip stops being profitable. It also
  prices buy orders, caps both methods by bazaar flow, visible depth, a manual throughput ceiling and
  the daily NPC sell cap, and shows how long the cap lasts at each pace. NPC sales are untaxed.
- **Prices NPC shop-to-bazaar flips.** `/bzassist shop` buys fixed-price stock from NPC merchants
  and sells it on the bazaar when the shop price is below the bazaar price. It keeps every merchant
  offer separate, consumes the cheapest stock first, and caps profit/h by each shop's daily stock,
  the chosen exit's flow, profitable depth, free inventory, the purse and a manual ceiling.
- **Prices crafting flips.** `/bzassist craft` quotes each recipe four ways: instant-buy or buy-order
  materials, instant-sell or sell-offer output. It reports profit per item, the expected batch,
  items and crafts per hour, and the binding limit after walking the material and output books.
- **Ranks the Bits Shop by coins per bit.** `/bzassist bits` prices Bazaar offers from their bid
  books and Auction House offers from their lowest BIN, deducts the appropriate tax and fees, and
  prints the ten best offers.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.2 and put
   [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
2. Drop `bzassist-<version>.jar` into the same `mods` folder.
3. Launch the game, join Hypixel SkyBlock and open the Bazaar: the panel appears beside the GUI. The
   rows fill in when the first feed arrives. `/bzassist panel` opens the same panel standalone.

The mod is client side and does not need to be installed server-side.

## The panel

A dark 304 px panel (never narrower than 216 px or wider than 34% of the window), with anti-aliased
rounded corners, a soft drop shadow and the Lucide icon set. **Bazaar**, **Forge**, **NPC**, **Craft**
and **Shop** sit in a segmented tab strip; each row is two lines, so a full product name sits above
its order size and margin instead of competing with them. The list shows between two and twelve rows,
depending on the window height, and scrolls with the mouse wheel; the selected row is a rounded pill
with an accent bar. The header is the drag handle, the `x` closes the standalone panel, and clicking a bazaar, NPC,
craft or shop row runs `/bz <item>` so the Bazaar opens on that product. A forge row with an
auction-only output copies the item name for the Auction House search box.

Product names come from a table bundled with the mod, generated from Hypixel's item resource and the
current NotEnoughUpdates data. It names 2,190 of the 2,207 current products: renamed products use the
name players actually see (the legacy `Strong Mana` products are sold as **Strong Vitality**), every
level of a renamed enchantment agrees, attribute shards use their current in-game names (renamed
mobs such as **Inkling** included), and a GUI category such as "Gemstone" is never shown as an item.

Hover any row for its details: a bazaar row shows the buy order, sell offer, cycle profit, fill time
and daily volume; Forge and Craft rows show their materials. A bazaar material line is clickable
(`/bz <material>`) and right-clicking it copies that command; an Auction House material copies its
name so it can be pasted into auction search. NPC rows show the merchant price, both buying methods
and the daily-cap time; Craft rows show the material cost, all four quotes and the batch. Shop rows
list every merchant offer, its price and its stock, then both bazaar exits and the stock cap. The
Forge and Craft tabs' footer button copies the aggregated shopping list, with one craft of each
listed flip.

```
BzAssist                                    live bazaar flips
 Bazaar | Forge | NPC | Craft | Shop
 ITEM                                    PROFIT / CYCLE
 Wither Catalyst                               +1.61M
 64 @ 1.20M                                     12.4%
 Enchanted Blaze Rod                          +942.1K
 32 @ 880.4K                                     8.1%
 ...
 TOTAL +1.24M            PENDING +320.4K
```

The footer carries the total and the pending sell-offer profit. Values are compact
(`15.33M`, `2B`) and count up with a short ease-out when they grow; a reset snaps them back to zero.
Each row also ends with its order-sizing tag; a yellow `flow` tag means bazaar flow capped the
profit/h estimate. Loading, empty ("No flips found") and error states take the place of the rows.
There is no gradient, shadow, and every corner is an anti-aliased mask.

## How an order is sized

The engine ranks on expected profit per hour, but the quantity is the largest order that still clears
inside the configured target fill time and before the next undercut:

```
buyFlowPerHour  = sellMovingWeek / 7 / 24
sellFlowPerHour = buyMovingWeek / 7 / 24
buyUndercut     = 1 / (1 + buyOrders / 8)      (0.1–2 h)
sellUndercut    = 1 / (1 + sellOrders / 8)     (0.1–2 h)
fillBeforeCut   = min(
    buyFlowPerHour × buyUndercut - queueAheadBuy,
    sellFlowPerHour × sellUndercut - queueAheadSell
)

quantity = floor(min(
    purse / buyPrice,
    freeInventorySlots × 64,
    target_fill_hours / (1 / buyFlowPerHour + 1 / sellFlowPerHour),
    fillBeforeCut,
    60,000,000 / (buyPrice + sellPrice),
    2,240 units
))
```

`fillBeforeCut` is how much can trade through your price before someone improves it. An order larger
than that sits behind the new top, and the remainder only fills after relisting, which spends daily
limit and usually loses the race. The smaller order also fills faster, so profit/h stays close to the
target-fill estimate. Essence is exempt from the inventory/stack cap and uses a 71,680-unit cap. The order is rejected if the modelled fill still exceeds `max_fill_hours`, if the
margin does not cover the daily-limit cost, or if the book fails the liquidity/price-quality filters.
The full model is in [docs/bazaar.md](docs/bazaar.md).

## Forge flips

`/bzassist forge` prints the three most profitable forge recipes your HOTM tier unlocks. The panel's
**Forge** tab shows the top 15 with the same prices and a material hover card, plus the copyable
shopping list. Each chat row is one line; hovering it shows the material list, both material costs,
the after-tax output value and the profit of each buying method:

Example output (prices move; the live list is ranked by the best profit per hour):

```
[bzassist] Forge flips  HOTM 7 · 7 slots · 51 recipes · prices 4s old
[bzassist] #1 Tungsten Key  30s  +26.0K IB  +159.8K BO  +9.69M/h BO  [demand]
[bzassist] #2 Bejeweled Handle  30s  -19.5K IB  +19.3K BO  +5.59M/h BO  [demand]
[bzassist] #3 Umber Key  30s  -127.5K IB  +84.2K BO  +4.84M/h BO  [demand]
```

- **IB** buys every material instantly from the cheapest sell offers, walking down the book so the
  cost reflects the depth the recipe actually consumes. **BO** assumes you place buy orders one tick
  above the current best bid and wait for them to fill.
- Bazaar outputs are valued by selling instantly into the highest buy order, minus `tax_percent`, so
  the profit figure does not assume a sell offer fills. Auction-only outputs use their lowest active
  BIN after the tiered AH listing fee and claim tax.
- Auction-only materials are bought at their lowest BIN for both methods; there is no auction buy
  order. The material card and shopping list mark them with `(AH)`. Lowest BINs and observed sales
  per day come from [SkyCofl](https://sky.coflnet.com/data); prices are cached for five minutes,
  volume for thirty, and the feed is shared with the Bits Shop.
- **Profit/h accounts for the forge slots your HOTM unlocks, the volume the market absorbs, and
  your purse.** HOTM 2 starts with 2 slots, each tier through HOTM 7 adds one, and the maximum is 7.
  The slot pace assumes those slots run the recipe continuously; demand can bind first. Bazaar output
  throughput is capped by the product's weekly sell flow, and auction-only outputs by the item's
  observed sales per day, so a 30-second drill recipe is not treated as a 1,200-crafts-per-hour flip
  when the Auction House buys a few a day. Bazaar materials are capped by their buy-side flow for IB
  and sell-side flow for BO; auction materials by their sales per day. When the purse is known, a
  recipe whose materials cost more than you hold is left out, and the crafts the purse can fund cap
  the pace. The row tag names the binding limit: `[slots]`, `[demand]`, `[mats]` or `[purse]`.
  Hovering the row shows the crafts/h cap and the full slot pace.
- Rows are ranked by the best capped profit per hour: the higher of instant-buy and buy-order. The
  `/h` suffix names the method that won (`IB`, `BO`, or `BIN` when every material is auction-only).
  The forge time shown is the recipe's base time with `forge_time_reduction` applied.
- The catalog ships with the mod: 55 recipes, including the Mithril, Gemstone and Titanium drill
  lines, Divan's Drill, Mithril/Titanium/Gemstone equipment, Dwarven Handwarmers and the Pendant of
  Divan. A recipe is omitted when a required bazaar product or active auction BIN is missing, or
  when neither buying method is profitable.

### Setting your HOTM

Hypixel removed the Heart of the Mountain tree from the public profile endpoint in 2025 (the
`mining_core` block is no longer returned), so the mod cannot read your tier automatically. Set it
once:

```
/bzassist forge hotm 7
```

The value is saved in `config/bzassist.properties`. If you also put a Hypixel API key in
`hypixel_api_key`, `/bzassist forge` tries the profile endpoint first and uses the profile tier when
Hypixel provides one, falling back to the saved value otherwise. The key is only sent to
`api.hypixel.net`.

Set your Quick Forge reduction the same way, without editing the file:

```
/bzassist forge quickforge 20
```

Collection requirements are not checked: the profile endpoint does not expose collection tiers, so
the list assumes every recipe at or below your HOTM tier is unlocked. Recipes that need a collection
you have not reached will still be listed.

## NPC flips

`/bzassist npc` and the panel's **NPC** tab price products you can buy on the bazaar and sell to a
merchant. NPC sales have no tax and the merchant buys any quantity, so the list is about supply and
the daily cap, not about finding a buyer.

- **Instant buy** walks the ask book from the cheapest offer upward and takes only levels priced
  below the NPC price. The moment the next ask reaches the merchant price, the walk stops: that is
  the quantity you can buy before the flip stops being profitable. The tooltip shows that profitable
  book depth, the batch you can hold and fund, and the daily-cap time.
- **Buy order** sits one tick above the best bid, capped at the best ask. Its pace uses the bazaar's
  sell-side flow, which is how many units actually fill bids.
- **Profit per hour is capped by** the bazaar flow, the visible book depth and one inventory load
  (each treated as one cycle every three minutes), a manual ceiling of 60,000 items per hour for
  buying and selling, and the daily NPC cap. The cap is 500M coins per profile per day by default, resets at 00:00 UTC, and can
  be lowered in `config/bzassist.properties` for a new profile.
- **The row tag names the binding limit:** `[npc]`, `[vol]`, `[depth]`, `[click]`, `[coin]` or
  `[inv]`. The row suffix is the time to exhaust the daily cap at the shown pace; `24h+` means the
  reset arrives first.
- **NPC prices are bundled** from Hypixel's public item list, so the tab needs no second network
  feed. Only items that are also on the bazaar are included.

Example output at a 100M purse (prices, tags and batches move; the live list is ranked by the
best profit per hour):

```
[bzassist] NPC flips  prices 4s old · cap 500M/day
[bzassist] #1 Burning Eye  1K NPC  +197/ea  +3.8M/h BO  [vol]  cap 24h+
[bzassist] #2 Condensed Helianthus  4.5M NPC  +946.82K/ea  +3.8M/h BO  [vol]  cap 24h+
[bzassist] #3 Enchanted Wool  320 NPC  +76/ea  +3.52M/h BO  [inv]  cap 24h+
```

## NPC shop flips

`/bzassist shop` and the panel's **Shop** tab do the opposite of `/bzassist npc`: they buy stock from
an NPC merchant at a fixed price and sell it on the bazaar when the shop price is below the bazaar
price. Purchases are untaxed; bazaar sales pay the configured tax.

- **The catalog is separate from the sell prices.** `npc_buy_prices.json` holds 49 items across 54
  offers from the wiki's Bazaar/Profits NPC Buy Cost table. The Hypixel items API's
  `npc_sell_price` is what a merchant pays you, not what it charges, so `/bzassist npc` still uses
  `npc_prices.json` and this tab does not.
- **Every merchant offer is kept separate.** Iron, Gold, Sand and Ghast Tear, for example, are sold
  by more than one NPC at different prices and stocks. The optimizer buys the cheapest stock first,
  so the row's `NPC` figure is the blended cost of the batch; hover to see every merchant, price and
  stock.
- **Shop stock is a hard cap.** Most merchants sell 640 units per day per offer. The Builder's
  Enchanted Quartz offer is 16/day, and the shard offers are 4-10/day. Event-only shops (Sherry's
  ice, Brynmor's Packrat Shard) are excluded so the list does not pretend they are always open; the
  non-event Kiara/Sanger shard offers are included.
- **Two bazaar exits.** IS walks the bid book only while the after-tax bid clears the cheapest shop
  price. SO lists one tick under the best ask, then applies tax and uses the buy-side flow as its
  fill pace. A top of book more than 2× or less than 0.5× Hypixel's smoothed price is skipped, so a
  stale listing cannot create a fake flip.
- **Profit per hour is capped by** the combined shop stock per day, the chosen exit's weekly flow,
  the profitable bid depth for IS, one inventory load per three-minute cycle, the detected purse and
  a 60,000-items-per-hour manual ceiling. The batch is what the stock, flow, inventory, purse and
  `target_fill_hours` can support; a sell offer's expected fill time is in the hover card.
- **The row tag names the binding limit:** `[stock]`, `[sell]`, `[demand]`, `[depth]`, `[coin]`,
  `[inv]` or `[click]`. The row suffix is the exit and the combined daily stock, for example
  `SO · stock 4`. The stock is the merchants' own inventory, consumed offer by offer; it is not the
  `npc_daily_limit` that limits what you may earn selling to NPCs.
- **The catalog is curated, not live.** A newly added merchant item or a price/stock change needs an
  update to `npc_buy_prices.json`; the optimizer skips catalog ids that are not bazaar products.

Example output at a 100M purse (prices, tags and batches move; the live list is ranked by the best
profit per hour):

```
[bzassist] NPC shop flips  prices 4s old · 49 items · 54 offers
[bzassist] #1 Wolverine Shard  750K NPC  +287.9K/ea  +47.98K/h SO  [stock]  4/day
[bzassist] #2 Gecko Shard  600K NPC  +230.03K/ea  +38.34K/h SO  [stock]  4/day
[bzassist] #3 Black Widow Shard  500K NPC  +69.77K/ea  +17.44K/h SO  [stock]  6/day
```

## Craft flips

`/bzassist craft` and the panel's **Craft** tab find recipes whose output and every material are on
the bazaar. The bundled catalog has 322 recipes across 314 outputs, generated from the community
NEU item repository and filtered to bazaar-only inputs.

- **Four quotes per recipe:** IB→IS, IB→SO, BO→IS and BO→SO. **IB** walks the material ask books for
  the depth one craft consumes; **BO** prices materials one tick above the best bid, capped at the
  best ask. **IS** walks the output bid book and applies bazaar tax; **SO** lists the output one tick
  under the best ask and applies the same tax.
- **The row shows the best quote and its batch**, for example `BO->SO · 309`. Hovering shows profit
  per item, profit per hour, the material cost and after-tax revenue, all four quotes, both flow
  caps and the batch's expected sell time.
- **Profit per hour is capped by** the slower side's weekly flow, a manual ceiling of 600 crafts per
  hour, and the batch the purse, free inventory and `target_fill_hours` can support. The tag names
  the binding limit: `[mats]`, `[demand]`, `[click]`, `[coin]` or `[inv]`.
- **Price sanity:** an output quote is skipped when the top of the book is more than 2× or less than
  0.5× Hypixel's smoothed price, so a single stale listing cannot create a fake flip. A recipe is
  omitted when a material book is empty.
- **Collection requirements are not checked**, and the catalog is not recursive: it buys the listed
  materials from the bazaar rather than crafting intermediates first. Recipes that need a non-bazaar
  material are not in the catalog.

Example output at a 100M purse:

```
[bzassist] Craft flips  prices 4s old · 322 recipes · 1.25% tax
[bzassist] #1 Figstone  BO->SO  +127.69K/item  +44.81M/h  [coin]  309 items
[bzassist] #2 Precursor Apparatus  BO->SO  +67.22K/item  +40.33M/h  [coin]  565 items
[bzassist] #3 Braided Griffin Feather  IB->SO  +3.62M/item  +39.39M/h  [coin]  3 items
```

With a larger purse the same rows become market- or click-limited and their tags change to
`[mats]`, `[demand]`, `[click]` or `[inv]`. The batch is what the purse, free inventory and
`target_fill_hours` can support, not a promise that the whole book will fill.

## Bits shop

`/bzassist bits` prices every offer in Elizabeth's Bits Shop and ranks the top ten by **net coins per
bit**. Bazaar-traded offers are valued by selling the full quantity instantly into the bid book after
bazaar tax; Auction House offers use the current lowest BIN and deduct Hypixel's tiered BIN listing
fee plus the claim tax. Hover a row for the gross value, fees, listing count and the full item name.

```
[bzassist] Bits shop  30 priced · ranked by coins per bit
[bzassist] #1 Kat Flower  500b  →  741.5K  ·  1,483 c/b
[bzassist] #2 Colossal Experience B...  1,200b  →  1.76M  ·  1,470 c/b
[bzassist] #3 God Potion  1,500b  →  2.15M  ·  1,431 c/b
```

- The catalog covers 32 offers. Untradeable sacks and the cosmetic Abicase variants are excluded:
  the sacks cannot be sold, and every Abicase skin shares one auction tag with the others.
- Auction lowest BINs come from [SkyCofl](https://sky.coflnet.com/data) and are cached for five
  minutes, so repeated commands do not hammer the API. Items with no active BIN are left out and
  counted in the footer.
- The 64-block Inferno Fuel Block offer is priced as one purchase; the per-block cost is 56.25 bits.
  The Blaze Slayer IX discount is not modelled, so a Blaze 9 player gets more value than shown.
- Auction duration fees are not deducted (they are negligible above 1m coins), and the listing count
  in the hover warns you when the lowest BIN is a single thin listing.

## Commands

| Command | What it does |
| --- | --- |
| `/bzassist best [n]` | print the current top flips in chat (default 20, max 20) |
| `/bzassist refresh` | fetch the bazaar immediately |
| `/bzassist panel` | open the flip panel on live optimizer flips |
| `/bzassist panel stub` | open the same panel on fake rows, for layout work |
| `/bzassist daily` | realized profit today, yesterday, the last 24 hours and 7 days (00:00 EST days) |
| `/bzassist profit` | show the realized and pending profit totals |
| `/bzassist profit reset` | clear total, pending, cost basis and history (full reset) |
| `/bzassist pending reset` | clear pending sell offers only |
| `/bzassist tax <percent>` | set the bazaar sell tax used by the optimizer and forge |
| `/bzassist forge` | print the top 3 forge flips for your HOTM tier |
| `/bzassist forge hotm <1-10>` | set the HOTM tier used by `/bzassist forge` |
| `/bzassist forge quickforge <0-30>` | set the Quick Forge time reduction used by forge flips |
| `/bzassist npc` | print the top 3 bazaar-to-NPC flips |
| `/bzassist shop` | print the top 3 NPC shop-to-bazaar flips |
| `/bzassist craft` | print the top 3 bazaar crafting flips |
| `/bzassist bits` | rank the Bits Shop by net coins per bit |

There is no keybind and no plan/session command.

## Configuration

`config/bzassist.properties` is created on first launch. Every value is clamped to a sane range.

| Key | Default | Meaning |
| --- | --- | --- |
| `poll_interval_ms` | `20000` | fetch cadence while the Bazaar is open |
| `tax_percent` | `1.25` | bazaar sell tax, set with `/bzassist tax` |
| `panel_x`, `panel_y` | `-1` | remembered overlay position in GUI pixels; `-1` means beside the Bazaar |
| `target_fill_hours` | `1.0` | market flow one recommended order should cover |
| `max_fill_hours` | `6.0` | reject orders expected to take longer than this |
| `forge_hotm` | `0` | Heart of the Mountain tier for `/bzassist forge`; `0` means not set |
| `forge_time_reduction` | `0` | Quick Forge time reduction, set with `/bzassist forge quickforge` |
| `npc_daily_limit` | `500000000` | coins the profile may earn from NPC sales per day; lower it for a new profile |
| `hypixel_api_key` | empty | optional key used only to try reading HOTM from your profile |

Tax defaults to 1.25% because the overlay does not scan the confirm screen. Set it with
`/bzassist tax 1.125` for Bazaar Flipper I or `/bzassist tax 1.0` for II. Quick Forge is set with
`/bzassist forge quickforge <0-30>`; neither command requires a config edit.

The total, pending offers and cost basis are kept in `config/bzassist/profit.tsv`. Only a real
purchase creates cost: a filled buy order, a claimed buy order (`bought for`), or an instant buy.
Placing a buy order alone never becomes a purchase, and an unfilled or cancelled order never prices
a sale. A sell offer prices claimed stock first, oldest lot first, then a filled buy order whose item
claim was not seen. Units with no recorded cost stay unpriced and add nothing to pending or total,
never a fake loss. The live market is never used as a cost. A claim is matched to the
offer its quantity and after-tax price describe; a combined claim is accepted when its oldest-first
prefix accounts for the units and proceeds. A claim that does not fit exactly consumes the closest
offer, and a claim with no tracked offer is priced from recorded stock. An instant sell is priced
the same way. A one-decimal offer against a whole-coin claim is matched to
within 1.5 coins. `/bzassist profit reset` rewrites the ledger as a fresh zero; `/bzassist pending
reset` clears only pending.

The tracker also replays `logs/latest.log` on each world join. It applies only claim lines that fit a
recorded pending offer and were listed before the claim's own log time, so a claim whose setup line
was never seen is skipped, not guessed. A recovered claim is recorded at that log time, so it lands
in the right day. An offer with no known cost stays pending; it is never replayed, so it cannot be
consumed for zero. A line already applied, and a claim already seen live, are recorded in
`config/bzassist/replay.tsv` and are not counted again. Only the current `latest.log` is read; older
rotated logs are not. Version 5 clears offers listed before the upgrade, so a claim for one of those
older offers is not recovered.

The ledger is versioned. When a world first loads after an update from an older version, the old file
is copied to a versioned backup (for example, `profit.v3.tsv`), its cost basis and pending offers are
reset, and a positive running total is kept. A negative total from the old market-priced model is
reset to zero; a one-time chat notice explains it. A version 4 file keeps its total (even a real
loss), claimed basis, filled buy lots and gain history. Its unfilled orders and pending offers are
dropped because that version never saw a buy fill or a per-unit item-claim cost; a priced offer
returns its reserved cost to stock.

## Build from source

```bash
./gradlew build        # jar in build/libs/bzassist-<version>.jar
./gradlew runClient    # launch Minecraft 26.2 with the mod loaded
```

The first build downloads Gradle, Loom, Minecraft 26.2 and the assets into `~/.gradle`.

Releasing is a version bump: raise `version` in `gradle.properties`, add a `## [x.y.z]` section to
`CHANGELOG.md`, and push to `main`. The release workflow builds the jar and publishes it with that
changelog section as the notes.

## Documentation

- [docs/bazaar.md](docs/bazaar.md) — measured API facts, the price-field trap, ranking, filters and
  the sizing model.
- [docs/fonts.md](docs/fonts.md) — the FreeType text renderer used by the panel.
- [CHANGELOG.md](CHANGELOG.md) — what changed.

## Layout

```
src/main/java/dev/bzassist/BzAssist.java           common entrypoint, MOD_ID, MOD_VERSION, logger
src/client/java/dev/bzassist/client/               entrypoint, overlay, commands, text renderer
src/client/java/dev/bzassist/client/bazaar/        API client, pure flip engine, profile lookup
src/client/java/dev/bzassist/client/forge/         bundled forge catalog, pricing and the forge command
src/client/java/dev/bzassist/client/npc/           bundled NPC sell prices, bazaar-to-NPC pricing and command
src/client/java/dev/bzassist/client/npcbuy/        bundled NPC shop offers, shop-to-bazaar pricing and command
src/client/java/dev/bzassist/client/craft/         bundled crafting catalog, craft pricing and command
src/client/java/dev/bzassist/client/bits/          bundled bits shop catalog, pricing and the bits command
src/client/java/dev/bzassist/client/chat/          the coloured [bzassist] chat renderer
src/main/resources/fabric.mod.json                 mod metadata
src/main/resources/assets/bzassist/                icon, fonts, forge/crafting catalogs and NPC prices
src/main/resources/assets/bzassist/npc_buy_prices.json  curated NPC shop buy offers and daily stock
tools/catalogs/build_catalogs.py                   regenerates the crafting and NPC sell-price catalogs
```

The NPC shop buy catalog is curated from the wiki's NPC Buy Cost table rather than generated by
`build_catalogs.py`; update `npc_buy_prices.json` when a merchant changes a price or stock.

## Limitations

- Sign prefill only knows products in the current top 20. Opening the Custom Amount/Price button for
  any other bazaar product leaves the sign blank, rather than filling a number from another item.
- The purse is read from the scoreboard or the SkyBlock menu item. If neither is visible, the panel
  says so and sizes with a 1m fallback rather than pretending the quantity is optimal.
- Fill time is modelled from weekly traded volume and queue depth, not from observed fills. It is an
  estimate, not a promise.
- Undercut timing is estimated from the number of orders on each side; it is not observed.
- There is no price history, no automatic tax detection and no general open-order management. The
  panel is a snapshot of the current book; the profit tracker follows sell-offer confirmations so it
  can show pending profit.
- The profit tracker only sees orders and claims confirmed in chat while BzAssist is running. A sale
  whose units cannot be matched to a recorded buy adds no profit, rather than treating the whole
  payout as gain, and no claim popup is drawn.
- The claim popup is anchored at the cursor when the claim arrives and draws over the open screen,
  so closing the Bazaar within its one-second life cuts the animation short.
- Forge collection requirements are not modelled, and Quick Forge is a manual percentage rather than
  a per-level setting. HOTM itself has to be set by hand because Hypixel no longer exposes it.
- Auction-priced forge rows use the lowest active BIN. Their profit/h is also capped by observed
  sales per day; until that lookup lands it assumes 1 sale/day and the tooltip says so. A thin lowest
  listing can be the only one available. The Auction House duration fee is not modelled.
- NPC profit/h uses a 60,000-items-per-hour manual ceiling and a 500M/day NPC cap. Both are
  estimates: the real pace depends on travel, clicks and the profile's cap. NPC prices are bundled,
  so a newly added merchant item is missing until the catalog is regenerated.
- NPC shop prices and daily stocks are bundled from the wiki's NPC Buy Cost table and are curated,
  not fetched live. Event-only offers are excluded, a price or stock change needs a catalog update,
  and the stock cap is a daily estimate. Shop purchases are treated as untaxed and the bazaar sale
  uses the configured tax.
- Craft recipes come from the community NEU repository. Collection requirements are not checked,
  recipes needing a non-bazaar material are omitted, and the model does not craft intermediates
  first. A craft flip also assumes the visible top of the output book is real; a thin or stale
  listing can be the only one available, and sell offers may need relisting to fill.
- Bits Shop value is based on the lowest active BIN, which can be a single thin listing, and the
  Auction House duration fee is not modelled. The player's bits balance and Fame Rank are not read.
- Untradeable sacks and cosmetic Abicase variants are not in the bits catalog, and values for items
  with no active BIN are unavailable until someone lists one.
- No in-game visual verification has been performed for this rewrite in the build environment; the
  source compiles and produces the jar.

## License

CC0-1.0. The bundled Inter font is under the SIL Open Font License, see `tools/fonts/OFL.txt`; the
Lucide icon font is ISC, see `src/main/resources/assets/bzassist/fonts/lucide.LICENSE.txt`. The forge
recipe data is derived from the community SkyForge/NEU forge datasets (names, durations, requirements
and materials). Auction prices are provided by [SkyCofl](https://sky.coflnet.com/data).

BzAssist is not affiliated with Hypixel or Mojang.
