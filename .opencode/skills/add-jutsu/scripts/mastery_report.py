#!/usr/bin/env python3
"""Mastery / game-design report for the addon's techniques (read-only).

Answers three questions numerically:
  1. How often can a technique realistically be cast?
  2. How long does it take to master one technique (50/90/99%)?
  3. Which techniques have *flat* progression (only their own casts) and which
     depend on another system (Sharingan, fire breath, a mode, a skill node)?

Dependencies come from AbilityUnlocks (BASE_REQUIREMENTS), ComboGroup.require
and Skill.java unlock prerequisites. Writes tmp/mastery_report.md.

Usage:
    python mastery_report.py
    python mastery_report.py --halfway 40 --exponent 2 --cost-reduction 0.49
"""

import argparse
import math
import re
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
ABILITIES = ROOT / "src/main/java/com/sekwah/narutoaddon/abilities"
UNLOCKS = ABILITIES / "AbilityUnlocks.java"
GROUPS = ABILITIES / "ComboGroup.java"
REGISTRY = ABILITIES / "NarutoAbilities.java"
SKILL = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/Skill.java"
OUT = ROOT / "tmp/mastery_report.md"

# Mastery#PACE: every gain is halved, so the whole ladder takes twice as long.
PACE = 0.5

CLASS_RE = re.compile(r"\bclass\s+(\w+)")
CONST_RE = re.compile(
    r"\bstatic\s+final\s+(?:float|int|long|double)\s+(\w+)\s*=\s*([^;]+);"
)
COOLDOWN_RE = re.compile(r"getCooldown\(\)\s*\{[^}]*?return\s+([^;]+);", re.S)
ACT_RE = re.compile(
    r"ActivationType\s+activationType\(\)[^{]*\{\s*return\s+[^;]*?\.(\w+)", re.S
)
REGISTER_RE = re.compile(r'ABILITY\.register\(\s*"([a-z0-9_]+)"')
ARRAY_RE = re.compile(r"String\[\]\s+(\w+)\s*=\s*\{([^}]*)\};", re.S)
LOOP_RE = re.compile(
    r"for\s*\(\s*String\s+\w+\s*:\s*(\w+)\s*\)\s*require\(\s*\w+\s*,\s*((?:\"[^\"]+\"\s*,?\s*)+)\)"
)
DIRECT_RE = re.compile(r'require\(\s*"([a-z0-9_:]+)"\s*,\s*((?:"[^"]+"\s*,?\s*)+)\)')
UNLOCK_DECL_RE = re.compile(
    r'(?s)unlock\(\s*"([a-z0-9_]+)"\s*,\s*SkillBranch\.[A-Z_]+\s*,\s*-?\d+\s*,\s*-?\d+\s*,\s*\d+\s*,'
    r'\s*"([^"]+)"(.*?)\)\s*;'
)
SAFE_EXPR = re.compile(r"^[\d\s.+\-*/()]+$")


def read(path):
    return path.read_text(encoding="utf-8", errors="replace") if path.exists() else ""


def number(expr, constants):
    expr = expr.strip()
    for name, value in sorted(constants.items(), key=lambda kv: -len(kv[0])):
        expr = re.sub(rf"\b{re.escape(name)}\b", str(value), expr)
    expr = expr.replace("f", "").replace("F", "").replace("L", "")
    if not SAFE_EXPR.match(expr):
        return None
    try:
        return float(eval(expr, {"__builtins__": {}}, {}))  # noqa: S307 - local analysis only
    except (SyntaxError, ZeroDivisionError, ValueError):
        return None


def dependencies():
    """path -> set of prerequisite keys (ability:*, skill:*, mode/eye ids)."""
    deps = defaultdict(set)
    text = read(UNLOCKS)
    arrays = {
        name: set(re.findall(r'"([^"]+)"', body))
        for name, body in ARRAY_RE.findall(text)
    }
    for array_name, bases in LOOP_RE.findall(text):
        for member in arrays.get(array_name, set()):
            deps[member].update(re.findall(r'"([^"]+)"', bases))
    for key, bases in DIRECT_RE.findall(text):
        deps[key].update(re.findall(r'"([^"]+)"', bases))
    for key, bases in DIRECT_RE.findall(read(GROUPS)):
        deps[key].update(re.findall(r'"([^"]+)"', bases))
    for node_id, unlock_key, rest in UNLOCK_DECL_RE.findall(read(SKILL)):
        deps[unlock_key].update(f"skill:{p}" for p in re.findall(r'"([^"]+)"', rest))
    return deps


def ability_rows():
    rows = {}
    for path in ABILITIES.rglob("*.java"):
        text = path.read_text(encoding="utf-8", errors="replace")
        cm = CLASS_RE.search(text)
        if not cm:
            continue
        constants = {}
        for name, expr in CONST_RE.findall(text):
            value = number(expr, constants)
            if value is not None:
                constants[name] = value
        cd_match = COOLDOWN_RE.search(text)
        cooldown = number(cd_match.group(1), constants) if cd_match else None
        act = ACT_RE.search(text)
        for registry_path in re.findall(
            r'ABILITY\.register\(\s*"([a-z0-9_]+)"\s*,\s*' + re.escape(cm.group(1)),
            read(REGISTRY),
        ):
            rows[registry_path] = {
                "class": cm.group(1),
                "activation": act.group(1) if act else "-",
                "cooldown": cooldown,
                "cost": max(
                    (v for k, v in constants.items() if "COST" in k.upper()),
                    default=0.0,
                ),
            }
    return rows


def casts_for(level, halfway, exponent, gain):
    """casts needed for mastery level L with the Mastery curve."""
    effective = halfway * (level / (1.0 - level)) ** (1.0 / exponent)
    return effective / max(gain, 0.01)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--halfway",
        type=float,
        default=40.0,
        help="casts at 50%% mastery (NarutoConfig)",
    )
    parser.add_argument("--exponent", type=float, default=2.0)
    parser.add_argument(
        "--cost-reduction",
        type=float,
        default=0.49,
        help="mastery + skill cost reduction at full build",
    )
    args = parser.parse_args()

    deps = dependencies()
    rows = ability_rows()
    report = []
    for path, row in rows.items():
        cd = row["cooldown"]
        gain = 1.0 if cd is None or cd <= 190 else cd / 190.0
        if row["activation"] in ("TOGGLE", "CHANNELED"):
            # Mastery#PACE halves the per-tick credit: one cast per 30 s of active time.
            seconds_per_cast = 30.0
        else:
            # The same pace halves a cast's worth, so an instant technique needs twice the uses.
            gain *= PACE
            seconds_per_cast = (cd or 20) / 20.0
        casts90 = casts_for(0.9, args.halfway, args.exponent, gain)
        minutes90 = casts90 * seconds_per_cast / 60.0
        casts99 = casts_for(0.99, args.halfway, args.exponent, gain)
        per_min = 60.0 / seconds_per_cast
        prereqs = sorted(deps.get(f"ability:{path}", set()))
        report.append(
            {
                "path": path,
                "class": row["class"],
                "activation": row["activation"],
                "cooldown": cd,
                "cost": row["cost"],
                "cost_full": row["cost"] * (1 - min(0.9, args.cost_reduction)),
                "casts90": casts90,
                "minutes90": minutes90,
                "casts99": casts99,
                "per_min": per_min,
                "prereqs": prereqs,
            }
        )
    report.sort(key=lambda r: -r["minutes90"])

    total_minutes = sum(r["minutes90"] for r in report)
    flat = [r for r in report if not r["prereqs"]]
    skill_only = [
        r
        for r in report
        if r["prereqs"] and all(p.startswith("skill:") for p in r["prereqs"])
    ]
    cross = [r for r in report if any(not p.startswith("skill:") for p in r["prereqs"])]
    lines = [
        "# Mastery / game-design report",
        "",
        f"- Techniques: **{len(report)}**, no dependencies: **{len(flat)}**, "
        f"tree-node only: **{len(skill_only)}**, cross-system: **{len(cross)}**",
        f"- Sum of time to 90% for every technique: **{total_minutes / 60:.1f} h** "
        "(upper bound: one technique at a time; channels/toggles accumulate credits while active)",
        f"- Curve: `level = casts^e / (casts^e + halfway^e)`, halfway={args.halfway:g}, "
        f"exponent={args.exponent:g}, cost reduction at full build={args.cost_reduction:g}",
        "",
        "## Design rules",
        "",
        "- Progression should **not be flat**: a technique's final strength should depend on "
        "its own mastery *and* on related systems — Sharingan arts on the eye, Amaterasu on "
        "Sharingan + fire breath, a mode art on the mode, a skill node on its branch.",
        "- Cross-dependencies make the player use several techniques together; a technique that "
        "is strictly better and needs nothing is a design bug even if the numbers look fine.",
        "- Techniques must not feel slow: check casts/min and the time-to-90% column. Long CDs "
        "are exceptional; near-zero cost with no CD is the Chibaku Tensei spam anti-pattern.",
        "",
        "## Slowest to master (to 90%)",
        "",
        "| Technique | Type | CD (s) | Casts@90% | Min@90% | Casts@99% | Casts/min | Cost→full | Depends on |",
        "| --- | --- | ---: | ---: | ---: | ---: | ---: | --- | --- |",
    ]
    for r in report[:30]:
        cd = f"{r['cooldown'] / 20:g}" if r["cooldown"] is not None else "-"
        lines.append(
            f"| {r['path']} | {r['activation']} | {cd} | {r['casts90']:.0f} | "
            f"{r['minutes90']:.1f} | {r['casts99']:.0f} | {r['per_min']:.1f} | "
            f"{r['cost']:g}→{r['cost_full']:.1f} | {', '.join(r['prereqs']) or 'FLAT'} |"
        )

    lines += ["", "## Flat / tree-node-only (review, not bugs)", ""]
    for r in (flat + skill_only)[:80]:
        deps = ", ".join(r["prereqs"]) or "none"
        lines.append(
            f"- `{r['path']}` ({r['activation']}, {r['casts90']:.0f} casts to 90%): {deps}"
        )
    if len(flat) + len(skill_only) > 80:
        lines.append(f"- ... and {len(flat) + len(skill_only) - 80} more")

    lines += ["", "## Cross-system progression examples", ""]
    for r in sorted(
        cross,
        key=lambda r: len(r["prereqs"]),
        reverse=True,
    )[:20]:
        lines.append(f"- `{r['path']}`: {', '.join(r['prereqs'])}")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(report)} techniques, {len(flat)} flat, "
        f"{len(skill_only)} tree-only, {len(cross)} cross-system, {total_minutes / 60:.1f} h total"
    )
    for r in (flat + skill_only)[:10]:
        print(f"WARN: flat/tree-only progression: {r['path']}")
    if not report:
        print(f"ERROR: no abilities parsed from {ABILITIES.relative_to(ROOT)}")
    return 1 if not report else 0


if __name__ == "__main__":
    raise SystemExit(main())
