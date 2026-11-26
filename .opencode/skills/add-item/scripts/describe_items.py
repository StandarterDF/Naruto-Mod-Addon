#!/usr/bin/env python3
"""Collect every item description from the addon's lang files (read-only).

Groups keys like ``item.narutoaddon.<id>.<suffix>`` by item and prints the
English/Russian name and detail lines, so a new sword or scroll can follow the
existing style. Writes tmp/item_descriptions.md.

Usage:
    python describe_items.py
    python describe_items.py --kind sword       # sword|armor|scroll|food|other
"""

import argparse
import json
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
LANG = ROOT / "src/main/resources/assets/narutoaddon/lang"
OUT = ROOT / "tmp/item_descriptions.md"

KIND_WORDS = {
    "sword": (
        "sword",
        "blade",
        "katana",
        "scythe",
        "kiba",
        "nuibari",
        "kabutowari",
        "samehada",
        "grass_cutter",
        "chakra_blade",
        "bone_blade",
    ),
    "armor": (
        "armor",
        "headband",
        "flak",
        "vest",
        "cloak",
        "mask",
        "plate",
        "helmet",
        "chestplate",
        "leggings",
        "boots",
    ),
    "scroll": ("scroll",),
    "food": ("ramen", "onigiri", "dango", "curry", "pill", "food"),
}


def load(name):
    path = LANG / name
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}


def kind_of(item_id):
    for kind, words in KIND_WORDS.items():
        if any(word in item_id for word in words):
            return kind
    return "other"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kind", choices=("sword", "armor", "scroll", "food", "other"))
    args = parser.parse_args()

    en, ru = load("en_us.json"), load("ru_ru.json")
    grouped = defaultdict(dict)
    for key, value in en.items():
        if not key.startswith("item."):
            continue
        parts = key.split(".")
        if len(parts) < 3:
            continue
        item_id = ".".join(parts[:3])
        suffix = ".".join(parts[3:]) or "name"
        grouped[item_id][suffix] = (value, ru.get(key, ""))

    items = [
        (item_id, details)
        for item_id, details in grouped.items()
        if args.kind is None or kind_of(item_id.split(".")[-1]) == args.kind
    ]
    items.sort()

    lines = [
        "# Item descriptions",
        "",
        f"- Items found: **{len(items)}**"
        + (f" (kind: {args.kind})" if args.kind else ""),
        "- Source: `assets/narutoaddon/lang/en_us.json` + `ru_ru.json`",
        "",
    ]
    missing = []
    for item_id, details in items:
        lines.append(f"## `{item_id}` — {kind_of(item_id.split('.')[-1])}")
        lines.append("")
        for suffix, (en_text, ru_text) in sorted(details.items()):
            lines.append(f"- **{suffix}** (EN): {en_text}")
            lines.append(f"  (RU): {ru_text or '(missing)'}")
            if not ru_text:
                missing.append(f"{item_id}.{suffix}")
        lines.append("")

    if missing:
        lines += ["## Missing RU", ""] + [f"- {key}" for key in missing]

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    if not en or not ru:
        print(f"ERROR: missing or empty lang files in {LANG.relative_to(ROOT)}")
    for key in missing[:10]:
        print(f"WARN: missing RU: {key}")
    if len(missing) > 10:
        print(f"WARN: ... and {len(missing) - 10} more missing RU")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(items)} items, {len(missing)} missing RU"
    )
    return 1 if not en or not ru else 0


if __name__ == "__main__":
    raise SystemExit(main())
