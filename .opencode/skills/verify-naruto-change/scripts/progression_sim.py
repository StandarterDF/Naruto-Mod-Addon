#!/usr/bin/env python3
"""Virtual progression simulator (read-only, no game launch).

Simulates buying skill-tree nodes "through the menu" for different playstyle
presets and shows: what was bought, how many points/XP were spent, and how
player stats changed.

Vanilla baselines (1.20.1): 20 HP, 1.0 attack (fist), 0 armor, speed 0.1.
XP curve mirrors vanilla (levels 1-30 formula from tree_report.py).

Usage:
    python progression_sim.py --list
    python progression_sim.py --preset clones --stage mid
    python progression_sim.py --preset all --stage end
    python progression_sim.py --preset taijutsu,kenjutsu --stage all --json
    python progression_sim.py --preset clones --stage mid --out tmp/prog.md
"""

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SKILL_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/Skill.java"
POINTS_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/SkillPoints.java"

VANILLA = {"health": 20.0, "attack": 1.0, "armor": 0.0, "speed": 0.1}

PRESETS = {
    "clones": {
        "branches": ["CLONES", "CORE"],
        "keywords": ["clone", "shadow", "labour", "worker", "chakra"],
    },
    "genjutsu": {
        "branches": ["MIND", "SHARINGAN", "CORE"],
        "keywords": [
            "genjutsu",
            "sharingan",
            "tsukuyomi",
            "koto",
            "izana",
            "izanami",
            "chakra",
        ],
    },
    "taijutsu": {
        "branches": ["TAIJUTSU", "ATHLETICS", "GATES", "CORE"],
        "keywords": [
            "taijutsu",
            "gate_",
            "leap",
            "athletic",
            "speed",
            "attack",
            "health",
        ],
    },
    "kenjutsu": {
        "branches": ["KENJUTSU", "ATHLETICS", "CORE"],
        "keywords": ["kenjutsu", "sword", "blade", "attack", "armor"],
    },
    "fire": {
        "branches": ["FIRE", "CORE"],
        "keywords": ["fire", "breath", "fireball", "amaterasu", "chakra"],
    },
    "water": {"branches": ["WATER", "CORE"], "keywords": ["water", "breath", "chakra"]},
    "earth": {
        "branches": ["EARTH", "CORE"],
        "keywords": ["earth", "mud", "wall", "chakra"],
    },
    "wind": {
        "branches": ["WIND", "CORE"],
        "keywords": ["wind", "breath", "rasen", "chakra"],
    },
    "wood": {"branches": ["WOOD", "CORE"], "keywords": ["wood", "mokuton", "chakra"]},
    "sage": {
        "branches": ["SAGE", "CLONES", "CORE"],
        "keywords": ["sage", "senjutsu", "meditat", "chakra", "clone"],
    },
    "dojutsu": {
        "branches": ["SHARINGAN", "BYAKUGAN", "RINNEGAN", "TENSEIGAN", "CORE"],
        "keywords": ["sharingan", "byakugan", "rinnegan", "tenseigan", "eye", "chakra"],
    },
    "kamui": {
        "branches": ["SPACE", "MIND", "CORE"],
        "keywords": ["kamui", "space", "phasing", "chakra"],
    },
    "medic": {
        "branches": ["MEDICINE", "CLONES", "CORE"],
        "keywords": ["medic", "heal", "chakra"],
    },
    "gates": {
        "branches": ["GATES", "TAIJUTSU", "ATHLETICS", "CORE"],
        "keywords": ["gate_", "eight_gates", "attack", "health", "speed"],
    },
}

# Stage budgets in skill points. End = whole tree affordable.
STAGE_POINTS = {
    "start": None,
    "mid": None,
    "end": float("inf"),
}  # filled from STARTING_POINTS

DECL_RE = re.compile(
    r'(?s)(node|unlock)\(\s*"([a-z0-9_]+)"\s*,\s*SkillBranch\.([A-Z_]+)\s*,'
    r"\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*(\d+)\s*,(.*?)\)\s*;"
)
EFFECT_RE = re.compile(r"SkillEffect\.(\w+)\s*,\s*([\d.]+)f?")


def parse_int(name, text, default):
    m = re.search(rf"{name}\s*=\s*(\d+)", text)
    return int(m.group(1)) if m else default


def xp_at_level(level):
    if level <= 16:
        return level * level + 6 * level
    if level <= 31:
        return int(2.5 * level * level - 40.5 * level + 360)
    return int(4.5 * level * level - 162.5 * level + 2220)


def level_for_xp(xp):
    if xp <= 0:
        return 0
    # binary search
    lo, hi = 0, 2000
    while lo < hi:
        mid = (lo + hi + 1) // 2
        if xp_at_level(mid) <= xp:
            lo = mid
        else:
            hi = mid - 1
    return lo


def parse_scroll_gated():
    text = SKILL_JAVA.read_text(encoding="utf-8", errors="replace")
    m = re.search(r"SCROLL_GATED\s*=\s*Set\.of\((.*?)\)", text, re.S)
    if not m:
        return set()
    return set(re.findall(r'"([^"]+)"', m.group(1)))


def parse_nodes():
    text = SKILL_JAVA.read_text(encoding="utf-8", errors="replace")
    nodes = []
    for kind, path, branch, x, y, cost, rest in DECL_RE.findall(text):
        eff = EFFECT_RE.search(rest)
        strings = re.findall(r'"([^"]+)"', rest)
        if kind == "unlock":
            unlock = strings[0] if strings else ""
            requires = strings[1:]
        else:
            unlock = ""
            requires = strings  # node() trailing strings are prereq paths
        nodes.append(
            {
                "kind": kind,
                "path": path,
                "branch": branch,
                "cost": int(cost),
                "effect": eff.group(1) if eff else "",
                "value": float(eff.group(2)) if eff else 0.0,
                "unlock": unlock,
                "requires": requires,
            }
        )
    return nodes


def simulate(nodes, preset_name, budget):
    """Prereq-aware greedy buy: only buy a node when requires are owned and budget allows."""
    by_path = {n["path"]: n for n in nodes}
    if preset_name == "all":
        allowed = None
        order_key = lambda n: (n["cost"], n["branch"], n["path"])
    else:
        cfg = PRESETS[preset_name]
        branches = cfg["branches"]

        def order_key(n):
            try:
                b = branches.index(n["branch"])
            except ValueError:
                b = 999
            kw = 0 if any(k in n["path"] for k in cfg["keywords"]) else 1
            return (b, kw, n["cost"], n["path"])

    owned, bought, spent, stats = set(), [], 0, {}
    # root candidates first: iterate until no progress
    progress = True
    ordered = sorted(nodes, key=order_key)
    skipped_prereq = 0
    while progress:
        progress = False
        for n in ordered:
            if n["path"] in owned:
                continue
            if (
                preset_name != "all"
                and n["branch"] not in PRESETS[preset_name]["branches"]
            ):
                continue
            if spent + n["cost"] > budget:
                continue
            missing = [r for r in n["requires"] if r not in owned and r in by_path]
            if missing:
                continue
            # unknown requires (not node paths) are ignored — treated as satisfied
            owned.add(n["path"])
            bought.append(n)
            spent += n["cost"]
            if n["effect"]:
                stats[n["effect"]] = stats.get(n["effect"], 0.0) + n["value"]
            progress = True
    # count nodes blocked by prereq within budget
    for n in nodes:
        if n["path"] not in owned and (
            preset_name == "all" or n["branch"] in PRESETS[preset_name]["branches"]
        ):
            if any(r in by_path and r not in owned for r in n["requires"]):
                skipped_prereq += 1
    return bought, spent, stats, skipped_prereq


def effective_stats(stats):
    """Fold ALL_ROUNDED into pools; return display dict."""
    bonus = stats.get("ALL_ROUNDED", 0.0)
    return {
        "health": VANILLA["health"] + stats.get("MAX_HEALTH", 0.0) + bonus,
        "attack": VANILLA["attack"] + stats.get("ATTACK_DAMAGE", 0.0),
        "armor": VANILLA["armor"] + stats.get("ARMOR", 0.0),
        "speed": VANILLA["speed"] + stats.get("MOVEMENT_SPEED", 0.0),
        "chakra": stats.get("MAX_CHAKRA", 0.0) + bonus,
        "stamina": stats.get("MAX_STAMINA", 0.0) + bonus,
    }


def warnings(preset, stats, bought):
    w = []
    cost_red = stats.get("COST_REDUCTION", 0.0)
    cd_red = stats.get("COOLDOWN_REDUCTION", 0.0)
    if cost_red >= 0.5:
        w.append(
            f"COST_REDUCTION {cost_red:.2f} >= 0.5: key jutsu may become near-free (spam risk)."
        )
    if cd_red >= 0.4:
        w.append(
            f"COOLDOWN_REDUCTION {cd_red:.2f} >= 0.4: rotation may collapse to one button."
        )
    if preset in ("taijutsu", "kenjutsu") and stats.get("ATTACK_DAMAGE", 0) == 0:
        w.append(
            "No ATTACK_DAMAGE in this path: melee preset gains no punch — check branch choice."
        )
    if not any(n["kind"] == "unlock" for n in bought):
        w.append("No technique unlock bought: pure stats, player gets no new toy.")
    if preset in ("kenjutsu",) and stats.get("ATTACK_DAMAGE", 0) < 4:
        w.append(
            f"Melee preset ends with ATTACK_DAMAGE +{stats.get('ATTACK_DAMAGE', 0):g} vs "
            "taijutsu/gates +8 (see --compare): if kenjutsu damage comes from weapons, "
            "fine — otherwise it risks being pointless late."
        )
    return w


def report_text(
    preset,
    stage,
    bought,
    spent,
    stats,
    skipped,
    xp_per_point,
    starting,
    budget_label,
    scroll_gated,
):
    eff = effective_stats(stats)
    xp = spent * xp_per_point
    L = []
    L.append(f"=== preset '{preset}' / stage '{stage}' (budget {budget_label}) ===")
    L.append(
        f"Bought {len(bought)} nodes, spent {spent} pts (~{xp} XP ≈ level {level_for_xp(xp)}). "
        f"Start grant: {starting} pts. Blocked by prereq: {skipped}."
    )
    for n in bought:
        extra = ""
        if n["unlock"]:
            extra = f" unlock={n['unlock']}"
            if n["unlock"] in scroll_gated:
                extra += "[SCROLL]"
        ef = f" [{n['effect']}+{n['value']:g}]" if n["effect"] else ""
        req = f" req={','.join(n['requires'])}" if n["requires"] else ""
        L.append(f"  - {n['branch']}.{n['path']} cost={n['cost']}{ef}{extra}{req}")
    L.append("--- resulting stats (vanilla base + tree) ---")
    L.append(
        f"  health: {eff['health']:g} ({eff['health'] / 2:g} hearts) | attack: {eff['attack']:g} | "
        f"armor: {eff['armor']:g} | speed: {eff['speed']:g}"
    )
    L.append(
        f"  chakra cap bonus: +{eff['chakra']:g} | stamina cap bonus: +{eff['stamina']:g}"
    )
    for k in sorted(stats):
        if k in (
            "MAX_HEALTH",
            "ATTACK_DAMAGE",
            "ARMOR",
            "MOVEMENT_SPEED",
            "MAX_CHAKRA",
            "MAX_STAMINA",
            "ALL_ROUNDED",
        ):
            continue
        L.append(f"  {k}: +{stats[k]:g}")
    for x in warnings(preset, stats, bought):
        L.append(f"  WARN: {x}")
    unlocks = [n["unlock"] for n in bought if n["unlock"]]
    if unlocks:
        tagged = [u + ("[SCROLL]" if u in scroll_gated else "") for u in unlocks]
        techs = [u for u in tagged if u.startswith("ability:")]
        other = [u for u in tagged if not u.startswith("ability:")]
        L.append(f"  techniques ({len(techs)}): {', '.join(techs)}")
        if other:
            L.append(f"  other unlocks ({len(other)}): {', '.join(other)}")
    half = 40
    try:
        cfg = (
            ROOT / "src/main/java/com/sekwah/narutoaddon/config/NarutoConfig.java"
        ).read_text(encoding="utf-8", errors="replace")
        m = re.search(r"masteryHalfwayCasts\D*(\d+)", cfg)
        if m:
            half = int(m.group(1))
    except OSError:
        pass
    L.append(
        f"  mastery grind per jutsu (halfway={half}): ~{half} casts to 50%, ~{3 * half} to 90%."
    )
    L.append(
        "Late-game: useful at end? outclassed? spam-free? If value fades — add scaling or honest niche."
    )
    return "\n".join(L)


def parse_base_requirements():
    """Cross-ability gates from AbilityUnlocks.require(...) — not in the tree."""
    p = ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/AbilityUnlocks.java"
    try:
        text = p.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return {}
    reqs = {}
    for m in re.finditer(r'require\("([^"]+)"((?:,\s*"[^"]+")+)\)', text):
        target, rest = m.group(1), m.group(2)
        reqs.setdefault(target, []).extend(re.findall(r'"([^"]+)"', rest))
    # loop form: String[] VAR = {...}; for (String k : VAR) require(k, BASES...)
    for lm in re.finditer(
        r"String\[\]\s+(\w+)\s*=\s*\{([^}]*)\}\s*;\s*for\s*\(\s*String\s+\w+\s*:\s*\1\s*\)\s*"
        r'require\(\s*k\s*((?:,\s*"[^"]+")+)\)',
        text,
    ):
        members = re.findall(r'"([^"]+)"', lm.group(2))
        bases = re.findall(r'"([^"]+)"', lm.group(3))
        for member in members:
            reqs.setdefault(member, []).extend(bases)
    return reqs


def unlock_chain(nodes, scroll_gated, target):
    """Full prereq chain for an ability:/worker:/mechanic: unlock key.

    Returns (chain_nodes, total_cost, scroll_needed) or None if unknown.
    Chain is topologically ordered, deduped (diamond prereqs counted once).
    """
    by_path = {n["path"]: n for n in nodes}
    by_unlock = {n["unlock"]: n for n in nodes if n["unlock"]}
    if target not in by_unlock and not target.startswith(
        ("ability:", "worker:", "mechanic:")
    ):
        # allow bare path too
        cand = f"ability:{target}"
        if cand in by_unlock:
            target = cand
        else:
            return None
    if target not in by_unlock:
        return None
    ordered, seen = [], set()

    def visit(node):
        for r in node["requires"]:
            if r in by_path and r not in seen:
                visit(by_path[r])
        if node["path"] not in seen:
            seen.add(node["path"])
            ordered.append(node)

    visit(by_unlock[target])
    total = sum(n["cost"] for n in ordered)
    scroll = [n["unlock"] for n in ordered if n["unlock"] in scroll_gated]
    return ordered, total, scroll


def earliest_stage(total, budgets):
    for s in ("start", "mid", "end"):
        if total <= budgets[s]:
            return s
    return "end+"


def main():
    ap = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    ap.add_argument(
        "--preset",
        default="clones",
        help="'all', 'all-branches' or comma-separated names",
    )
    ap.add_argument("--stage", default="all", choices=["start", "mid", "end", "all"])
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--json", action="store_true", help="machine-readable output")
    ap.add_argument("--out", default="", help="write text report to file (tmp/...)")
    ap.add_argument(
        "--compare",
        action="store_true",
        help="compact one-line-per-preset-per-stage table instead of full lists",
    )
    ap.add_argument(
        "--points", type=int, default=0, help="custom point budget (overrides --stage)"
    )
    ap.add_argument(
        "--unlock",
        default="",
        help="ability:/worker:/mechanic: key (or bare name) — show prereq chain, "
        "cumulative cost and earliest stage instead of preset simulation",
    )
    args = ap.parse_args()

    if args.list:
        print("Presets: " + ", ".join(sorted(PRESETS)) + ", all")
        print("Vanilla: " + str(VANILLA))
        return 0
    if not SKILL_JAVA.exists():
        print(f"ERROR: missing {SKILL_JAVA}", file=sys.stderr)
        return 1
    pts_text = (
        POINTS_JAVA.read_text(encoding="utf-8", errors="replace")
        if POINTS_JAVA.exists()
        else ""
    )
    xp_per_point = parse_int("XP_PER_POINT", pts_text, 10)
    starting = parse_int("STARTING_POINTS", pts_text, 125)
    nodes = parse_nodes()
    if not nodes:
        print("ERROR: no nodes parsed", file=sys.stderr)
        return 1
    scroll_gated = parse_scroll_gated()
    budgets = {"start": starting, "mid": int(starting * 2.5), "end": float("inf")}

    if args.unlock:
        res = unlock_chain(nodes, scroll_gated, args.unlock)
        if res is None:
            print(f"ERROR: unknown unlock '{args.unlock}'", file=sys.stderr)
            import difflib

            known = sorted({n["unlock"] for n in nodes if n["unlock"]})
            for s in difflib.get_close_matches(args.unlock, known, n=5, cutoff=0.5):
                print(f"  did you mean: {s}", file=sys.stderr)
            return 1
        chain, total, scroll = res
        xp = total * xp_per_point
        stage = earliest_stage(total, budgets)
        if scroll:
            stage += " by points, but SCROLL-gated (drop decides)"
        print(
            f"unlock '{chain[-1]['unlock']}' via {len(chain)} nodes, "
            f"total {total} pts (~{xp} XP ≈ level {level_for_xp(xp)}), "
            f"earliest stage: {stage}"
        )
        for n in chain:
            tag = "[SCROLL]" if n["unlock"] in scroll_gated else ""
            ef = f" [{n['effect']}+{n['value']:g}]" if n["effect"] else ""
            ul = f" unlock={n['unlock']}{tag}" if n["unlock"] else ""
            print(f"  - {n['branch']}.{n['path']} cost={n['cost']}{ef}{ul}")
        if scroll:
            print(
                f"  needs scroll for: {', '.join(scroll)} — no scroll = no technique at any stage"
            )
        else:
            print("  no scroll needed — points only")
        bases = parse_base_requirements().get(chain[-1]["unlock"], [])
        if bases:
            print(
                f"  also requires abilities (outside tree): {', '.join(bases)} — "
                f"check each with --unlock too"
            )
        return 0

    labels = {
        "start": f"{starting} pts",
        "mid": f"{int(starting * 2.5)} pts",
        "end": "whole tree",
    }
    if args.preset == "all":
        presets = sorted(PRESETS) + ["all"]
    else:
        presets = [p.strip() for p in args.preset.split(",")]
        for p in presets:
            if p != "all" and p not in PRESETS:
                print(f"ERROR: unknown preset '{p}'", file=sys.stderr)
                return 1
    stages = ["start", "mid", "end"] if args.stage == "all" else [args.stage]

    quiet = args.json  # JSON mode: no human text on stdout, JSON only
    full_text, payload = [], {"presets": {}}
    if args.compare:
        header = (
            f"{'preset':10} {'stage':6} {'nodes':5} {'pts':5} {'XP':7} {'lvl':4} "
            f"{'HP':6} {'atk':5} {'arm':4} {'tech':5} {'scroll':6} {'cost-red':9} {'cd-red':7}"
        )
        if not quiet:
            print(header)
        full_text.append(header)
    for p in presets:
        payload["presets"][p] = {}
        for s in stages:
            budget = args.points if args.points > 0 else budgets[s]
            label = f"{args.points} pts" if args.points > 0 else labels[s]
            bought, spent, stats, skipped = simulate(nodes, p, budget)
            eff = effective_stats(stats)
            techs = [n for n in bought if n["unlock"].startswith("ability:")]
            scrolls = [n for n in bought if n["unlock"] in scroll_gated]
            if args.compare:
                line = (
                    f"{p:10} {s:6} {len(bought):5} {spent:5} {spent * xp_per_point:7} "
                    f"{level_for_xp(spent * xp_per_point):4} {eff['health']:6.0f} {eff['attack']:5.1f} "
                    f"{eff['armor']:4.0f} {len(techs):5} {len(scrolls):6} "
                    f"{stats.get('COST_REDUCTION', 0):9.2f} {stats.get('COOLDOWN_REDUCTION', 0):7.2f}"
                )
                if not quiet:
                    print(line)
                full_text.append(line)
                payload["presets"][p][s] = {
                    "bought": [n["path"] for n in bought],
                    "spent": spent,
                    "xp": spent * xp_per_point,
                    "level": level_for_xp(spent * xp_per_point),
                    "stats": stats,
                    "effective": eff,
                    "unlocks": [n["unlock"] for n in bought if n["unlock"]],
                    "scroll_locked": [
                        n["unlock"] for n in bought if n["unlock"] in scroll_gated
                    ],
                    "warnings": warnings(p, stats, bought),
                }
                continue
            t = report_text(
                p,
                s,
                bought,
                spent,
                stats,
                skipped,
                xp_per_point,
                starting,
                label,
                scroll_gated,
            )
            if not quiet:
                print(t + "\n")
            full_text.append(t + "\n")
            payload["presets"][p][s] = {
                "bought": [n["path"] for n in bought],
                "spent": spent,
                "xp": spent * xp_per_point,
                "level": level_for_xp(spent * xp_per_point),
                "stats": stats,
                "effective": effective_stats(stats),
                "unlocks": [n["unlock"] for n in bought if n["unlock"]],
                "scroll_locked": [
                    n["unlock"] for n in bought if n["unlock"] in scroll_gated
                ],
                "warnings": warnings(p, stats, bought),
            }
    if args.compare and args.out:
        Path(args.out).parent.mkdir(parents=True, exist_ok=True)
        Path(args.out).write_text("\n".join(full_text), encoding="utf-8")
        print(f"Wrote {args.out}")
        return 0
    if args.json:
        print(json.dumps(payload, indent=1, ensure_ascii=False))
    if args.out:
        Path(args.out).parent.mkdir(parents=True, exist_ok=True)
        if args.json:
            Path(args.out).write_text(
                json.dumps(payload, indent=1, ensure_ascii=False), encoding="utf-8"
            )
        else:
            Path(args.out).write_text("\n".join(full_text), encoding="utf-8")
        print(f"Wrote {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
