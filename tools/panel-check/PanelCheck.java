/**
 * Headless checks for the flip panel geometry and the item name table. No game or GPU needed.
 *
 * <pre>
 * ./gradlew build --console=plain
 * JAVA_HOME=".../jdk-25" CP="build/classes/java/client;build/classes/java/main;build/resources/main;build/forge-check/gson.jar"
 * "$JAVA_HOME/bin/javac" -cp "$CP" -d build/panel-check tools/panel-check/PanelCheck.java
 * "$JAVA_HOME/bin/java" -cp "build/panel-check;$CP" PanelCheck
 * </pre>
 */
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.bzassist.client.bazaar.ItemNameTable;
import dev.bzassist.client.ui.FlipEntry;
import dev.bzassist.client.ui.ForgeMaterial;
import dev.bzassist.client.ui.ForgeShoppingList;
import dev.bzassist.client.ui.PanelTab;
import dev.bzassist.client.ui.PopupPlacement;
import dev.bzassist.client.ui.ProfitPopup;
import dev.bzassist.client.ui.UiLayout;
import dev.bzassist.client.ui.UiTheme;

public final class PanelCheck {
	public static void main(String[] args) throws Exception {
		UiLayout.Rect panel = UiLayout.panel(800, 600, 10, 10);
		check(panel.width() == 272, "panel width: " + panel.width());
		check(panel.height() == 495, "panel height includes every block: " + panel.height());
		check(UiLayout.panelWidth(960) == UiTheme.PANEL_WIDTH, "wide screens use the full width");
		check(UiLayout.panelWidth(640) == 217, "narrow screens shrink: " + UiLayout.panelWidth(640));
		check(UiLayout.rowCount(600) == UiTheme.MAX_ROWS, "tall windows show every row");
		check(UiLayout.rowCount(360) == 6, "720p shows six rows: " + UiLayout.rowCount(360));
		check(UiLayout.rowCount(320) == 4, "small windows show four rows: " + UiLayout.rowCount(320));
		check(UiLayout.rowCount(240) == UiTheme.MIN_ROWS, "tiny windows keep the minimum: "
				+ UiLayout.rowCount(240));

		for (int height = 240; height <= 1080; height += 15) {
			UiLayout.Rect swept = UiLayout.panel(960, height, 0, 0);
			check(swept.bottom() <= height - 4, "panel fits a " + height + "px window: bottom "
					+ swept.bottom());
		}

		UiLayout.Rect wide = UiLayout.panel(960, 540, 0, 0);
		check(wide.width() == UiTheme.PANEL_WIDTH, "1080p width: " + wide.width());
		check(wide.height() <= 540 - UiTheme.SCREEN_MARGIN * 2, "1080p panel fits the screen");

		UiLayout.Rect content = UiLayout.content(panel);
		check(content.x() > panel.x() && content.right() < panel.right(), "content inside border");
		check(UiLayout.titleBar(panel).height() == UiTheme.HEADER_HEIGHT, "header height");
		check(UiLayout.tabBar(panel).y() == UiLayout.divider(panel).bottom(), "tabs below divider");
		check(UiLayout.columnHeader(panel).y() == UiLayout.tabBar(panel).bottom(),
				"column header below tabs");
		check(UiLayout.list(panel).y() == UiLayout.columnHeader(panel).bottom(),
				"rows below column header");
		check(UiLayout.list(panel).bottom() <= UiLayout.footer(panel).y(), "rows end above footer");
		check(UiLayout.visibleRows(UiLayout.list(panel)) == UiTheme.MAX_ROWS,
				"twelve visible rows: " + UiLayout.visibleRows(UiLayout.list(panel)));
		check(UiLayout.footer(panel).bottom() + UiTheme.BOTTOM_PADDING == panel.bottom(),
				"footer sits on the bottom padding");
		check(UiLayout.brandTile(panel).x() == content.x(), "brand starts the content column");
		check(UiLayout.brandTile(panel).bottom() <= UiLayout.titleBar(panel).bottom(),
				"brand fits the header");
		check(UiLayout.closeButton(panel).right() == content.right(), "close sits on the right");
		check(UiLayout.closeButton(panel).bottom() <= UiLayout.titleBar(panel).bottom(),
				"close fits the header");

		UiLayout.Rect bar = UiLayout.tabBar(panel);
		check(UiLayout.tabAt(panel, bar.x() + 10, bar.y() + 5) == PanelTab.BAZAAR, "bazaar tab hit");

		for (PanelTab tab : PanelTab.values()) {
			UiLayout.Rect rect = UiLayout.tab(panel, tab.ordinal());
			check(UiLayout.tabAt(panel, rect.x() + rect.width() / 2.0, rect.y() + 5) == tab,
					tab + " tab hit");
			check(rect.right() <= bar.right() && rect.x() >= bar.x(), tab + " tab inside the strip");
		}

		check(PanelTab.values().length == 5, "five tabs: " + PanelTab.values().length);
		check(UiLayout.tabAt(panel, bar.x() + 3, bar.y() + 1) == PanelTab.BAZAAR,
				"tab strip margin is clickable");
		check(UiLayout.tabAt(panel, UiLayout.tab(panel, 2).x() + 5, bar.bottom() - 1) == PanelTab.NPC,
				"lower tab strip margin is clickable");
		check(UiLayout.tabAt(panel, bar.x() + 10, bar.bottom() + 2) == null, "outside tab strip");

		UiLayout.Rect copy = UiLayout.copyButton(panel);
		check(UiLayout.footer(panel).contains(copy.x(), copy.y()), "copy button in footer");
		check(copy.bottom() <= UiLayout.footer(panel).bottom(), "copy button fits footer");

		UiLayout.Rect list = UiLayout.list(panel);
		check(UiLayout.rowAt(list, 0, 20, list.x() + 5, list.y() + 5) == 0, "first row hit");
		check(UiLayout.rowAt(list, 0, 20, list.x() + 5, list.y() + UiTheme.ROW_HEIGHT + 5) == 1,
				"second row hit");
		check(UiLayout.rowAt(list, 0, 20, list.x() - 2, list.y() + 5) == -1, "outside rows");
		check(UiLayout.scrollThumb(list, 0, 12, 20).bottom() <= list.bottom(), "thumb inside list");

		ForgeMaterial mithril = new ForgeMaterial("ENCHANTED_MITHRIL", "Enchanted Mithril", 2);
		ForgeMaterial plate = new ForgeMaterial("PERFECT_PLATE", "Perfect Plate", 3);
		FlipEntry first = new FlipEntry("Tungsten Key", 0, 0, 0, 9_690_330, 0,
				true, "demand", "30s", List.of(mithril, plate), true);
		FlipEntry second = new FlipEntry("Refined Umber", 0, 0, 0, 3_258_880, 0,
				false, "slots", "1h", List.of(new ForgeMaterial("ENCHANTED_MITHRIL",
						"Enchanted Mithril", 4)), true);
		FlipEntry bazaar = new FlipEntry("Wither Catalyst", 64, 100, 110, 500, 0.1,
				false, "flow");

		check(first.hourly(), "forge row hourly");
		check(first.constraintTag().equals("demand"), "forge demand tag");
		check(second.constraintTag().equals("slots"), "forge slot tag");
		check(bazaar.constraintTag().equals("flow"), "bazaar flow tag");

		String listText = ForgeShoppingList.build(List.of(first, second, bazaar));
		check(listText.contains("6x Enchanted Mithril"), "materials aggregate by id: " + listText);
		check(listText.contains("3x Perfect Plate"), "second material retained: " + listText);
		check(listText.contains("One craft of each listed flip"), "shopping list heading: " + listText);
		check(ForgeShoppingList.build(List.of(bazaar)).isEmpty(), "no forge materials means no list");

		Map<String, String> names;

		try (InputStream in = new FileInputStream(
				"build/resources/main/assets/bzassist/item-names.json")) {
			names = ItemNameTable.read(in);
		}

		check(names.size() > 1800, "bundled name table covers the bazaar: " + names.size());
		check(ItemNameTable.display(names, "ENCHANTMENT_STRONG_MANA_5").equals("Strong Vitality V"),
				"renamed enchantment uses the in-game name: "
						+ ItemNameTable.display(names, "ENCHANTMENT_STRONG_MANA_5"));
		check(ItemNameTable.display(names, "ENCHANTMENT_STRONG_MANA_10").equals("Strong Vitality X"),
				"roman level kept: " + ItemNameTable.display(names, "ENCHANTMENT_STRONG_MANA_10"));
		check(ItemNameTable.display(names, "FINE_AMBER_GEM").equals("Fine Amber Gemstone"),
				"gemstone product is named: " + ItemNameTable.display(names, "FINE_AMBER_GEM"));
		check(ItemNameTable.display(names, "ROCK_GEMSTONE").equals("Dwarven Geode"),
				"rock gemstone is a real item: " + ItemNameTable.display(names, "ROCK_GEMSTONE"));
		check(ItemNameTable.display(names, "ENCHANTMENT_TURBO_ROSE_3").equals("Turbo-Rose III"),
				"hyphenated enchantment: " + ItemNameTable.display(names, "ENCHANTMENT_TURBO_ROSE_3"));
		check(ItemNameTable.display(names, "ENCHANTMENT_COUNTER_STRIKE_3").equals("Counter-Strike III"),
				"unresolved level inherits the renamed base: "
						+ ItemNameTable.display(names, "ENCHANTMENT_COUNTER_STRIKE_3"));
		check("Starborn Shard".equals(names.get("SHARD_STARBORN")),
				"shard uses its own name, not a neighbour's: " + names.get("SHARD_STARBORN"));
		check("Wither Spectre Shard".equals(names.get("SHARD_WITHER_SPECTER")),
				"spectre spelling: " + names.get("SHARD_WITHER_SPECTER"));
		check("Abyssal Lanternfish Shard".equals(names.get("SHARD_ABYSSAL_LANTERN")),
				"lanternfish spelling: " + names.get("SHARD_ABYSSAL_LANTERN"));
		check("End Stone Protector Shard".equals(names.get("SHARD_ENDSTONE_PROTECTOR")),
				"end stone spelling: " + names.get("SHARD_ENDSTONE_PROTECTOR"));
		check("Cinderbat Shard".equals(names.get("SHARD_CINDER_BAT")),
				"cinderbat spelling: " + names.get("SHARD_CINDER_BAT"));
		check("Stridersurfer Shard".equals(names.get("SHARD_STRIDER_SURFER")),
				"stridersurfer spelling: " + names.get("SHARD_STRIDER_SURFER"));
		check("XYZ Shard".equals(names.get("SHARD_XYZ")),
				"acronym shard stays uppercase: " + names.get("SHARD_XYZ"));
		check("Inkling Shard".equals(names.get("SHARD_NIGHT_SQUID")),
				"renamed mob shard: " + names.get("SHARD_NIGHT_SQUID"));
		check("Packrat Shard".equals(names.get("SHARD_PACKRAT_SKULL")),
				"renamed shard drops the skull: " + names.get("SHARD_PACKRAT_SKULL"));
		check("Seashine Shard".equals(names.get("SHARD_SEA_SHINE")),
				"seashine is one word: " + names.get("SHARD_SEA_SHINE"));
		check("Flipflopper Shard".equals(names.get("SHARD_FLIP_FLOPPER")),
				"flipflopper is one word: " + names.get("SHARD_FLIP_FLOPPER"));
		check("Field Mouse Shard".equals(names.get("SHARD_PEST")),
				"pest was renamed: " + names.get("SHARD_PEST"));
		check("Earthworm Shard".equals(names.get("SHARD_TERMITE")),
				"termite was renamed: " + names.get("SHARD_TERMITE"));
		check("Beetle Shard".equals(names.get("SHARD_CROPEETLE")),
				"cropeetle was renamed: " + names.get("SHARD_CROPEETLE"));
		check("Bogged Shard".equals(names.get("SHARD_SEA_ARCHER")),
				"sea archer was renamed: " + names.get("SHARD_SEA_ARCHER"));
		check("Inferno Demonlord Shard".equals(names.get("SHARD_BURNINGSOUL")),
				"burningsoul was renamed: " + names.get("SHARD_BURNINGSOUL"));

		Set<String> shardNames = new HashSet<>();

		for (Map.Entry<String, String> entry : names.entrySet()) {
			if (entry.getKey().startsWith("SHARD_")) {
				check(shardNames.add(entry.getValue()), "two shards share a name: " + entry.getValue());
			}
		}

		for (Map.Entry<String, String> entry : names.entrySet()) {
			check(!entry.getValue().trim().equalsIgnoreCase("gemstone"),
					"category is not an item: " + entry.getKey());
			check(!entry.getValue().trim().equalsIgnoreCase("gemstones"),
					"category is not an item: " + entry.getKey());
		}

		check(ItemNameTable.display(Map.of(), "SHARD_WIKI_TIKI").equals("Wiki Tiki Shard"),
				"shard derivation: " + ItemNameTable.display(Map.of(), "SHARD_WIKI_TIKI"));
		check(ItemNameTable.display(Map.of(), "ENCHANTMENT_CHAMPION_2").equals("Champion II"),
				"enchantment derivation: " + ItemNameTable.display(Map.of(), "ENCHANTMENT_CHAMPION_2"));
		check(ItemNameTable.display(Map.of(), "ENCHANTMENT_CURSE_OF_VANISHING_1")
						.equals("Curse of Vanishing I"),
				"minor words lowercased: " + ItemNameTable.display(Map.of(),
						"ENCHANTMENT_CURSE_OF_VANISHING_1"));
		check(ItemNameTable.display(Map.of("ODD", "Mining"), "ODD").equals("Odd"),
				"category labels are rejected from the table");
		check(ItemNameTable.display(names, null).equals("?"), "null id");

		check(ProfitPopup.labelFor(2_300_000).equals("+2.3m"), "big gain label: "
				+ ProfitPopup.labelFor(2_300_000));
		check(ProfitPopup.labelFor(-1_500).equals("-1.5k"), "loss label: "
				+ ProfitPopup.labelFor(-1_500));
		check(ProfitPopup.SIZE >= 10.5F && ProfitPopup.SIZE <= 13.5F, "popup stays small: "
				+ ProfitPopup.SIZE);
		int big = ProfitPopup.colorFor(2_000_000, 1.0F);
		int small = ProfitPopup.colorFor(300, 1.0F);
		check(((big >> 8) & 0xFF) > ((big >> 16) & 0xFF), "big gain is green");
		check(((small >> 16) & 0xFF) > 0xE0, "small gain stays near white");
		int loss = ProfitPopup.colorFor(-800, 1.0F);
		check(((loss >> 16) & 0xFF) > ((loss >> 8) & 0xFF), "any loss is red");
		ProfitPopup popup = new ProfitPopup(20_000, 100, 100, 0L);
		check(!popup.expired(500_000_000L), "popup alive at half a second");
		check(popup.expired(1_000_000_000L), "popup gone at one second");
		check(popup.alpha(0L) == 0.0F, "starts transparent");
		check(popup.alpha(90_000_000L) > 0.95F, "pops in quickly");
		check(Math.abs(popup.alpha(500_000_000L) - 1.0F) < 0.01F, "holds fully visible");
		check(popup.alpha(950_000_000L) < 0.25F, "fades out late");
		check(popup.alpha(1_000_000_000L) == 0.0F, "popup is fully transparent at the end");
		check(popup.rise(0L) == 0.0F, "starts above the cursor");
		check(popup.rise(900_000_000L) > 20.0F, "moves enough to notice: "
				+ popup.rise(900_000_000L));
		check(popup.rise(900_000_000L) <= 30.0F, "rise stays small: " + popup.rise(900_000_000L));
		check(popup.rise(900_000_000L) > popup.rise(200_000_000L), "popup rises");
		check(popup.entryOffset(0L) > 0.0F, "settles in from below");
		check(popup.entryOffset(150_000_000L) == 0.0F, "entrance ends quickly");
		ProfitPopup quiet = new ProfitPopup(100, 100, 100, 0L);
		quiet.merge(500);
		check(quiet.amount() == 600.0, "merged claims sum: " + quiet.amount());

		ProfitPopup firstSlot = new ProfitPopup(100, 100, 300, 0L);
		check(PopupPlacement.place(300, 42, 24, 500, List.of()) == 300, "first popup at the cursor");
		check(PopupPlacement.place(300, 42, 24, 500, List.of(firstSlot)) == 258,
				"second popup takes the slot above");
		List<ProfitPopup> twoSlots = List.of(firstSlot, new ProfitPopup(100, 100, 258, 0L));
		check(PopupPlacement.place(300, 42, 24, 500, twoSlots) == 216,
				"third popup takes the next slot above");
		check(PopupPlacement.place(28, 42, 24, 500, List.of(new ProfitPopup(100, 100, 28, 0L))) == 70,
				"no room above means the next number goes below");
		check(PopupPlacement.place(476, 42, 24, 500, List.of(new ProfitPopup(100, 100, 476, 0L))) == 434,
				"near the bottom the next number goes above");
		List<ProfitPopup> topBlocked = List.of(new ProfitPopup(100, 100, 66, 0L),
				new ProfitPopup(100, 100, 24, 0L));
		check(PopupPlacement.place(66, 42, 24, 500, topBlocked) == 108,
				"both upward slots blocked: the next number goes below instead of colliding");
		List<ProfitPopup> fiveSlots = List.of(new ProfitPopup(100, 100, 300, 0L),
				new ProfitPopup(100, 100, 258, 0L), new ProfitPopup(100, 100, 216, 0L),
				new ProfitPopup(100, 100, 174, 0L), new ProfitPopup(100, 100, 132, 0L));
		check(PopupPlacement.place(300, 42, 24, 500, fiveSlots) == 342,
				"a full upward side uses the other side");

		System.out.println("PanelCheck OK");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
