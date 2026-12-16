#!/usr/bin/env python3
"""Random bug-hunt target generator for the Naruto Mod Addon.

Picks one random target (technique, combo group, item, mode note or system
mechanic) straight from the project sources, validates it against the source
file it came from, and prints it. Used by the Bug Hunter agent to choose what
to attack; the catalog is parsed from the sources on every run, so a stale
catalog cannot hide a moved or renamed target.

Usage (always through the project venv):

    .\\.venv\\Scripts\\python.exe tools\\random_target.py                 # one random target, JSON
    .\\.venv\\Scripts\\python.exe tools\\random_target.py --text          # one random target, readable
    .\\.venv\\Scripts\\python.exe tools\\random_target.py --seed 42       # reproducible draw
    .\\.venv\\Scripts\\python.exe tools\\random_target.py --list          # categories with counts
    .\\.venv\\Scripts\\python.exe tools\\random_target.py --category item # all items
    .\\.venv\\Scripts\\python.exe tools\\random_target.py --check fireball
    .\\.venv\\Scripts\\python.exe tools\\random_target.py --selftest 50
"""

from __future__ import annotations

import argparse
import json
import random
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java" / "com" / "sekwah" / "narutoaddon"
MODES_DIR = ROOT / "notes" / "modes"

NARUTO_ABILITIES = SRC / "abilities" / "NarutoAbilities.java"
COMBO_GROUP = SRC / "abilities" / "ComboGroup.java"
NARUTO_ITEMS = SRC / "item" / "NarutoItems.java"

# System mechanics of the addon that are not registry entries: the name is
# human-readable, the needle is a symbol that must exist in the source file.
SYSTEM_TARGETS = [
    (
        "Shadow clones (entity, AI, renderer)",
        "clones",
        "entity/ShadowCloneEntity.java",
        "ShadowCloneEntity",
    ),
    ("Worker shift AI", "clones", "entity/ai/WorkerJob.java", "WorkerJob"),
    (
        "NinjaData capabilities and @Sync",
        "sync",
        "capabilities/NinjaData.java",
        "@Sync",
    ),
    (
        "Data sync trackers",
        "sync",
        "trackers/MasteryDataSyncTracker.java",
        "MasteryDataSyncTracker",
    ),
    ("Friends / allies SavedData", "friends", "friends/Friends.java", "Friends"),
    ("Skill tree nodes", "skills", "skills/Skill.java", "Skill"),
    (
        "Skill tree gating of abilities",
        "skills",
        "abilities/AbilityUnlocks.java",
        "AbilityUnlocks",
    ),
    (
        "Mastery curve and discounts",
        "mastery",
        "abilities/mastery/Mastery.java",
        "Mastery",
    ),
    (
        "Supply chest menu",
        "chest",
        "menu/SupplyChestContainer.java",
        "SupplyChestContainer",
    ),
    (
        "World gen and structures",
        "worldgen",
        "world/NarutoWorldGen.java",
        "NarutoWorldGen",
    ),
    (
        "Earth wall saved data",
        "worldgen",
        "world/EarthWallSavedData.java",
        "EarthWallSavedData",
    ),
    (
        "Chakra sensing",
        "sensing",
        "abilities/jutsus/ChakraSensingAbility.java",
        "ChakraSensing",
    ),
    ("Ore sense", "sensing", "abilities/jutsus/OreSenseAbility.java", "OreSense"),
    (
        "Kamui dimension and phase",
        "kamui",
        "abilities/jutsus/KamuiJutsuAbility.java",
        "Kamui",
    ),
    (
        "Kamui chunk generator",
        "kamui",
        "world/KamuiChunkGenerator.java",
        "KamuiChunkGenerator",
    ),
    ("Player tick events", "events", "events/PlayerEvents.java", "PlayerEvents"),
    (
        "Packet handler (network)",
        "network",
        "network/PacketHandler.java",
        "PacketHandler",
    ),
    (
        "Debug command /naruto debug",
        "commands",
        "commands/NarutoDebugCommand.java",
        "NarutoDebugCommand",
    ),
    ("Addon config options", "config", "config/NarutoConfig.java", "NarutoConfig"),
    (
        "Entity registration and attributes",
        "entities",
        "entity/NarutoEntities.java",
        "NarutoEntities",
    ),
]


def _read(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="replace")


def parse_abilities() -> list[dict]:
    """All ABILITY.register("id", ...) entries in NarutoAbilities.java."""
    entries = []
    text = _read(NARUTO_ABILITIES)
    for lineno, line in enumerate(text.splitlines(), start=1):
        m = re.search(r'ABILITY\.register\("([^"]+)"', line)
        if m:
            entries.append(
                {
                    "category": "ability",
                    "name": m.group(1),
                    "id": m.group(1),
                    "file": str(NARUTO_ABILITIES.relative_to(ROOT)),
                    "line": lineno,
                    "needle": f'"{m.group(1)}"',
                }
            )
    return entries


def parse_combo_groups() -> list[dict]:
    """All group(combo, click, shift, hold) calls in ComboGroup.java."""
    entries = []
    text = _read(COMBO_GROUP)
    for lineno, line in enumerate(text.splitlines(), start=1):
        m = re.search(r'group\((\d+)L,\s*"([^"]+)"', line)
        if m:
            combo, click = m.group(1), m.group(2)
            entries.append(
                {
                    "category": "combo_group",
                    "name": f"combo {combo} ({click})",
                    "id": click,
                    "file": str(COMBO_GROUP.relative_to(ROOT)),
                    "line": lineno,
                    "needle": f'"{click}"',
                }
            )
    return entries


def parse_items() -> list[dict]:
    """Own ITEMS.register("id", ...) plus base aliases in NarutoItems.java."""
    entries = []
    text = _read(NARUTO_ITEMS)
    for lineno, line in enumerate(text.splitlines(), start=1):
        m = re.search(r'ITEMS\.register\("([^"]+)"', line)
        if m:
            entries.append(
                {
                    "category": "item",
                    "name": m.group(1),
                    "id": m.group(1),
                    "file": str(NARUTO_ITEMS.relative_to(ROOT)),
                    "line": lineno,
                    "needle": f'"{m.group(1)}"',
                }
            )
            continue
        m = re.search(r"=\s*com\.sekwah\.narutomod\.item\.NarutoItems\.(\w+)", line)
        if m:
            entries.append(
                {
                    "category": "item",
                    "name": f"{m.group(1)} (base alias)",
                    "id": m.group(1),
                    "file": str(NARUTO_ITEMS.relative_to(ROOT)),
                    "line": lineno,
                    "needle": f"NarutoItems.{m.group(1)}",
                }
            )
    return entries


def parse_modes() -> list[dict]:
    """Mode notes 01-08 in notes/modes/."""
    entries = []
    for path in sorted(MODES_DIR.glob("0*.md")):
        entries.append(
            {
                "category": "mode",
                "name": path.stem,
                "id": path.name,
                "file": str(path.relative_to(ROOT)),
                "line": 1,
                "needle": None,  # existence + non-empty is enough for a note
            }
        )
    return entries


def system_entries() -> list[dict]:
    entries = []
    for name, cat, rel, symbol in SYSTEM_TARGETS:
        path = SRC / rel
        entries.append(
            {
                "category": cat,
                "name": name,
                "id": rel,
                "file": str(path.relative_to(ROOT)),
                "line": 1,
                "needle": symbol,
            }
        )
    return entries


def build_catalog() -> list[dict]:
    return (
        parse_abilities()
        + parse_combo_groups()
        + parse_items()
        + parse_modes()
        + system_entries()
    )


def validate(entry: dict) -> bool:
    """The source file must exist, be non-empty, and contain the needle."""
    path = ROOT / entry["file"]
    if not path.is_file():
        return False
    text = _read(path)
    if not text.strip():
        return False
    needle = entry.get("needle")
    return needle is None or needle in text


def pick(catalog: list[dict], rng: random.Random) -> dict:
    return rng.choice(catalog)


def find(catalog: list[dict], key: str) -> list[dict]:
    key = key.lower()
    return [e for e in catalog if e["id"].lower() == key or e["name"].lower() == key]


def print_entry(entry: dict, as_json: bool) -> None:
    entry = dict(entry)
    entry["validated"] = validate(entry)
    entry.pop("needle", None)
    if as_json:
        print(json.dumps(entry, ensure_ascii=False))
    else:
        print(f"[{entry['category']}] {entry['name']} (id: {entry['id']})")
        print(f"  file: {entry['file']}:{entry['line']}")
        print(f"  validated: {entry['validated']}")


def cmd_list(catalog: list[dict], category: str | None) -> int:
    if category:
        matches = [e for e in catalog if e["category"] == category]
        if not matches:
            print(f"category '{category}' not found", file=sys.stderr)
            return 1
        for e in sorted(matches, key=lambda e: (e["name"], e["id"])):
            print(f"{e['category']}\t{e['id']}\t{e['file']}:{e['line']}\t{e['name']}")
        return 0
    counts: dict[str, int] = {}
    for e in catalog:
        counts[e["category"]] = counts.get(e["category"], 0) + 1
    for cat in sorted(counts):
        print(f"{cat}: {counts[cat]}")
    print(f"total: {len(catalog)}")
    return 0


def cmd_check(catalog: list[dict], key: str) -> int:
    matches = find(catalog, key)
    if not matches:
        print(f"target '{key}' not in catalog", file=sys.stderr)
        return 1
    for e in matches:
        ok = validate(e)
        print(f"{e['category']}\t{e['id']}\t{e['file']}:{e['line']}\tvalidated={ok}")
        if not ok:
            return 1
    return 0


def cmd_selftest(catalog: list[dict], n: int, seed: int | None) -> int:
    rng = random.Random(seed) if seed is not None else random.SystemRandom()
    if not catalog:
        print("catalog is empty", file=sys.stderr)
        return 1
    categories = {e["category"] for e in catalog}
    if len(categories) < 2:
        print(f"catalog has only one category: {categories}", file=sys.stderr)
        return 1
    drawn_categories = set()
    for i in range(n):
        entry = pick(catalog, rng)
        if not validate(entry):
            print(
                f"selftest {i + 1}/{n}: FAILED validation of {entry['category']}/{entry['id']} ({entry['file']})",
                file=sys.stderr,
            )
            return 1
        drawn_categories.add(entry["category"])
    if len(drawn_categories) < 2:
        print(
            f"selftest: only {len(drawn_categories)} category drawn in {n} picks",
            file=sys.stderr,
        )
        return 1
    print(
        f"selftest OK: {n} picks validated, {len(drawn_categories)} categories drawn, catalog={len(catalog)} entries in {len(categories)} categories"
    )
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Random bug-hunt target generator")
    parser.add_argument(
        "--seed", type=int, help="reproducible draw (default: system entropy)"
    )
    parser.add_argument(
        "--json", action="store_true", help="print JSON (default output format)"
    )
    parser.add_argument(
        "--text", action="store_true", help="print readable text instead of JSON"
    )
    parser.add_argument("--list", action="store_true", help="category counts")
    parser.add_argument("--category", help="list all entries of one category")
    parser.add_argument(
        "--check", metavar="ID_OR_NAME", help="validate a specific target"
    )
    parser.add_argument(
        "--selftest", type=int, metavar="N", help="draw and validate N random targets"
    )
    args = parser.parse_args(argv)

    catalog = build_catalog()
    rng = random.Random(args.seed) if args.seed is not None else random.SystemRandom()

    if args.list or args.category:
        return cmd_list(catalog, args.category)
    if args.check:
        return cmd_check(catalog, args.check)
    if args.selftest is not None:
        return cmd_selftest(catalog, args.selftest, args.seed)

    entry = pick(catalog, rng)
    print_entry(entry, as_json=not args.text)
    return 0 if validate(entry) else 1


if __name__ == "__main__":
    sys.exit(main())
