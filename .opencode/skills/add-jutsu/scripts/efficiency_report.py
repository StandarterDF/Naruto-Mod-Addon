#!/usr/bin/env python3
"""Damage / chakra efficiency and DPS/burst report (read-only).

Only parseable numbers are used; missing values are shown as '-' and never guessed.
A technique more than twice the median damage-per-chakra of its nature group is
flagged as a possible power-creep outlier. Report: tmp/efficiency_report.md
"""

import argparse
import re
import statistics
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
ABILITIES = ROOT / "src/main/java/com/sekwah/narutoaddon/abilities"
REGISTRY = ABILITIES / "NarutoAbilities.java"
OUT = ROOT / "tmp/efficiency_report.md"

CLASS_RE = re.compile(r"\bclass\s+(\w+)")
CONST_RE = re.compile(r"\bstatic\s+final\s+(?:float|int|double)\s+(\w+)\s*=\s*([^;]+);")
COOLDOWN_RE = re.compile(r"getCooldown\(\)\s*\{[^}]*?return\s+([^;]+);", re.S)
NATURE_RE = re.compile(
    r"Nature\s+nature\(\)[^{]*\{\s*return\s+[^;]*?Nature\.(\w+)", re.S
)
REGISTER_RE = re.compile(r'ABILITY\.register\(\s*"([a-z0-9_]+)"\s*,\s*(\w+)::new')
SAFE = re.compile(r"^[\d\s.+\-*/()]+$")


def number(expr, constants):
    expr = expr.strip()
    for name, value in sorted(constants.items(), key=lambda kv: -len(kv[0])):
        expr = re.sub(rf"\b{re.escape(name)}\b", str(value), expr)
    expr = expr.replace("f", "").replace("F", "")
    if not SAFE.match(expr):
        return None
    try:
        return float(eval(expr, {"__builtins__": {}}, {}))  # noqa: S307
    except (SyntaxError, ZeroDivisionError, ValueError):
        return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.parse_args()

    registry = (
        REGISTRY.read_text(encoding="utf-8", errors="replace")
        if REGISTRY.exists()
        else ""
    )
    paths = {cls: path for path, cls in REGISTER_RE.findall(registry)}
    rows = []
    for source in sorted(ABILITIES.rglob("*.java")):
        text = source.read_text(encoding="utf-8", errors="replace")
        cm = CLASS_RE.search(text)
        if not cm:
            continue
        cls = cm.group(1)
        if cls not in paths:
            continue
        constants = {}
        for name, expr in CONST_RE.findall(text):
            value = number(expr, constants)
            if value is not None:
                constants[name] = value
        costs = [v for k, v in constants.items() if "COST" in k.upper()]
        damages = [v for k, v in constants.items() if "DAMAGE" in k.upper()]
        cd_match = COOLDOWN_RE.search(text)
        cooldown = number(cd_match.group(1), constants) if cd_match else None
        nature = NATURE_RE.search(text)
        cost = max(costs, default=None)
        damage = max(damages, default=None)
        rows.append(
            {
                "path": paths[cls],
                "class": cls,
                "nature": nature.group(1) if nature else "-",
                "cost": cost,
                "damage": damage,
                "cooldown": cooldown,
                "per_chakra": damage / cost if damage is not None and cost else None,
                "dps": damage / (cooldown / 20.0)
                if damage is not None and cooldown
                else None,
            }
        )

    by_nature = defaultdict(list)
    for row in rows:
        if row["per_chakra"] is not None:
            by_nature[row["nature"]].append(row["per_chakra"])
        if row["nature"] != "-" and row["per_chakra"] is not None:
            by_nature["ALL"].append(row["per_chakra"])

    warns = []
    for row in rows:
        if row["per_chakra"] is None:
            continue
        values = by_nature.get(row["nature"], []) + by_nature["ALL"]
        if len(values) < 4:
            continue
        median = statistics.median(values)
        if median > 0 and row["per_chakra"] > 2 * median:
            warns.append(
                f"{row['path']}: {row['per_chakra']:.2f} dmg/chakra vs median {median:.2f} ({row['nature']})"
            )

    lines = [
        "# Efficiency report",
        "",
        f"- Techniques with both damage and cost parsed: **{sum(r['per_chakra'] is not None for r in rows)}**"
        f" of {len(rows)}",
        "- Missing values are shown as `-`; no numbers are guessed.",
        "",
        "| Technique | Nature | Damage | Cost | CD (s) | Dmg/chakra | DPS |",
        "| --- | --- | ---: | ---: | ---: | ---: | ---: |",
    ]
    for r in sorted(rows, key=lambda x: -(x["per_chakra"] or 0)):
        fmt = lambda v, spec=".1f": f"{v:{spec}}" if v is not None else "-"
        lines.append(
            f"| {r['path']} | {r['nature']} | {fmt(r['damage'])} | {fmt(r['cost'])} | "
            f"{fmt(r['cooldown'] / 20 if r['cooldown'] is not None else None)} | "
            f"{fmt(r['per_chakra'], '.2f')} | {fmt(r['dps'], '.2f')} |"
        )
    lines += ["", "## Power-creep candidates", ""]
    lines += [f"- {w}" for w in warns] or ["- none"]

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for w in warns[:20]:
        print(f"WARN: {w}")
    if not registry:
        print(f"ERROR: missing {REGISTRY.relative_to(ROOT)}")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(rows)} techniques, {len(warns)} outliers"
    )
    return 1 if not registry else 0


if __name__ == "__main__":
    raise SystemExit(main())
