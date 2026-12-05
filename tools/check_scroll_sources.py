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
  found, crafted or granted. A file under ``loot_modifiers/`` only counts when its id is listed in
  ``data/forge/loot_modifiers/global_loot_modifiers.json``; an unlisted one is dead weight that
  Forge never loads, which is reported instead of silently passing.

A technique's knowledge counts as reachable when its node is not scroll-gated (it can simply be
bought) or when its scroll is obtainable and the scroll's base knowledge is reachable in the same
sense. The check follows bases transitively, so a scroll that needs an unobtainable technique is
reported too.

Exits 0 only when every scroll-gated node is reachable.
"""

import collections
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/sekwah/narutoaddon"
DATA = ROOT / "src/main/resources/data/narutoaddon"
GLOBAL_LOOT_MODIFIERS = (
    ROOT / "src/main/resources/data/forge/loot_modifiers/global_loot_modifiers.json"
)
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


# ---------- which loot modifiers Forge actually loads ----------
# A definition under data/<namespace>/loot_modifiers/ is inert until its id is listed in
# data/forge/loot_modifiers/global_loot_modifiers.json. Counting the file alone hid the
# Senrigan scrolls once: the JSON existed, the registry entry did not, so nothing dropped.
def active_loot_modifiers():
    text = read(GLOBAL_LOOT_MODIFIERS)
    if not text:
        return set()
    try:
        data = json.loads(text)
    except json.JSONDecodeError as exc:
        errors.append(
            f"ERROR: cannot parse {GLOBAL_LOOT_MODIFIERS.relative_to(ROOT)}: {exc}"
        )
        return set()
    entries = data.get("entries", [])
    if not isinstance(entries, list):
        errors.append(
            f"ERROR: {GLOBAL_LOOT_MODIFIERS.relative_to(ROOT)} has no entries array"
        )
        return set()
    return {entry for entry in entries if isinstance(entry, str)}


ACTIVE_MODIFIERS = active_loot_modifiers()


def modifier_id(path):
    """Registry id of a file under data/narutoaddon/loot_modifiers, e.g. narutoaddon:notes."""
    relative = path.relative_to(DATA / "loot_modifiers").with_suffix("")
    return f"{DATA.name}:{relative.as_posix()}"


# ---------- where scrolls can be found ----------
def mentions_scroll(text, knowledge):
    """Exact item id: ``scroll_kamui`` must not be satisfied by ``scroll_kamui_phasing``."""
    return (
        re.search(rf"narutoaddon:scroll_{re.escape(knowledge)}(?![a-z0-9_])", text)
        is not None
    )


mentions = collections.defaultdict(set)
dead_mentions = collections.defaultdict(set)
for directory in SOURCE_DIRS:
    for path in (DATA / directory).rglob("*.json"):
        if directory == "loot_modifiers" and modifier_id(path) not in ACTIVE_MODIFIERS:
            # Keep the file in the report: it explains why a scroll looks present but never drops.
            text = read(path)
            for knowledge in scrolls:
                if mentions_scroll(text, knowledge):
                    dead_mentions[knowledge].add(
                        str(path.relative_to(DATA)).replace("\\", "/")
                    )
            continue
        text = read(path)
        for knowledge in scrolls:
            if mentions_scroll(text, knowledge):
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
        message = (
            f"ERROR: {knowledge} is scroll-gated but scroll_{knowledge} drops nowhere "
            "(loot, recipe or advancement reward)"
        )
        dead = dead_mentions.get(knowledge)
        if dead:
            message += (
                "; its loot modifier is not registered in "
                "data/forge/loot_modifiers/global_loot_modifiers.json: "
                + ", ".join(sorted(dead))
            )
        errors.append(message)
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
