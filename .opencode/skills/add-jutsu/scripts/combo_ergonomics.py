#!/usr/bin/env python3
"""Combo length / first-key ergonomics report (read-only).

Short-cooldown combat techniques should not sit on five-key combos while
three-key slots are spent on rare stances. Report: tmp/combo_ergonomics.md
"""

import argparse
import re
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
ABILITIES = ROOT / "src/main/java/com/sekwah/narutoaddon/abilities"
LAYOUT = ABILITIES / "ComboLayout.java"
REGISTRY = ABILITIES / "NarutoAbilities.java"
OUT = ROOT / "tmp/combo_ergonomics.md"

LAYOUT_RE = re.compile(r'"(\d+) ([a-z0-9_]+)"')
CLASS_RE = re.compile(r"\bclass\s+(\w+)")
REGISTER_RE = re.compile(r'ABILITY\.register\(\s*"([a-z0-9_]+)"\s*,\s*(\w+)::new')
COOLDOWN_RE = re.compile(r"getCooldown\(\)\s*\{[^}]*?return\s+([^;]+);", re.S)
CONST_RE = re.compile(r"\bstatic\s+final\s+(?:int|float|long)\s+(\w+)\s*=\s*([^;]+);")
ACT_RE = re.compile(
    r"ActivationType\s+activationType\(\)[^{]*\{\s*return\s+[^;]*?\.(\w+)", re.S
)
SAFE = re.compile(r"^[\d\s.+\-*/()]+$")


def number(expr, constants):
    expr = expr.strip()
    for name, value in constants.items():
        expr = re.sub(rf"\b{re.escape(name)}\b", str(value), expr)
    expr = expr.replace("f", "").replace("L", "")
    if not SAFE.match(expr):
        return None
    try:
        return float(eval(expr, {"__builtins__": {}}, {}))  # noqa: S307
    except (SyntaxError, ZeroDivisionError, ValueError):
        return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.parse_args()

    text = (
        LAYOUT.read_text(encoding="utf-8", errors="replace") if LAYOUT.exists() else ""
    )
    layout = LAYOUT_RE.findall(text)
    if not layout:
        print(f"ERROR: no combos parsed from {LAYOUT.relative_to(ROOT)}")
    registry = (
        REGISTRY.read_text(encoding="utf-8", errors="replace")
        if REGISTRY.exists()
        else ""
    )
    classes = {cls: path for path, cls in REGISTER_RE.findall(registry)}

    info = {}
    for cls, source in classes.items():
        java = ABILITIES / source
        if not java.exists():
            continue
        body = java.read_text(encoding="utf-8", errors="replace")
        constants = {}
        for name, expr in CONST_RE.findall(body):
            value = number(expr, constants)
            if value is not None:
                constants[name] = value
        cd_match = COOLDOWN_RE.search(body)
        act = ACT_RE.search(body)
        info[cls] = {
            "activation": act.group(1) if act else "-",
            "cooldown": number(cd_match.group(1), constants) if cd_match else None,
        }

    first = Counter(combo[0] for combo, _ in layout)
    lengths = Counter(len(combo) for combo, _ in layout)
    short_three = [path for combo, path in layout if len(combo) == 3]
    warns = []
    long_fast = []
    for combo, path in layout:
        if len(combo) < 5 or path not in info:
            continue
        row = info[path]
        if (
            row["activation"] == "INSTANT"
            and row["cooldown"] is not None
            and row["cooldown"] <= 60
        ):
            long_fast.append((combo, path, row["cooldown"]))
            warns.append(
                f"{path}: fast INSTANT technique ({row['cooldown'] / 20:g}s CD) on a {len(combo)}-key combo"
            )

    lines = [
        "# Combo ergonomics",
        "",
        f"- Combos: **{len(layout)}**, three-key slots: **{len(short_three)}**",
        "",
        "## First key",
        "",
        "| Key | Combos |",
        "| --- | ---: |",
    ]
    lines += [f"| {key} | {first[key]} |" for key in sorted(first)]
    lines += ["", "## Length", "", "| Keys | Combos |", "| --- | ---: |"]
    lines += [f"| {length} | {lengths[length]} |" for length in sorted(lengths)]
    lines += ["", "## Warnings", ""]
    lines += [f"- {w}" for w in warns] or ["- none"]
    if long_fast:
        lines += ["", "Fast techniques on long combos:", ""]
        lines += [f"- {c} {p} ({cd:g} ticks)" for c, p, cd in long_fast]

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for w in warns[:20]:
        print(f"WARN: {w}")
    print(f"wrote {OUT.relative_to(ROOT)}: {len(layout)} combos, {len(warns)} warnings")
    return 1 if not layout else 0


if __name__ == "__main__":
    raise SystemExit(main())
