"""One-off combo audit for the addon (analysis only, touches no game code)."""

import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ABILITY_DIRS = [
    ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/jutsus",
    ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/utility",
]
NARUTO_ABILITIES = (
    ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/NarutoAbilities.java"
)
COMBO_GROUP = ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/ComboGroup.java"

CLASS_RE = re.compile(r"public\s+(?:final\s+|abstract\s+)?class\s+(\w+)")
COMBO_CONST_RE = re.compile(r"COMBO\s*=\s*(\d+)\s*L?")
DEFAULT_RE = re.compile(r"long\s+defaultCombo\(\)\s*\{[^}]*?return\s+([^;]+);", re.S)
ACT_RE = re.compile(
    r"ActivationType\s+activationType\(\)\s*\{[^}]*?return\s+ActivationType\.(\w+)",
    re.S,
)
REGISTER_RE = re.compile(r"ABILITY\.register\(\s*\"([a-z0-9_]+)\"\s*,\s*(\w+)::new")
GROUP_RE = re.compile(
    r"group\(\s*(\d+)L\s*,\s*\"([a-z0-9_]+)\"\s*,\s*(?:\"([a-z0-9_]+)\"|null)\s*,\s*(?:\"([a-z0-9_]+)\"|null)"
)
KEYS = {"1": "C", "2": "V", "3": "B"}


def ids():
    text = NARUTO_ABILITIES.read_text(encoding="utf-8")
    return {cls: name for name, cls in REGISTER_RE.findall(text)}


def combos():
    names = ids()
    rows = []
    for d in ABILITY_DIRS:
        for f in sorted(d.glob("*.java")):
            text = f.read_text(encoding="utf-8", errors="replace")
            cm = CLASS_RE.search(text)
            if not cm:
                continue
            cls = cm.group(1)
            const = COMBO_CONST_RE.search(text)
            dm = DEFAULT_RE.search(text)
            combo = None
            if dm:
                expr = dm.group(1).strip()
                if expr.isdigit():
                    combo = expr
                elif const:
                    combo = const.group(1)
            if combo is None and const:
                combo = const.group(1)
            act = ACT_RE.search(text)
            rows.append(
                {
                    "class": cls,
                    "name": names.get(cls, f.stem),
                    "combo": combo,
                    "activation": act.group(1) if act else "?",
                }
            )
    return rows


def groups():
    text = COMBO_GROUP.read_text(encoding="utf-8")
    members = set()
    bases = set()
    for combo, click, shift, hold in GROUP_RE.findall(text):
        bases.add(combo)
        for name in (click, shift, hold):
            if name:
                members.add(name)
    return bases, members


def keys(combo):
    return " ".join(KEYS.get(c, c) for c in combo)


def common_prefix(a, b):
    n = 0
    for x, y in zip(a, b):
        if x != y:
            break
        n += 1
    return n


def free_of(length, used, longer):
    out = []
    for n in range(3**length):
        digits = ""
        v = n
        for _ in range(length):
            digits = "123"[v % 3] + digits
            v //= 3
        if digits in used:
            continue
        out.append(digits)
    return out


def main():
    rows = combos()
    bases, members = groups()
    own = [r for r in rows if r["combo"] and r["name"] not in members]
    used = {r["combo"] for r in own} | bases
    longest = max(len(c) for c in used)

    print(
        f"techniques: {len(rows)}; own combos: {len(own)}; group base combos: {len(bases)}"
    )
    print()
    print("== chakra_feeding and its neighbourhood ==")
    for r in own:
        if r["name"] == "chakra_feeding":
            print(f"  {r['combo']}  {keys(r['combo'])}  {r['activation']}")
            for o in own:
                if o is r or len(o["combo"]) != len(r["combo"]):
                    continue
                if sum(1 for x, y in zip(r["combo"], o["combo"]) if x != y) == 1:
                    print(
                        f"    one key apart: {o['combo']} {o['name']} ({keys(o['combo'])})"
                    )
            for o in own:
                if o is r or len(o["combo"]) <= len(r["combo"]):
                    continue
                if o["combo"].startswith(r["combo"]):
                    print(f"    prefix conflict: {o['combo']} {o['name']}")
            for c in used:
                if r["combo"].startswith(c) and c != r["combo"]:
                    print(f"    shadowed by shorter {c} ({keys(c)})")

    print()
    print(
        "== Confusable pairs: same length, one key apart, sharing >=2 leading keys =="
    )
    pairs = []
    for a in own:
        for b in own:
            if a is b or len(a["combo"]) != len(b["combo"]) or len(a["combo"]) < 3:
                continue
            if sum(1 for x, y in zip(a["combo"], b["combo"]) if x != y) != 1:
                continue
            cp = common_prefix(a["combo"], b["combo"])
            if cp >= 2:
                pairs.append((cp, a, b))
    seen = set()
    for cp, a, b in sorted(pairs, key=lambda t: (-t[0], t[1]["combo"])):
        k = tuple(sorted((a["combo"], b["combo"])))
        if k in seen:
            continue
        seen.add(k)
        print(
            f"  [{cp}] {a['combo']} {a['name']:<26} {keys(a['combo']):<12}  vs  {b['combo']} {b['name']:<26} {keys(b['combo'])}"
        )

    print()
    print("== Repeated-key combos (same key twice in a row) ==")
    reps = []
    for r in own:
        runs = re.findall(r"(.)\1+", r["combo"])
        if runs:
            reps.append(
                (
                    max(
                        len(m)
                        for m in re.findall(r"((.)\2+)", r["combo"])
                        for m in [m[0]]
                    )
                    if runs
                    else 0,
                    r,
                )
            )
    for _, r in sorted(reps, key=lambda t: t[1]["combo"]):
        print(
            f"  {r['combo']:>6} {keys(r['combo']):<14} {r['name']:<28} {r['activation']}"
        )

    print()
    print("== Free 3-key combos (short = convenient) ==")
    for c in free_of(3, used, longest):
        longer = [r["name"] for r in own if r["combo"].startswith(c)]
        note = f"  (also prefix of {', '.join(longer)})" if longer else "  (clean)"
        print(f"  {c}  {keys(c)}{note}")

    print()
    print("== All 2-key combos (every slot is taken) ==")
    for r in sorted((r for r in own if len(r["combo"]) == 2), key=lambda r: r["combo"]):
        print(
            f"  {r['combo']}  {keys(r['combo']):<6} {r['name']:<28} {r['activation']}"
        )
    for c in sorted(b for b in bases if len(b) == 2):
        print(f"  {c}  {keys(c):<6} <group base: adhesion / thread>")

    print()
    print("== Free 4-key combos (exact) with their baggage ==")
    free4 = free_of(4, used, longest)
    print(f"  total free: {len(free4)}")
    for c in free4:
        shadow = sorted(o for o in used if o.startswith(c) and o != c)
        near = sorted(
            o
            for o in used
            if len(o) == 4 and sum(1 for x, y in zip(o, c) if x != y) == 1
        )
        note = ""
        if shadow:
            note += f" prefix of {', '.join(shadow)}"
        if near:
            note += f" | near {', '.join(near)}"
        print(f"    {c}  {keys(c):<12}{note or ' clean'}")

    print()
    print(
        "== 3-key combos that are prefixes of longer ones (look free but are shadowed) =="
    )
    for c in free_of(3, used, longest):
        longer = [(r["combo"], r["name"]) for r in own if r["combo"].startswith(c)]
        if longer:
            print(f"  {c}  {keys(c)}: " + ", ".join(f"{x} {n}" for x, n in longer))


if __name__ == "__main__":
    main()
