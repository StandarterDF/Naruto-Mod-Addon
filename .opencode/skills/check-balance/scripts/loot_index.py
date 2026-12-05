#!/usr/bin/env python3
"""One-page index of every place an item can come from.

The four loot files of the project (loot modifiers, chest tables, trade offers and
boss milestones) answer "where is this item" separately, and each uses its own
maths. This script merges the first two into a single table with the real chance
per opening, so a balance pass does not have to recompute weights by hand.

Usage (run from the project root, venv interpreter):

    python .opencode/skills/check-balance/scripts/loot_index.py
    python .opencode/skills/check-balance/scripts/loot_index.py --item scroll_sharingan
    python .opencode/skills/check-balance/scripts/loot_index.py --missing
    python .opencode/skills/check-balance/scripts/loot_index.py --json > tmp/loot.json

Chances are per single opening of the listed table (one chest, one fishing catch).
A chest with several containers multiplies the number of attempts, not the chance.
Trade, raid rewards and boss milestones live in Java and are listed in SKILL.md
rather than parsed here.
"""

from __future__ import annotations

import argparse
import glob
import json
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "..", ".."))
MODIFIERS = os.path.join(ROOT, "src/main/resources/data/narutoaddon/loot_modifiers")
CHESTS = os.path.join(ROOT, "src/main/resources/data/narutoaddon/loot_tables/chests")
ITEMS_JAVA = os.path.join(
    ROOT, "src/main/java/com/sekwah/narutoaddon/item/NarutoItems.java"
)


def load(path: str):
    with open(path, encoding="utf-8") as handle:
        return json.load(handle)


def walk_strings(node, key: str):
    """Yield every value stored under `key` anywhere in a nested JSON structure."""
    if isinstance(node, dict):
        for name, value in node.items():
            if name == key and isinstance(value, str):
                yield value
            else:
                yield from walk_strings(value, key)
    elif isinstance(node, list):
        for value in node:
            yield from walk_strings(value, key)


def condition_label(document) -> str:
    tables = sorted(set(walk_strings(document.get("conditions", []), "loot_table_id")))
    fragments = []
    for condition in document.get("conditions", []):
        fragments.extend(
            condition.get("contains", []) if isinstance(condition, dict) else []
        )
    parts = []
    if tables:
        parts.append(", ".join(t.replace("minecraft:", "") for t in tables))
    if fragments:
        parts.append("path~" + "+".join(sorted(set(fragments))))
    milestones = sorted(set(walk_strings(document.get("conditions", []), "milestone")))
    if milestones:
        parts.append("milestone=" + ",".join(milestones))
    return " | ".join(parts) if parts else "?"


def modifier_rows():
    rows = []
    for path in sorted(glob.glob(os.path.join(MODIFIERS, "*.json"))):
        name = os.path.splitext(os.path.basename(path))[0]
        document = load(path)
        entries = document.get("entries", [])
        total = sum(max(0, entry.get("weight", 1)) for entry in entries)
        chance = float(document.get("chance", 1.0))
        if not entries or total <= 0:
            continue
        for entry in entries:
            weight = max(0, entry.get("weight", 1))
            if weight <= 0:
                continue
            rows.append(
                {
                    "item": entry.get("item", "?").replace("narutoaddon:", ""),
                    "source": name,
                    "condition": condition_label(document),
                    "chance": chance * weight / total,
                    "weight": weight,
                    "kind": "loot_modifier",
                }
            )
    return rows


def chest_rows():
    rows = []
    for path in sorted(glob.glob(os.path.join(CHESTS, "*.json"))):
        name = "chests/" + os.path.splitext(os.path.basename(path))[0]
        document = load(path)
        for pool in document.get("pools", []):
            entries = [
                entry
                for entry in pool.get("entries", [])
                if entry.get("type", "minecraft:item") in ("minecraft:item", "item")
            ]
            total = sum(max(0, entry.get("weight", 1)) for entry in entries)
            if total <= 0:
                continue
            pool_chance = 1.0
            for condition in pool.get("conditions", []):
                if condition.get("condition") == "minecraft:random_chance":
                    pool_chance *= float(condition.get("chance", 1.0))
            for entry in entries:
                item = entry.get("name") or entry.get("item")
                if not item:
                    continue
                weight = max(0, entry.get("weight", 1))
                if weight <= 0:
                    continue
                rows.append(
                    {
                        "item": item.replace("narutoaddon:", ""),
                        "source": name,
                        "condition": "pool chance %.2f" % pool_chance
                        if pool_chance < 1.0
                        else "",
                        "chance": pool_chance * weight / total,
                        "weight": weight,
                        "kind": "chest",
                    }
                )
    return rows


def registered_items():
    """Item ids of the addon, from the registry calls in NarutoItems."""
    with open(ITEMS_JAVA, encoding="utf-8") as handle:
        source = handle.read()
    ids = set(re.findall(r'ITEMS\.register\("([a-z0-9_]+)"(?!\s*\+)', source))
    ids |= {
        "scroll_" + name for name in re.findall(r'createScroll\("([a-z0-9_]+)"', source)
    }
    return ids


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--item", help="only this item id (without namespace)")
    parser.add_argument(
        "--missing",
        action="store_true",
        help="items the addon registers but no loot table mentions",
    )
    parser.add_argument("--json", action="store_true", help="machine-readable output")
    args = parser.parse_args()

    rows = modifier_rows() + chest_rows()
    if args.item:
        rows = [
            row for row in rows if row["item"] == args.item.replace("narutoaddon:", "")
        ]

    if args.missing:
        known = {row["item"] for row in modifier_rows() + chest_rows()}
        for item in sorted(registered_items() - known):
            print(item)
        return 0

    if args.json:
        json.dump(rows, sys.stdout, ensure_ascii=False, indent=2)
        print()
        return 0

    rows.sort(key=lambda row: (row["item"], -row["chance"]))
    current = None
    for row in rows:
        if row["item"] != current:
            current = row["item"]
            print("\n%s" % current)
        print(
            "  %6.2f%%  %-24s %s"
            % (row["chance"] * 100.0, row["source"], row["condition"])
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
