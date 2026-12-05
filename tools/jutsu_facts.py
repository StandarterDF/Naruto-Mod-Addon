#!/usr/bin/env python
"""Collect machine-readable facts about Naruto addon jutsus into docs/jutsu-facts.json."""

import ast
import io
import json
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

ABILITIES_DIR = os.path.join(
    ROOT, "src", "main", "java", "com", "sekwah", "narutoaddon", "abilities"
)
SKILL_FILE = os.path.join(
    ROOT, "src", "main", "java", "com", "sekwah", "narutoaddon", "skills", "Skill.java"
)
PROGRESSION_FILE = os.path.join(
    ROOT,
    "src",
    "main",
    "java",
    "com",
    "sekwah",
    "narutoaddon",
    "progression",
    "ProgressionRules.java",
)
UNLOCKS_FILE = os.path.join(
    ROOT,
    "src",
    "main",
    "java",
    "com",
    "sekwah",
    "narutoaddon",
    "abilities",
    "AbilityUnlocks.java",
)
TECHDEPS_FILE = os.path.join(
    ROOT,
    "src",
    "main",
    "java",
    "com",
    "sekwah",
    "narutoaddon",
    "abilities",
    "TechniqueDependencies.java",
)
ITEMS_FILE = os.path.join(
    ROOT,
    "src",
    "main",
    "java",
    "com",
    "sekwah",
    "narutoaddon",
    "item",
    "NarutoItems.java",
)
NARUTO_ABILITIES_FILE = os.path.join(
    ROOT,
    "src",
    "main",
    "java",
    "com",
    "sekwah",
    "narutoaddon",
    "abilities",
    "NarutoAbilities.java",
)
DATA_ROOT = os.path.join(ROOT, "src", "main", "resources", "data", "narutoaddon")
OUT_FILE = os.path.join(ROOT, "docs", "jutsu-facts.json")

DATA_FOLDERS = ("loot_tables", "loot_modifiers", "recipes", "advancements")
KIND_MAP = {
    "loot_tables": "loot_table",
    "loot_modifiers": "loot_modifier",
    "recipes": "recipe",
    "advancements": "advancement",
}

warnings = []


# ---------------------------------------------------------------------------
# Safe expression evaluation
# ---------------------------------------------------------------------------


def _strip_suffixes(expr):
    # strip f/F/l/L/d/D suffixes attached to numeric literals
    return re.sub(r"(\d)([fFlLdD])(?![a-zA-Z])", r"\1", expr)


def _safe_eval(expr, const_map):
    """Evaluate a simple arithmetic expression with already-resolved constants."""
    if expr is None:
        return None
    s = _strip_suffixes(expr.strip())
    # substitute known constants (longest names first)
    for name in sorted(const_map, key=len, reverse=True):
        val = const_map[name]
        if val is None:
            continue
        s = re.sub(r"\b" + re.escape(name) + r"\b", repr(val), s)
    # whitelist check
    if not re.fullmatch(r"[0-9eE.+\-*/() \t\n]+", s):
        return None
    try:
        node = ast.parse(s, mode="eval")
    except SyntaxError:
        return None
    try:
        return _eval_node(node.body)
    except (ValueError, ZeroDivisionError, TypeError):
        return None


def _eval_node(node):
    if isinstance(node, ast.Constant) and isinstance(node.value, (int, float)):
        return node.value
    if isinstance(node, ast.Num):  # py<3.8 compat
        return node.n
    if isinstance(node, ast.BinOp):
        l = _eval_node(node.left)
        r = _eval_node(node.right)
        if isinstance(node.op, ast.Add):
            return l + r
        if isinstance(node.op, ast.Sub):
            return l - r
        if isinstance(node.op, ast.Mult):
            return l * r
        if isinstance(node.op, ast.Div):
            if r == 0:
                raise ZeroDivisionError
            return l / r
        raise ValueError("bad op")
    if isinstance(node, ast.UnaryOp):
        v = _eval_node(node.operand)
        if isinstance(node.op, ast.UAdd):
            return +v
        if isinstance(node.op, ast.USub):
            return -v
        raise ValueError("bad unary")
    raise ValueError("bad node")


def parse_constants(text):
    """Return ordered list of (name, raw_expr) and dict name->value (evaluated)."""
    const_list = []
    const_map = {}
    for m in re.finditer(
        r"static\s+final\s+(?:float|int|long|double)\s+(\w+)\s*=\s*([^;]+);", text, re.S
    ):
        name = m.group(1)
        raw = m.group(2)
        const_list.append((name, raw))
        val = _safe_eval(raw, const_map)
        const_map[name] = val
    return const_list, const_map


# ---------------------------------------------------------------------------
# 1. NarutoAbilities registrations
# ---------------------------------------------------------------------------


def find_class_files():
    idx = {}
    for root, _, files in os.walk(ABILITIES_DIR):
        for fn in files:
            if not fn.endswith(".java"):
                continue
            path = os.path.join(root, fn)
            with io.open(path, encoding="utf-8") as f:
                text = f.read()
            for m in re.finditer(r"\bclass\s+(\w+)", text):
                if m.group(1) not in idx:
                    idx[m.group(1)] = path
    return idx


def parse_registrations(text):
    """Return list of (id, class_name)."""
    result = []
    # balanced-paren scan for ABILITY.register(
    i = 0
    needle = "ABILITY.register("
    while True:
        pos = text.find(needle, i)
        if pos == -1:
            break
        start = pos + len(needle)
        # find matching close paren
        depth = 1
        j = start
        while j < len(text) and depth > 0:
            c = text[j]
            if c == "(":
                depth += 1
            elif c == ")":
                depth -= 1
            j += 1
        inner = text[start : j - 1]
        # id
        idm = re.search(r'"([a-z0-9_]+)"', inner)
        if not idm:
            i = j
            continue
        ability_id = idm.group(1)
        # class name
        class_name = None
        # method ref: Foo::new
        mr = re.search(r"(\w+)\s*::\s*new", inner)
        if mr:
            class_name = mr.group(1)
        else:
            # new Foo(
            nr = re.search(r"new\s+(\w+)\s*\(", inner)
            if nr:
                class_name = nr.group(1)
        if class_name:
            result.append((ability_id, class_name))
        i = j
    return result


class_files = find_class_files()
na_text = io.open(NARUTO_ABILITIES_FILE, encoding="utf-8").read()
registrations = parse_registrations(na_text)

abilities = {}
for ability_id, class_name in registrations:
    # find file
    fpath = class_files.get(class_name)
    rel_path = None
    if fpath:
        rel_path = os.path.relpath(fpath, ROOT).replace(os.sep, "/")
    if fpath is None:
        warnings.append(
            "class not found for ability %s (%s)" % (ability_id, class_name)
        )
        continue
    text = io.open(fpath, encoding="utf-8").read()
    const_list, const_map = parse_constants(text)

    # cooldownTicks
    cooldown = None
    m = re.search(r"getCooldown\(\)\s*\{[^}]*?return\s+([^;]+);", text, re.S)
    if m:
        cooldown = _safe_eval(m.group(1), const_map)
    if cooldown is None:
        # constant named COOLDOWN
        if "COOLDOWN" in const_map and const_map["COOLDOWN"] is not None:
            cooldown = const_map["COOLDOWN"]
    # ensure int-ish
    if isinstance(cooldown, float) and cooldown.is_integer():
        cooldown = int(cooldown)

    # activation
    activation = None
    m = re.search(
        r"ActivationType\s+activationType\(\)[^{]*\{\s*return\s+[^;]*?\.(\w+)",
        text,
        re.S,
    )
    if m:
        activation = m.group(1)

    # nature
    nature = None
    m = re.search(r"nature\(\)\s*\{[^}]*?Nature\.(\w+)", text, re.S)
    if m:
        nature = m.group(1)

    # noiseRadius
    noise_radius = None
    m = re.search(r"noiseRadius\(\)\s*\{[^}]*?return\s+([^;]+);", text, re.S)
    if m:
        v = _safe_eval(m.group(1), const_map)
        if v is not None:
            noise_radius = int(v) if isinstance(v, float) and v.is_integer() else v

    # cost: max constants with COST in name
    cost_consts = {}
    for name, raw in const_list:
        if "COST" in name:
            v = const_map.get(name)
            if v is not None:
                cost_consts[name] = v
    cost = max(cost_consts.values()) if cost_consts else None

    # damage: max constants with DAMAGE
    damage_consts = {}
    for name, raw in const_list:
        if "DAMAGE" in name:
            v = const_map.get(name)
            if v is not None:
                damage_consts[name] = v
    damage = max(damage_consts.values()) if damage_consts else None

    # radius: max constants with RADIUS or RANGE
    radius_consts = {}
    for name, raw in const_list:
        if "RADIUS" in name or "RANGE" in name:
            v = const_map.get(name)
            if v is not None:
                radius_consts[name] = v
    radius = max(radius_consts.values()) if radius_consts else None

    # durationTicks: max constants with DURATION or LIFETIME
    dur_consts = {}
    for name, raw in const_list:
        if "DURATION" in name or "LIFETIME" in name:
            v = const_map.get(name)
            if v is not None:
                dur_consts[name] = v
    duration = max(dur_consts.values()) if dur_consts else None
    if isinstance(duration, float) and duration.is_integer():
        duration = int(duration)

    abilities[ability_id] = {
        "class": class_name,
        "file": rel_path,
        "activation": activation,
        "cooldownTicks": cooldown,
        "cost": cost,
        "costConstants": cost_consts,
        "damage": damage,
        "damageConstants": damage_consts,
        "radius": radius,
        "durationTicks": duration,
        "nature": nature,
        "noiseRadius": noise_radius,
        "basic": False,  # filled later
    }

# BASIC set from AbilityUnlocks
basic_ids = set()
bu_text = io.open(UNLOCKS_FILE, encoding="utf-8").read()
m = re.search(r"BASIC\s*=\s*Set\.of\((.*?)\);", bu_text, re.S)
if m:
    for s in re.findall(r'"([a-z0-9_]+)"', m.group(1)):
        basic_ids.add(s)
for aid in abilities:
    if aid in basic_ids:
        abilities[aid]["basic"] = True

# ---------------------------------------------------------------------------
# 2. Skill.java
# ---------------------------------------------------------------------------

skill_text = io.open(SKILL_FILE, encoding="utf-8").read()

# SCROLL_GATED
scroll_gated = set()
m = re.search(r"SCROLL_GATED\s*=\s*Set\.of\((.*?)\);", skill_text, re.S)
if m:
    for s in re.findall(r'"ability:([a-z0-9_]+)"', m.group(1)):
        scroll_gated.add(s)

skill_nodes = []  # list of dicts with path, branch, x, y, cost, requires, unlock (or None), scrollGated
for m in re.finditer(
    r"(node|unlock)\(\s*\"([^\"]+)\"\s*,\s*SkillBranch\.(\w+)\s*,\s*(-?\d+)\s*,\s*(-?\d+)\s*,\s*(\d+)\s*,\s*(.*?)\)\s*;",
    skill_text,
    re.S,
):
    kind = m.group(1)
    path = m.group(2)
    branch = m.group(3)
    x = int(m.group(4))
    y = int(m.group(5))
    cost = int(m.group(6))
    tail = m.group(7)
    strs = re.findall(r'"([^"]*)"', tail)
    unlock_key = None
    requires = []
    if kind == "unlock":
        if strs:
            unlock_key = strs[0]
            requires = strs[1:]
    else:
        requires = strs
    # scrollGated
    sg = False
    if unlock_key and unlock_key.startswith("ability:"):
        aid = unlock_key[len("ability:") :]
        if aid in scroll_gated:
            sg = True
    skill_nodes.append(
        {
            "path": path,
            "branch": branch,
            "x": x,
            "y": y,
            "cost": cost,
            "requires": requires,
            "unlock": unlock_key,
            "scrollGated": sg,
        }
    )

skills = {}  # ability:<id> -> node info
skills_by_path = {}  # path -> node info
for node in skill_nodes:
    info = {
        "path": node["path"],
        "branch": node["branch"],
        "x": node["x"],
        "y": node["y"],
        "cost": node["cost"],
        "requires": node["requires"],
        "scrollGated": node["scrollGated"],
    }
    skills_by_path[node["path"]] = info
    if node["unlock"] and node["unlock"].startswith("ability:"):
        aid = node["unlock"][len("ability:") :]
        skills["ability:" + aid] = info

# ---------------------------------------------------------------------------
# 3. ProgressionRules boss milestones
# ---------------------------------------------------------------------------

pr_text = io.open(PROGRESSION_FILE, encoding="utf-8").read()
boss_milestones = {}
# find method
method_match = re.search(
    r"requiredBossMilestones\(String unlockKey\)\s*\{(.*?)\n\s*private", pr_text, re.S
)
if not method_match:
    method_match = re.search(
        r"public static List<String> requiredBossMilestones\(String unlockKey\) \{(.*?)\n    \}",
        pr_text,
        re.S,
    )
parsed_ok = False
if method_match:
    body = method_match.group(1)
    # find case blocks
    # pattern: case ... -> { ... } or case ... -> out.add...
    # We'll split by 'case ' and 'default'
    # Find all case labels
    case_iter = list(re.finditer(r"case\s+([^->]+?)\s*->", body, re.S))
    for idx, cm in enumerate(case_iter):
        labels_raw = cm.group(1)
        # extract quoted strings from labels
        labels = re.findall(r'"([^"]+)"', labels_raw)
        # block until next case/default or end
        start = cm.end()
        if idx + 1 < len(case_iter):
            end = case_iter[idx + 1].start()
        else:
            # until default or closing
            dend = body.find("default", start)
            if dend == -1:
                dend = len(body)
            end = dend
        block = body[start:end]
        milestones = re.findall(r'out\.add\(\s*"([^"]+)"\s*\)', block)
        for label in labels:
            boss_milestones[label] = list(milestones)
    if boss_milestones:
        parsed_ok = True

if not parsed_ok:
    warnings.append(
        "ProgressionRules.requiredBossMilestones parse failed; using fallback table"
    )
    boss_milestones = {
        "kamui": ["elder_guardian"],
        "kamui_phasing": ["elder_guardian"],
        "tailed_cloak": ["wither"],
        "tenseigan": ["wither"],
        "dharma_eye": ["wither"],
        "rinnegan": ["ender_dragon"],
        "rasenshuriken": ["ender_dragon"],
        "six_paths_mode": ["six_paths_dragon", "warden_six_paths"],
        "sage_mode": ["warden"],
        "perfect_cloak": ["warden"],
    }

# ---------------------------------------------------------------------------
# 4. NarutoItems scrolls
# ---------------------------------------------------------------------------

items_text = io.open(ITEMS_FILE, encoding="utf-8").read()
scrolls = {}
for m in re.finditer(
    r'createScroll\(\s*"([a-z0-9_]+)"\s*(?:,\s*(null|"[a-z0-9_]+"))?', items_text, re.S
):
    knowledge = m.group(1)
    base_raw = m.group(2)
    if base_raw is None or base_raw == "null":
        base = None
    else:
        base = base_raw.strip().strip('"')
    scrolls.setdefault(
        knowledge, {"item": "scroll_" + knowledge, "base": base, "sources": []}
    )

# sources: search substring in JSON files
needle_tmpl = "narutoaddon:scroll_{}"
for knowledge in list(scrolls.keys()):
    needle = needle_tmpl.format(knowledge)
    sources = []
    for folder in DATA_FOLDERS:
        fdir = os.path.join(DATA_ROOT, folder)
        if not os.path.isdir(fdir):
            continue
        for root, _, files in os.walk(fdir):
            for fn in files:
                if not fn.endswith(".json"):
                    continue
                path = os.path.join(root, fn)
                try:
                    with io.open(path, encoding="utf-8") as fh:
                        text = fh.read()
                except Exception:
                    continue
                if needle in text:
                    rel = os.path.relpath(
                        path,
                        os.path.join(
                            ROOT, "src", "main", "resources", "data", "narutoaddon"
                        ),
                    ).replace(os.sep, "/")
                    sources.append({"kind": KIND_MAP[folder], "path": rel})
    scrolls[knowledge]["sources"] = sources

# ---------------------------------------------------------------------------
# 5. TechniqueDependencies
# ---------------------------------------------------------------------------

td_text = io.open(TECHDEPS_FILE, encoding="utf-8").read()
dependencies = {}


def add_dep(ability, dep, weight):
    dependencies.setdefault(ability, [])
    # dedup
    for existing in dependencies[ability]:
        if existing["id"] == dep:
            return
    dependencies[ability].append({"id": dep, "weight": weight})


# weight calls
for m in re.finditer(r'weight\(\s*"([a-z0-9_]+)"\s*,(.*?)\);', td_text, re.S):
    ability = m.group(1)
    tail = m.group(2)
    # pairs: string, number
    tokens = re.findall(r'"([a-z0-9_]+)"\s*,\s*([0-9.]+(?:[fFdDlL])?)', tail)
    for dep, num in tokens:
        val = _safe_eval(num, {})
        if val is None:
            try:
                val = float(num.rstrip("fFdDlL"))
            except ValueError:
                val = None
        add_dep(ability, dep, val)

# require calls
for m in re.finditer(r'require\(\s*"([a-z0-9_]+)"\s*,(.*?)\);', td_text, re.S):
    ability = m.group(1)
    tail = m.group(2)
    # strings in tail
    deps = re.findall(r'"([a-z0-9_]+)"', tail)
    for dep in deps:
        if dep == ability:
            continue
        add_dep(ability, dep, None)

# convert dependency ids to ability paths? spec: id = dep_path (string). keep as is.

# ---------------------------------------------------------------------------
# Assemble
# ---------------------------------------------------------------------------

# bossMilestones keys are ability paths already.

# meta warnings count
meta = {
    "abilities": len(abilities),
    "skillNodes": len(skill_nodes),
    "scrollGated": len(scroll_gated),
    "warnings": warnings,
}

out = {
    "generatedBy": "tools/jutsu_facts.py",
    "meta": meta,
    "abilities": abilities,
    "skills": skills,
    "skillsByPath": skills_by_path,
    "scrolls": scrolls,
    "bossMilestones": boss_milestones,
    "dependencies": dependencies,
}

os.makedirs(os.path.dirname(OUT_FILE), exist_ok=True)
with io.open(OUT_FILE, "w", encoding="utf-8") as f:
    json.dump(out, f, ensure_ascii=False, indent=2)

print(
    "abilities=%d skillNodes=%d scrollGated=%d warnings=%d scrolls=%d"
    % (len(abilities), len(skill_nodes), len(scroll_gated), len(warnings), len(scrolls))
)
print("warnings:")
for w in warnings:
    print("  - " + w)
