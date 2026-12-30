#!/usr/bin/env python3
"""Extract jutsu data into docs/jutsu-data.json, driven by the ability registry.

The registry (``docs/jutsu-facts.json`` -> ``abilities``, built by
``tools/jutsu_facts.py`` from ``NarutoAbilities.java``) is the source of
completeness: every registered ability gets an entry. The previous hand-written
list in ``jutsu-data.json`` is kept only as a dictionary of overrides (names,
categories, secrets, manual costs); everything the registry has that the manual
list lacks is generated automatically. Abilities that are no longer registered
are dropped, and the page generator cleans up their stale pages.

Usage:
    python tools/build_docs_jutsu.py --extract
    python tools/build_docs_jutsu.py --check
    python tools/build_docs_jutsu.py --table          # append missing rows to docs/techniques.html
    python tools/build_docs_jutsu.py --table-check    # exit 1 if the table is out of date
"""

import argparse
import html as _html
import io
import json
import re
import sys
from pathlib import Path


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------

_PROJECT_ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_docs_jutsu_pages import combo_cell  # canonical combo-cell markup


def _read(path: str) -> str:
    p = _PROJECT_ROOT / path
    return p.read_text(encoding="utf-8")


def _write_json(path: str, data: object) -> None:
    p = _PROJECT_ROOT / path
    p.write_text(
        json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )


def _read_json(path: str) -> object:
    p = _PROJECT_ROOT / path
    return json.loads(p.read_text(encoding="utf-8"))


def parse_lang(text: str) -> dict[str, str]:
    """Return {key: value} from a lang JSON file."""
    return json.loads(text)


# ---------------------------------------------------------------------------
# ComboLayout parser
# ---------------------------------------------------------------------------


def parse_combo_layout(text: str) -> dict[str, str]:
    """Return {combo_digits: ability_id} from ComboLayout.java source."""
    result: dict[str, str] = {}
    m = re.search(r"private\s+static\s+final\s+String\[\]\s+LAYOUT\s*=\s*\{", text)
    if not m:
        return result
    block = text[m.end() :]
    end = block.find("};")
    if end < 0:
        return result
    block = block[:end]
    for line in block.split("\n"):
        line = line.strip().strip('"').strip()
        if not line or line.startswith("//"):
            continue
        parts = line.split(None, 1)
        if len(parts) == 2:
            digits = parts[0].strip('"')
            ability = parts[1].strip().strip('"').rstrip(",").strip('"').strip()
            if digits.isdigit():
                result[digits] = ability
    return result


_GROUP_RE = re.compile(
    r'group\(\s*(\d+)L?\s*,\s*"([a-z0-9_]+)"\s*,\s*'
    r'(null|"([a-z0-9_]+)")\s*,\s*(null|"([a-z0-9_]+)")\s*\)'
)


def parse_combo_group(text: str) -> dict[str, dict]:
    """Return {ability_id: {"combo": digits, "modifiers": [...]}} from ComboGroup.java.

    A technique may sit in several groups/slots; the combo of the first
    declaration wins and modifiers are merged in tap, shift, hold order.
    """
    result: dict[str, dict] = {}
    for m in _GROUP_RE.finditer(text):
        digits = m.group(1)
        slots = [("tap", m.group(2)), ("shift", m.group(4)), ("hold", m.group(6))]
        for modifier, ability_id in slots:
            if not ability_id:
                continue
            info = result.setdefault(ability_id, {"combo": digits, "modifiers": []})
            if modifier not in info["modifiers"]:
                info["modifiers"].append(modifier)
    for info in result.values():
        order = {"tap": 0, "shift": 1, "hold": 2}
        info["modifiers"].sort(key=lambda x: order[x])
    return result


# ---------------------------------------------------------------------------
# Category derivation (registry-driven)
# ---------------------------------------------------------------------------

# Tree branch -> docs category. The eye-clan branches all live in "Додзюцу".
BRANCH_CATEGORY: dict[str, str] = {
    "SHARINGAN": "dojutsu",
    "RINNEGAN": "dojutsu",
    "BYAKUGAN": "dojutsu",
    "SENRIGAN": "dojutsu",
    "DHARMA": "dojutsu",
    "TENSEIGAN": "dojutsu",
    "SIX_PATHS": "sixpaths",
    "CLONES": "clones",
    "SPACE": "space",
    "TAIJUTSU": "taijutsu",
    "KENJUTSU": "taijutsu",
    "GATES": "taijutsu",
    "FIRE": "elemental",
    "WATER": "elemental",
    "EARTH": "elemental",
    "WIND": "elemental",
    "WOOD": "elemental",
    "MEDICINE": "defence",
    "ATHLETICS": "athletics",
    "MIND": "illusion",
    "SAGE": "body",
    "CORE": "basics",
}

# Path-prefix fallback for registered abilities that have no tree node.
PREFIX_CATEGORY: list[tuple[str, str]] = [
    ("senrigan_", "dojutsu"),
    ("sharingan_", "dojutsu"),
    ("rinnegan_", "dojutsu"),
    ("byakugan_", "dojutsu"),
    ("dharma_", "dojutsu"),
    ("dimension_", "dojutsu"),
    ("size_", "dojutsu"),
    ("orb_", "dojutsu"),
    ("golden_", "dojutsu"),
    ("gravity_", "dojutsu"),
    ("mass_", "dojutsu"),
    ("water_", "elemental"),
    ("fire_", "elemental"),
    ("flame_", "elemental"),
    ("wind_", "elemental"),
    ("earth_", "elemental"),
    ("wood_", "elemental"),
]

# Last resort when neither a branch nor a known prefix matches.
OTHER_CATEGORY: tuple[str, str] = ("other", "Прочее")

ACTIVATION_RU: dict[str, str] = {
    "INSTANT": "Мгновенная",
    "CHANNELED": "Канал",
    "TOGGLE": "Стойка",
    "HOLD": "Удержание",
}


def _ability_cost(ability: dict):
    """Cost from a technique's constants, ignoring service ones (WORKER_COST etc.)."""
    constants = (ability or {}).get("costConstants") or {}
    values = {
        name: value
        for name, value in constants.items()
        if value is not None and "WORKER" not in name.upper()
    }
    return max(values.values()) if values else None


def _format_cost(cost, ability: dict) -> str:
    """Human cost from code constants, e.g. 25, 0,25/тик; empty when unknown."""
    if cost is None:
        return ""
    if isinstance(cost, float) and cost.is_integer():
        text = "%d" % cost
    else:
        text = ("%g" % cost).replace(".", ",")
    constants = (ability or {}).get("costConstants") or {}
    if constants.get("COST_PER_TICK") == cost:
        text += "/тик"
    return text


def derive_category(
    ability_id: str, skills: dict, category_names: dict
) -> tuple[str, str]:
    """Category for a registered ability: tree branch, then path prefix, then "Прочее"."""
    node = skills.get("ability:" + ability_id)
    if node:
        cat = BRANCH_CATEGORY.get(node.get("branch") or "")
        if cat:
            return cat, category_names.get(cat, cat)
    for prefix, cat in PREFIX_CATEGORY:
        if ability_id.startswith(prefix):
            return cat, category_names.get(cat, cat)
    cat, name = OTHER_CATEGORY
    return cat, name


def _combo_for(
    ability_id: str, combo_layout: dict[str, str], combo_groups: dict[str, dict]
) -> tuple[str, str, str]:
    """(digits, letters, input) for an ability: ComboGroup first, then ComboLayout."""
    digits = ""
    letters = ""
    combo_input = ""
    group_info = combo_groups.get(ability_id)
    combo_from_layout = None
    if group_info:
        combo_from_layout = group_info["combo"]
        combo_input = "+".join(group_info["modifiers"])
    elif ability_id in combo_layout.values():
        for d, aid in combo_layout.items():
            if aid == ability_id:
                combo_from_layout = d
                break
    if combo_from_layout:
        for ch in combo_from_layout:
            if ch == "1":
                letters += "C"
            elif ch == "2":
                letters += "V"
            elif ch == "3":
                letters += "B"
        digits = combo_from_layout
    return digits, letters, combo_input


def _fallback_desc(name: str, ability: dict) -> str:
    """Short description when lang has no .desc: name plus the basic facts."""
    parts = []
    activation = ability.get("activation")
    if activation:
        parts.append(ACTIVATION_RU.get(activation, activation))
    cost = _ability_cost(ability)
    if cost is not None:
        parts.append("цена %s" % _format_cost(cost, ability))
    cd = ability.get("cooldownTicks")
    if cd is not None:
        parts.append("КД %g с" % (cd / 20.0))
    if parts:
        return "%s (%s)." % (name, ", ".join(parts))
    return name


def _auto_technique(
    ability_id: str,
    registry: dict,
    skills: dict,
    lang_ru: dict,
    lang_en: dict,
    combo_layout: dict[str, str],
    combo_groups: dict[str, dict],
    category_names: dict,
) -> dict:
    """Build a technique entry for a registered ability that has no manual row."""
    ability = registry.get(ability_id, {}) or {}
    name = lang_ru.get("narutoaddon:" + ability_id, ability_id)
    name_en = lang_en.get("narutoaddon:" + ability_id, "")
    cat_id, cat_name = derive_category(ability_id, skills, category_names)
    digits, letters, combo_input = _combo_for(ability_id, combo_layout, combo_groups)

    desc = lang_ru.get("narutoaddon:%s.desc" % ability_id, "")
    if not desc:
        desc = _fallback_desc(name, ability)

    activation = ability.get("activation")
    jtype = ACTIVATION_RU.get(activation, activation) if activation else ""
    cooldown_ticks = ability.get("cooldownTicks")
    cooldown = "%g с" % (cooldown_ticks / 20.0) if cooldown_ticks is not None else ""
    cost = _format_cost(_ability_cost(ability), ability)

    node = skills.get("ability:" + ability_id)
    return {
        "slug": ability_id,
        "id": ability_id,
        "name": name,
        "nameEn": name_en,
        "categoryId": cat_id,
        "category": cat_name,
        "combo": digits,
        "comboLetters": letters,
        "comboInput": combo_input,
        "type": jtype,
        "cost": cost,
        "cooldown": cooldown,
        "node": "",
        "desc": re.sub(r"\s+", " ", desc).strip(),
        "secret": None,
        "skillPath": node["path"] if node else None,
        "skillCost": node["cost"] if node else None,
    }


# ---------------------------------------------------------------------------
# Main extraction
# ---------------------------------------------------------------------------


def parse_table_descs() -> dict[str, str]:
    """{slug: "Что делает" cell text} from docs/techniques.html.

    The table is the single lever for the page description: a hand edit of a
    row's description cell wins over the stored ``desc``. Generated rows carry
    only the first sentence of ``desc``, so they must not truncate it.
    """
    html = io.open(
        _PROJECT_ROOT / "docs/techniques.html", encoding="utf-8", newline=""
    ).read()
    result: dict[str, str] = {}
    for m in re.finditer(r"<tr>.*?</tr>", html, re.S):
        row = m.group(0)
        mm = re.search(r'<td><strong><a href="techniques/([a-z0-9_-]+)\.html">', row)
        if not mm:
            continue
        cells = re.findall(r"<td[^>]*>(.*?)</td>", row, re.S)
        if not cells:
            continue
        text = _html.unescape(re.sub(r"<[^>]+>", "", cells[-1]))
        text = re.sub(r"\s+", " ", text).strip()
        if text:
            result[mm.group(1)] = text
    return result


def extract_jutsu_data() -> dict:
    """Run the registry-driven extraction pipeline."""
    facts = _read_json("docs/jutsu-facts.json")
    registry = facts.get("abilities", {})
    skills = facts.get("skills", {})

    lang_ru = parse_lang(_read("src/main/resources/assets/narutoaddon/lang/ru_ru.json"))
    lang_en = parse_lang(_read("src/main/resources/assets/narutoaddon/lang/en_us.json"))

    combo_layout = parse_combo_layout(
        _read("src/main/java/com/sekwah/narutoaddon/abilities/ComboLayout.java")
    )
    combo_groups = parse_combo_group(
        _read("src/main/java/com/sekwah/narutoaddon/abilities/ComboGroup.java")
    )

    old = _read_json("docs/jutsu-data.json")
    old_techniques = old.get("techniques", [])
    old_categories = old.get("categories", [])

    # Category names come from the existing list so the order and titles stay put.
    category_names = {c["id"]: c["name"] for c in old_categories}
    category_names[OTHER_CATEGORY[0]] = OTHER_CATEGORY[1]

    # Manual overrides: rows whose id is a registered ability. Variants (several
    # rows sharing one id) are all kept; their order is preserved.
    techniques: list[dict] = []
    seen_ids: set[str] = set()
    for t in old_techniques:
        tid = t.get("id")
        if tid and tid in registry:
            techniques.append(t)
            seen_ids.add(tid)

    # Everything the registry has that the manual list lacks is generated.
    for ability_id in sorted(registry):
        if ability_id in seen_ids:
            continue
        techniques.append(
            _auto_technique(
                ability_id,
                registry,
                skills,
                lang_ru,
                lang_en,
                combo_layout,
                combo_groups,
                category_names,
            )
        )

    # The table is the single lever for the "Что делает" text: when a row's
    # description cell diverges from the stored desc, the table wins. Generated
    # rows keep their full desc (their cell is only the first sentence).
    table_descs = parse_table_descs()
    for t in techniques:
        cell = table_descs.get(t["slug"])
        cur = t.get("desc") or ""
        if cell and cell != cur and _first_sentence(cur) != cell:
            t["desc"] = cell

    # English side for every technique, manual rows included: description from
    # en_us lang, activation type from the fixed map.
    for t in techniques:
        tid = t.get("id") or t.get("slug")
        if not t.get("descEn"):
            t["descEn"] = re.sub(
                r"\s+", " ", lang_en.get("narutoaddon:%s.desc" % tid, "")
            ).strip()
        if not t.get("typeEn"):
            t["typeEn"] = _TYPE_EN.get(t.get("type") or "", "")

    # Categories: existing order first, then any new ones (e.g. "Прочее").
    cat_order = [c["id"] for c in old_categories]
    for t in techniques:
        if t["categoryId"] not in cat_order:
            cat_order.append(t["categoryId"])
    categories = [
        {
            "id": cat_id,
            "name": category_names.get(cat_id, cat_id),
            "nameEn": _CATEGORY_EN.get(cat_id, cat_id),
            "slugs": [t["slug"] for t in techniques if t["categoryId"] == cat_id],
        }
        for cat_id in cat_order
    ]

    return {
        "generatedBy": "tools/build_docs_jutsu.py",
        "categories": categories,
        "techniques": techniques,
        "unmatched": [],
        "meta": {
            "techniques": len(techniques),
            "matched": len(techniques),
            "unmatched": 0,
            "withSecrets": sum(1 for t in techniques if t.get("secret")),
            "withSkill": sum(1 for t in techniques if t.get("skillPath")),
            "filteredRows": 0,
            "invalidSlugs": [],
        },
    }


# ---------------------------------------------------------------------------
# Techniques table (docs/techniques.html)
# ---------------------------------------------------------------------------

TECHS_START = "<!-- TECHS:START -->"
TECHS_END = "<!-- TECHS:END -->"

# Activation -> (tag class, display text). "Мгновенная" is normalized to the
# masculine form the manual rows use.
_TYPE_TAG = {
    "Мгновенная": ("instant", "Мгновенный"),
    "Мгновенный": ("instant", "Мгновенный"),
    "Канал": ("channel", "Канал"),
    "Стойка": ("toggle", "Стойка"),
    "Удержание": ("channel", "Удержание"),
}

# Activation display text -> English (for the data-en side of type cells).
_TYPE_EN = {
    "Мгновенный": "Instant",
    "Канал": "Channel",
    "Стойка": "Toggle",
    "Удержание": "Hold",
}

# Category id -> English name (jutsu-data.json categories carry nameEn).
_CATEGORY_EN = {
    "basics": "Basics",
    "clones": "Shadow Clones",
    "defence": "Defense and Healing",
    "elemental": "Elemental Ninjutsu",
    "space": "Space-Time",
    "body": "Body and Senjutsu",
    "dojutsu": "Dojutsu",
    "illusion": "Illusions and Transformations",
    "taijutsu": "Taijutsu and Kenjutsu",
    "seals": "Seals, Cloaks and Tailed Beasts",
    "sixpaths": "Six Paths",
    "athletics": "Movement and Thrown",
    "extra": "No combo: jump and riding",
    "other": "Other",
}


def _first_sentence(desc: str) -> str:
    """First sentence of a description; the whole text when it has no stop."""
    m = re.match(r"(.+?[.!?])(?:\s|$)", desc)
    return m.group(1) if m else desc


def _type_cell(t: dict) -> str:
    info = _TYPE_TAG.get(t.get("type") or "")
    if not info:
        return '<td><span class="muted small">—</span></td>'
    cls, text = info
    en = _TYPE_EN.get(text, "")
    data_en = ' data-en="%s"' % en if en else ""
    return '<td><span class="tag tag--%s"%s>%s</span></td>' % (cls, data_en, text)


def _table_row(t: dict, wide: bool) -> str:
    """One generated row. ``wide`` adds the КД/Узел columns of the 7-column tables."""
    name = t["name"]
    name_en = t.get("nameEn") or ""
    name_cell = '<td><strong><a href="techniques/%s.html"%s>%s</a></strong></td>' % (
        t["slug"],
        ' data-en="%s"' % _html.escape(name_en, quote=True) if name_en else "",
        name,
    )
    desc = _first_sentence(t.get("desc") or name)
    desc_en = _first_sentence(t.get("descEn") or "")
    cells = [
        name_cell,
        combo_cell(t),
        _type_cell(t),
        '<td class="num">%s</td>' % (t.get("cost") or "—"),
    ]
    if wide:
        cells.append('<td class="num">%s</td>' % (t.get("cooldown") or "—"))
        node = t.get("skillCost")
        cells.append('<td class="num">%s</td>' % (node if node is not None else "—"))
    desc_cell = "<td%s>%s</td>" % (
        ' data-en="%s"' % _html.escape(desc_en, quote=True) if desc_en else "",
        desc,
    )
    cells.append(desc_cell)
    return (
        "            <tr>\n"
        + "\n".join("              " + c for c in cells)
        + "\n            </tr>"
    )


def _section_layout(block: str) -> str | None:
    """``"std"`` (Техника/Комбо/Тип/Цена/описание), ``"wide"`` (+КД/Узел) or None."""
    m = re.search(r"<thead>\s*<tr>(.*?)</tr>", block, re.S)
    if not m:
        return None
    cols = re.findall(r"<th[^>]*>(.*?)</th>", m.group(1))
    if "Техника" not in cols or "Комбо" not in cols or "Тип" not in cols:
        return None
    return "wide" if ("КД" in cols and "Узел" in cols) else "std"


def _ensure_markers(block: str) -> str:
    """Put the TECHS marker pair at the end of the section's first tbody."""
    if TECHS_START in block:
        return block
    m = re.search(r"<tbody>.*?</tbody>", block, re.S)
    if not m:
        return block
    inner = m.group(0)[len("<tbody>") : -len("</tbody>")].rstrip()
    marked = (
        "<tbody>\n"
        + inner
        + "\n            "
        + TECHS_START
        + "\n            "
        + TECHS_END
        + "\n          </tbody>"
    )
    return block[: m.start()] + marked + block[m.end() :]


def _append_rows(block: str, rows: list[str]) -> str:
    """Insert generated rows before TECHS:END (after the manual rows)."""
    if TECHS_END not in block:
        return block
    body = "\n".join(rows)
    return block.replace(TECHS_END, body + "\n            " + TECHS_END, 1)


_OTHER_SECTION = """
    <section id="other">
      <h2 id="s-other">Прочее</h2>
      <div class="tbl-wrap">
        <table class="tbl">
          <thead>
            <tr><th>Техника</th><th>Комбо</th><th>Тип</th><th>Цена</th><th>Что делает</th></tr>
          </thead>
          <tbody>
            <!-- TECHS:START -->
            <!-- TECHS:END -->
          </tbody>
        </table>
      </div>
    </section>
"""

_TOC_EXTRA = '<li class="toc-l2"><a href="#extra">Без комбо: прыжок и посадка</a></li>'
_TOC_OTHER = '<li class="toc-l2"><a href="#other">Прочее</a></li>'


# Meta counters in docs/techniques.html header: section id -> (display label,
# English label), in the order the spans appear. Counts are derived from the
# actual technique rows of each section, so they never drift from the table.
_META_LABELS: list[tuple[str, str, str]] = [
    ("basics", "Основы", "Basics"),
    ("clones", "Клоны", "Clones"),
    ("defence", "Защита", "Defense"),
    ("elemental", "Стихии", "Elemental"),
    ("space", "Пространство", "Space-Time"),
    ("body", "Тело и сендзюцу", "Body and Senjutsu"),
    ("dojutsu", "Додзюцу", "Dojutsu"),
    ("illusion", "Иллюзии", "Illusions"),
    ("taijutsu", "Тайдзюцу", "Taijutsu"),
    ("seals", "Печати", "Seals"),
    ("sixpaths", "Шесть Путей", "Six Paths"),
    ("athletics", "Движение", "Movement"),
]


def _update_meta_counters(html: str) -> str:
    """Rewrite the doc__meta counters from the actual technique rows per section."""
    sections = dict(re.findall(r'<section id="([a-z]+)">(.*?)</section>', html, re.S))
    spans = []
    for sid, label, label_en in _META_LABELS:
        slugs = set(
            re.findall(r'href="techniques/([a-z0-9_-]+)\.html"', sections.get(sid, ""))
        )
        spans.append(
            '<span data-en="%s: %d">%s: %d</span>'
            % (label_en, len(slugs), label, len(slugs))
        )
    block = (
        '<div class="doc__meta">\n        '
        + "\n        ".join(spans)
        + "\n      </div>"
    )
    return re.sub(r'<div class="doc__meta">.*?</div>', block, html, count=1, flags=re.S)


def update_techniques_table() -> tuple[str, dict[str, int]]:
    """Append rows for techniques missing from docs/techniques.html.

    Returns ``(new_html, added_per_category)``. Manual rows are never touched:
    generated rows only go between the TECHS markers, at the end of their
    category section. Techniques whose category has no standard table (or no
    section at all) land in the "Прочее" section.
    """
    data = _read_json("docs/jutsu-data.json")
    html = io.open(
        _PROJECT_ROOT / "docs/techniques.html", encoding="utf-8", newline=""
    ).read()

    in_table = set(re.findall(r"techniques/([a-z0-9_-]+)\.html", html))
    missing = [t for t in data["techniques"] if t["slug"] not in in_table]

    sections = {
        m.group(1): m
        for m in re.finditer(r'<section id="([a-z]+)">(.*?)</section>', html, re.S)
    }
    layouts = {sid: _section_layout(m.group(2)) for sid, m in sections.items()}

    added: dict[str, int] = {}
    overflow: list[dict] = []  # categories without a standard section -> "Прочее"

    def route(cat_id: str) -> str:
        layout = layouts.get(cat_id)
        if layout and cat_id in sections:
            return cat_id
        return "other"

    for t in missing:
        target = route(t["categoryId"])
        added[target] = added.get(target, 0) + 1
        if target == "other":
            overflow.append(t)

    # Rewrite each standard section: markers + its rows.
    def replace_section(m):
        sid = m.group(1)
        block = m.group(0)
        layout = layouts.get(sid)
        if not layout:
            return block
        rows = [
            _table_row(t, layout == "wide")
            for t in missing
            if route(t["categoryId"]) == sid
        ]
        block = _ensure_markers(block)
        if rows:
            block = _append_rows(block, rows)
        return block

    html = re.sub(
        r'<section id="([a-z]+)">(.*?)</section>', replace_section, html, flags=re.S
    )

    # "Прочее": create the section (and its TOC entry) when overflow exists.
    if overflow:
        rows = [_table_row(t, False) for t in overflow]
        if 'id="other"' not in html:
            html = html.replace("  </main>", _OTHER_SECTION + "  </main>", 1)
            html = html.replace(_TOC_EXTRA, _TOC_EXTRA + "\n        " + _TOC_OTHER, 1)
        m = re.search(r'<section id="other">.*?</section>', html, re.S)
        html = html[: m.start()] + _append_rows(m.group(0), rows) + html[m.end() :]

    html = _update_meta_counters(html)
    return html, added


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Extract jutsu data from the ability registry into jutsu-data.json."
    )
    parser.add_argument(
        "--extract",
        action="store_true",
        help="Extract jutsu data and write docs/jutsu-data.json",
    )
    parser.add_argument(
        "--check",
        action="store_true",
        help="Compare in-memory extraction with existing file; exit 1 on diff",
    )
    parser.add_argument(
        "--table",
        action="store_true",
        help="Append missing technique rows to docs/techniques.html",
    )
    parser.add_argument(
        "--table-check",
        action="store_true",
        help="Exit 1 if docs/techniques.html is missing generated rows",
    )
    args = parser.parse_args()

    if not any((args.extract, args.check, args.table, args.table_check)):
        parser.print_help()
        sys.exit(1)

    if args.table or args.table_check:
        new_html, added = update_techniques_table()
        current = io.open(
            _PROJECT_ROOT / "docs/techniques.html", encoding="utf-8", newline=""
        ).read()
        if args.table_check:
            if new_html != current:
                total = sum(added.values())
                print(
                    "FAIL: docs/techniques.html is out of date "
                    "(%d row(s) missing; run tools/build_docs_jutsu.py --table)."
                    % total
                )
                for cat, n in sorted(added.items()):
                    print("  - %s: %d" % (cat, n))
                sys.exit(1)
            print("OK: techniques table is up to date.")
            return
        if new_html != current:
            io.open(
                _PROJECT_ROOT / "docs/techniques.html",
                "w",
                encoding="utf-8",
                newline="",
            ).write(new_html)
        total = sum(added.values())
        if total:
            print("Added %d row(s):" % total)
            for cat, n in sorted(added.items()):
                print("  - %s: %d" % (cat, n))
        else:
            print("No changes: table is up to date.")
        return

    data = extract_jutsu_data()

    if args.extract:
        _write_json("docs/jutsu-data.json", data)
        meta = data["meta"]
        print(
            f"Extracted {meta['techniques']} techniques from {len(data['categories'])} categories."
        )
        print(f"Matched: {meta['matched']}, Unmatched: {meta['unmatched']}")
        print(f"With secrets: {meta['withSecrets']}, With skill: {meta['withSkill']}")
        if meta["invalidSlugs"]:
            print(f"Invalid slugs: {len(meta['invalidSlugs'])}")
            for s in meta["invalidSlugs"]:
                print(f"  - {s}")

        # Write report
        report_path = _PROJECT_ROOT / "tmp" / "jutsu_extract_report.txt"
        report_path.parent.mkdir(exist_ok=True)
        report_lines = [
            "Jutsu Extraction Report",
            "=" * 40,
            f"Total techniques: {meta['techniques']}",
            f"Matched: {meta['matched']}",
            f"Unmatched: {meta['unmatched']}",
            f"With secrets: {meta['withSecrets']}",
            f"With skill node: {meta['withSkill']}",
            f"Invalid slugs: {len(meta['invalidSlugs'])}",
            "",
            "Unmatched techniques:",
        ]
        for u in data.get("unmatched", []):
            report_lines.append(f"- {u}")
        report_path.write_text("\n".join(report_lines) + "\n", encoding="utf-8")

    if args.check:
        existing = _read_json("docs/jutsu-data.json")
        if json.dumps(data, sort_keys=True, ensure_ascii=False) != json.dumps(
            existing, sort_keys=True, ensure_ascii=False
        ):
            print("FAIL: In-memory extraction differs from file.")
            sys.exit(1)
        print("OK: In-memory extraction matches file.")


if __name__ == "__main__":
    main()
