#!/usr/bin/env python3
"""Verify branch gating: doc table vs Skill.java / SkillBranchTiers, thresholds, reachability.

Parses:
- notes/research/progression/branch-gating.md section 5 (unlock node -> branch, tier)
- notes/research/progression/branch-gating.md section 4.3 (per-branch thresholds)
- src/.../skills/Skill.java (all nodes, branches, requires)
- src/.../skills/SkillBranchTiers.java (required tier table + thresholds)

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

# ---------- checks ----------
# 1. count
if len(doc_entries) != 193:
    fail(f"doc unlock count is {len(doc_entries)}, expected 193")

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


def branch_tier(branch, purchased):
    cnt = sum(1 for p in purchased if all_nodes[p]["branch"] == branch)
    thr = thresholds_java.get(branch, [0])
    t = 0
    for i in range(1, len(thr)):
        if cnt >= thr[i]:
            t = i
        else:
            break
    return t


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
            if info["unlock"] and info["tier"] > 0:
                if branch_tier(info["branch"], purchased) < info["tier"]:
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
