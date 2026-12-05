#!/usr/bin/env python3
"""Extract jutsu data from docs/techniques.html, ComboLayout.java, lang files,
skills-tree-data.js, and notes/secrets.md into docs/jutsu-data.json.

Usage:
    python tools/build_docs_jutsu.py --extract
    python tools/build_docs_jutsu.py --check
"""

import argparse
import difflib
import json
import re
import sys
from html.parser import HTMLParser
from pathlib import Path


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------

_PROJECT_ROOT = Path(__file__).resolve().parent.parent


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
# Lang parser
# ---------------------------------------------------------------------------


def parse_lang(text: str) -> dict[str, str]:
    """Return {key: value} from a lang JSON file."""
    return json.loads(text)


def build_ability_name_map(lang: dict[str, str]) -> dict[str, str]:
    """Build {normalized_name: ability_id} from narutoaddon:<id> keys only.

    Skips .desc, .mark, .category, overlay, supply_chest keys.
    Uses full normalization (ё→е, э→е, й→и, prefix stripping, stemming).
    """
    ability_map: dict[str, str] = {}
    for key, value in lang.items():
        if not key.startswith("narutoaddon:"):
            continue
        sub = key[len("narutoaddon:") :]
        parts = sub.split(".")
        if (
            parts[-1] == "desc"
            or parts[-1] == "mark"
            or parts[-1] == "category"
            or sub == "overlay"
            or sub.startswith("overlay.")
            or sub == "supply_chest.amount"
        ):
            continue
        norm = _normalize_for_lang(value)
        if norm:
            ability_map[norm] = sub
    return ability_map


# ---------------------------------------------------------------------------
# Name normalization
# ---------------------------------------------------------------------------

# Service prefixes to strip before matching
_SERVICE_PREFIXES = [
    "стиль огня",
    "стиль воды",
    "стиль ветра",
    "стиль земли",
    "стиль дерева",
    "стихия огня",
    "стихия воды",
    "стихия ветра",
    "стихия земли",
    "стихия дерева",
    "стихия молнии",
    "стихия жара",
    "дзюцу",
    "техника",
    "тенсейган",
    "дхарма",
    "джоуган",
    "камуи",
    "стиль",
    "стихия",
]


def _normalize_for_match(name: str) -> str:
    """Full normalization for matching:
    - lowercase
    - ё→е, э→е, й→и
    - remove punctuation, replace hyphens/colons with spaces
    - strip service prefixes
    - rough stemming on last word
    """
    s = name.lower().strip()
    # ё→е, э→е, й→и
    s = s.replace("ё", "е").replace("э", "е").replace("й", "и")
    # Remove punctuation, replace hyphens/colons with spaces
    s = re.sub(r"[^\wа-яё\s-]", "", s)
    s = re.sub(r"[-:]", " ", s)
    s = re.sub(r"\s+", " ", s).strip()
    # Strip service prefixes
    for prefix in _SERVICE_PREFIXES:
        # Match prefix at start of string (with optional whitespace)
        pattern = r"^" + re.escape(prefix) + r"\s*"
        s = re.sub(pattern, "", s, flags=re.IGNORECASE)
    s = re.sub(r"\s+", " ", s).strip()
    # Rough stemming on last word: strip endings if word > 4 chars
    words = s.split()
    if words:
        last = words[-1]
        if len(last) > 4:
            for suffix in (
                "ами",
                "ями",
                "ов",
                "ев",
                "ей",
                "ий",
                "ый",
                "ая",
                "ое",
                "ие",
                "ы",
                "и",
                "я",
                "ь",
            ):
                if last.endswith(suffix):
                    words[-1] = last[: -len(suffix)]
                    break
    s = " ".join(words)
    s = re.sub(r"\s+", " ", s).strip()
    return s


def _normalize_for_lang(name: str) -> str:
    """Normalize a lang value the same way as _normalize_for_match."""
    return _normalize_for_match(name)


def _normalise_name(name: str) -> str:
    """Lowercase + collapse whitespace for matching."""
    s = name.lower().strip()
    s = re.sub(r"\s+", " ", s)
    return s


def _normalise_for_match_legacy(name: str) -> str:
    """Legacy normalization: strip common Russian grammatical suffixes."""
    s = _normalise_name(name)
    words = s.split()
    stripped_words = []
    for w in words:
        for suffix in (
            "ого",
            "его",
            "ый",
            "ий",
            "ой",
            "ую",
            "ая",
            "яя",
            "ие",
            "ьи",
            "ов",
            "ев",
            "ок",
            "ик",
            "ыв",
            "ей",
            "им",
            "ем",
            "ом",
            "ум",
            "ям",
            "ам",
            "я",
            "а",
            "и",
            "ы",
            "у",
            "е",
            "ю",
        ):
            if w.endswith(suffix) and len(w) > len(suffix) + 2:
                w = w[: -len(suffix)]
                break
        stripped_words.append(w)
    return " ".join(stripped_words)


def _variant_like(name: str, lang_name: str) -> bool:
    """True when the table name is the language name plus a qualifier (a variant)."""
    tn = _normalize_for_match(name)
    ln = _normalize_for_match(lang_name)
    if not ln or tn == ln:
        return False
    return tn.startswith(ln + " ") or tn.startswith("ринне " + ln)


_SERVICE_WORDS = {"камуи", "каму", "тенсейган", "дхарма", "джоуган"}


def _word_set(name: str) -> frozenset:
    words = [w for w in _normalize_for_match(name).split() if w not in _SERVICE_WORDS]
    return frozenset(words)


def _name_key(name: str) -> str:
    """Stable key for deciding whether a row describes the technique's own name.

    Strips service prefixes (via _normalize_for_match) and rough Russian
    endings on every word, so "Теневой клон" and "Дзюцу Теневого Клона" match,
    while a variant such as "Бьякуган: скрытая печать" does not.
    """
    endings = (
        "ого",
        "его",
        "ому",
        "ему",
        "ым",
        "им",
        "ои",
        "ой",
        "ый",
        "ий",
        "ая",
        "яя",
        "ое",
        "ее",
        "ые",
        "ие",
        "ую",
        "юю",
        "ов",
        "ев",
        "ам",
        "ям",
        "ах",
        "ях",
        "ом",
        "ем",
        "а",
        "я",
        "о",
        "е",
        "у",
        "ю",
        "ы",
        "и",
        "ь",
    )
    words = []
    for word in _normalize_for_match(name).split():
        for ending in endings:
            if len(word) > len(ending) + 2 and word.endswith(ending):
                word = word[: -len(ending)]
                break
        words.append(word)
    return " ".join(words)


# ---------------------------------------------------------------------------
# Matching
# ---------------------------------------------------------------------------

# Manual alias table: HTML table name (normalized) -> ability_id
NAME_ALIASES: dict[str, str] = {
    # Clone variants with different names than lang
    "чиби-клон": "chibi_shadow_clone",
    "мульти-теневой клон": "multi_shadow_clone",
    "клон-приманка": "clone_decoy",
    "клон-медик": "clone_medic",
    "водяной клон": "water_clone",
    # Single-word or short names that need explicit matching
    "рудокоп": "ore_excavation",
    "кирин": "kirin",
    "хенге": "henge",
    "прыжок с шестом": "leap",
    # Byakugan variants
    "бьякуган: скрытая печать": "byakugan",
    "бьякуган: зрение лекаря": "byakugan",
    "бьякуган: зрение механизмов": "byakugan",
    "бьякуган: взгляд в пустоту": "byakugan",
    "бьякуган: дальнее зрение": "byakugan",
    "бьякуган: зрение сквозь дымку": "byakugan",
    # Senrigan variant
    "сенриган: эхо смерти": "senrigan",
    # Character differences (ё/е/э/й) or partial matches
    "чибаку тенсэй": "chibaku_tensei",
    "ринне шаринган": "sharingan",
    # Explicit aliases from task C
    "костёр": "campfire",
    "расэнсюрикен": "rasenshuriken",
    "беззвучное убийство": "silence",
    "печать проклятия: первая стадия": "curse_seal_one",
    "восемь триграмм: поле": "juken_stance",
    "восемь триграмм: обвал горы": "eight_trigrams_collapse",
    "пространственный шаг": "dimension_step",
    "перенос разума": "mind_transfer",
    "тяжесть небес": "gravity_press",
    "универсальное притяжение: левитация": "gravity_well",
    "путь животных: зов стаи": "beast_carry",
    "вращение небес": "rotation",
    "замещение": "substitution",
    "джоуган: шовный карман": "sewing_pocket",
    "джоуган: шовный замок": "sewing_lock",
    "второе дыхание": "chakra_regeneration",
    "демони": "ice_mirror",  # Демонические ледяные зеркала
    "стихия ветра: ветряной шаг": "wind_step",
    "шаг за спину": "step_behind",
    "идзанами": "izanami",
    "маген: кёдзин": "genjutsu_kyoshi",
    "восемь триграмм: иглы тенкецу": "tenketsu_needles",
    "восемь триграмм: слепящая ладонь": "blinding_palm",
    "разрыв узла": "node_break",
    "мягкий кулак: кулаки двух львов": "two_lion_fists",
    "восемь триграмм: круговой блок": "circular_block",
    "восемь триграмм: поле": "juken_stance",
    "разрез чакры": "chakra_cut",
    "разрыв чакры": "chakra_tear",
    "разрез постройки": "build_cut",
    "джоуган: стазис": "jogan_stasis",
    "джоуган: разоблачение": "jogan_expose",
    "амэноминака": "amenominaka",
    "динамичный вход": "dynamic_entry",
    "удар плечом": "shoulder_bash",
    "захват и бросок": "grab_throw",
    "внутренний удар": "inner_strike",
    "отскок от стены": "wall_bounce",
    # Names whose full normalization collapses to empty (service-prefix
    # stripping removes "камуи"/etc.); matched via basic-name alias.
    "камуи": "kamui",
    "фазовое тело камуи": "kamui_phasing",
    "сбор природной энергии": "senjutsu_charging",
    "походный сундук": "storage_chest",
    "ринбо: хэнгоку": "limbo",
    "мягкий кулак: копьё ладони": "palm_lance",
    "восемь триграмм: пустая ладонь": "air_palm",
}


def _word_boundary_match(a: str, b: str) -> bool:
    """Check if a and b share a common word boundary (both >= 5 chars).

    Uses multiple normalization levels:
    1. Exact word match (after basic normalization)
    2. Stripped suffix matching (Russian grammatical suffixes)

    Also rejects matches where one name is a prefix of the other (e.g.,
    "бьякуган" should not match "бьякуган: зрение лекаря").

    Requires both strings to have at least 2 words to prevent false single-word matches
    like "камуи" (1 word) matching "фазовое тело камуи" (3 words).
    """
    if len(a) < 5 or len(b) < 5:
        return False
    a_norm = _normalise_name(a)
    b_norm = _normalise_name(b)
    # Reject prefix matches: if one starts with the other, skip
    if a_norm.startswith(b_norm) or b_norm.startswith(a_norm):
        return False
    words_a = set(re.findall(r"[a-zа-яё0-9]+", a_norm, re.IGNORECASE))
    words_b = set(re.findall(r"[a-zа-яё0-9]+", b_norm, re.IGNORECASE))
    if not words_a or not words_b:
        return False

    # Require at least 2 words in both strings to prevent false single-word matches
    if len(words_a) < 2 or len(words_b) < 2:
        return False

    # Level 1: Exact word match (all words from shorter in longer)
    if len(words_a) <= len(words_b):
        if words_a.issubset(words_b):
            return True
    else:
        if words_b.issubset(words_a):
            return True

    # Level 2: Stripped suffix matching
    a_stripped = _normalise_for_match_legacy(a)
    b_stripped = _normalise_for_match_legacy(b)
    words_a_s = set(re.findall(r"[a-zа-яё0-9]+", a_stripped, re.IGNORECASE))
    words_b_s = set(re.findall(r"[a-zа-яё0-9]+", b_stripped, re.IGNORECASE))
    if words_a_s and words_b_s:
        if len(words_a_s) <= len(words_b_s):
            if words_a_s.issubset(words_b_s):
                return True
        else:
            if words_b_s.issubset(words_a_s):
                return True

    return False


def _fuzzy_match(a: str, b: str) -> float:
    """Return similarity ratio using SequenceMatcher (0.0-1.0)."""
    return difflib.SequenceMatcher(None, a, b).ratio()


def match_ability_by_name(
    technique_name: str,
    ability_map: dict[str, str],
    combo_layout: dict[str, str],
) -> str | None:
    """Match technique name to ability ID using narutoaddon:<id> keys only.

    Priority:
    1. Exact normalized match in ability_map (full normalization)
    2. NAME_ALIASES dict lookup
    3. Word-boundary substring match (both strings >= 5 chars, >= 2 words)
    4. Fuzzy match (difflib.SequenceMatcher, cutoff 0.88, both names >= 6 chars)
    """
    norm = _normalise_name(technique_name)
    norm_full = _normalize_for_match(technique_name)

    # 1. Exact match (full normalization)
    if norm_full in ability_map:
        return ability_map[norm_full]

    # 1b. Exact match (legacy normalization)
    if norm in ability_map:
        return ability_map[norm]

    # 2. NAME_ALIASES
    if norm in NAME_ALIASES:
        return NAME_ALIASES[norm]

    # 3. Word-boundary substring (both >= 5, both >= 2 words)
    for norm_val, ability_id in ability_map.items():
        if _word_boundary_match(norm, norm_val):
            return ability_id

    # 4. Fuzzy match (cutoff 0.88, both names >= 6 chars)
    if len(norm) >= 6:
        best_ratio = 0.0
        best_id = None
        for norm_val, ability_id in ability_map.items():
            ratio = _fuzzy_match(norm, norm_val)
            if ratio >= 0.88 and ratio > best_ratio:
                best_ratio = ratio
                best_id = ability_id
        return best_id

    return None


# ---------------------------------------------------------------------------
# HTML parser for techniques.html
# ---------------------------------------------------------------------------


class TechniqueTableParser(HTMLParser):
    """Extract technique rows from the technique tables in techniques.html.

    Only processes tables where the first header column is "Техника"
    AND there is a "Комбо" column.
    """

    def __init__(self):
        super().__init__()
        self.sections: list[dict] = []
        self._current_section: dict | None = None
        self._in_table = False
        self._in_thead = False
        self._in_tbody = False
        self._in_row = False
        self._cells: list[str] = []
        self._current_col = ""
        self._header_cells: list[str] = []
        self._in_thead_tr = False
        self._table_col_count = 0
        self._table_valid = (
            False  # True if first header is "Техника" and "Комбо" exists
        )
        self._combo_col_idx = -1

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        if tag == "section":
            attr_dict = dict(attrs)
            self._current_section = {"id": attr_dict.get("id", ""), "techniques": []}
            self.sections.append(self._current_section)
        elif tag == "table" and self._current_section:
            self._in_table = True
            self._table_col_count = 0
            self._header_cells = []
            self._table_valid = False
            self._combo_col_idx = -1
        elif tag == "thead" and self._in_table:
            self._in_thead = True
        elif tag == "tr" and self._in_thead:
            self._in_thead_tr = True
            self._header_cells = []
        elif tag == "tbody" and self._in_table:
            self._in_tbody = True
        elif tag == "tr" and self._in_tbody:
            self._in_row = True
            self._cells = []
        elif tag == "th" and self._in_thead_tr:
            self._header_cells.append("")
        elif tag == "td" and self._in_row:
            self._current_col = ""

    def handle_endtag(self, tag: str) -> None:
        if tag == "th" and self._in_thead_tr:
            pass
        elif tag == "tr" and self._in_thead_tr:
            self._table_col_count = len(self._header_cells)
            self._in_thead_tr = False
            self._in_thead = False
            # Validate: first header must be "Техника" and "Комбо" must exist
            if self._header_cells:
                first_header = self._strip_html(self._header_cells[0])
                self._table_valid = first_header == "Техника"
                self._combo_col_idx = -1
                for idx, hc in enumerate(self._header_cells):
                    if self._strip_html(hc) == "Комбо":
                        self._combo_col_idx = idx
                        break
                self._table_valid = self._table_valid and self._combo_col_idx >= 0
        elif tag == "tr" and self._in_row:
            self._in_row = False
            if self._table_valid and len(self._cells) >= 2:
                self._process_row(self._cells)
        elif tag == "td" and self._in_row:
            self._cells.append(self._current_col)
            self._current_col = ""
        elif tag == "section":
            self._current_section = None
        elif tag == "table":
            self._in_table = False
        elif tag == "thead":
            self._in_thead = False
        elif tag == "tbody":
            self._in_tbody = False

    def _process_row(self, cells: list[str]) -> None:
        if not self._current_section:
            return
        name = self._strip_html(cells[0]).strip()
        if not name:
            return

        combo_digits = ""
        combo_letters = ""
        jutsu_type = ""
        cost = ""
        cooldown = ""
        node = ""
        description = ""

        # Column 2: combo (if exists)
        if self._combo_col_idx >= 0 and len(cells) > self._combo_col_idx:
            combo_text = cells[self._combo_col_idx]
            letters = re.findall(r"[CBV]", combo_text)
            combo_letters = "".join(letters)
            dm = re.search(r"(\d+)", combo_text)
            if dm:
                combo_digits = dm.group(1)

        # Determine table style from column count and header positions
        col_count = self._table_col_count
        if col_count == 5:
            # 5-col: Техника, Комбо, Тип, Цена, Что делает
            if len(cells) > 2:
                jutsu_type = self._strip_html(cells[2]).strip()
            if len(cells) > 3:
                cost = self._strip_html(cells[3]).strip()
            if len(cells) > 4:
                description = self._strip_html(cells[4]).strip()
        elif col_count == 7:
            # Check if it's clones-style (has "Клонов" header) or full-style
            is_clones_style = False
            for hc in self._header_cells:
                if "Клонов" in self._strip_html(hc):
                    is_clones_style = True
                    break

            if is_clones_style:
                # Clones-style: Техника, Комбо, Цена, Клонов, Жизнь, КД, Особенности
                cost_idx = -1
                cooldown_idx = -1
                desc_idx = -1
                for idx, hc in enumerate(self._header_cells):
                    h = self._strip_html(hc)
                    if h == "Цена":
                        cost_idx = idx
                    elif h == "КД":
                        cooldown_idx = idx
                    elif h == "Особенности":
                        desc_idx = idx
                if cost_idx >= 0 and len(cells) > cost_idx:
                    cost = self._strip_html(cells[cost_idx]).strip()
                if cooldown_idx >= 0 and len(cells) > cooldown_idx:
                    cd = self._strip_html(cells[cooldown_idx]).strip()
                    if cd:
                        cooldown = cd
                if desc_idx >= 0 and len(cells) > desc_idx:
                    description = self._strip_html(cells[desc_idx]).strip()
            else:
                # Full-style: Техника, Комбо, Тип, Цена, КД, Узел, Что делает
                for idx, hc in enumerate(self._header_cells):
                    h = self._strip_html(hc)
                    if h == "Тип":
                        type_idx = idx
                    elif h == "Цена":
                        cost_idx = idx
                    elif h == "КД":
                        pass  # cooldown
                    elif "Узел" in h:
                        pass  # node
                    elif "Что делает" in h or "Кратко" in h:
                        desc_idx = idx
                if type_idx >= 0 and len(cells) > type_idx:
                    jutsu_type = self._strip_html(cells[type_idx]).strip()
                if cost_idx >= 0 and len(cells) > cost_idx:
                    cost = self._strip_html(cells[cost_idx]).strip()
                # Cooldown and node from specific columns
                for idx, hc in enumerate(self._header_cells):
                    h = self._strip_html(hc)
                    if h == "КД" and len(cells) > idx:
                        cd = self._strip_html(cells[idx]).strip()
                        if cd:
                            cooldown = cd
                    if "Узел" in h and len(cells) > idx:
                        node_text = self._strip_html(cells[idx])
                        node_match = re.search(r"Узел\s+(\d+)", node_text)
                        if node_match:
                            node = node_match.group(1)
                if desc_idx >= 0 and len(cells) > desc_idx:
                    description = self._strip_html(cells[desc_idx]).strip()

        self._current_section["techniques"].append(
            {
                "name": name,
                "combo_digits": combo_digits,
                "combo_letters": combo_letters,
                "type": jutsu_type,
                "cost": cost,
                "cooldown": cooldown,
                "node": node,
                "description": description,
            }
        )

    def handle_data(self, data: str) -> None:
        if self._current_section and not self._current_section.get("title"):
            self._current_section["title"] = data.strip()
        elif self._in_row:
            self._current_col += data
        elif self._in_thead_tr and self._header_cells:
            idx = len(self._header_cells) - 1
            if idx >= 0:
                self._header_cells[idx] += data

    def handle_entityref(self, name: str) -> None:
        if self._current_col is not None:
            self._current_col += f"&{name};"

    def handle_charref(self, name: str) -> None:
        if self._current_col is not None:
            self._current_col += f"&#x{name};"

    def _strip_html(self, html: str) -> str:
        return re.sub(r"<[^>]+>", "", html).strip()


# ---------------------------------------------------------------------------
# Skills tree parser
# ---------------------------------------------------------------------------


def parse_skills_tree(text: str) -> dict[str, dict]:
    """Extract {ability_path: {skillPath, skillCost, desc}} from skills-tree-data.js."""
    m = re.search(r"window\.NARUTO_SKILL\s*_TREE\s*=\s*(\{.+?\})\s*;", text, re.DOTALL)
    if not m:
        return {}
    json_str = m.group(1)
    data = json.loads(json_str)
    result: dict[str, dict] = {}
    for node in data.get("nodes", []):
        path = node.get("path", "")
        if not path:
            continue
        result[path] = {
            "skillPath": path,
            "skillCost": node.get("cost", 0),
            "branch": node.get("branch", ""),
            "name": node.get("name", ""),
            "nameEn": node.get("nameEn", ""),
            "desc": node.get("desc", ""),
            "requires": node.get("requires", []),
        }
    return result


# ---------------------------------------------------------------------------
# Secrets parser
# ---------------------------------------------------------------------------


def parse_secrets(text: str) -> list[dict]:
    """Extract [{name, secret_text}] from secrets.md."""
    result: list[dict] = []
    for m in re.finditer(r"\*\s+\*\*(.+?)\.\s*(.+?)(?=\*\s+\*\*|\Z)", text, re.DOTALL):
        name = m.group(1).strip()
        secret = m.group(2).strip()
        secret = re.sub(r"\s*\.\s*$", "", secret)
        result.append({"name": name, "secret": secret})
    return result


# ---------------------------------------------------------------------------
# Slug generation
# ---------------------------------------------------------------------------


def _transliterate(name: str) -> str:
    """Transliterate Cyrillic name to Latin, lowercase, hyphenated."""
    trans = {
        "а": "a",
        "б": "b",
        "в": "v",
        "г": "g",
        "д": "d",
        "е": "e",
        "ё": "yo",
        "ж": "zh",
        "з": "z",
        "и": "i",
        "й": "y",
        "к": "k",
        "л": "l",
        "м": "m",
        "н": "n",
        "о": "o",
        "п": "p",
        "р": "r",
        "с": "s",
        "т": "t",
        "у": "u",
        "ф": "f",
        "х": "kh",
        "ц": "ts",
        "ч": "ch",
        "ш": "sh",
        "щ": "shch",
        "ъ": "",
        "ы": "y",
        "ь": "",
        "э": "e",
        "ю": "yu",
        "я": "ya",
        " ": "-",
        "/": "-",
        ":": "-",
        "(": "-",
        ")": "-",
    }
    result = ""
    for ch in name.lower():
        result += trans.get(ch, "")
    result = re.sub(r"-+", "-", result).strip("-")
    return result


def _make_slug(
    name: str, ability_id: str | None, used_slugs: set[str] | None = None
) -> str:
    """Generate slug: id if exists, else transliteration.

    If used_slugs is provided and the slug is already used, appends a
    transliterated suffix from the name to make it unique.
    """
    if ability_id:
        slug = ability_id
    else:
        slug = _transliterate(name)
    # Validate
    if not re.match(r"^[a-z0-9][a-z0-9_-]*$", slug):
        slug = re.sub(r"[^a-z0-9_-]", "-", slug.lower())
        slug = re.sub(r"-+", "-", slug).strip("-")

    # Deduplicate if needed
    if used_slugs and slug in used_slugs:
        # Generate a unique slug by appending a transliterated suffix
        base_slug = slug
        suffix = _transliterate(name)
        # Try base_suffix combinations
        for part in suffix.split("-"):
            if part and part != base_slug:
                candidate = f"{base_slug}-{part}"
                if candidate not in used_slugs:
                    slug = candidate
                    break
        else:
            # Last resort: append numeric suffix
            slug = f"{base_slug}-2"

    return slug


# ---------------------------------------------------------------------------
# Tree node matching
# ---------------------------------------------------------------------------


def find_skill_node(
    ability_id: str, skills: dict[str, dict], technique_name: str
) -> dict | None:
    """Find skill node by: path == id, or effect/key contains ability:<id>, or normalized name matches."""
    norm = _normalise_name(technique_name)

    # 1. path == id
    if ability_id in skills:
        return skills[ability_id]

    # 2. Check effect/key for ability:<id>
    for path, node in skills.items():
        effect = node.get("effect", "") or ""
        key = node.get("key", "") or ""
        if f"ability:{ability_id}" in effect or f"ability:{ability_id}" in key:
            return node

    # 3. Normalized name match
    for path, node in skills.items():
        node_name = _normalise_name(node.get("name", ""))
        if node_name == norm or (
            len(norm) >= 4 and (norm in node_name or node_name in norm)
        ):
            return node

    return None


# ---------------------------------------------------------------------------
# Category extraction
# ---------------------------------------------------------------------------

CATEGORY_MAP: dict[str, str] = {
    "genjutsu": "Гендзюцу",
    "taijutsu": "Тайдзюцу и кендзюцу",
    "seals": "Печати, плащи и хвостатые",
    "sixpaths": "Шесть Путей",
    "athletics": "Движение и метательное",
    "extra": "Без комбо: прыжок и посадка",
}


# ---------------------------------------------------------------------------
# Main extraction
# ---------------------------------------------------------------------------


def extract_jutsu_data() -> dict:
    """Run the full extraction pipeline."""
    combo_layout = parse_combo_layout(
        _read("src/main/java/com/sekwah/narutoaddon/abilities/ComboLayout.java")
    )
    combo_groups = parse_combo_group(
        _read("src/main/java/com/sekwah/narutoaddon/abilities/ComboGroup.java")
    )

    lang_ru = parse_lang(_read("src/main/resources/assets/narutoaddon/lang/ru_ru.json"))
    lang_en = parse_lang(_read("src/main/resources/assets/narutoaddon/lang/en_us.json"))
    ability_map_ru = build_ability_name_map(lang_ru)
    ability_map_en = build_ability_name_map(lang_en)

    html = _read("docs/techniques.html")
    parser = TechniqueTableParser()
    parser.feed(html)

    skills = parse_skills_tree(_read("docs/skills-tree-data.js"))
    secrets_list = parse_secrets(_read("notes/secrets.md"))

    categories: list[dict] = []
    all_techniques: list[dict] = []
    unmatched: list[str] = []
    filtered_rows = 0
    matched_count = 0
    with_secret_count = 0
    with_skill_count = 0
    invalid_slugs: list[str] = []
    used_slugs: set[str] = set()  # Track used slugs for deduplication

    for section in parser.sections:
        cat_id = section.get("id", "")
        cat_name = CATEGORY_MAP.get(cat_id, section.get("title", cat_id))
        techniques: list[dict] = []

        for tech in section["techniques"]:
            name = tech["name"]
            # The wiki table is no longer a combo source: a technique has a
            # combo only when the code gives it one (ComboGroup, then
            # ComboLayout). Ability.defaultCombo() is -1 by default, so an
            # absent id/layout entry means "no combo" (menu J / mode / node).
            combo_digits = ""
            combo_letters = ""
            jutsu_type = tech["type"]
            cost = tech["cost"]
            cooldown = tech["cooldown"]
            node = tech["node"]
            description = tech["description"]

            # Match by name
            ability_id = match_ability_by_name(name, ability_map_ru, combo_layout)

            # Combo source: ComboGroup (base combo + tap/shift/hold slot),
            # then ComboLayout, otherwise no combo at all.
            combo_input = ""
            group_info = combo_groups.get(ability_id) if ability_id else None
            combo_from_layout = None
            if group_info:
                combo_from_layout = group_info["combo"]
                combo_input = "+".join(group_info["modifiers"])
            elif ability_id in combo_layout.values():
                for digits, aid in combo_layout.items():
                    if aid == ability_id:
                        combo_from_layout = digits
                        break
            if combo_from_layout:
                # Derive letters from combo digits
                combo_letters_from_layout = ""
                for d in combo_from_layout:
                    if d == "1":
                        combo_letters_from_layout += "C"
                    elif d == "2":
                        combo_letters_from_layout += "V"
                    elif d == "3":
                        combo_letters_from_layout += "B"
                combo_digits = combo_from_layout
                combo_letters = combo_letters_from_layout

            # Slug (with deduplication)
            slug = _make_slug(name, ability_id, used_slugs)
            used_slugs.add(slug)

            # Validate slug
            if not re.match(r"^[a-z0-9][a-z0-9_-]*$", slug):
                invalid_slugs.append(f"{name} -> {slug}")

            # Skill node
            skill_info = (
                find_skill_node(ability_id, skills, name) if ability_id else None
            )

            # Secret
            secret = None
            norm = _normalise_name(name)
            for sec in secrets_list:
                sec_norm = _normalise_name(sec["name"])
                if sec_norm == norm:
                    secret = sec["secret"]
                    break
                if sec_norm in NAME_ALIASES and NAME_ALIASES[sec_norm] == ability_id:
                    secret = sec["secret"]
                    break
                if len(sec_norm) >= 4 and (sec_norm in norm or norm in sec_norm):
                    secret = sec["secret"]
                    break

            if secret:
                with_secret_count += 1

            # Name EN
            name_en = lang_en.get(f"narutoaddon:{ability_id}") if ability_id else None

            # Clean description - collapse whitespace, preserve <strong><em><code>
            desc_clean = re.sub(r"\s+", " ", description).strip() if description else ""

            tech_entry = {
                "slug": slug,
                "id": ability_id or "",
                "name": name,
                "nameEn": name_en,
                "categoryId": cat_id,
                "category": cat_name,
                "combo": combo_digits,
                "comboLetters": combo_letters,
                "comboInput": combo_input,
                "type": jutsu_type,
                "cost": cost,
                "cooldown": cooldown,
                "node": node,
                "desc": desc_clean,
                "secret": secret,
                "skillPath": skill_info["skillPath"] if skill_info else None,
                "skillCost": skill_info["skillCost"] if skill_info else None,
            }

            techniques.append(tech_entry)
            all_techniques.append(tech_entry)

            if ability_id:
                matched_count += 1
            else:
                unmatched.append(
                    f"{cat_name} / {name} (combo={combo_digits}, letters={combo_letters})"
                )

        categories.append(
            {
                "id": cat_id,
                "name": cat_name,
                "slugs": [t["slug"] for t in techniques],
            }
        )

    return {
        "generatedBy": "tools/build_docs_jutsu.py",
        "categories": categories,
        "techniques": all_techniques,
        "unmatched": unmatched,
        "meta": {
            "techniques": len(all_techniques),
            "matched": matched_count,
            "unmatched": len(unmatched),
            "withSecrets": with_secret_count,
            "withSkill": sum(1 for t in all_techniques if t["skillPath"]),
            "filteredRows": filtered_rows,
            "invalidSlugs": invalid_slugs,
        },
    }


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Extract jutsu data from wiki and source files into jutsu-data.json."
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
    args = parser.parse_args()

    if not args.extract and not args.check:
        parser.print_help()
        sys.exit(1)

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
