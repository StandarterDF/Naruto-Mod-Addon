#!/usr/bin/env python3
"""Scroll reachability and drop-rate sanity check (read-only).

Every ability:<path> in Skill.SCROLL_GATED must have a scroll_<path> item and that
item must appear in at least one loot table / loot modifier. Rough per-pool
weights are reported so a secret technique is neither everywhere nor unreachable.

Report: tmp/scroll_economy.md
"""

import argparse
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SKILL = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/Skill.java"
ITEMS = ROOT / "src/main/java/com/sekwah/narutoaddon/item/NarutoItems.java"
DATA = ROOT / "src/main/resources/data"
OUT = ROOT / "tmp/scroll_economy.md"

GATED_RE = re.compile(r"SCROLL_GATED\s*=\s*Set\.of\((.*?)\);", re.S)
STRING_RE = re.compile(r'"([^"]+)"')
SCROLL_RE = re.compile(r'createScroll\(\s*"([a-z0-9_]+)"')
SPECIAL = {"ability:kamui_phasing": "kamui"}


def read(path):
    return path.read_text(encoding="utf-8", errors="replace") if path.exists() else ""


def pool_chance(node, needle):
    """Rough chance from JSON loot pools containing the scroll id."""
    chances = []
    if isinstance(node, dict):
        if "pools" in node and isinstance(node["pools"], list):
            for pool in node["pools"]:
                entries = pool.get("entries", []) if isinstance(pool, dict) else []
                weights = [
                    (e.get("name") == needle, float(e.get("weight", 1)))
                    for e in entries
                    if isinstance(e, dict)
                ]
                total = sum(w for _, w in weights)
                if total:
                    hit = sum(w for is_hit, w in weights if is_hit)
                    if hit:
                        chances.append(hit / total)
        for value in node.values():
            chances.extend(pool_chance(value, needle))
    elif isinstance(node, list):
        for value in node:
            chances.extend(pool_chance(value, needle))
    return chances


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.parse_args()

    match = GATED_RE.search(read(SKILL))
    gated = sorted(STRING_RE.findall(match.group(1))) if match else []
    scrolls = set(SCROLL_RE.findall(read(ITEMS)))
    if not gated:
        print(f"ERROR: no SCROLL_GATED keys parsed from {SKILL.relative_to(ROOT)}")
    if not scrolls:
        print(f"WARN: no createScroll calls parsed from {ITEMS.relative_to(ROOT)}")

    loot_files = sorted(DATA.rglob("*.json")) if DATA.exists() else []
    rows = []
    warns = []
    for key in gated:
        knowledge = SPECIAL.get(key, key.split(":", 1)[-1])
        item_id = f"scroll_{knowledge}"
        registered = knowledge in scrolls
        found_in = []
        chances = []
        for path in loot_files:
            text = read(path)
            if item_id not in text:
                continue
            found_in.append(path.relative_to(ROOT).as_posix())
            try:
                chances.extend(pool_chance(json.loads(text), f"narutoaddon:{item_id}"))
                chances.extend(pool_chance(json.loads(text), item_id))
            except ValueError:
                continue
        best = max(chances, default=None)
        rows.append((key, item_id, registered, found_in, best))
        if not registered:
            warns.append(f"{key}: no scroll item {item_id}")
        if not found_in:
            warns.append(f"{key}: {item_id} not found in any loot table/modifier")
        if best is not None and best > 0.25:
            warns.append(f"{key}: estimated drop chance {best:.0%} is very common")
        if best is not None and best < 0.005:
            warns.append(
                f"{key}: estimated drop chance {best:.2%} is almost unreachable"
            )

    lines = [
        "# Scroll economy",
        "",
        f"- Scroll-gated abilities: **{len(gated)}**, registered scrolls: **{len(scrolls)}**",
        "- Chance is a rough per-pool weight ratio, not a full loot simulation.",
        "",
        "| Ability key | Scroll | Registered | Loot files | Est. chance |",
        "| --- | --- | --- | --- | --- |",
    ]
    for key, item_id, registered, found, chance in rows:
        lines.append(
            f"| {key} | `{item_id}` | {'yes' if registered else 'NO'} | "
            f"{len(found)} | {f'{chance:.2%}' if chance is not None else '-'} |"
        )
    lines += ["", "## Details", ""]
    for key, item_id, _, found, _ in rows:
        lines.append(
            f"- `{key}` → {item_id}: {', '.join(found) or 'no loot reference'}"
        )
    lines += ["", "## Warnings", ""] + [f"- {w}" for w in warns] or ["- none"]

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for w in warns[:20]:
        print(f"WARN: {w}")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(rows)} gated abilities, {len(warns)} warnings"
    )
    return 1 if not gated else 0


if __name__ == "__main__":
    raise SystemExit(main())
