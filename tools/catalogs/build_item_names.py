#!/usr/bin/env python3
"""Regenerate the bundled bazaar display names.

Bazaar product ids are internal: levels, renames and legacy names are not visible in them.
``ENCHANTMENT_STRONG_MANA_5`` is sold as **Strong Vitality V**, and the old ``GEMSTONE`` label is a
GUI category, not a product. Guessing a name from the id therefore produces text no player can find
in the Bazaar.

Sources, most authoritative first:
  * Hypixel's public items resource, which carries the official display name for most products.
  * NotEnoughUpdates-REPO item files, which name the products the items resource omits
    (enchanted books, gemstones, essences, attribute shards) and follow in-game renames.

The result is ``src/main/resources/assets/bzassist/item-names.json``: ``{ "PRODUCT_ID": "Name" }``.
Only products that could be named from a real source are written; the client still has a last-resort
derivation for ids added after a release.

Run from the repository root:

    python tools/catalogs/build_item_names.py
"""

from __future__ import annotations

import concurrent.futures
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar"
ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items"
NEU_TREE_URL = (
    "https://api.github.com/repos/NotEnoughUpdates/NotEnoughUpdates-REPO/git/trees/master?recursive=1"
)
NEU_RAW = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/items/"
CACHE = os.path.join("build", "catalog-cache", "neu-names")
BAZAAR_PROBE = os.path.join("build", "bazaar-probe.json")
ITEMS_PROBE = os.path.join("build", "items-probe.json")
TREE_PROBE = os.path.join("build", "neu-tree-rec.json")
OUT = os.path.join("src", "main", "resources", "assets", "bzassist", "item-names.json")

# Names that are categories or placeholder slots in the Bazaar GUI. They must never be shown as an
# item, whatever source claims otherwise.
REJECTED = {
    "gemstone",
    "gemstones",
    "mining",
    "farming",
    "combat",
    "woods & fishes",
    "oddities",
    "enchanting",
    "enchantments",
    "enchantment",
}

# Shards whose id no longer matches the in-game name: renames, one-word spellings and split
# compounds. Verified against the Hypixel SkyBlock wiki's shard pages.
SHARD_NAMES = {
    "SHARD_ABYSSAL_LANTERN": "Abyssal Lanternfish Shard",
    "SHARD_BURNINGSOUL": "Inferno Demonlord Shard",
    "SHARD_CINDER_BAT": "Cinderbat Shard",
    "SHARD_CROPEETLE": "Beetle Shard",
    "SHARD_ENDSTONE_PROTECTOR": "End Stone Protector Shard",
    "SHARD_FLIP_FLOPPER": "Flipflopper Shard",
    "SHARD_NIGHT_SQUID": "Inkling Shard",
    "SHARD_PACKRAT_SKULL": "Packrat Shard",
    "SHARD_PEST": "Field Mouse Shard",
    "SHARD_SEA_ARCHER": "Bogged Shard",
    "SHARD_SEA_SHINE": "Seashine Shard",
    "SHARD_STRIDER_SURFER": "Stridersurfer Shard",
    "SHARD_TERMITE": "Earthworm Shard",
    "SHARD_WITHER_SPECTER": "Wither Spectre Shard",
    "SHARD_XYZ": "XYZ Shard",
}

COLOR = re.compile("\u00a7.")
LEVEL = re.compile(r"^(.+\S)\s+([IVXL]+|\d+)$")
ENCHANTMENT = re.compile(r"^ENCHANTMENT_(.+)_(\d+)$")


def request(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "bzassist-catalog/1.0"})
    with urllib.request.urlopen(req, timeout=60) as response:
        return response.read()


def get_json(url: str):
    return json.loads(request(url).decode("utf-8"))


def cached_json(path: str, url: str):
    if os.path.exists(path):
        with open(path, encoding="utf-8") as handle:
            return json.load(handle)

    data = get_json(url)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(data, handle)
    return data


def strip(text: str) -> str:
    if not text:
        return ""

    text = COLOR.sub("", text)
    return "".join(ch for ch in text if ord(ch) >= 0x20).strip()


def probe(path: str):
    if not os.path.exists(path):
        return None

    with open(path, encoding="utf-8") as handle:
        return json.load(handle)


def bazaar_ids() -> set[str]:
    try:
        return set(get_json(BAZAAR_URL)["products"])
    except Exception as error:
        cached = probe(BAZAAR_PROBE)

        if cached:
            print(f"bazaar fetch failed ({error}); using {BAZAAR_PROBE}")
            return set(cached["products"])

        raise


def official_names() -> dict[str, str]:
    try:
        items = get_json(ITEMS_URL)["items"]
    except Exception as error:
        cached = probe(ITEMS_PROBE)

        if not cached:
            raise

        print(f"items fetch failed ({error}); using {ITEMS_PROBE}")
        items = cached["items"]

    return {item["id"]: strip(item.get("name", "")) for item in items if item.get("id")}


def neu_ids() -> set[str]:
    tree = cached_json(TREE_PROBE, NEU_TREE_URL)
    return {
        entry["path"][len("items/") : -len(".json")]
        for entry in tree["tree"]
        if entry["path"].startswith("items/") and entry["path"].endswith(".json")
    }


def safe_name(items_id: str) -> str:
    return re.sub(r"[^A-Za-z0-9_.-]", "_", items_id) + ".json"


def fetch_neu(items_id: str, ids: set[str]) -> dict | None:
    """The NEU item file for a bazaar id, or None when NEU does not carry it."""

    destination = os.path.join(CACHE, safe_name(items_id))

    if os.path.exists(destination):
        try:
            with open(destination, encoding="utf-8") as handle:
                return json.load(handle)
        except (json.JSONDecodeError, OSError):
            pass

    if items_id not in ids:
        return None

    url = NEU_RAW + urllib.parse.quote(items_id, safe="") + ".json"

    for attempt in range(4):
        try:
            data = json.loads(request(url).decode("utf-8"))
            os.makedirs(CACHE, exist_ok=True)
            with open(destination, "w", encoding="utf-8") as handle:
                json.dump(data, handle)
            return data
        except urllib.error.HTTPError as error:
            if error.code == 404:
                return None
            time.sleep(1.5 * (attempt + 1))
        except Exception:
            time.sleep(1.0 * (attempt + 1))

    return None


def variants(product_id: str) -> list[str]:
    """NEU file ids that can hold ``product_id``.

    Enchanted books live under ``<ENCHANTMENT>;<level>``; attribute shards under
    ``ATTRIBUTE_SHARD_<NAME>;<tier>``. Everything else normally uses the bazaar id itself.
    """

    names = [product_id]
    enchantment = re.fullmatch(r"ENCHANTMENT_(.+)_(\d+)", product_id)

    if enchantment:
        names.append(f"{enchantment.group(1)};{enchantment.group(2)}")

    shard = re.fullmatch(r"SHARD_(.+)", product_id)

    if shard:
        names.append(f"ATTRIBUTE_SHARD_{shard.group(1)};1")

    return names


def from_neu(item: dict) -> str:
    display = strip(item.get("displayname", ""))

    # Enchanted books are just "Enchanted Book"; the product is the enchantment written in the lore.
    # Only a line that ends in a level is accepted, so a description can never become a name.
    if item.get("itemid") == "minecraft:enchanted_book":
        for line in (strip(entry) for entry in item.get("lore", [])):
            match = LEVEL.fullmatch(line)

            if match:
                return line

    return display


MINOR_WORDS = {"a", "an", "and", "for", "from", "in", "of", "on", "the", "to", "with"}


def shard_name(product: str) -> str:
    """Every shard is ``<Name> Shard``; the id is the source, not the old NEU file."""

    words = [word.lower() for word in product[6:].split("_")]
    titled = [
        word if index and word in MINOR_WORDS else word[:1].upper() + word[1:]
        for index, word in enumerate(words)
    ]
    return " ".join(titled) + " Shard"


def roman(value: int) -> str:
    text = ""

    for number, symbol in ((10, "X"), (9, "IX"), (5, "V"), (4, "IV"), (1, "I")):
        while value >= number:
            text += symbol
            value -= number

    return text


def inherit_enchantment_levels(products: set[str], resolved: dict[str, str]) -> int:
    """Names an unresolved level from a resolved sibling, keeping renames and hyphens."""

    bases: dict[str, str] = {}

    for product, name in resolved.items():
        product_match = ENCHANTMENT.fullmatch(product)
        name_match = LEVEL.fullmatch(name)

        if product_match and name_match:
            bases.setdefault(product_match.group(1), name_match.group(1))

    added = 0

    for product in sorted(products - set(resolved)):
        match = ENCHANTMENT.fullmatch(product)

        if not match or match.group(1) not in bases:
            continue

        level = int(match.group(2))

        if level < 1:
            # Zero-level ids are dead placeholders kept in the API with no orders.
            continue

        resolved[product] = f"{bases[match.group(1)]} {roman(level)}"
        added += 1

    return added


def main() -> int:
    products = bazaar_ids()
    official = official_names()
    ids = neu_ids()
    resolved: dict[str, str] = {}

    for product in sorted(products):
        name = official.get(product, "")

        if name and name.lower() not in REJECTED:
            resolved[product] = name

    pending = [product for product in sorted(products) if product not in resolved]
    # Shard display names come from their ids plus the overrides above; NEU's old attribute-shard
    # files carry wrong display names (SHARD_STARBORN was labelled "Sun Fish Shard").
    missing = [
        product
        for product in pending
        if not product.startswith("SHARD_") and any(name in ids for name in variants(product))
    ]
    print(f"{len(products)} products, {len(resolved)} official, {len(missing)} to fetch from NEU")

    def work(product: str):
        for candidate in variants(product):
            item = fetch_neu(candidate, ids)

            if item:
                return product, from_neu(item)

        return product, ""

    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        for product, name in pool.map(work, missing):
            if name and name.lower() not in REJECTED:
                resolved[product] = name

    inherited = inherit_enchantment_levels(products, resolved)
    print(f"named {inherited} enchantment level(s) from a resolved sibling")

    shards = [product for product in products if product.startswith("SHARD_")]

    for product in shards:
        resolved[product] = SHARD_NAMES.get(product) or shard_name(product)

    overridden = sum(1 for product in SHARD_NAMES if product in products)
    print(f"named {len(shards)} shards ({overridden} with a verified spelling)")

    unresolved = sorted(products - set(resolved))
    print(f"resolved {len(resolved)} of {len(products)}; {len(unresolved)} stay derived")
    print("still unnamed:", ", ".join(unresolved[:20]))

    rejected = sorted(
        (product, name) for product, name in resolved.items() if name.lower() in REJECTED
    )

    if rejected:
        print(f"category labels rejected: {len(rejected)}")

        for product, name in rejected[:20]:
            print(f"  {product} -> {name!r}")

    os.makedirs(os.path.dirname(OUT), exist_ok=True)

    with open(OUT, "w", encoding="utf-8", newline="\n") as handle:
        json.dump({key: value.strip() for key, value in sorted(resolved.items())}, handle,
                  indent=0, ensure_ascii=False)
        handle.write("\n")

    print(f"wrote {OUT} ({os.path.getsize(OUT)} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
