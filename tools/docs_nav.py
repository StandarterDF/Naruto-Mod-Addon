# -*- coding: utf-8 -*-
"""Shared shell markup for the docs site: header, sidebar, footer.

Single source of truth for the site chrome so the blocks are not duplicated
as text in every page. The markup here reproduces the current site-head /
side / site-foot blocks byte-for-byte; only the link prefix and the active
highlight are parameterised.

* ``prefix`` — relative path prefix used by every internal link: ``""`` for
  ``docs/*.html`` and ``"../"`` for ``docs/techniques/*.html``.
* ``active`` — slug (file stem) of the current page. When it matches a link
  the link gets ``aria-current="page"`` and, for sidebar links, the
  ``is-active`` class that ``docs/style.css`` already styles.

Bilingual chrome: every label carries the Russian text plus a ``data-en``
attribute with the English one; ``docs/i18n.js`` swaps them on the client
(default language: English, choice in ``localStorage``).
"""

import datetime
import html
from pathlib import Path


def today():
    """Today's date as ``DD.MM.YYYY`` (used for the per-page footer date)."""
    return datetime.date.today().strftime("%d.%m.%Y")


# Fallback addon version used when ``version.txt`` is missing (e.g. the tool
# is copied out of the repository). Keep in sync with ``version.txt``.
_MOD_VERSION_FALLBACK = "2.0.0"


def mod_version():
    """Addon version from the repository ``version.txt`` (single source).

    Falls back to ``_MOD_VERSION_FALLBACK`` when the file is absent or empty.
    """
    path = Path(__file__).resolve().parent.parent / "version.txt"
    try:
        text = path.read_text(encoding="utf-8").strip()
    except OSError:
        return _MOD_VERSION_FALLBACK
    return text or _MOD_VERSION_FALLBACK


MOD_VERSION = mod_version()


# Head navigation links (slug, label_ru, label_en).
HEAD_LINKS = [
    ("techniques", "Техники", "Techniques"),
    ("skills", "Скилы", "Skills"),
    ("faq", "FAQ", "FAQ"),
]

# Sidebar groups: (label_ru, label_en, [(slug, text_ru, text_en), ...]).
SIDE_GROUPS = [
    (
        "Старт",
        "Start",
        [
            ("start", "Первые 15 минут", "First 15 minutes"),
            ("install", "Установка", "Installation"),
            ("mods", "Какие моды", "Which mods"),
            ("get-techniques", "Как получить технику", "How to get a technique"),
            ("index", "Обзор", "Overview"),
        ],
    ),
    (
        "Играть",
        "Play",
        [
            ("basics", "Основы", "Basics"),
            ("techniques", "Техники", "Techniques"),
            ("clones", "Клоны и рабочие", "Clones and workers"),
        ],
    ),
    (
        "Пути и режимы",
        "Paths and modes",
        [
            ("modes-sharingan", "Шаринган", "Sharingan"),
            ("modes-byakugan", "Бьякуган", "Byakugan"),
            ("modes-rinnegan", "Риннеган", "Rinnegan"),
            ("modes-tenseigan", "Тенсейган", "Tenseigan"),
            ("modes-senrigan", "Сенриган", "Senrigan"),
            ("modes-dharma", "Глаз Дхармы", "Dharma Eye"),
            ("modes", "Сравнение режимов", "Mode comparison"),
            ("mode-damage", "Урон режимов", "Mode damage"),
        ],
    ),
    (
        "Развитие",
        "Progression",
        [
            ("skills", "Дерево скилов", "Skill tree"),
            ("mastery", "Освоение", "Mastery"),
        ],
    ),
    (
        "Справочник",
        "Reference",
        [
            ("items", "Предметы и рецепты", "Items and recipes"),
            ("enchantments", "Зачарования", "Enchantments"),
            ("world", "Мир и Камуи", "World and Kamui"),
            ("structures", "Постройки", "Structures"),
            ("config", "Настройки сервера", "Server settings"),
            ("faq", "Вопросы", "FAQ"),
        ],
    ),
]


def page_list():
    """The site's page list in sidebar order: ``(slug, title)`` pairs.

    Single source of truth for tools that need to know every page (search
    index, link checks): the sidebar menu and these tools must agree.
    """
    return [(slug, text) for _, _, links in SIDE_GROUPS for slug, text, _ in links]


def page_list_en():
    """``{slug: english_title}`` for every sidebar page."""
    return {slug: en for _, _, links in SIDE_GROUPS for slug, _, en in links}


def page_errors(docs_root):
    """Menu vs ``docs/`` mismatches, in both directions.

    Returns a list of human-readable errors: a menu page with no file, or a
    top-level ``docs/*.html`` file missing from the menu. Files in subfolders
    (``docs/techniques/``) are generated and are not menu pages.
    """
    errors = []
    for slug, _ in page_list():
        if not (Path(docs_root) / (slug + ".html")).exists():
            errors.append(
                "menu lists %s.html but docs/%s.html does not exist" % (slug, slug)
            )
    for path in sorted(Path(docs_root).glob("*.html")):
        if path.stem not in dict(page_list()):
            errors.append("docs/%s is not in the sidebar menu" % path.name)
    return errors


# Footer columns: (title_ru, title_en, [(href, text_ru, text_en), ...]).
# href is already prefixed.
FOOT_COLS = [
    (
        "Вики",
        "Wiki",
        [
            ("index.html", "Обзор", "Overview"),
            ("install.html", "Установка", "Installation"),
            ("basics.html", "Основы", "Basics"),
            ("techniques.html", "Техники", "Techniques"),
        ],
    ),
    (
        "Режимы",
        "Modes",
        [
            ("modes.html", "Сравнение режимов", "Mode comparison"),
            ("mode-damage.html", "Урон режимов", "Mode damage"),
        ],
    ),
    (
        "Развитие",
        "Progression",
        [
            ("clones.html", "Клоны и рабочие", "Clones and workers"),
            ("skills.html", "Дерево скилов", "Skill tree"),
            ("mastery.html", "Освоение", "Mastery"),
        ],
    ),
    (
        "Справочник",
        "Reference",
        [
            ("items.html", "Предметы и рецепты", "Items and recipes"),
            ("enchantments.html", "Зачарования", "Enchantments"),
            ("world.html", "Мир и Камуи", "World and Kamui"),
            ("structures.html", "Постройки", "Structures"),
            ("config.html", "Настройки", "Settings"),
            ("faq.html", "Вопросы", "FAQ"),
        ],
    ),
]

# Footer external links (href, text_ru, text_en) — absolute, no prefix.
FOOT_EXTERNAL = [
    ("https://github.com/StandarterDF/Naruto-Mod", "Исходники форка", "Fork sources"),
    ("https://github.com/sekwah41/Naruto-Mod", "Оригинал Sekwah", "Sekwah original"),
]

FOOT_TAIL_RU = (
    "Naruto Mod %s · Minecraft 1.20.1 · Forge 47.1.62. "
    "Вики собрана по коду мода; на серверах\n"
    "    с изменённым конфигом числа могут отличаться."
) % MOD_VERSION

FOOT_TAIL_EN = (
    "Naruto Mod %s · Minecraft 1.20.1 · Forge 47.1.62. "
    "This wiki is built from the mod code; servers\n"
    "    with a changed config may have different numbers."
) % MOD_VERSION


def _attr(value):
    """Escape a text for use inside a double-quoted attribute."""
    return html.escape(value, quote=True)


def _side_link(prefix, slug, text, text_en, active):
    href = "%s%s.html" % (prefix, slug)
    if active and slug == active:
        return (
            '<a class="side__link is-active" href="%s" aria-current="page" '
            'data-en="%s">%s</a>' % (href, _attr(text_en), text)
        )
    return '<a class="side__link" href="%s" data-en="%s">%s</a>' % (
        href,
        _attr(text_en),
        text,
    )


def _head_link(prefix, slug, text, text_en, active):
    href = "%s%s.html" % (prefix, slug)
    if active and slug == active:
        return (
            '<a class="head-link" href="%s" aria-current="page" data-en="%s">%s</a>'
            % (href, _attr(text_en), text)
        )
    return '<a class="head-link" href="%s" data-en="%s">%s</a>' % (
        href,
        _attr(text_en),
        text,
    )


def header(prefix="", active=""):
    lines = [
        '<header class="site-head">',
        '  <div class="site-head__inner">',
        '    <a class="brand" href="%sindex.html">' % prefix,
        '      <span class="brand__mark" aria-hidden="true">\u5fcd</span>',
        '      <span>Naruto Mod<span class="brand__sub" data-en="fork wiki">'
        "1.20.1 / Forge · вики форка</span></span>",
        "    </a>",
        '    <span class="site-head__spacer"></span>',
    ]
    for slug, text, text_en in HEAD_LINKS:
        lines.append("    " + _head_link(prefix, slug, text, text_en, active))
    lines += [
        '    <div class="search" id="search">',
        '      <div class="search__field">',
        '        <span class="search__glyph" aria-hidden="true">\u2315</span>',
        '        <input class="search__input" id="search-input" type="search" '
        'placeholder="Поиск: клоны, камуи, рецепт…" '
        'data-en-placeholder="Search: clones, Kamui, recipes…" '
        'autocomplete="off" spellcheck="false" '
        'aria-label="Поиск по вики" data-en-aria-label="Search the wiki">',
        '        <span class="search__hint">Ctrl K</span>',
        "      </div>",
        '      <div class="search__panel" id="search-panel" role="listbox" '
        'aria-label="Результаты поиска" data-en-aria-label="Search results"></div>',
        "    </div>",
        '    <button class="lang-toggle" id="lang-toggle" type="button" '
        'aria-label="Switch language">RU</button>',
        '    <script src="%si18n.js" defer></script>' % prefix,
        "  </div>",
        "</header>",
    ]
    return "\n".join(lines)


def aside(prefix="", active=""):
    lines = [
        '<aside class="side" aria-label="Разделы вики" '
        'data-en-aria-label="Wiki sections">',
        "    <nav>",
    ]
    for label, label_en, links in SIDE_GROUPS:
        lines.append('      <div class="side__group">')
        lines.append(
            '        <div class="side__label" data-en="%s">%s</div>'
            % (_attr(label_en), label)
        )
        for slug, text, text_en in links:
            lines.append("        " + _side_link(prefix, slug, text, text_en, active))
        lines.append("      </div>")
    lines.append("    </nav>")
    note_ru = (
        "Версия мода <strong>%s</strong> · Minecraft 1.20.1 · Forge 47.1.62.<br>"
        "Числа на страницах — из кода, а не из старых версий." % MOD_VERSION
    )
    note_en = (
        "Mod version %s · Minecraft 1.20.1 · Forge 47.1.62. Numbers on the "
        "pages come from the code, not from old versions." % MOD_VERSION
    )
    lines.append(
        '    <p class="side__note"><span data-en="%s">%s</span></p>'
        % (_attr(note_en), note_ru)
    )
    lines.append("  </aside>")
    return "\n".join(lines)


def breadcrumbs(prefix, trail):
    """Breadcrumb trail for generated pages (``docs/techniques/*.html``).

    ``trail`` is a list of ``(slug, text)`` / ``(slug, text, anchor)`` /
    ``(slug, text, anchor, text_en)`` entries; the last entry is the current
    page (plain text, ``aria-current="page"``), a ``None`` slug marks a plain
    non-linked crumb. Links are ``prefix + slug + ".html"`` (plus ``#anchor``
    when given). A fourth entry (``text_en``) adds the ``data-en`` attribute.
    """
    items = []
    last = len(trail) - 1
    for i, entry in enumerate(trail):
        slug, text = entry[0], entry[1]
        anchor = entry[2] if len(entry) > 2 else ""
        text_en = entry[3] if len(entry) > 3 else None
        data_en = ' data-en="%s"' % _attr(text_en) if text_en else ""
        if slug is None:
            if i == last:
                items.append(
                    '<li class="crumbs__current" aria-current="page"%s>%s</li>'
                    % (data_en, html.escape(text))
                )
            else:
                items.append("<li%s>%s</li>" % (data_en, html.escape(text)))
        else:
            href = "%s%s.html" % (prefix, slug)
            if anchor:
                href += "#" + anchor
            items.append(
                '<li><a href="%s"%s>%s</a></li>' % (href, data_en, html.escape(text))
            )
    return (
        '<nav class="crumbs" aria-label="Хлебные крошки" '
        'data-en-aria-label="Breadcrumbs"><ol>%s</ol></nav>' % "".join(items)
    )


def footer(prefix="", updated=None):
    """Site footer. ``updated`` — optional ``DD.MM.YYYY`` last-edit date of
    this page; when given, a line is printed in the footer tail."""
    lines = ['<footer class="site-foot">', '  <div class="site-foot__inner">']
    for title, title_en, links in FOOT_COLS:
        lines.append('    <div class="site-foot__col">')
        lines.append(
            '      <div class="site-foot__title" data-en="%s">%s</div>'
            % (_attr(title_en), title)
        )
        for href, text, text_en in links:
            lines.append(
                '      <a href="%s%s" data-en="%s">%s</a>'
                % (prefix, href, _attr(text_en), text)
            )
        lines.append("    </div>")
    lines.append('    <div class="site-foot__col">')
    lines.append('      <div class="site-foot__title" data-en="Links">Ссылки</div>')
    for href, text, text_en in FOOT_EXTERNAL:
        lines.append(
            '      <a href="%s" rel="noopener" data-en="%s">%s</a>'
            % (href, _attr(text_en), text)
        )
    lines.append("    </div>")
    lines.append("  </div>")
    lines.append('  <div class="site-foot__tail">')
    lines.append(
        '    <span data-en="%s">%s</span>' % (_attr(FOOT_TAIL_EN), FOOT_TAIL_RU)
    )
    if updated:
        lines.append(
            '    <div><span data-en="Updated: %s">Обновлено: %s</span></div>'
            % (updated, updated)
        )
    lines.append("  </div>")
    lines.append("</footer>")
    return "\n".join(lines)
