#!/usr/bin/env python3
"""Regenerates the skill-tree tables in ``docs/skills.html`` from the mod itself.

The wiki has to agree with the game, and the game's whole skill table is one static block in
``skills/Skill.java`` plus two language files. This script reads them, checks that every node has a
name, and rewrites everything between the ``<!-- SKILLS:START -->`` and ``<!-- SKILLS:END -->``
markers on the page: the totals of the whole tree and one table per branch. Nothing outside the
markers is touched, so the hand-written part of the page stays where it is.

Usage:
    python tools/build_docs_skills.py            # regenerate docs/skills.html
    python tools/build_docs_skills.py --check    # fail (exit 1) if the page is out of date
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

SKILL_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/Skill.java"
BRANCH_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/SkillBranch.java"
SECTION_JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon/skills/SkillSection.java"
LANG_EN = ROOT / "src/main/resources/assets/narutoaddon/lang/en_us.json"
LANG_RU = ROOT / "src/main/resources/assets/narutoaddon/lang/ru_ru.json"
PAGE = ROOT / "docs/skills.html"
DATA_JS = ROOT / "docs/skills-tree-data.js"

MARK_START = "<!-- SKILLS:START -->"
MARK_END = "<!-- SKILLS:END -->"

DECL = re.compile(
    r'(?s)(node|unlock)\(\s*"([a-z0-9_]+)"\s*,\s*SkillBranch\.([A-Z_]+)\s*,\s*'
    r"(-?\d+)\s*,\s*(-?\d+)\s*,\s*(\d+)\s*,(.*?)\)\s*;"
)
DECL_EFFECT = re.compile(r"SkillEffect\.([A-Z_]+)\s*,\s*(-?\d+(?:\.\d+)?)f")
QUOTED = re.compile(r'"([^"]+)"')
BRANCH = re.compile(
    r'([A-Z_]+)\(\s*(?:SkillSection\.([A-Z_]+)\s*,\s*)?"([^"]+)"\s*,\s*(0x[0-9A-Fa-f]+)\)'
)
SECTION = re.compile(r'([A-Z_]+)\(\s*"([^"]+)"\s*,\s*(0x[0-9A-Fa-f]+)\s*\)')

# The order effects are listed in, both per branch and in the totals table.
EFFECT_ORDER = [
    "MAX_CHAKRA",
    "CHAKRA_REGEN",
    "MAX_STAMINA",
    "STAMINA_REGEN",
    "MAX_HEALTH",
    "ARMOR",
    "ATTACK_DAMAGE",
    "MOVEMENT_SPEED",
    "COST_REDUCTION",
    "COOLDOWN_REDUCTION",
    "MAX_SUBSTITUTIONS",
    "ALL_ROUNDED",
    "CHAKRA_CHARGE_RATE",
    "SUBSTITUTION_REGEN",
    "SUBSTITUTION_INVISIBILITY",
    "DOUBLE_JUMP_POWER",
    "CLONE_LIFETIME",
    "WORKER_LIFETIME",
    "SOFT_LANDING",
    "BYAKUGAN_RANGE",
    "SENIN_MANA",
    "SENIN_MANA_REGEN",
    "SENIN_REGEN",
    "SAGE_ENTRY",
]

# What each tab is, in one line. Kept here so the generated block stays self-contained.
FLAVOUR = {
    "CORE": "Ядро: сырые запасы и статы. Входной узел даёт понемногу всего — чакры, стамины, "
    "здоровья, — а дальше каждая цепочка тянет ровно один стат: здоровье, броню, запас чакры, "
    "регенерацию, скорость, урон, цену и откат. Вся «арифметика» билда живёт здесь.",
    "ATHLETICS": "Атлетика: скорость, стамина, подмена, двойной прыжок, мягкая посадка, хождение "
    "по воде и сцепление чакрой. Сюда же относятся заряды подмены — без этой ветки их не поднять "
    "выше одного.",
    "TAIJUTSU": "Тайдзюцу: урон рукой, кулак чакры и Восемь врат. Жизнь за врата платится "
    "здоровьем, поэтому глубина ветки — это сколько врат кастер выдерживает.",
    "KENJUTSU": "Кендзюцу: клинки — точение, стойки, парирование и великие мечи (ХирамэкАрэй, "
    "Сибуки, Кибити-Бочо, Нуйбари, Кабутовари). Техника оружия живёт здесь, а не в тайдзюцу.",
    "GATES": "Врата: ступени Восьми Врат — выносливость под ними, сами врата и техники павильона, "
    "тигра и слона. Каждая ступень платит здоровьем.",
    "MEDICINE": "Медицина: регенерация чакрой, питание чакрой, чакра-щит и второе дыхание. Центр "
    "ветки даёт немного регенерации чакры, дальше — способы пережить то, что не переживается "
    "обычным здоровьем.",
    "FIRE": "Огонь: костёр, огненный шар и огненное дыхание. Ветка учит жечь — и предметы, и печку, "
    "и живую цель.",
    "WATER": "Вода: водяная пуля и водяное дыхание. Тушит огонь, мочит губку и отталкивает цель.",
    "EARTH": "Земля: рудокоп, широкий прокоп и чутьё руды. Вся ветка — про то, чтобы видеть и "
    "вынимать породу.",
    "WIND": "Ветер: ветряное дыхание и расенган с расенсюрикеном. Сдувает, режет и не оставляет "
    "огня.",
    "WOOD": "Дерево: дыхание роста и всё, что прорастает. Костная мука в конусе вместо урона.",
    "CLONES": "Клоны: теневой, чиби, мультиклон, медитация, возврат клонов, походный сундук и "
    "рабочие смены. Между техниками всегда стоит тренировочная пассивка, поэтому путь читается как "
    "«техника → практика → техника».",
    "SPACE": "Пространство: метка-бревно, чакра-нить, адаптация тела и Камуи. Центр ветки — "
    "якорь, без него не открывается ни один пространственный трюк.",
    "MIND": "Разум: чувство чакры и ночное зрение, гендзюцу, хенге, дымовая завеса и подавление "
    "звука.",
    "SAGE": "Сендзюцу: запас природной энергии, её сбор и вход в Режим Мудреца. Сначала копится "
    "энергия, потом открывается сам режим.",
    "SHARINGAN": "Шаринган: копирующее колесо, его восприятие, Аматэрасу, Сусаноо и гендзюцу "
    "глаза. Техники висят на пассивках-подводках, а не друг на друге.",
    "BYAKUGAN": "Бьякуган: круговой обзор, точные удары, врата и небесные техники клана Хьюга. "
    "Ветка начинается с самого глаза, поэтому её видно издалека.",
    "JOUGAN": "Джоуган: глаз, который видит потоки чакры и режет их. Ветка про дальний бой и "
    "проникновение в чужую технику.",
    "RINNEGAN": "Риннеган: глаз мудреца, его запас чакры и сенин-маны, притяжение с отталкиванием "
    "и Чибаку Тенсэй. Техники висят на пассивках-подводках, а не друг на друге.",
    "SENRIGAN": "Сенриган: глаз, который смотрит дальше всех. Ветка про обзор, метки и выстрелы "
    "через полкарты.",
    "TENSEIGAN": "Тенсейган: глаз, который управляет гравитацией и сферой Истины. Притяжение, "
    "давление, метеор, отражение снарядов и воля Ооцуцуки — всё висит на глазу ветки.",
    "DHARMA": "Дхарма: глаз Дхармы и её техники — изменение размера, изгнание в измерение, "
    "Куб Дхармы, чёрные палочки и скол armor. Ветка про пространство и размер, а не про силу.",
    "SIX_PATHS": "Шесть Путей: путь боли, звериный путь, голодный путь и остальные стойки "
    "Риннегана. Каждый путь — отдельная способность, а не пассивка.",
}

# One line per section (the first row of tabs); a section is only a grouping of branches.
SECTION_FLAVOUR = {
    "PHYSICAL": "Физический путь: тело, движение, рукопашный бой, клинки и медицинское ниндзюцу. "
    "Всё, что растёт из самого кастера.",
    "NINJUTSU": "Ниндзюцу и стихии: по отдельной доске на каждую природу чакры, чтобы ветки не "
    "толкались на одной доске.",
    "SPECIAL": "Особые техники: клоны, пространство, разум, сендзюцу и Врата. То, что не сводится "
    "к одной стихии.",
    "DOJUTSU": "Додзюцу: глазные кланы — Шаринган, Бьякуган, Риннеган, Сенриган, Тенсейган, Дхарма "
    "и Шесть Путей. У каждого глаза своя доска и свой центр.",
}

# English counterparts of the RU display strings below; kept side by side so the
# generated block can carry data-en attributes for every visible string.

FLAVOUR_EN = {
    "CORE": "Core: raw reserves and stats. The entry node gives a little of everything — chakra, "
    "stamina, health — and every chain after it pulls exactly one stat: health, armor, chakra "
    "pool, regen, speed, damage, price and cooldown. All the build arithmetic lives here.",
    "ATHLETICS": "Athletics: speed, stamina, substitution, double jump, soft landing, water "
    "walking and chakra grip. Substitution charges live here too — without this branch they "
    "cannot be raised above one.",
    "TAIJUTSU": "Taijutsu: unarmed damage, chakra fist and the Eight Gates. Life paid through "
    "the gates costs health, so the depth of the branch is how many gates the caster survives.",
    "KENJUTSU": "Kenjutsu: blades — sharpening, stances, parrying and great swords (Hiramekarei, "
    "Shibuki, Kubikiribōchō, Nuibari, Kabutowari). Weapon technique lives here, not in taijutsu.",
    "GATES": "Gates: the Eight Gates steps — stamina under them, the gates themselves and the "
    "pavilion, tiger and elephant techniques. Each step pays with health.",
    "MEDICINE": "Medicine: chakra regen, chakra feeding, chakra shield and second wind. The "
    "branch centre gives a little chakra regen; further on are ways to survive what ordinary "
    "health cannot.",
    "FIRE": "Fire: campfire, fireball and fire breath. The branch teaches burning — items, "
    "furnaces and living targets alike.",
    "WATER": "Water: water bullet and water breath. Extinguishes fire, wets sponges and pushes "
    "the target away.",
    "EARTH": "Earth: miner, wide dig and ore sense. The whole branch is about seeing and "
    "extracting rock.",
    "WIND": "Wind: wind breath and Rasengan with Rasenshuriken. Blows away, cuts and leaves no "
    "fire.",
    "WOOD": "Wood: growth breath and everything that sprouts. Bone meal in a cone instead of "
    "damage.",
    "CLONES": "Clones: shadow, chibi, multi-clone, meditation, clone recall, field chest and "
    "worker shifts. A training passive always stands between techniques, so the path reads "
    "technique → practice → technique.",
    "SPACE": "Space: log marker, chakra thread, body adaptation and Kamui. The branch centre is "
    "the anchor — without it no space trick opens.",
    "MIND": "Mind: chakra sense and night vision, genjutsu, transformation, smoke screen and "
    "sound suppression.",
    "SAGE": "Senjutsu: natural energy reserve, its gathering and entering Sage Mode. Energy is "
    "collected first, then the mode itself opens.",
    "SHARINGAN": "Sharingan: the copying wheel, its perception, Amaterasu, Susanoo and eye "
    "genjutsu. Techniques hang on passive sub-nodes, not on each other.",
    "BYAKUGAN": "Byakugan: 360° vision, precise strikes, the gates and the clan's celestial "
    "techniques. The branch starts with the eye itself, so it is visible from afar.",
    "JOUGAN": "Jōgan: the eye that sees chakra flows and cuts them. The branch is about ranged "
    "combat and breaking into another's technique.",
    "RINNEGAN": "Rinnegan: the sage eye, its chakra reserve and senjin mana, attraction with "
    "repulsion and Chibaku Tensei. Techniques hang on passive sub-nodes, not on each other.",
    "SENRIGAN": "Senrigan: the eye that sees farther than anyone. The branch is about vision, "
    "marks and shots across half the map.",
    "TENSEIGAN": "Tenseigan: the eye that controls gravity and the Truth-Seeking Orb. "
    "Attraction, pressure, meteor, projectile reflection and Ōtsutsuki will — all hang on the "
    "branch eye.",
    "DHARMA": "Dharma: the Dharma eye and its techniques — size change, banishment to another "
    "dimension, the Dharma Cube, black rods and armor shred. The branch is about space and size, "
    "not about power.",
    "SIX_PATHS": "Six Paths: the path of pain, the animal path, the hungry path and the other "
    "Rinnegan stances. Each path is a separate ability, not a passive.",
}

SECTION_FLAVOUR_EN = {
    "PHYSICAL": "The physical path: body, movement, hand-to-hand, blades and medical ninjutsu. "
    "Everything that grows out of the caster themselves.",
    "NINJUTSU": "Ninjutsu and elements: a separate board per chakra nature, so the branches do "
    "not crowd one board.",
    "SPECIAL": "Special techniques: clones, space, mind, senjutsu and the Gates. What does not "
    "reduce to a single element.",
    "DOJUTSU": "Dojutsu: the eye clans — Sharingan, Byakugan, Rinnegan, Senrigan, Tenseigan, "
    "Dharma and the Six Paths. Each eye has its own board and its own centre.",
}

# Bases the notes in the totals table refer to; the config defaults they mirror are checked by eye.
BASE_CHAKRA = 25
BASE_STAMINA = 100
BASE_HEALTH = 20
BASE_SPEED = 0.1
BASE_SUBSTITUTIONS = 1


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def esc(text: str) -> str:
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def clean(value: float) -> str:
    """A float as a Russian decimal: 0.03 -> ``0,03``, 2.0 -> ``2``."""
    text = ("%.3f" % value).rstrip("0").rstrip(".")
    return text.replace(".", ",") if text else "0"


def whole(value: float) -> str:
    """A whole number with thin-ish thousands separators: 1610 -> ``1 610``."""
    return format(int(round(value)), ",d").replace(",", " ")


def clean_en(value: float) -> str:
    """A float with an English decimal point: 0.03 -> ``0.03``, 2.0 -> ``2``."""
    text = ("%.3f" % value).rstrip("0").rstrip(".")
    return text or "0"


def plural_en(count, one: str, many: str) -> str:
    """English plural: 1 node, 2 nodes."""
    return one if abs(int(count)) == 1 else many


def plural(count, one: str, few: str, many: str) -> str:
    """Russian plural form for a count: 1 узел, 2 узла, 5 узлов."""
    n = abs(int(count))
    if n % 10 == 1 and n % 100 != 11:
        return one
    if 2 <= n % 10 <= 4 and not 12 <= n % 100 <= 14:
        return few
    return many


def parse_skills() -> list[dict]:
    src = read(SKILL_JAVA)
    nodes = []
    for match in DECL.finditer(src):
        kind, path, branch, x, y, cost, tail = match.groups()
        if kind == "unlock":
            quoted = QUOTED.findall(tail)
            unlock, requires = quoted[0], quoted[1:]
            effect, amount = "UNLOCK", 0.0
        else:
            unlock, requires = None, QUOTED.findall(tail)
            found = DECL_EFFECT.search(tail)
            if not found:
                raise SystemExit("cannot read the effect of node %s" % path)
            effect, amount = found.group(1), float(found.group(2))
        if effect != "UNLOCK" and effect not in EFFECT_ORDER:
            raise SystemExit("unknown effect %s on node %s" % (effect, path))
        nodes.append(
            {
                "kind": kind,
                "path": path,
                "branch": branch,
                "x": int(x),
                "y": int(y),
                "cost": int(cost),
                "effect": effect,
                "amount": amount,
                "unlock": unlock,
                "requires": requires,
            }
        )
    if not nodes:
        raise SystemExit("no nodes parsed out of Skill.java")
    return nodes


def parse_branches() -> list[dict]:
    branches = []
    for match in BRANCH.finditer(read(BRANCH_JAVA)):
        name, section, key, colour = match.groups()
        branches.append(
            {
                "name": name,
                "section": section,
                "lang": key,
                "colour": "#%06x" % (int(colour, 16) & 0xFFFFFF),
            }
        )
    return branches


def parse_sections() -> list[dict]:
    sections = []
    for match in SECTION.finditer(read(SECTION_JAVA)):
        name, key, colour = match.groups()
        sections.append(
            {
                "name": name,
                "lang": key,
                "colour": "#%06x" % (int(colour, 16) & 0xFFFFFF),
            }
        )
    return sections


def load_lang(nodes: list[dict], stats: list[str]) -> tuple[dict, dict]:
    ru = json.loads(read(LANG_RU)) if LANG_RU.exists() else {}
    en = json.loads(read(LANG_EN)) if LANG_EN.exists() else {}
    for node in nodes:
        base = "naruto.skill." + node["path"]
        node["name"] = ru.get(base + ".name") or en.get(base + ".name") or node["path"]
        node["nameEn"] = en.get(base + ".name") or node["name"]
        node["desc"] = ru.get(base + ".desc") or en.get(base + ".desc") or ""
        node["descEn"] = en.get(base + ".desc") or ""
        if not ru.get(base + ".name"):
            stats.append("no ru name: %s" % node["path"])
    return ru, en


def amount_text(effect: str, amount: float) -> str:
    """What one node shows in its branch table."""
    if effect == "MAX_CHAKRA":
        return "+%s к максимуму чакры" % whole(amount)
    if effect == "CHAKRA_REGEN":
        return "+%s чакры/с" % clean(amount)
    if effect == "MAX_STAMINA":
        return "+%s к максимуму стамины" % whole(amount)
    if effect == "STAMINA_REGEN":
        return "+%s стамины/с" % clean(amount)
    if effect == "MAX_HEALTH":
        return "+%s HP" % whole(amount)
    if effect == "ARMOR":
        return "+%s к броне" % whole(amount)
    if effect == "ATTACK_DAMAGE":
        return "+%s к урону атаки" % whole(amount)
    if effect == "MOVEMENT_SPEED":
        return "+%s %% к скорости" % clean(amount / BASE_SPEED * 100)
    if effect == "COST_REDUCTION":
        return "−%s %% к цене техник" % clean(amount * 100)
    if effect == "COOLDOWN_REDUCTION":
        return "−%s %% к откату техник" % clean(amount * 100)
    if effect == "MAX_SUBSTITUTIONS":
        return "+%s к максимуму зарядов подмены" % whole(amount)
    if effect == "ALL_ROUNDED":
        return "+%s чакры, стамины и здоровья" % whole(amount)
    if effect == "CHAKRA_CHARGE_RATE":
        return "+%s %% к накоплению чакры за тик" % clean(amount * 100)
    if effect == "SUBSTITUTION_REGEN":
        return "+%s %% к возврату зарядов подмены" % clean(amount * 100)
    if effect == "SUBSTITUTION_INVISIBILITY":
        return "+%s тиков невидимости после подмены" % whole(amount)
    if effect == "DOUBLE_JUMP_POWER":
        return "+%s %% к высоте двойного прыжка" % clean(amount * 100)
    if effect == "CLONE_LIFETIME":
        return "+%s %% к времени жизни боевых клонов" % clean(amount * 100)
    if effect == "WORKER_LIFETIME":
        return "+%s %% к времени жизни рабочих" % clean(amount * 100)
    if effect == "SOFT_LANDING":
        return "−%s %% стамины при мягкой посадке" % clean(amount * 100)
    if effect == "BYAKUGAN_RANGE":
        return "+%s блоков обзора Бьякугана" % whole(amount)
    if effect == "SENIN_MANA":
        return "+%s к максимуму сенин-маны" % whole(amount)
    if effect == "SENIN_MANA_REGEN":
        return "+%s %% к сбору природной энергии" % clean(amount * 100)
    if effect == "SENIN_REGEN":
        return "+%s %% к пассивной регенерации природной энергии" % clean(amount * 100)
    if effect == "SAGE_ENTRY":
        return "−%s %% к порогу входа в Режим Мудреца" % clean(amount * 100)
    return esc(amount)


def amount_text_en(effect: str, amount: float) -> str:
    """English counterpart of :func:`amount_text`."""
    if effect == "MAX_CHAKRA":
        return "+%s to max chakra" % whole(amount)
    if effect == "CHAKRA_REGEN":
        return "+%s chakra/s" % clean_en(amount)
    if effect == "MAX_STAMINA":
        return "+%s to max stamina" % whole(amount)
    if effect == "STAMINA_REGEN":
        return "+%s stamina/s" % clean_en(amount)
    if effect == "MAX_HEALTH":
        return "+%s HP" % whole(amount)
    if effect == "ARMOR":
        return "+%s armor" % whole(amount)
    if effect == "ATTACK_DAMAGE":
        return "+%s attack damage" % whole(amount)
    if effect == "MOVEMENT_SPEED":
        return "+%s %% speed" % clean_en(amount / BASE_SPEED * 100)
    if effect == "COST_REDUCTION":
        return "−%s %% technique price" % clean_en(amount * 100)
    if effect == "COOLDOWN_REDUCTION":
        return "−%s %% technique cooldown" % clean_en(amount * 100)
    if effect == "MAX_SUBSTITUTIONS":
        return "+%s to max substitution charges" % whole(amount)
    if effect == "ALL_ROUNDED":
        return "+%s chakra, stamina and health" % whole(amount)
    if effect == "CHAKRA_CHARGE_RATE":
        return "+%s %% chakra charge per tick" % clean_en(amount * 100)
    if effect == "SUBSTITUTION_REGEN":
        return "+%s %% substitution charge return" % clean_en(amount * 100)
    if effect == "SUBSTITUTION_INVISIBILITY":
        return "+%s ticks of invisibility after substitution" % whole(amount)
    if effect == "DOUBLE_JUMP_POWER":
        return "+%s %% double jump height" % clean_en(amount * 100)
    if effect == "CLONE_LIFETIME":
        return "+%s %% combat clone lifetime" % clean_en(amount * 100)
    if effect == "WORKER_LIFETIME":
        return "+%s %% worker lifetime" % clean_en(amount * 100)
    if effect == "SOFT_LANDING":
        return "−%s %% stamina on soft landing" % clean_en(amount * 100)
    if effect == "BYAKUGAN_RANGE":
        return "+%s blocks of Byakugan vision" % whole(amount)
    if effect == "SENIN_MANA":
        return "+%s to max senjin mana" % whole(amount)
    if effect == "SENIN_MANA_REGEN":
        return "+%s %% natural energy gathering" % clean_en(amount * 100)
    if effect == "SENIN_REGEN":
        return "+%s %% passive natural energy regen" % clean_en(amount * 100)
    if effect == "SAGE_ENTRY":
        return "−%s %% Sage Mode entry threshold" % clean_en(amount * 100)
    return esc(amount)


def short_text(effect: str, amount: float) -> str:
    """The same, trimmed down for the branch summary line."""
    if effect == "MAX_CHAKRA":
        return "+%s чакры" % whole(amount)
    if effect == "CHAKRA_REGEN":
        return "+%s чакры/с" % clean(amount)
    if effect == "MAX_STAMINA":
        return "+%s стамины" % whole(amount)
    if effect == "STAMINA_REGEN":
        return "+%s стамины/с" % clean(amount)
    if effect == "MAX_HEALTH":
        return "+%s HP" % whole(amount)
    if effect == "ARMOR":
        return "+%s брони" % whole(amount)
    if effect == "ATTACK_DAMAGE":
        return "+%s урона" % whole(amount)
    if effect == "MOVEMENT_SPEED":
        return "+%s %% скорости" % clean(amount / BASE_SPEED * 100)
    if effect == "COST_REDUCTION":
        return "−%s %% цены" % clean(amount * 100)
    if effect == "COOLDOWN_REDUCTION":
        return "−%s %% отката" % clean(amount * 100)
    if effect == "MAX_SUBSTITUTIONS":
        return "+%s заряда подмены" % whole(amount)
    if effect == "ALL_ROUNDED":
        return "+%s ко всему" % whole(amount)
    if effect == "CHAKRA_CHARGE_RATE":
        return "+%s %% к накоплению" % clean(amount * 100)
    if effect == "SUBSTITUTION_REGEN":
        return "+%s %% возврата подмены" % clean(amount * 100)
    if effect == "SUBSTITUTION_INVISIBILITY":
        return "+%s тиков невидимости" % whole(amount)
    if effect == "DOUBLE_JUMP_POWER":
        return "+%s %% высоты прыжка" % clean(amount * 100)
    if effect == "CLONE_LIFETIME":
        return "+%s %% жизни клонов" % clean(amount * 100)
    if effect == "WORKER_LIFETIME":
        return "+%s %% жизни рабочих" % clean(amount * 100)
    if effect == "SOFT_LANDING":
        return "−%s %% стамины посадки" % clean(amount * 100)
    if effect == "BYAKUGAN_RANGE":
        return "+%s блоков обзора" % whole(amount)
    if effect == "SENIN_MANA":
        return "+%s сенин-маны" % whole(amount)
    if effect == "SENIN_MANA_REGEN":
        return "+%s %% сбора сенина" % clean(amount * 100)
    if effect == "SENIN_REGEN":
        return "+%s %% пассивной регенерации" % clean(amount * 100)
    if effect == "SAGE_ENTRY":
        return "−%s %% порога входа" % clean(amount * 100)
    return esc(amount)


def short_text_en(effect: str, amount: float) -> str:
    """English counterpart of :func:`short_text`."""
    if effect == "MAX_CHAKRA":
        return "+%s chakra" % whole(amount)
    if effect == "CHAKRA_REGEN":
        return "+%s chakra/s" % clean_en(amount)
    if effect == "MAX_STAMINA":
        return "+%s stamina" % whole(amount)
    if effect == "STAMINA_REGEN":
        return "+%s stamina/s" % clean_en(amount)
    if effect == "MAX_HEALTH":
        return "+%s HP" % whole(amount)
    if effect == "ARMOR":
        return "+%s armor" % whole(amount)
    if effect == "ATTACK_DAMAGE":
        return "+%s damage" % whole(amount)
    if effect == "MOVEMENT_SPEED":
        return "+%s %% speed" % clean_en(amount / BASE_SPEED * 100)
    if effect == "COST_REDUCTION":
        return "−%s %% price" % clean_en(amount * 100)
    if effect == "COOLDOWN_REDUCTION":
        return "−%s %% cooldown" % clean_en(amount * 100)
    if effect == "MAX_SUBSTITUTIONS":
        return "+%s substitution charge" % whole(amount)
    if effect == "ALL_ROUNDED":
        return "+%s to everything" % whole(amount)
    if effect == "CHAKRA_CHARGE_RATE":
        return "+%s %% charge rate" % clean_en(amount * 100)
    if effect == "SUBSTITUTION_REGEN":
        return "+%s %% substitution return" % clean_en(amount * 100)
    if effect == "SUBSTITUTION_INVISIBILITY":
        return "+%s ticks invisibility" % whole(amount)
    if effect == "DOUBLE_JUMP_POWER":
        return "+%s %% jump height" % clean_en(amount * 100)
    if effect == "CLONE_LIFETIME":
        return "+%s %% clone lifetime" % clean_en(amount * 100)
    if effect == "WORKER_LIFETIME":
        return "+%s %% worker lifetime" % clean_en(amount * 100)
    if effect == "SOFT_LANDING":
        return "−%s %% landing stamina" % clean_en(amount * 100)
    if effect == "BYAKUGAN_RANGE":
        return "+%s blocks vision" % whole(amount)
    if effect == "SENIN_MANA":
        return "+%s senjin mana" % whole(amount)
    if effect == "SENIN_MANA_REGEN":
        return "+%s %% senjin gathering" % clean_en(amount * 100)
    if effect == "SENIN_REGEN":
        return "+%s %% passive regen" % clean_en(amount * 100)
    if effect == "SAGE_ENTRY":
        return "−%s %% entry threshold" % clean_en(amount * 100)
    return esc(amount)


def bare_text(effect: str, amount: float) -> str:
    """Just the number, for the "where does it come from" column."""
    if effect in ("CHAKRA_REGEN", "STAMINA_REGEN"):
        return "+%s" % clean(amount)
    if effect in ("COST_REDUCTION", "COOLDOWN_REDUCTION", "SAGE_ENTRY"):
        return "−%s %%" % clean(amount * 100)
    if effect == "MOVEMENT_SPEED":
        return "+%s %%" % clean(amount / BASE_SPEED * 100)
    if effect in (
        "CHAKRA_CHARGE_RATE",
        "SUBSTITUTION_REGEN",
        "DOUBLE_JUMP_POWER",
        "CLONE_LIFETIME",
        "WORKER_LIFETIME",
        "SOFT_LANDING",
        "SENIN_MANA_REGEN",
        "SENIN_REGEN",
    ):
        return "+%s %%" % clean(amount * 100)
    return "+%s" % whole(amount)


def totals_value(effect: str, total: float) -> str:
    if effect in ("CHAKRA_REGEN", "STAMINA_REGEN"):
        return "+%s/с" % clean(total)
    if effect in ("COST_REDUCTION", "COOLDOWN_REDUCTION", "SAGE_ENTRY"):
        return "−%s %%" % clean(total * 100)
    if effect == "MOVEMENT_SPEED":
        return "+%s %%" % clean(total / BASE_SPEED * 100)
    if effect in (
        "CHAKRA_CHARGE_RATE",
        "SUBSTITUTION_REGEN",
        "DOUBLE_JUMP_POWER",
        "CLONE_LIFETIME",
        "WORKER_LIFETIME",
        "SOFT_LANDING",
        "SENIN_MANA_REGEN",
        "SENIN_REGEN",
    ):
        return "+%s %%" % clean(total * 100)
    if effect == "MAX_HEALTH":
        return "+%s HP" % whole(total)
    return "+%s" % whole(total)


def totals_value_en(effect: str, total: float) -> str:
    """English counterpart of :func:`totals_value` (only the units differ)."""
    if effect in ("CHAKRA_REGEN", "STAMINA_REGEN"):
        return "+%s/s" % clean_en(total)
    if effect in ("COST_REDUCTION", "COOLDOWN_REDUCTION", "SAGE_ENTRY"):
        return "−%s %%" % clean_en(total * 100)
    if effect == "MOVEMENT_SPEED":
        return "+%s %%" % clean_en(total / BASE_SPEED * 100)
    if effect in (
        "CHAKRA_CHARGE_RATE",
        "SUBSTITUTION_REGEN",
        "DOUBLE_JUMP_POWER",
        "CLONE_LIFETIME",
        "WORKER_LIFETIME",
        "SOFT_LANDING",
        "SENIN_MANA_REGEN",
        "SENIN_REGEN",
    ):
        return "+%s %%" % clean_en(total * 100)
    if effect == "MAX_HEALTH":
        return "+%s HP" % whole(total)
    return "+%s" % whole(total)


def totals_note(effect: str, total: float) -> str:
    if effect == "MAX_CHAKRA":
        return "%s из конфига + %s с деревом = %s" % (
            whole(BASE_CHAKRA),
            whole(total),
            whole(BASE_CHAKRA + total),
        )
    if effect == "CHAKRA_REGEN":
        return "сверх базовых 0,05 за тик (1 в секунду)"
    if effect == "MAX_STAMINA":
        return "%s из конфига + %s с деревом = %s" % (
            whole(BASE_STAMINA),
            whole(total),
            whole(BASE_STAMINA + total),
        )
    if effect == "STAMINA_REGEN":
        return "сверх базовых 0,4 за тик (8 в секунду)"
    if effect == "MAX_HEALTH":
        return "базовые %s HP (10 сердец) + %s" % (whole(BASE_HEALTH), whole(total))
    if effect == "ARMOR":
        return "полоска брони, складывается с бронёй предметов"
    if effect == "ATTACK_DAMAGE":
        return "к удару рукой; урон оружия считается отдельно"
    if effect == "MOVEMENT_SPEED":
        return "к базовым %s скорости игрока" % clean(BASE_SPEED)
    if effect == "COST_REDUCTION":
        return "складывается с освоением, общий предел −90 %"
    if effect == "COOLDOWN_REDUCTION":
        return "складывается с освоением, общий предел −90 %"
    if effect == "MAX_SUBSTITUTIONS":
        return "базовый %s заряд + %s с деревом = %s" % (
            whole(BASE_SUBSTITUTIONS),
            whole(total),
            whole(BASE_SUBSTITUTIONS + total),
        )
    if effect == "ALL_ROUNDED":
        return "входной узел; прибавляется к чакре, стамине и здоровью сразу"
    if effect == "CHAKRA_CHARGE_RATE":
        return "только техника накопления чакры"
    if effect == "SUBSTITUTION_REGEN":
        return "скорость возврата зарядов подмены"
    if effect == "SUBSTITUTION_INVISIBILITY":
        return "сверх базовой невидимости после подмены"
    if effect == "DOUBLE_JUMP_POWER":
        return "только двойной прыжок"
    if effect == "CLONE_LIFETIME":
        return "боевые клоны (теневой, чиби, мульти)"
    if effect == "WORKER_LIFETIME":
        return "рабочие клоны"
    if effect == "SOFT_LANDING":
        return "скидка к цене мягкой посадки"
    if effect == "SENIN_MANA":
        return "максимум природной энергии, задаётся конфигом"
    if effect == "SENIN_MANA_REGEN":
        return "скорость сбора природной энергии"
    if effect == "SENIN_REGEN":
        return "пассивный поток природной энергии вне Режима Мудреца"
    if effect == "BYAKUGAN_RANGE":
        return "радиус кругового обзора Бьякугана"
    if effect == "SAGE_ENTRY":
        return "порог входа в Режим Мудреца"
    return ""


def totals_note_en(effect: str, total: float) -> str:
    """English counterpart of :func:`totals_note`."""
    if effect == "MAX_CHAKRA":
        return "%s from config + %s from tree = %s" % (
            whole(BASE_CHAKRA),
            whole(total),
            whole(BASE_CHAKRA + total),
        )
    if effect == "CHAKRA_REGEN":
        return "on top of the base 0.05 per tick (1 per second)"
    if effect == "MAX_STAMINA":
        return "%s from config + %s from tree = %s" % (
            whole(BASE_STAMINA),
            whole(total),
            whole(BASE_STAMINA + total),
        )
    if effect == "STAMINA_REGEN":
        return "on top of the base 0.4 per tick (8 per second)"
    if effect == "MAX_HEALTH":
        return "base %s HP (10 hearts) + %s" % (whole(BASE_HEALTH), whole(total))
    if effect == "ARMOR":
        return "armor bar, stacks with item armor"
    if effect == "ATTACK_DAMAGE":
        return "unarmed hit; weapon damage is counted separately"
    if effect == "MOVEMENT_SPEED":
        return "of the player's base %s speed" % clean_en(BASE_SPEED)
    if effect == "COST_REDUCTION":
        return "stacks with mastery, shared cap −90 %%"
    if effect == "COOLDOWN_REDUCTION":
        return "stacks with mastery, shared cap −90 %%"
    if effect == "MAX_SUBSTITUTIONS":
        return "base %s charge + %s from tree = %s" % (
            whole(BASE_SUBSTITUTIONS),
            whole(total),
            whole(BASE_SUBSTITUTIONS + total),
        )
    if effect == "ALL_ROUNDED":
        return "entry node; added to chakra, stamina and health at once"
    if effect == "CHAKRA_CHARGE_RATE":
        return "only the chakra charging technique"
    if effect == "SUBSTITUTION_REGEN":
        return "speed of substitution charge return"
    if effect == "SUBSTITUTION_INVISIBILITY":
        return "on top of the base invisibility after substitution"
    if effect == "DOUBLE_JUMP_POWER":
        return "double jump only"
    if effect == "CLONE_LIFETIME":
        return "combat clones (shadow, chibi, multi)"
    if effect == "WORKER_LIFETIME":
        return "worker clones"
    if effect == "SOFT_LANDING":
        return "discount on the soft landing cost"
    if effect == "SENIN_MANA":
        return "max natural energy, set by config"
    if effect == "SENIN_MANA_REGEN":
        return "natural energy gathering speed"
    if effect == "SENIN_REGEN":
        return "passive natural energy flow outside Sage Mode"
    if effect == "BYAKUGAN_RANGE":
        return "Byakugan circular vision radius"
    if effect == "SAGE_ENTRY":
        return "Sage Mode entry threshold"
    return ""


def unlock_label(unlock: str, lang_ru: dict) -> str:
    """Human name of what an unlock node teaches: ability, worker shift or mechanic."""
    kind, _, key = unlock.partition(":")
    if kind == "ability":
        return lang_ru.get("narutoaddon:" + key, key.replace("_", " "))
    if kind == "worker":
        return lang_ru.get("naruto.worker." + key, key.replace("_", " "))
    return ""


def unlock_label_en(unlock: str, lang_en: dict) -> str:
    """English counterpart of :func:`unlock_label`."""
    kind, _, key = unlock.partition(":")
    if kind == "ability":
        return lang_en.get("narutoaddon:" + key, key.replace("_", " "))
    if kind == "worker":
        return lang_en.get("naruto.worker." + key, key.replace("_", " "))
    return ""


def build_tree_data(nodes, branches, sections, lang_ru, lang_en) -> str:
    """The payload for the interactive board on the site (docs/skills-tree.js)."""
    payload = {
        "nodes": [
            {
                "path": node["path"],
                "branch": node["branch"],
                "x": node["x"],
                "y": node["y"],
                "cost": node["cost"],
                "kind": node["kind"],
                "effect": node["effect"],
                "amount": node["amount"],
                "requires": node["requires"],
                "name": node["name"],
                "nameEn": lang_en.get(
                    "naruto.skill." + node["path"] + ".name", node["path"]
                ),
                "desc": node["desc"],
                "gain": (
                    "Открывает: " + unlock_label(node["unlock"], lang_ru)
                    if node["kind"] == "unlock"
                    and unlock_label(node["unlock"], lang_ru)
                    else (
                        "Открывает механику"
                        if node["kind"] == "unlock"
                        else amount_text(node["effect"], node["amount"])
                    )
                ),
                "gainEn": (
                    "Unlocks: " + unlock_label_en(node["unlock"], lang_en)
                    if node["kind"] == "unlock"
                    and unlock_label_en(node["unlock"], lang_en)
                    else (
                        "Unlocks a mechanic"
                        if node["kind"] == "unlock"
                        else amount_text_en(node["effect"], node["amount"])
                    )
                ),
            }
            for node in nodes
        ],
        "branches": {
            b["name"]: {
                "section": b["section"],
                "colour": b["colour"],
                "label": lang_ru.get(b["lang"], b["name"]),
                "labelEn": lang_en.get(b["lang"], b["name"]),
            }
            for b in branches
        },
        "branchList": [b["name"] for b in branches],
        "sections": {
            s["name"]: {
                "colour": s["colour"],
                "label": lang_ru.get(s["lang"], s["name"]),
                "labelEn": lang_en.get(s["lang"], s["name"]),
            }
            for s in sections
        },
        "sectionList": [s["name"] for s in sections],
    }
    return (
        "// Generated by tools/build_docs_skills.py - do not edit by hand.\n"
        "window.NARUTO_SKILL_TREE = "
        + json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
        + ";\n"
    )


def build_block(nodes, branches, sections, lang_ru, lang_en, stats) -> str:
    by_path = {node["path"]: node for node in nodes}
    branch_names = {b["name"]: lang_ru.get(b["lang"], b["name"]) for b in branches}
    section_names = {s["name"]: lang_ru.get(s["lang"], s["name"]) for s in sections}
    branch_names_en = {b["name"]: lang_en.get(b["lang"], b["name"]) for b in branches}
    section_names_en = {s["name"]: lang_en.get(s["lang"], s["name"]) for s in sections}

    # Per-branch aggregates.
    per_branch: dict[str, dict] = {
        b["name"]: {"nodes": [], "cost": 0, "effects": {}, "unlocks": 0}
        for b in branches
    }
    for node in nodes:
        entry = per_branch[node["branch"]]
        entry["nodes"].append(node)
        entry["cost"] += node["cost"]
        if node["kind"] == "unlock":
            entry["unlocks"] += 1
        else:
            entry["effects"][node["effect"]] = (
                entry["effects"].get(node["effect"], 0.0) + node["amount"]
            )

    total_cost = sum(node["cost"] for node in nodes)
    total_unlocks = sum(1 for node in nodes if node["kind"] == "unlock")
    total_passives = len(nodes) - total_unlocks
    worker_unlocks = sum(
        1
        for node in nodes
        if node["kind"] == "unlock" and not node["unlock"].startswith("ability:")
    )

    totals = {}
    for effect in EFFECT_ORDER:
        totals[effect] = sum(
            node["amount"] for node in nodes if node["effect"] == effect
        )

    pad = "    "
    out: list[str] = []

    def line(text: str = "") -> None:
        out.append(pad + text if text else "")

    # --- Interactive board -------------------------------------------------------------------
    # The markup is generated so a regeneration never loses it; the drawing lives in
    # docs/skills-tree.js and the data in docs/skills-tree-data.js.
    line('<section id="tree">')
    line('  <h2 id="s-tree" data-en="Tree map">Карта дерева</h2>')
    line(
        '  <p data-en-html="The same board as the <kbd>J</kbd> menu, only without purchases: '
        "pick a section and a branch, drag with the mouse, spin the wheel. Click a node — its "
        "price, bonus and prerequisites appear on the right. The <strong>Full map</strong> "
        'button lays out all %s %s at once, and search finds a node by name, effect or id.">'
        "Та же доска, что в меню <kbd>J</kbd>, только без покупок: выберите раздел и ветку, "
        "потяните мышью, покрутите колесо. Узел можно нажать — справа появятся его цена, бонус и "
        "от чего он зависит. Кнопка <strong>«Вся карта»</strong> раскладывает все %s %s сразу, "
        "а поиск находит узел по названию, эффекту или id.</p>"
        % (
            whole(len(branches)),
            plural_en(len(branches), "branch", "branches"),
            whole(len(branches)),
            plural(len(branches), "ветку", "ветки", "веток"),
        )
    )
    line('  <div class="tree" id="tree-app" data-tree-app>')
    line('    <div class="tree__head">')
    line(
        '      <div class="tree__tabs" id="tree-sections" role="tablist" aria-label="Разделы '
        'дерева" data-en-aria-label="Tree sections"></div>'
    )
    line(
        '      <div class="tree__tabs tree__tabs--sub" id="tree-branches" role="tablist" '
        'aria-label="Ветки" data-en-aria-label="Branches"></div>'
    )
    line("    </div>")
    line('    <div class="tree__body">')
    line('      <div class="tree__stage">')
    line(
        '        <canvas id="tree-canvas" aria-label="Доска выбранной ветки" '
        'data-en-aria-label="Selected branch board"></canvas>'
    )
    line(
        '        <div class="tree__hint" data-en="Wheel — zoom · drag — pan · click a node — '
        'details">Колесо — масштаб · перетаскивание — сдвиг · клик по узлу — подробности</div>'
    )
    line('        <div class="tree__tip" id="tree-tip" hidden></div>')
    line('        <div class="tree__toolbar">')
    line(
        '          <button type="button" data-tree-zoom="in" title="Приблизить" '
        'data-en-title="Zoom in" aria-label="Приблизить" data-en-aria-label="Zoom in">+</button>'
    )
    line(
        '          <button type="button" data-tree-zoom="out" title="Отдалить" '
        'data-en-title="Zoom out" aria-label="Отдалить" data-en-aria-label="Zoom out">−</button>'
    )
    line(
        '          <button type="button" data-tree-zoom="fit" title="Вписать ветку" '
        'data-en-title="Fit branch">⤢</button>'
    )
    line(
        '          <button type="button" data-tree-wide title="Развернуть на весь экран" '
        'data-en-title="Fullscreen" aria-label="Развернуть на весь экран" '
        'data-en-aria-label="Fullscreen">⛶</button>'
    )
    line("        </div>")
    line("      </div>")
    line('      <aside class="tree__side">')
    line(
        '        <label class="tree__search"><span aria-hidden="true">⌕</span><input '
        'id="tree-search" type="search" placeholder="Узел, техника, эффект…" '
        'data-en-placeholder="Node, technique, effect…" autocomplete="off" '
        'aria-label="Поиск по дереву" data-en-aria-label="Search the tree"></label>'
    )
    line('        <div class="tree__results" id="tree-results" hidden></div>')
    line('        <div class="tree__info" id="tree-info"></div>')
    line("      </aside>")
    line("    </div>")
    line("  </div>")
    line(
        '  <noscript><p class="small muted" data-en="The map is drawn by a script; the same '
        'nodes are listed in tables below.">Карта рисуется скриптом; ниже те же узлы собраны '
        "таблицами.</p></noscript>"
    )
    line("</section>")
    line()

    # --- Totals -----------------------------------------------------------------------------
    line('<section id="totals">')
    line(
        '  <h2 id="s-totals" data-en="What the whole tree gives">Что даёт всё дерево</h2>'
    )
    line(
        '  <p data-en-html="Buying the whole tree: <strong>%s</strong> %s (%s %s and %s %s of '
        "them) for <strong>%s</strong> %s. This is the upper bound of a build — in practice "
        'branches are picked to fit your style, and they can be bought in any order.">'
        "Если выкупить дерево целиком: <strong>%s</strong> %s (из них %s %s и %s %s) "
        "за <strong>%s</strong> %s. Это верхняя граница билда — на практике ветки выбирают "
        "под стиль игры, а покупать их можно в любом порядке.</p>"
        % (
            whole(len(nodes)),
            plural_en(len(nodes), "node", "nodes"),
            whole(total_unlocks),
            plural_en(total_unlocks, "unlock", "unlocks"),
            whole(total_passives),
            plural_en(total_passives, "passive", "passives"),
            whole(total_cost),
            plural_en(total_cost, "skill point", "skill points"),
            whole(len(nodes)),
            plural(len(nodes), "узел", "узла", "узлов"),
            whole(total_unlocks),
            plural(total_unlocks, "открытие", "открытия", "открытий"),
            whole(total_passives),
            plural(total_passives, "пассивка", "пассивки", "пассивок"),
            whole(total_cost),
            plural(total_cost, "очко навыка", "очка навыка", "очков навыка"),
        )
    )
    line('  <div class="tbl-wrap">')
    line('    <table class="tbl">')
    line("      <thead>")
    line(
        '        <tr><th data-en="Effect">Эффект</th><th class="num" data-en="Total">Всего</th><th data-en="Comment">Комментарий</th><th data-en="Source">Откуда</th></tr>'
    )
    line("      </thead>")
    line("      <tbody>")
    for effect in EFFECT_ORDER:
        contribution = " · ".join(
            "%s %s"
            % (
                branch_names[b["name"]],
                bare_text(effect, per_branch[b["name"]]["effects"][effect]),
            )
            for b in branches
            if per_branch[b["name"]]["effects"].get(effect, 0.0) > 0
        )
        contribution_en = " · ".join(
            "%s %s"
            % (
                branch_names_en[b["name"]],
                bare_text(effect, per_branch[b["name"]]["effects"][effect]),
            )
            for b in branches
            if per_branch[b["name"]]["effects"].get(effect, 0.0) > 0
        )
        line("        <tr>")
        line(
            '          <td data-en="%s">%s</td>'
            % (esc(EFFECT_TITLES_EN[effect]), esc(EFFECT_TITLES[effect]))
        )
        line(
            '          <td class="num" data-en="%s">%s</td>'
            % (
                esc(totals_value_en(effect, totals[effect])),
                totals_value(effect, totals[effect]),
            )
        )
        line(
            '          <td class="small muted" data-en="%s">%s</td>'
            % (
                esc(totals_note_en(effect, totals[effect])),
                esc(totals_note(effect, totals[effect])),
            )
        )
        line(
            '          <td class="small" data-en="%s">%s</td>'
            % (esc(contribution_en), esc(contribution))
        )
        line("        </tr>")
    line("        <tr>")
    line(
        '          <td data-en="%s">%s</td>'
        % (esc(EFFECT_TITLES_EN["UNLOCK"]), esc(EFFECT_TITLES["UNLOCK"]))
    )
    line('          <td class="num">%s</td>' % whole(total_unlocks))
    line(
        '          <td class="small muted" data-en-html="including %s %s workers; locked '
        'techniques are visible in the <kbd>J</kbd> menu">в том числе %s %s рабочих; закрытые '
        "техники видны в меню <kbd>J</kbd></td>"
        % (
            whole(worker_unlocks),
            plural_en(worker_unlocks, "worker shift", "worker shifts"),
            whole(worker_unlocks),
            plural(worker_unlocks, "смена", "смены", "смен"),
        )
    )
    line(
        '          <td class="small" data-en="centres of all branches">центры всех веток</td>'
    )
    line("        </tr>")
    line("      </tbody>")
    line("    </table>")
    line("  </div>")
    line(
        '  <p class="small muted" data-en-html="Skill points are bought with experience: '
        "<strong>10 experience = 1 point</strong> (the <em>+1</em>, <em>+10</em> and "
        "<em>All</em> buttons at the bottom of the board). Node prices are the old experience "
        "prices divided by the same rate, so buying the whole tree costs as much experience as "
        "before. Price and cooldown discounts stack with technique mastery and together cap at "
        "−90 %: a technique cannot become cheaper or faster than that threshold. A node cost "
        'does not depend on the purchase order — the sum is the same on any route.">'
        "Очки навыка покупаются за опыт: <strong>10 опыта = 1 очко</strong> "
        "(кнопки <em>+1</em>, <em>+10</em> и <em>Все</em> внизу доски). Цены узлов — это прежние "
        "цены в опыте, поделённые на тот же курс, поэтому выкуп всего дерева стоит столько же "
        "опыта, сколько и раньше. Скидки цены и отката складываются с освоением техник и вместе "
        "упираются в −90 %: дешевле или быстрее порога техника не станет. Стоимость узла "
        "от порядка покупки не зависит — сумма одинаковая при любом маршруте.</p>"
    )
    line("</section>")
    line()

    # --- Branches, grouped by section --------------------------------------------------------
    current_section = None
    for b in branches:
        name = b["name"]
        entry = per_branch[name]
        if b["section"] != current_section:
            current_section = b["section"]
            meta = next((s for s in sections if s["name"] == current_section), None)
            if meta is not None:
                line('<section id="sec-%s">' % current_section.lower())
                line(
                    '  <h2 id="s-sec-%s"><span class="bcol" style="background:%s"></span>'
                    '<span data-en="%s">%s</span></h2>'
                    % (
                        current_section.lower(),
                        meta["colour"],
                        esc(section_names_en[current_section]),
                        esc(section_names[current_section]),
                    )
                )
                line(
                    '  <p data-en="%s">%s</p>'
                    % (
                        esc(SECTION_FLAVOUR_EN.get(current_section, "")),
                        esc(SECTION_FLAVOUR.get(current_section, "")),
                    )
                )
                line(
                    '  <p class="branch-meta" data-en="%s">%s</p>'
                    % (
                        esc(
                            " · ".join(
                                branch_names_en[x["name"]]
                                for x in branches
                                if x["section"] == current_section
                            )
                        ),
                        esc(
                            " · ".join(
                                branch_names[x["name"]]
                                for x in branches
                                if x["section"] == current_section
                            )
                        ),
                    )
                )
                line("</section>")
                line()

        title = "Ветка «%s»" % branch_names[name]
        title_en = "Branch: %s" % branch_names_en[name]
        facts = [
            "%s %s"
            % (
                whole(len(entry["nodes"])),
                plural(len(entry["nodes"]), "узел", "узла", "узлов"),
            ),
            "%s %s"
            % (
                whole(entry["cost"]),
                plural(entry["cost"], "очко навыка", "очка навыка", "очков навыка"),
            ),
        ]
        facts_en = [
            "%s %s"
            % (
                whole(len(entry["nodes"])),
                plural_en(len(entry["nodes"]), "node", "nodes"),
            ),
            "%s %s"
            % (
                whole(entry["cost"]),
                plural_en(entry["cost"], "skill point", "skill points"),
            ),
        ]
        short = [
            short_text(effect, entry["effects"][effect])
            for effect in EFFECT_ORDER
            if entry["effects"].get(effect, 0.0) > 0
        ]
        short_en = [
            short_text_en(effect, entry["effects"][effect])
            for effect in EFFECT_ORDER
            if entry["effects"].get(effect, 0.0) > 0
        ]
        if short:
            facts.append(", ".join(short))
            facts_en.append(", ".join(short_en))
        line('<section id="b-%s">' % name.lower().replace("_", "-"))
        line(
            '  <h2 id="s-b-%s"><span class="bcol" style="background:%s"></span>'
            '<span data-en="%s">%s</span></h2>'
            % (
                name.lower().replace("_", "-"),
                b["colour"],
                esc(title_en),
                esc(title),
            )
        )
        line(
            '  <p class="branch-meta" data-en="%s">%s</p>'
            % (esc(" · ".join(facts_en)), esc(" · ".join(facts)))
        )
        line(
            '  <p data-en="%s">%s</p>'
            % (esc(FLAVOUR_EN.get(name, "")), esc(FLAVOUR.get(name, "")))
        )
        if not entry["nodes"]:
            line(
                '  <div class="callout callout--note"><div class="callout__title" '
                'data-en="Branch in development">Ветка в разработке</div><p data-en="No nodes '
                "here yet: the tab exists as a frame, nothing can be bought in it. As soon as "
                'the branch gets its own set of techniques, the table fills itself in.">Узлов '
                "здесь пока нет: вкладка существует как каркас, покупок в ней не делается. Как "
                "только у ветки появится свой набор техник, таблица заполнится сама.</p></div>"
            )
            line("</section>")
            line()
            continue
        line('  <div class="tbl-wrap">')
        line('    <table class="tbl tbl--compact">')
        line("      <thead>")
        line(
            '        <tr><th data-en="Node">Узел</th><th class="num" data-en="Cost">Цена</th><th data-en="What it gives">Что даёт</th><th data-en="Requires">Нужны</th></tr>'
        )
        line("      </thead>")
        line("      <tbody>")
        for node in entry["nodes"]:
            if node["kind"] == "unlock":
                tag = (
                    "рабочий"
                    if not node["unlock"].startswith("ability:")
                    else "техника"
                )
                tag_en = (
                    "worker"
                    if not node["unlock"].startswith("ability:")
                    else "technique"
                )
                desc = node["desc"] or lang_en.get(
                    "naruto.skill.%s.desc" % node["path"], ""
                )
                desc_en = node.get("descEn") or lang_en.get(
                    "naruto.skill.%s.desc" % node["path"], ""
                )
                if not desc:
                    stats.append("no desc: %s" % node["path"])
                    desc = "Открывает: %s" % node["unlock"]
                effect_cell = (
                    '<span class="tag tag--unlock" data-en="%s">%s</span> <span data-en="%s">%s</span>'
                    % (
                        tag_en,
                        tag,
                        esc(desc_en),
                        esc(desc),
                    )
                )
            else:
                effect_cell = '<td data-en="%s">%s</td>' % (
                    esc(amount_text_en(node["effect"], node["amount"])),
                    esc(amount_text(node["effect"], node["amount"])),
                )
            requires = ", ".join(
                by_path[req]["name"] for req in node["requires"] if req in by_path
            )
            requires_en = ", ".join(
                by_path[req].get("nameEn") or by_path[req]["name"]
                for req in node["requires"]
                if req in by_path
            )
            for req in node["requires"]:
                if req not in by_path:
                    stats.append("unknown prerequisite %s -> %s" % (node["path"], req))
            line("        <tr>")
            line(
                '          <td data-en="%s">%s</td>'
                % (esc(node.get("nameEn", "")), esc(node["name"]))
            )
            line('          <td class="num">%s</td>' % whole(node["cost"]))
            if node["kind"] == "unlock":
                line("          <td>%s</td>" % effect_cell)
            else:
                line("          %s" % effect_cell)
            line(
                '          <td class="muted small"%s>%s</td>'
                % (
                    ' data-en="%s"' % esc(requires_en) if requires else "",
                    esc(requires) if requires else "—",
                )
            )
            line("        </tr>")
        line("      </tbody>")
        line("    </table>")
        line("  </div>")
        line("</section>")
        line()

    while out and not out[-1]:
        out.pop()
    return "\n".join(out)


EFFECT_TITLES = {
    "MAX_CHAKRA": "Максимум чакры",
    "CHAKRA_REGEN": "Регенерация чакры",
    "MAX_STAMINA": "Максимум стамины",
    "STAMINA_REGEN": "Регенерация стамины",
    "MAX_HEALTH": "Здоровье",
    "ARMOR": "Броня",
    "ATTACK_DAMAGE": "Урон атаки",
    "MOVEMENT_SPEED": "Скорость передвижения",
    "COST_REDUCTION": "Цена техник",
    "COOLDOWN_REDUCTION": "Откат техник",
    "MAX_SUBSTITUTIONS": "Заряды подмены",
    "ALL_ROUNDED": "Понемногу всего",
    "CHAKRA_CHARGE_RATE": "Накопление чакры",
    "SUBSTITUTION_REGEN": "Возврат подмены",
    "SUBSTITUTION_INVISIBILITY": "Невидимость подмены",
    "DOUBLE_JUMP_POWER": "Высота двойного прыжка",
    "CLONE_LIFETIME": "Время жизни клонов",
    "WORKER_LIFETIME": "Время жизни рабочих",
    "SOFT_LANDING": "Мягкая посадка",
    "BYAKUGAN_RANGE": "Обзор Бьякугана",
    "SENIN_MANA": "Сенин-мана",
    "SENIN_MANA_REGEN": "Сбор природной энергии",
    "SENIN_REGEN": "Пассивная регенерация природной энергии",
    "SAGE_ENTRY": "Порог Режима Мудреца",
    "UNLOCK": "Техники и механики",
}

EFFECT_TITLES_EN = {
    "MAX_CHAKRA": "Max chakra",
    "CHAKRA_REGEN": "Chakra regeneration",
    "MAX_STAMINA": "Max stamina",
    "STAMINA_REGEN": "Stamina regeneration",
    "MAX_HEALTH": "Health",
    "ARMOR": "Armor",
    "ATTACK_DAMAGE": "Attack damage",
    "MOVEMENT_SPEED": "Movement speed",
    "COST_REDUCTION": "Technique price",
    "COOLDOWN_REDUCTION": "Technique cooldown",
    "MAX_SUBSTITUTIONS": "Substitution charges",
    "ALL_ROUNDED": "A bit of everything",
    "CHAKRA_CHARGE_RATE": "Chakra charging",
    "SUBSTITUTION_REGEN": "Substitution recharge",
    "SUBSTITUTION_INVISIBILITY": "Substitution invisibility",
    "DOUBLE_JUMP_POWER": "Double jump height",
    "CLONE_LIFETIME": "Clone lifetime",
    "WORKER_LIFETIME": "Worker lifetime",
    "SOFT_LANDING": "Soft landing",
    "BYAKUGAN_RANGE": "Byakugan vision",
    "SENIN_MANA": "Senjin mana",
    "SENIN_MANA_REGEN": "Natural energy gathering",
    "SENIN_REGEN": "Passive natural energy regen",
    "SAGE_ENTRY": "Sage Mode threshold",
    "UNLOCK": "Techniques and mechanics",
}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check", action="store_true", help="fail if the page is already up to date"
    )
    args = parser.parse_args()

    stats: list[str] = []
    nodes = parse_skills()
    branches = parse_branches()
    sections = parse_sections()
    lang_ru, lang_en = load_lang(nodes, stats)
    block = build_block(nodes, branches, sections, lang_ru, lang_en, stats)

    page = read(PAGE)
    if MARK_START not in page or MARK_END not in page:
        raise SystemExit(
            "docs/skills.html has no %s / %s markers" % (MARK_START, MARK_END)
        )

    start = page.index(MARK_START) + len(MARK_START)
    end = page.index(MARK_END)
    updated = page[:start] + "\n\n" + block + "\n\n" + page[end:]
    data_src = build_tree_data(nodes, branches, sections, lang_ru, lang_en)
    data_old = read(DATA_JS) if DATA_JS.exists() else ""

    worker = sum(
        1
        for n in nodes
        if n["kind"] == "unlock" and not n["unlock"].startswith("ability:")
    )
    print(
        "nodes: %d   unlocks: %d (%d worker)   passives: %d"
        % (
            len(nodes),
            sum(1 for n in nodes if n["kind"] == "unlock"),
            worker,
            sum(1 for n in nodes if n["kind"] != "unlock"),
        )
    )
    for b in branches:
        subset = [n for n in nodes if n["branch"] == b["name"]]
        print(
            "  %-10s %3d nodes  %6d очк.   %s"
            % (
                b["name"],
                len(subset),
                sum(n["cost"] for n in subset),
                lang_ru.get(b["lang"], ""),
            )
        )
    print("total: %d очк." % sum(n["cost"] for n in nodes))
    for problem in stats:
        print("  warning: " + problem)

    if updated == page and data_src == data_old:
        print("docs/skills.html and docs/skills-tree-data.js are already up to date")
        return 0
    if args.check:
        if updated != page:
            print("docs/skills.html is OUT OF DATE - run tools/build_docs_skills.py")
        if data_src != data_old:
            print(
                "docs/skills-tree-data.js is OUT OF DATE - run tools/build_docs_skills.py"
            )
        return 1
    if updated != page:
        PAGE.write_text(updated, encoding="utf-8", newline="\n")
        print("wrote %s" % PAGE)
    if data_src != data_old:
        DATA_JS.write_text(data_src, encoding="utf-8", newline="\n")
        print("wrote %s (%d KB)" % (DATA_JS, len(data_src.encode("utf-8")) // 1024))
    return 0


if __name__ == "__main__":
    sys.exit(main())
