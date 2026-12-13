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


def _balanced_inner(text, open_idx):
    """Content between the '(' at open_idx and its matching ')' (None if unbalanced)."""
    depth = 1
    j = open_idx + 1
    while j < len(text) and depth > 0:
        c = text[j]
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        j += 1
    if depth != 0:
        return None
    return text[open_idx + 1 : j - 1]


def _split_top_commas(s):
    """Split on commas that are not nested inside (), [] or {}."""
    parts = []
    depth = 0
    cur = ""
    for ch in s:
        if ch in "([{":
            depth += 1
        elif ch in ")]}":
            depth -= 1
        if ch == "," and depth == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += ch
    if cur.strip():
        parts.append(cur)
    return [p.strip() for p in parts if p.strip()]


def parse_registrations(text):
    """Return list of (id, class_name, ctor_arg).

    ctor_arg is the raw constructor argument text for ``new Foo(...)`` registrations
    (None for ``Foo::new`` method refs); it lets the price extractor follow a
    ``Settings`` constant passed into the constructor.
    """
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
        ctor_arg = None
        # method ref: Foo::new
        mr = re.search(r"(\w+)\s*::\s*new", inner)
        if mr:
            class_name = mr.group(1)
        else:
            # new Foo(
            nr = re.search(r"new\s+(\w+)\s*\(", inner)
            if nr:
                class_name = nr.group(1)
                ctor_arg = _balanced_inner(text, start + nr.end() - 1)
        if class_name:
            result.append((ability_id, class_name, ctor_arg))
        i = j
    return result


# ---------------------------------------------------------------------------
# Price extraction (Settings records, class constants, pool-share formulas)
# ---------------------------------------------------------------------------

MODE_CURVE_FILE = os.path.join(
    ROOT,
    "src",
    "main",
    "java",
    "com",
    "sekwah",
    "narutoaddon",
    "abilities",
    "ModeResourceCurve.java",
)


def parse_mode_curves():
    """{path: {"base": float, "ramp": float, "flat": float, "senin": bool}} from
    ModeResourceCurve.CURVES. base/ramp are percentages of the pool per second."""
    curves = {}
    if not os.path.exists(MODE_CURVE_FILE):
        return curves
    text = io.open(MODE_CURVE_FILE, encoding="utf-8").read()
    for m in re.finditer(
        r'Map\.entry\(\s*"([a-z0-9_]+)"\s*,\s*new\s+Curve\(([^)]*)\)', text
    ):
        path = m.group(1)
        args = [a.strip() for a in _split_top_commas(m.group(2))]
        if len(args) < 4:
            continue

        def num(i):
            try:
                return float(_strip_suffixes(args[i]))
            except (ValueError, IndexError):
                return 0.0

        curves[path] = {
            "base": num(0),
            "ramp": num(1),
            "flat": num(4) if len(args) > 4 else 0.0,
            "senin": args[3].lower().startswith("true"),
        }
    return curves


def superclass_text(text, class_files):
    """Source of the direct superclass, or None."""
    m = re.search(r"class\s+\w+(?:<[^>]*>)?\s+extends\s+(\w+)", text)
    if not m:
        return None
    path = class_files.get(m.group(1))
    if not path:
        return None
    return io.open(path, encoding="utf-8").read()


def parse_record_fields(text, rec_name="Settings"):
    """[(type, name)] of a record's components, or (None, None)."""
    m = re.search(r"record\s+" + re.escape(rec_name) + r"\s*\((.*?)\)\s*\{", text, re.S)
    if not m:
        return None, None
    fields = []
    for part in _split_top_commas(m.group(1)):
        mm = re.match(r"([\w.<>]+)\s+(\w+)", part)
        if mm:
            fields.append((mm.group(1), mm.group(2)))
    return rec_name, (fields or None)


def settings_cost_index(fields):
    """Index of the float/double component whose name carries a cost."""
    for idx, (typ, name) in enumerate(fields):
        if "cost" in name.lower() and typ.lower() in ("float", "double"):
            return idx
    return None


def find_record_const_args(text, rec_name, const_name):
    """Raw ``new RecName(...)`` argument list of a constant, or None."""
    m = re.search(
        re.escape(const_name) + r"\s*=\s*new\s+" + re.escape(rec_name) + r"\s*\(", text
    )
    if not m:
        return None
    return _balanced_inner(text, m.end() - 1)


def extract_settings_price(text, super_text, ctor_arg, const_map):
    """Chakra cost from a Settings record, or None.

    Follows the Settings constant named by the registration constructor argument,
    or by the constructor's ``super(...)`` call; the record may live in a superclass.
    """
    rec_name, fields = None, None
    for src in (text, super_text):
        if not src:
            continue
        rec_name, fields = parse_record_fields(src)
        if rec_name:
            break
    if not rec_name or not fields:
        return None
    idx = settings_cost_index(fields)
    if idx is None:
        return None

    const_name = None
    if ctor_arg:
        seg = ctor_arg.strip().split(".")[-1]
        if re.fullmatch(r"[A-Z][A-Z0-9_]*", seg):
            const_name = seg
    if const_name is None:
        for src in (text, super_text):
            if not src:
                continue
            m = re.search(r"super\s*\(\s*(\w+)\s*\)", src)
            if m:
                const_name = m.group(1)
                break
    if const_name is None:
        return None
    for src in (text, super_text):
        if not src:
            continue
        args = find_record_const_args(src, rec_name, const_name)
        if args is None:
            continue
        vals = _split_top_commas(args)
        if idx < len(vals):
            v = _safe_eval(vals[idx], const_map)
            if v is not None:
                return v
    return None


def classify_cost_consts(const_list, const_map):
    """(flat, per_tick, per_gate) cost constants by name; service ones excluded."""
    flat, per_tick, per_gate = {}, {}, {}
    for name, _raw in const_list:
        v = const_map.get(name)
        if v is None:
            continue
        u = name.upper()
        if any(tok in u for tok in ("CREDIT", "FACTOR", "WEIGHT", "SHARE_TICKS")):
            continue
        if u.endswith("_PER_GATE"):
            per_gate[name] = v
        elif (
            u.endswith("PER_TICK")
            or u in ("DRAIN_PER_TICK", "PER_TICK", "UPKEEP")
            or u.endswith("_UPKEEP")
        ):
            if u.endswith(("_MAX", "_MIN", "_BASE")):
                continue
            per_tick[name] = v
        elif "COST" in u:
            flat[name] = v
    return flat, per_tick, per_gate


def pick_per_tick(per_tick):
    """The base per-tick price: an explicit chakra/cost/drain row wins, else the max."""
    for pref in (
        "CHAKRA_PER_TICK",
        "COST_PER_TICK",
        "DRAIN_PER_TICK",
        "PER_TICK",
        "UPKEEP",
    ):
        if pref in per_tick:
            return per_tick[pref]
    return max(per_tick.values())


def pick_flat(flat):
    """Flat price from COST constants, ignoring service rows (WORKER_COST etc.)."""
    vals = {n: v for n, v in flat.items() if "WORKER" not in n.upper()}
    return max(vals.values()) if vals else None


def detect_charges_or_free(text):
    """A non-chakra price: substitution charges, or a free cast when nothing is spent."""
    m = re.search(r"useSubstitution\s*\(\s*(\d+)\s*\)", text)
    if m:
        return {
            "kind": "charges",
            "value": int(m.group(1)),
            "source": "useSubstitution",
        }
    if re.search(r"useChakra", text):
        return None
    m = re.search(r"boolean\s+handleCost\s*\([^)]*\)\s*\{", text)
    if not m:
        return None
    # body between the opening brace and its match
    depth = 1
    j = m.end()
    while j < len(text) and depth > 0:
        c = text[j]
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
        j += 1
    body = text[m.end() : j - 1]
    if re.search(r"return\s+true", body):
        return {"kind": "free", "value": 0, "source": "handleCost"}
    return None


def detect_pool_share(text, const_map):
    """A ``getMaxChakra() * X`` share, resolved to the fraction X, or None."""
    m = re.search(
        r"getMaxChakra\(\)\s*\*\s*([A-Za-z_]\w*|[0-9]+(?:\.[0-9]+)?[fFdD]?)", text
    )
    if not m:
        return None
    tok = m.group(1)
    if tok[0].isdigit():
        v = _safe_eval(tok, {})
    else:
        v = const_map.get(tok)
    if v is None or v <= 0 or v > 1:
        return None
    return v


def ability_id_path(text):
    """The ``new ResourceLocation("ns", "path")`` id of the class, or None."""
    m = re.search(
        r'new\s+ResourceLocation\(\s*"[a-z0-9_.]+"\s*,\s*"([a-z0-9_]+)"\s*\)', text
    )
    return m.group(1) if m else None


def extract_price(text, const_list, const_map, ctor_arg, super_text, curves):
    """Structured price for one ability, or None when nothing is derivable.

    Priority: Settings record, flat COST constant, per-tick constant, per-gate
    constant, substitution charge / free cast, mode-curve share, pool-share formula.
    """
    v = extract_settings_price(text, super_text, ctor_arg, const_map)
    if v is not None:
        if v == 0:
            return {"kind": "free", "value": 0, "source": "settings"}
        return {"kind": "flat", "value": v, "source": "settings"}

    flat, per_tick, per_gate = classify_cost_consts(const_list, const_map)
    if flat:
        v = pick_flat(flat)
        if v is not None:
            return {"kind": "flat", "value": v, "source": "constants"}
    if per_tick:
        return {
            "kind": "per_tick",
            "value": pick_per_tick(per_tick),
            "source": "constants",
        }
    if per_gate:
        chakra = per_gate.get("CHAKRA_PER_GATE")
        stamina = per_gate.get("STAMINA_PER_GATE")
        if chakra is not None:
            return {
                "kind": "per_unit",
                "value": chakra,
                "unit": "gate",
                "extra": stamina,
                "source": "constants",
            }

    r = detect_charges_or_free(text)
    if r:
        return r

    if "ModeResourceCurve.currentUpkeepPerTick" in text:
        path = ability_id_path(text)
        curve = curves.get(path) if path else None
        if curve and curve["base"] > 0:
            return {
                "kind": "share",
                "share": curve["base"] / 100.0,
                "source": "mode curve",
            }

    share = detect_pool_share(text, const_map)
    if share is not None:
        return {"kind": "share", "share": share, "source": "formula"}

    return None


class_files = find_class_files()
na_text = io.open(NARUTO_ABILITIES_FILE, encoding="utf-8").read()
registrations = parse_registrations(na_text)

curves = parse_mode_curves()
abilities = {}
for ability_id, class_name, ctor_arg in registrations:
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
    super_text = superclass_text(text, class_files)
    price = extract_price(text, const_list, const_map, ctor_arg, super_text, curves)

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
        "price": price,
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
