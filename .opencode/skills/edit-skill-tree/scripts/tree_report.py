#!/usr/bin/env python3
"""Static balance report for the addon's skill tree (read-only).

Parses Skill.java the same way tools/skilltree_preview.py does and reports node
counts per branch, total/maximum chain cost, duplicate ids and cells, dangling
prerequisites, unlock keys and missing language keys. Writes
tmp/skill_tree_report.md. Nothing is edited and the game is not launched.

Usage:
    python tree_report.py
"""

import argparse
import json
import re
from collections import Counter, defaultdict
from functools import lru_cache
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SKILL_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/Skill.java"
LANG = ROOT / "src/main/resources/assets/narutoaddon/lang"
OUT = ROOT / "tmp/skill_tree_report.md"

DECL_RE = re.compile(
    r'(?s)(node|unlock)\(\s*"([a-z0-9_]+)"\s*,\s*SkillBranch\.([A-Z_]+)\s*,\s*'
    r"(-?\d+)\s*,\s*(-?\d+)\s*,\s*(\d+)\s*,(.*?)\)\s*;"
)
STRING_RE = re.compile(r'"([^"]+)"')
EFFECT_RE = re.compile(r"SkillEffect\.(\w+)")


def xp_at_level(level):
    """Cumulative vanilla Minecraft XP needed to reach a level."""
    if level <= 15:
        return level * level + 6 * level
    if level <= 30:
        return int(2.5 * level * level - 40.5 * level + 360)
    return int(4.5 * level * level - 162.5 * level + 2220)


def level_for_xp(xp):
    if xp <= 0:
        return 0
    for level in range(1, 1001):
        if xp_at_level(level) > xp:
            return level - 1
    return 1000


def parse_nodes(text):
    nodes = []
    for kind, path, branch, x, y, cost, rest in DECL_RE.findall(text):
        strings = STRING_RE.findall(rest)
        effect = EFFECT_RE.search(rest)
        node = {
            "kind": kind,
            "path": path,
            "branch": branch,
            "x": int(x),
            "y": int(y),
            "cost": int(cost),
            "unlock": strings[0] if kind == "unlock" and strings else "",
            "effect": effect.group(1) if effect else "",
            "requires": strings[1:] if kind == "unlock" else strings,
        }
        nodes.append(node)
    return nodes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check", action="store_true", help="exit 1 on structural problems"
    )
    args = parser.parse_args()
    if not SKILL_JAVA.exists():
        print(f"ERROR: missing {SKILL_JAVA.relative_to(ROOT)}")
        return 1

    text = SKILL_JAVA.read_text(encoding="utf-8", errors="replace")
    nodes = parse_nodes(text)
    points_java = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/SkillPoints.java"
    pm = (
        re.search(
            r"XP_PER_POINT\s*=\s*(\d+)",
            points_java.read_text(encoding="utf-8", errors="replace"),
        )
        if points_java.exists()
        else None
    )
    xp_per_point = int(pm.group(1)) if pm else 10
    if not pm:
        print(f"WARN: XP_PER_POINT not parsed, assuming {xp_per_point}")
    by_path = {n["path"]: n for n in nodes}
    lang_files = {}
    for name in ("en_us.json", "ru_ru.json"):
        path = LANG / name
        lang_files[name] = (
            json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
        )

    problems = []
    ids = Counter(n["path"] for n in nodes)
    for path, count in ids.items():
        if count > 1:
            problems.append(f"duplicate node id: {path}")
    cells = Counter((n["branch"], n["x"], n["y"]) for n in nodes)
    for cell, count in cells.items():
        if count > 1:
            problems.append(f"duplicate cell: {cell}")

    for node in nodes:
        for parent in node["requires"]:
            if parent not in by_path:
                problems.append(f"{node['path']}: unknown prerequisite {parent}")
            elif by_path[parent]["branch"] != node["branch"]:
                problems.append(f"{node['path']}: cross-branch link to {parent}")
        if node["kind"] == "unlock" and not node["unlock"]:
            problems.append(f"{node['path']}: empty unlock key")
        if node["kind"] == "unlock" and not node["unlock"].startswith(
            ("ability:", "worker:", "mechanic:")
        ):
            problems.append(f"{node['path']}: unexpected unlock key {node['unlock']}")

    by_branch = defaultdict(list)
    for node in nodes:
        by_branch[node["branch"]].append(node)
    for branch, members in by_branch.items():
        centres = [n for n in members if not n["requires"]]
        if len(centres) != 1:
            problems.append(f"branch {branch}: {len(centres)} centres (expected 1)")

    unlock_keys = Counter(n["unlock"] for n in nodes if n["unlock"])
    for key, count in unlock_keys.items():
        if count > 1:
            problems.append(f"duplicate unlock key: {key}")

    scroll_match = re.search(r"SCROLL_GATED\s*=\s*Set\.of\((.*?)\);", text, re.S)
    scroll_keys = (
        set(STRING_RE.findall(scroll_match.group(1))) if scroll_match else set()
    )

    @lru_cache(maxsize=None)
    def chain_cost(path):
        node = by_path[path]
        parents = [chain_cost(p) for p in node["requires"] if p in by_path]
        return node["cost"] + max(parents, default=0)

    max_chain = {n["path"]: chain_cost(n["path"]) for n in nodes}

    lines = [
        "# Skill tree report",
        "",
        f"- Nodes: **{len(nodes)}** (`node`: {sum(n['kind'] == 'node' for n in nodes)}, "
        f"`unlock`: {sum(n['kind'] == 'unlock' for n in nodes)})",
        f"- Branches: **{len(by_branch)}**, total cost: **{sum(n['cost'] for n in nodes)}**",
        f"- Scroll-gated unlock keys: {len(scroll_keys)}",
        "",
        "## Branches",
        "",
        "| Branch | Nodes | Cost | Max chain |",
        "| --- | ---: | ---: | ---: |",
    ]
    for branch, members in sorted(by_branch.items()):
        lines.append(
            f"| {branch} | {len(members)} | {sum(n['cost'] for n in members)} | "
            f"{max(max_chain[n['path']] for n in members)} |"
        )

    lines += [
        "",
        "## Most expensive chains",
        "",
        "| Node | Chain cost | Prerequisites |",
        "| --- | ---: | --- |",
    ]
    for node in sorted(nodes, key=lambda n: -max_chain[n["path"]])[:20]:
        lines.append(
            f"| {node['path']} | {max_chain[node['path']]} | {', '.join(node['requires']) or '-'} |"
        )

    lines += [
        "",
        "## Unlock keys",
        "",
        "| Node | Key | Scroll | Lang EN / RU |",
        "| --- | --- | --- | --- |",
    ]
    for node in sorted((n for n in nodes if n["unlock"]), key=lambda n: n["unlock"]):
        key = node["unlock"]
        en_key = f"naruto.skill.{node['path']}.name"
        ru_key = f"naruto.skill.{node['path']}.desc"
        has = (
            "yes"
            if en_key in lang_files["en_us.json"] and ru_key in lang_files["ru_ru.json"]
            else "NO"
        )
        lines.append(
            f"| {node['path']} | `{key}` | {'yes' if key in scroll_keys else '-'} | {has} |"
        )

    lines += [
        "",
        "## Vanilla XP equivalent",
        "",
        f"Assuming every XP point becomes a skill point ({xp_per_point} XP per point).",
        "",
        "| Branch | Points | XP | Approx. level |",
        "| --- | ---: | ---: | ---: |",
    ]
    for branch, members in sorted(by_branch.items()):
        points = sum(n["cost"] for n in members)
        xp = points * xp_per_point
        lines.append(f"| {branch} | {points} | {xp} | {level_for_xp(xp)} |")
    total_points = sum(n["cost"] for n in nodes)
    total_xp = total_points * xp_per_point
    lines.append(
        f"| **TOTAL** | **{total_points}** | **{total_xp}** | **{level_for_xp(total_xp)}** |"
    )

    lines += ["", "## Problems", ""]
    lines += [f"- {p}" for p in sorted(set(problems))] if problems else ["- none"]

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for p in sorted(set(problems)):
        print(f"ERROR: {p}")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(nodes)} nodes, {len(set(problems))} problems"
    )
    return 1 if problems else 0


if __name__ == "__main__":
    raise SystemExit(main())
