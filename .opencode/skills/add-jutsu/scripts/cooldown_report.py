#!/usr/bin/env python3
"""Static cost/cooldown report for the addon's abilities (read-only).

Scans abilities/**/*.java for numeric constants, getCooldown() returns and
mastery hooks. Resolves simple expressions like ``3 * 20`` and estimates how
many casts a technique needs to reach half mastery (Ability.java uses 190 ticks
as the "normal" cooldown and Mastery's default halfway point is 40 casts).

Usage:
    python cooldown_report.py
    python cooldown_report.py --sort cost
"""

import argparse
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
ABILITY_DIR = ROOT / "src/main/java/com/sekwah/narutoaddon/abilities"
OUT = ROOT / "tmp/cooldown_report.md"
NORMAL_COOLDOWN_TICKS = 190
HALFWAY_CASTS = 40

CLASS_RE = re.compile(r"\bclass\s+(\w+)")
CONST_RE = re.compile(
    r"\bstatic\s+final\s+(?:float|int|long|double)\s+(\w+)\s*=\s*([^;]+);"
)
COOLDOWN_RE = re.compile(r"getCooldown\(\)\s*\{[^}]*?return\s+([^;]+);", re.S)
ACTIVATION_RE = re.compile(
    r"ActivationType\s+activationType\(\)[^{]*\{\s*return\s+[^;]*?\.(\w+)", re.S
)
SAFE_EXPR = re.compile(r"^[\d\s.+\-*/()]+$")


def number(expr, constants):
    """Evaluate a simple numeric expression using constants from the same file."""
    if not expr:
        return None
    expr = expr.strip()
    for name, value in sorted(constants.items(), key=lambda kv: -len(kv[0])):
        expr = re.sub(rf"\b{re.escape(name)}\b", str(value), expr)
    expr = expr.replace("f", "").replace("F", "").replace("L", "")
    if not SAFE_EXPR.match(expr):
        return None
    try:
        value = eval(expr, {"__builtins__": {}}, {})  # noqa: S307 - local analysis only
    except (SyntaxError, ZeroDivisionError, ValueError):
        return None
    return float(value)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--sort", choices=("cooldown", "cost", "name"), default="cooldown"
    )
    args = parser.parse_args()

    rows = []
    for path in sorted(ABILITY_DIR.rglob("*.java")):
        text = path.read_text(encoding="utf-8", errors="replace")
        class_match = CLASS_RE.search(text)
        if not class_match:
            continue
        constants = {}
        for name, expr in CONST_RE.findall(text):
            value = number(expr, constants)
            if value is not None:
                constants[name] = value

        cooldown_match = COOLDOWN_RE.search(text)
        cooldown = (
            number(cooldown_match.group(1), constants) if cooldown_match else None
        )
        if cooldown is None and "implements" in text and "Cooldown" in text:
            cooldown = constants.get("COOLDOWN")

        activation = ACTIVATION_RE.search(text)
        costs = {k: v for k, v in constants.items() if "COST" in k.upper()}
        act = activation.group(1) if activation else "-"
        max_cost = max(costs.values(), default=0.0)
        flags = []
        if act == "INSTANT" and (cooldown is None or cooldown <= 20) and max_cost <= 20:
            flags.append("SPAM?")
        if cooldown is not None and cooldown > 300:
            flags.append("SLOW?")
        rows.append(
            {
                "class": class_match.group(1),
                "file": str(path.relative_to(ROOT)).replace("\\", "/"),
                "activation": act,
                "cooldown": cooldown,
                "costs": costs,
                "mastery_cost": "masteryCost(" in text,
                "cooldown_register": "registerCooldown(" in text,
                "credit": "recordMasteryCredit(" in text,
                "flags": flags,
            }
        )

    if args.sort == "name":
        rows.sort(key=lambda r: r["class"])
    elif args.sort == "cost":
        rows.sort(key=lambda r: (-sum(r["costs"].values()), r["class"]))
    else:
        rows.sort(
            key=lambda r: (r["cooldown"] is None, -(r["cooldown"] or 0), r["class"])
        )

    lines = [
        "# Cooldown / cost report",
        "",
        f"- Ability classes: **{len(rows)}**",
        f"- With cooldown: **{sum(r['cooldown'] is not None for r in rows)}**",
        f"- Without `masteryCost`: **{sum(not r['mastery_cost'] for r in rows)}**",
        "",
        "> Estimate only: gain = 1 for cooldown <= 190 ticks, otherwise cooldown/190; "
        "half mastery at ~40 casts (see `Ability.java` / `Mastery.java`).",
        "",
        "## Balance rules",
        "",
        "- Techniques must not **feel slow**: long cooldowns are an exception and need a reason "
        "( Ultimate, world-changing effect).",
        "- A cheap technique with no cooldown becomes spam — Chibaku Tensei once had no cooldown "
        "and almost no chakra cost. Cost must scale with the effect.",
        "- `SPAM?` = INSTANT, cooldown <= 1 s and cost <= 20. `SLOW?` = cooldown > 15 s. "
        "Both are prompts to think, not automatic bugs.",
        "",
        "| Class | Type | Cooldown | Sec | Est. casts | Cost constants | Hooks | Flags | File |",
        "| --- | --- | ---: | ---: | ---: | --- | --- | --- | --- |",
    ]
    for r in rows:
        cd = r["cooldown"]
        gain = (
            1.0
            if cd is None or cd <= NORMAL_COOLDOWN_TICKS
            else cd / NORMAL_COOLDOWN_TICKS
        )
        casts = round(HALFWAY_CASTS / gain) if cd is not None else "-"
        costs = ", ".join(f"{k}={v:g}" for k, v in sorted(r["costs"].items()))
        hooks = []
        if r["mastery_cost"]:
            hooks.append("masteryCost")
        if r["cooldown_register"]:
            hooks.append("registerCooldown")
        if r["credit"]:
            hooks.append("credit")
        cd_text = f"{cd:g}" if cd is not None else "-"
        sec_text = f"{cd / 20:g}" if cd is not None else "-"
        lines.append(
            f"| {r['class']} | {r['activation']} | {cd_text} | "
            f"{sec_text} | {casts} | {costs or '-'} | "
            f"{', '.join(hooks) or '-'} | {', '.join(r['flags']) or '-'} | {r['file']} |"
        )

    lines += ["", "## Balance flags", ""]
    for flag in ("SPAM?", "SLOW?"):
        flagged = [r["class"] for r in rows if flag in r["flags"]]
        lines.append(f"- {flag}: {', '.join(flagged) if flagged else 'none'}")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    if not rows:
        print(f"ERROR: no ability classes found under {ABILITY_DIR.relative_to(ROOT)}")
    for flag in ("SPAM?", "SLOW?"):
        flagged = [r["class"] for r in rows if flag in r["flags"]]
        for name in flagged[:10]:
            print(f"WARN: {flag} {name}")
        if len(flagged) > 10:
            print(f"WARN: {flag} ... and {len(flagged) - 10} more")
    print(f"wrote {OUT.relative_to(ROOT)}: {len(rows)} classes")
    return 1 if not rows else 0


if __name__ == "__main__":
    raise SystemExit(main())
