#!/usr/bin/env python3
"""Regenerate the bundled NPC prices and crafting recipes.

Sources:
  * Hypixel's public items resource for npc_sell_price and display names.
  * Hypixel's public bazaar for the current product ids.
  * NotEnoughUpdates-REPO item files for crafting grids.

Only recipes whose output and every input are bazaar products are kept, because a craft flip must
never need an Auction House purchase. Run from the repository root:

    python tools/catalogs/build_catalogs.py

The script caches downloaded item files in build/catalog-cache/ so reruns are cheap. It writes
src/main/resources/assets/bzassist/npc_prices.json and crafting.json.
"""

from __future__ import annotations

import concurrent.futures
import json
import os
import re
import time
import urllib.error
import urllib.request
from collections import OrderedDict

BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar"
ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items"
NEU_TREE_URL = "https://api.github.com/repos/NotEnoughUpdates/NotEnoughUpdates-REPO/git/trees/master?recursive=1"
NEU_RAW = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/items/"
CACHE = os.path.join("build", "catalog-cache", "neu-items")
RESOURCES = os.path.join("src", "main", "resources", "assets", "bzassist")


def get_json(url: str):
    request = urllib.request.Request(url, headers={"User-Agent": "bzassist-catalog/1.0"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.loads(response.read().decode("utf-8"))


def safe_name(url: str) -> str:
    return re.sub(r"[^A-Za-z0-9_.-]", "_", url.rsplit("/", 1)[-1])


def fetch_item(url: str) -> str:
    destination = os.path.join(CACHE, safe_name(url))

    if os.path.exists(destination) and os.path.getsize(destination) > 0:
        return "cached"

    for attempt in range(4):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "bzassist-catalog/1.0"})
            with urllib.request.urlopen(request, timeout=30) as response:
                data = response.read()

            if data and data.lstrip()[:1] in (b"{", b"["):
                os.makedirs(CACHE, exist_ok=True)
                with open(destination, "wb") as output:
                    output.write(data)
                return "ok"

            return "bad"
        except urllib.error.HTTPError as error:
            if error.code == 404:
                return "404"
            time.sleep(1.5 * (attempt + 1))
        except Exception:
            time.sleep(1.0 * (attempt + 1))

    return "fail"


def resolve(token: str, ids: set[str]):
    """Return (bazaar id, quantity) for one NEU ingredient, or None."""
    if token in ids and (":" not in token or token.rsplit(":", 1)[0] not in ids):
        return token, 1

    if ":" in token:
        name, quantity = token.rsplit(":", 1)

        try:
            count = int(quantity)
        except ValueError:
            return None

        if count <= 0:
            return None

        if name in ids:
            return name, count

        if name.replace("-", ":") in ids:
            return name.replace("-", ":"), count

        return None

    return (token, 1) if token in ids else None


def main() -> None:
    bazaar = get_json(BAZAAR_URL)
    products = bazaar["products"]
    ids = set(products)

    items = get_json(ITEMS_URL)["items"]
    npc = {
        item["id"]: item["npc_sell_price"]
        for item in items
        if item.get("id") in ids and item.get("npc_sell_price")
    }

    tree = get_json(NEU_TREE_URL)["tree"]
    files = {
        entry["path"].rsplit("/", 1)[-1][:-5]: entry["path"]
        for entry in tree
        if entry["path"].startswith("items/") and entry["path"].endswith(".json")
    }

    targets = {}

    for product_id in ids:
        if product_id in files:
            targets[product_id] = NEU_RAW + files[product_id]

        if ":" in product_id:
            dashed = product_id.replace(":", "-")

            if dashed in files:
                targets[product_id + "\0dash"] = NEU_RAW + files[dashed]

    print(f"fetching {len(targets)} NEU item files...")
    results: dict[str, int] = {}

    with concurrent.futures.ThreadPoolExecutor(max_workers=16) as pool:
        for result in pool.map(fetch_item, targets.values()):
            results[result] = results.get(result, 0) + 1

    print("NEU fetch:", results)

    recipes = []

    for filename in os.listdir(CACHE):
        try:
            with open(os.path.join(CACHE, filename), encoding="utf-8") as source:
                item = json.load(source)
        except Exception:
            continue

        if not isinstance(item, dict):
            continue

        output = item.get("internalname") or filename[:-5]

        if output not in ids:
            continue

        grids = []

        if isinstance(item.get("recipes"), list):
            grids.extend(item["recipes"])

        if isinstance(item.get("recipe"), dict):
            grids.append(item["recipe"])

        for grid in grids:
            if not isinstance(grid, dict) or grid.get("type", "crafting") != "crafting":
                continue

            slots = [grid.get(key) for key in
                     ("A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3") if grid.get(key)]

            if not slots:
                continue

            count = int(grid.get("count") or 1)

            if count <= 0:
                continue

            inputs = OrderedDict()
            valid = True

            for slot in slots:
                resolved = resolve(slot, ids)

                if resolved is None:
                    valid = False
                    break

                material, quantity = resolved
                inputs[material] = inputs.get(material, 0) + quantity

            if not valid:
                continue

            recipes.append({
                "id": output,
                "count": count,
                "inputs": [{"id": key, "qty": value} for key, value in inputs.items()],
            })

    seen = set()
    unique = []

    for recipe in recipes:
        key = (recipe["id"], recipe["count"],
               tuple(sorted((entry["id"], entry["qty"]) for entry in recipe["inputs"])))

        if key in seen:
            continue

        seen.add(key)
        unique.append(recipe)

    unique.sort(key=lambda recipe: (
        recipe["id"], recipe["count"],
        tuple((entry["id"], entry["qty"]) for entry in recipe["inputs"])
    ))
    npc = {key: npc[key] for key in sorted(npc)}

    os.makedirs(RESOURCES, exist_ok=True)

    with open(os.path.join(RESOURCES, "crafting.json"), "w", encoding="utf-8", newline="\n") as output:
        json.dump({"recipes": unique}, output, ensure_ascii=False, indent=1)
        output.write("\n")

    with open(os.path.join(RESOURCES, "npc_prices.json"), "w", encoding="utf-8", newline="\n") as output:
        json.dump({"prices": npc}, output, ensure_ascii=False, indent=1)
        output.write("\n")

    print(f"wrote {len(unique)} recipes and {len(npc)} NPC prices")


if __name__ == "__main__":
    main()
