#!/usr/bin/env python3
"""Verify branch gating: doc table vs Skill.java / SkillBranchTiers, thresholds, reachability.

Parses:
- notes/research/progression/branch-gating.md section 5 (unlock node -> branch, tier)
- notes/research/progression/branch-gating.md section 4.3 (per-branch thresholds)
- src/.../skills/Skill.java (all nodes, branches, requires)
- src/.../skills/SkillBranchTiers.java (required tier table, thresholds, per-node count overrides)
- src/.../abilities/TechniqueDependencies.java (same-branch base-technique requirements)

Reachability honours both the per-node count overrides and same-branch base-technique edges, so a
node that needs N branch nodes while every remaining node needs it back is reported as unreachable.

Exits 0 only when all checks pass.
"""

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOC = ROOT / "notes/research/progression/branch-gating.md"
SKILL_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/Skill.java"
TIERS_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/SkillBranchTiers.java"
DEPS_JAVA = (
    ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/TechniqueDependencies.java"
)

errors = []


def fail(msg):
    errors.append(msg)


# ---------- parse doc section 5 ----------
doc_text = DOC.read_text(encoding="utf-8")
lines = doc_text.splitlines()

BRANCHES = {
    "CORE",
    "ATHLETICS",
    "TAIJUTSU",
    "KENJUTSU",
    "MEDICINE",
    "FIRE",
    "WATER",
    "EARTH",
    "WIND",
    "WOOD",
    "CLONES",
    "SPACE",
    "MIND",
    "SAGE",
    "GATES",
    "SHARINGAN",
    "RINNEGAN",
    "BYAKUGAN",
    "DHARMA",
    "TENSEIGAN",
    "SENRIGAN",
    "SIX_PATHS",
}

current_branch = None
doc_entries = {}  # path -> (branch, tier)
for line in lines:
    m = re.match(r"### 5\.\d+ (.+?) \(", line)
    if m:
        title = m.group(1).strip().upper().replace(" ", "_")
        if title in BRANCHES:
            current_branch = title
        else:
            key = title.split()[0]
            current_branch = key if key in BRANCHES else None
        continue
    m = re.match(r"\|\s*`([a-z0-9_]+)`\s*\|\s*(-?\d+)", line)
    if m and current_branch:
        path = m.group(1)
        tier = int(m.group(2))
        if path in doc_entries:
            fail(f"doc: duplicate node {path}")
        doc_entries[path] = (current_branch, tier)

# ---------- parse doc section 4.3 thresholds ----------
thresholds_doc = {}
in_table = False
for line in lines:
    if line.strip().startswith("| # | Ветка |"):
        in_table = True
        continue
    if in_table:
        if not line.strip().startswith("|"):
            in_table = False
            continue
        if re.match(r"\|\s*-+", line):
            continue
        if "Итого" in line:
            in_table = False
            continue
        m = re.match(
            r"\|\s*\d+\s*\|\s*([A-Z_]+)\s*\|\s*\d+\s*\|\s*\d+\s*\|\s*\d+\s*\|\s*(.+?)\s*\|",
            line,
        )
        if m:
            branch = m.group(1)
            cell = m.group(2)
            tm = re.search(
                r"(\d+)\s*/\s*(\d+)\s*/\s*(\d+)\s*/\s*(\d+)\s*/\s*(\d+)", cell
            )
            if not tm:
                fail(f"doc thresholds: cannot parse {branch}: {cell!r}")
                continue
            vals = [int(x) for x in tm.groups()]
            plus = re.search(r"\+(\d+)", cell)
            if plus:
                vals.append(int(plus.group(1)))
            thresholds_doc[branch] = [0] + vals

# ---------- parse Skill.java ----------
skill_text = SKILL_JAVA.read_text(encoding="utf-8")
skill_nodes = {}  # path -> {branch, requires, unlock}
for m in re.finditer(r"(node|unlock)\((.*?)\);", skill_text, re.S):
    kind = m.group(1)
    body = m.group(2)
    bm = re.search(r"SkillBranch\.([A-Z_]+)", body)
    if not bm:
        continue
    branch = bm.group(1)
    quotes = re.findall(r'"([^"]+)"', body)
    if not quotes:
        continue
    path = quotes[0]
    if kind == "node":
        requires = quotes[1:]
        unlock = False
    else:
        requires = quotes[2:]
        unlock = True
    skill_nodes[path] = {"branch": branch, "requires": requires, "unlock": unlock}

skill_unlocks = {p: info["branch"] for p, info in skill_nodes.items() if info["unlock"]}

# ---------- parse SkillBranchTiers.java ----------
tiers_text = TIERS_JAVA.read_text(encoding="utf-8")
tier_map = {}
for m in re.finditer(r'NODE_TIERS\.put\("([^"]+)",\s*(\d+)\)', tiers_text):
    tier_map[m.group(1)] = int(m.group(2))

thresholds_java = {}
for m in re.finditer(
    r"THRESHOLDS\.put\(SkillBranch\.([A-Z_]+),\s*new int\[\]\s*\{([^}]+)\}\)",
    tiers_text,
):
    branch = m.group(1)
    vals = [int(x.strip()) for x in m.group(2).split(",") if x.strip()]
    thresholds_java[branch] = vals

count_overrides = {}
for m in re.finditer(r'NODE_COUNT_OVERRIDES\.put\("([^"]+)",\s*(\d+)\)', tiers_text):
    count_overrides[m.group(1)] = int(m.group(2))

# ---------- parse same-branch base-technique dependencies ----------
# AbilityUnlocks#purchaseBlockReason also refuses a node whose base technique is not learned
# (BASE_REQUIREMENT_MISSING). When that base lives in the same branch, the base node counts as a
# prerequisite too - and a base node behind the same count creates a circle the plain tier formula
# cannot see. Only same-branch edges are collected: bases in other branches can be trained first.
deps_text = DEPS_JAVA.read_text(encoding="utf-8")
ability_deps = {}
for m in re.finditer(r'\b(require|weight)\("([a-z0-9_]+)"(.*?)\);', deps_text, re.S):
    kind, path, rest = m.group(1), m.group(2), m.group(3)
    names = re.findall(r'"([a-z0-9_]+)"', rest)
    if kind == "weight":
        names = [n for n in names if n != path]
    ability_deps[path] = names
for m in re.finditer(r'\b(independent|ownOnly)\("([a-z0-9_]+)"\)', deps_text):
    ability_deps[m.group(2)] = []


def family_default(path):
    """Java twin of TechniqueDependencies#defaultUnlock."""
    if path.startswith("senrigan_"):
        return ["senrigan"]
    if path.startswith("gudodama_") or path == "yin_yang_heal":
        return ["six_paths_mode"]
    if (
        path.startswith("orb_")
        or path.startswith("gravity_")
        or path
        in {
            "golden_wheel",
            "telekinesis_loot",
            "projectile_reflect",
            "flesh_rupture",
            "otsutsuki_will",
            "zero_gravity",
        }
    ):
        return ["tenseigan"]
    if (
        path.startswith("sewing_")
        or path.startswith("dimension_")
        or path.startswith("size_")
        or path in {"space_drill", "cube_summon", "armor_collapse", "black_rod_throw"}
    ):
        return ["dharma_eye"]
    if path.startswith("gate_"):
        return ["eight_gates"]
    if path.startswith("curse_seal_") and path != "curse_seal_one":
        return ["curse_seal_one"]
    if path.endswith("_cloak") and path != "chakra_cloak":
        return ["chakra_cloak"]
    if path.startswith("clone_") and path != "shadow_clone":
        return ["shadow_clone"]
    return ["chakra_charge"]


# Skill node path -> ability path for every ability unlock node.
unlock_node_by_ability = {}
node_ability = {}
for m in re.finditer(r"(node|unlock)\((.*?)\);", skill_text, re.S):
    kind = m.group(1)
    if kind != "unlock":
        continue
    body = m.group(2)
    bm = re.search(r"SkillBranch\.([A-Z_]+)", body)
    quotes = re.findall(r'"([^"]+)"', body)
    if not bm or not quotes:
        continue
    path = quotes[0]
    for q in quotes[1:]:
        if q.startswith("ability:"):
            ability = q[len("ability:") :]
            unlock_node_by_ability[ability] = path
            node_ability[path] = ability
            break

# ---------- checks ----------
# 1. count
if len(doc_entries) != 187:
    fail(f"doc unlock count is {len(doc_entries)}, expected 187")

# 2. doc set == Skill.java unlock set
doc_set = set(doc_entries)
skill_set = set(skill_unlocks)
if doc_set != skill_set:
    if doc_set - skill_set:
        fail(f"doc nodes missing in Skill.java: {sorted(doc_set - skill_set)}")
    if skill_set - doc_set:
        fail(f"Skill.java unlock nodes missing in doc: {sorted(skill_set - doc_set)}")

# 3. branch match
for path, (branch, tier) in doc_entries.items():
    if path in skill_unlocks and skill_unlocks[path] != branch:
        fail(
            f"branch mismatch for {path}: doc={branch}, Skill.java={skill_unlocks[path]}"
        )

# 4. tier map exact
if set(tier_map) != doc_set:
    if doc_set - set(tier_map):
        fail(f"SkillBranchTiers missing nodes: {sorted(doc_set - set(tier_map))}")
    if set(tier_map) - doc_set:
        fail(f"SkillBranchTiers extra nodes: {sorted(set(tier_map) - doc_set)}")
for path, (branch, tier) in doc_entries.items():
    if path in tier_map and tier_map[path] != tier:
        fail(f"tier mismatch for {path}: doc={tier}, SkillBranchTiers={tier_map[path]}")

# 5. tier range 0..4
for path, (branch, tier) in doc_entries.items():
    if tier < 0 or tier > 4:
        fail(f"invalid tier for {path}: {tier} (expected 0..4)")

# 6. thresholds: all 22 branches present in both doc and java, and equal
if set(thresholds_doc) != BRANCHES:
    fail(f"doc thresholds missing branches: {sorted(BRANCHES - set(thresholds_doc))}")
if set(thresholds_java) != BRANCHES:
    fail(f"Java thresholds missing branches: {sorted(BRANCHES - set(thresholds_java))}")
for branch in BRANCHES:
    if branch in thresholds_doc and branch in thresholds_java:
        if thresholds_doc[branch] != thresholds_java[branch]:
            fail(
                f"threshold mismatch for {branch}: doc={thresholds_doc[branch]}, java={thresholds_java[branch]}"
            )

# 7. reachability simulation using real requires graph + tiers
# Build node list with tier from SkillBranchTiers (fallback doc)
all_nodes = {}
for path, info in skill_nodes.items():
    tier = tier_map.get(path, 0) if path in doc_set else 0
    # passives default 0; unlocks use tier_map
    if path not in doc_set:
        tier = 0
    all_nodes[path] = {
        "branch": info["branch"],
        "requires": info["requires"],
        "unlock": info["unlock"],
        "tier": tier,
    }


def branch_count(branch, purchased):
    return sum(1 for p in purchased if all_nodes[p]["branch"] == branch)


def required_node_count(path):
    info = all_nodes[path]
    if not info["unlock"]:
        return 0
    if path in count_overrides:
        return count_overrides[path]
    thr = thresholds_java.get(info["branch"], [0])
    return thr[info["tier"]] if info["tier"] < len(thr) else 0


def same_branch_base_deps(path):
    """Base-technique requirements that point at another node of the same branch."""
    info = all_nodes[path]
    ability = node_ability.get(path)
    if not info["unlock"] or not ability:
        return []
    deps = ability_deps.get(ability, family_default(ability))
    result = []
    for dep in deps:
        target = unlock_node_by_ability.get(dep)
        if target and target != path and all_nodes[target]["branch"] == info["branch"]:
            result.append(target)
    return result


def simulate():
    purchased = set()
    progress = True
    while progress:
        progress = False
        for path, info in all_nodes.items():
            if path in purchased:
                continue
            if not all(r in purchased for r in info["requires"]):
                continue
            if not all(r in purchased for r in same_branch_base_deps(path)):
                continue
            if info["unlock"] and branch_count(
                info["branch"], purchased
            ) < required_node_count(path):
                continue
            purchased.add(path)
            progress = True
    return purchased


purchased = simulate()
unreachable = sorted(set(all_nodes) - purchased)
if unreachable:
    fail(f"unreachable nodes ({len(unreachable)}): {unreachable}")

# ---------- report ----------
if errors:
    print(f"FAIL: {len(errors)} issue(s)")
    for e in errors:
        print(" - " + e)
    sys.exit(1)

print(
    f"OK: {len(doc_entries)} unlock nodes, {len(all_nodes)} total nodes; thresholds and reachability pass"
)
sys.exit(0)
