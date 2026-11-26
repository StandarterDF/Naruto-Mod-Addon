#!/usr/bin/env python3
"""Static combo report for the Naruto addon (read-only).

Collects the authoritative table from ComboLayout.LAYOUT, the click/shift/hold
arms from ComboGroup, and the registered ability paths from NarutoAbilities.
Reports duplicate combos, unregistered paths, group carrier collisions and
missing four-key prefixes, then writes tmp/combo_report.md.

Usage:
    python combo_report.py
    python combo_report.py --check     # exit 1 when problems are found
"""

import argparse
import re
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
ABILITIES = ROOT / "src/main/java/com/sekwah/narutoaddon/abilities"
LAYOUT_JAVA = ABILITIES / "ComboLayout.java"
GROUP_JAVA = ABILITIES / "ComboGroup.java"
REGISTRY_JAVA = ABILITIES / "NarutoAbilities.java"
OUT = ROOT / "tmp/combo_report.md"

LAYOUT_RE = re.compile(r'"(\d+) ([a-z0-9_]+)"')
GROUP_RE = re.compile(
    r'group\(\s*(\d+)L?\s*,\s*"([a-z0-9_]+)"\s*,\s*("([a-z0-9_]+)"|null)\s*,'
    r'\s*("([a-z0-9_]+)"|null)\s*\)'
)
REGISTER_RE = re.compile(r'ABILITY\.register\(\s*"([a-z0-9_]+)"')
REQUIRE_RE = re.compile(r'require\(\s*"([a-z0-9_]+)"\s*,\s*"([a-z0-9_]+)"')


def read(path):
    return path.read_text(encoding="utf-8", errors="replace") if path.exists() else ""


def parse_layout():
    rows = []
    for combo, path in LAYOUT_RE.findall(read(LAYOUT_JAVA)):
        rows.append((combo, path))
    return rows


def parse_groups():
    groups = []
    for combo, click, _shift_group, shift, _hold_group, hold in GROUP_RE.findall(
        read(GROUP_JAVA)
    ):
        groups.append((combo, click, shift or "", hold or ""))
    require = REQUIRE_RE.findall(read(GROUP_JAVA))
    return groups, require


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="exit 1 on problems")
    args = parser.parse_args()
    if not LAYOUT_JAVA.exists():
        print(f"ERROR: missing {LAYOUT_JAVA.relative_to(ROOT)}")
        return 1

    layout = parse_layout()
    groups, require = parse_groups()
    registered = set(REGISTER_RE.findall(read(REGISTRY_JAVA)))

    problems = []
    combos = Counter(c for c, _ in layout)
    paths = Counter(p for _, p in layout)
    for combo, count in combos.items():
        if count > 1:
            problems.append(f"combo {combo} appears {count} times in ComboLayout")
    for path, count in paths.items():
        if count > 1:
            problems.append(f"ability path {path} appears {count} times in ComboLayout")

    group_members = set()
    for combo, click, shift, hold in groups:
        for member in (click, shift, hold):
            if member:
                group_members.add(member)

    layout_paths = set(paths)
    for path in sorted(layout_paths - registered):
        problems.append(f"layout path {path} has no ABILITY.register entry")
    no_combo = sorted(registered - layout_paths - group_members)

    group_combos = defaultdict(list)
    for combo, click, shift, hold in groups:
        group_combos[combo].append((click, shift, hold))
    for combo, arms in group_combos.items():
        if combo in combos:
            problems.append(f"group combo {combo} is also a plain layout combo")

    by_length = Counter(len(c) for c, _ in layout)
    prefixes = set(combos) | {combo for combo, *_ in groups}
    for combo, path in layout:
        if len(combo) >= 5 and combo[:4] not in prefixes:
            problems.append(f"{combo} {path}: no four-key prefix {combo[:4]}")

    lines = [
        "# Combo report",
        "",
        f"- Layout entries: **{len(layout)}**",
        f"- Registered abilities: **{len(registered)}**",
        f"- Combo groups: **{len(groups)}** (arms: {len(group_members)})",
        f"- Group requirements: {len(require)}",
        "",
        "## By length",
        "",
        "| Keys | Combos |",
        "| --- | ---: |",
    ]
    for length in sorted(by_length):
        lines.append(f"| {length} | {by_length[length]} |")

    lines += [
        "",
        "## Layout",
        "",
        "| Combo | Ability path | Registered |",
        "| --- | --- | --- |",
    ]
    for combo, path in sorted(layout, key=lambda row: (len(row[0]), row[0])):
        lines.append(f"| {combo} | {path} | {'yes' if path in registered else 'NO'} |")

    lines += [
        "",
        "## Combo groups",
        "",
        "| Combo | Click | Shift | Hold |",
        "| --- | --- | --- | --- |",
    ]
    for combo, click, shift, hold in sorted(groups, key=lambda row: row[0]):
        lines.append(f"| {combo} | {click} | {shift or '-'} | {hold or '-'} |")

    lines += ["", "## Abilities without a combo (often intentional)", ""]
    lines += [f"- {path}" for path in no_combo] or ["- none"]

    lines += ["", "## Problems", ""]
    lines += [f"- {p}" for p in sorted(set(problems))] if problems else ["- none"]

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for p in sorted(set(problems)):
        print(f"ERROR: {p}")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(layout)} combos, {len(groups)} groups, "
        f"{len(set(problems))} problems"
    )
    return 1 if problems else 0


if __name__ == "__main__":
    raise SystemExit(main())
