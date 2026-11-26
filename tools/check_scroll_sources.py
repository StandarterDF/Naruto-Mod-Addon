#!/usr/bin/env python3
"""Progression gate: every scroll-gated node must have a scroll that actually drops.

A node listed in ``Skill.SCROLL_GATED`` cannot be bought without reading its scroll, and a scroll
whose base technique is unknown cannot be read either. Removing a scroll from the loot therefore
silently blocks a whole chain - exactly what happened when the boss tables were emptied while
``perfect_cloak`` and ``tailed_cloak`` stayed scroll-gated.

This check reads the real declarations, not a copy:

* ``Skill.SCROLL_GATED`` - which techniques ask for a scroll;
* ``NarutoItems.createScroll`` - which scroll teaches what, and what its base technique is;
* ``data/narutoaddon/{loot_modifiers,loot_tables,recipes,advancements}`` - which scrolls can be
  found, crafted or granted.

A technique's knowledge counts as reachable when its node is not scroll-gated (it can simply be
bought) or when its scroll is obtainable and the scroll's base knowledge is reachable in the same
sense. The check follows bases transitively, so a scroll that needs an unobtainable technique is
reported too.

Exits 0 only when every scroll-gated node is reachable.
"""

import collections
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/sekwah/narutoaddon"
DATA = ROOT / "src/main/resources/data/narutoaddon"
SOURCE_DIRS = ("loot_modifiers", "loot_tables", "recipes", "advancements")

errors = []


def read(path):
    try:
        return path.read_text(encoding="utf-8")
    except OSError as exc:
        errors.append(f"ERROR: cannot read {path.relative_to(ROOT)}: {exc}")
        return ""


# ---------- which nodes demand a scroll ----------
skill_text = read(SRC / "skills/Skill.java")
match = re.search(r"SCROLL_GATED\s*=\s*Set\.of\((.*?)\);", skill_text, re.S)
if match is None:
    errors.append("ERROR: Skill.java no longer declares SCROLL_GATED")
    gated = set()
else:
    gated = set(re.findall(r'"ability:([a-z0-9_]+)"', match.group(1)))

# ---------- which scroll teaches what, and on what base ----------
items_text = read(SRC / "item/NarutoItems.java")
scrolls = {}
for line in items_text.splitlines():
    found = re.search(
        r'RegistryObject<Item> SCROLL_[A-Z0-9_]+ = createScroll\("([a-z0-9_]+)"'
        r'(?:,\s*(null|"[a-z0-9_]+"))?',
        line,
    )
    if found is None:
        continue
    base = found.group(2)
    scrolls[found.group(1)] = (
        None if base is None or base == "null" else base.strip('"')
    )

# ---------- where scrolls can be found ----------
mentions = collections.defaultdict(set)
for directory in SOURCE_DIRS:
    for path in (DATA / directory).rglob("*.json"):
        text = read(path)
        for knowledge in scrolls:
            if f"narutoaddon:scroll_{knowledge}" in text:
                mentions[knowledge].add(str(path.relative_to(DATA)).replace("\\", "/"))


def knowledge_reachable(knowledge, seen=None):
    """True when the technique can be learned: bought as a node, or read from an obtainable scroll."""
    if knowledge not in gated:
        return True
    if not mentions.get(knowledge):
        return False
    base = scrolls.get(knowledge)
    if base is None:
        return True
    seen = set() if seen is None else seen
    if base in seen:
        return False
    seen.add(base)
    return knowledge_reachable(base, seen)


# ---------- checks ----------
for knowledge in sorted(gated):
    if knowledge not in scrolls:
        errors.append(f"ERROR: {knowledge} is scroll-gated but has no scroll item")
        continue
    if not mentions.get(knowledge):
        errors.append(
            f"ERROR: {knowledge} is scroll-gated but scroll_{knowledge} drops nowhere "
            "(loot, recipe or advancement reward)"
        )
    elif not knowledge_reachable(knowledge):
        errors.append(
            f"ERROR: {knowledge} is scroll-gated and its scroll_{knowledge} needs "
            f"{scrolls.get(knowledge)}, which cannot be learned"
        )

for knowledge, base in sorted(scrolls.items()):
    if base is not None and not knowledge_reachable(base):
        errors.append(
            f"ERROR: scroll_{knowledge} cannot be read: base technique {base} is unreachable"
        )

if errors:
    for error in errors:
        print(error)
    print(f"FAILED: {len(errors)} check(s)")
    sys.exit(1)

print(
    f"PASS: {len(gated)} scroll-gated nodes, {len(scrolls)} scrolls; "
    "every node and every scroll base is reachable"
)
sys.exit(0)
