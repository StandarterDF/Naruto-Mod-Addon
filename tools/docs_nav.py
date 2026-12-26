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
"""

import datetime
import html
from pathlib import Path


def today():
    """Today's date as ``DD.MM.YYYY`` (used for the per-page footer date)."""
    return datetime.date.today().strftime("%d.%m.%Y")


# Head navigation links (slug, label).
HEAD_LINKS = [
    ("techniques", "Техники"),
    ("skills", "Скилы"),
    ("faq", "FAQ"),
]

# Sidebar groups: (label, [(slug, text), ...]).
SIDE_GROUPS = [
    (
        "Старт",
        [
            ("start", "Первые 15 минут"),
            ("install", "Установка"),
            ("get-techniques", "Как получить технику"),
            ("index", "Обзор"),
        ],
    ),
    (
        "Играть",
        [
            ("basics", "Основы"),
            ("techniques", "Техники"),
            ("clones", "Клоны и рабочие"),
        ],
    ),
    (
        "Пути и режимы",
        [
            ("modes-sharingan", "Шаринган"),
            ("modes-byakugan", "Бьякуган"),
            ("modes-rinnegan", "Риннеган"),
            ("modes-tenseigan", "Тенсейган"),
            ("modes-senrigan", "Сенриган"),
            ("modes-dharma", "Глаз Дхармы"),
            ("modes", "Сравнение режимов"),
            ("mode-damage", "Урон режимов"),
        ],
    ),
    (
        "Развитие",
        [
            ("skills", "Дерево скилов"),
            ("mastery", "Освоение"),
        ],
    ),
    (
        "Справочник",
        [
            ("items", "Предметы и рецепты"),
            ("enchantments", "Зачарования"),
            ("world", "Мир и Камуи"),
            ("structures", "Постройки"),
            ("config", "Настройки сервера"),
            ("faq", "Вопросы"),
        ],
    ),
]


def page_list():
    """The site's page list in sidebar order: ``(slug, title)`` pairs.

    Single source of truth for tools that need to know every page (search
    index, link checks): the sidebar menu and these tools must agree.
    """
    return [(slug, text) for _, links in SIDE_GROUPS for slug, text in links]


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


# Footer columns: (title, [(href, text), ...]). href is already prefixed.
FOOT_COLS = [
    (
        "Вики",
        [
            ("index.html", "Обзор"),
            ("install.html", "Установка"),
            ("basics.html", "Основы"),
            ("techniques.html", "Техники"),
        ],
    ),
    (
        "Режимы",
        [
            ("modes.html", "Сравнение режимов"),
            ("mode-damage.html", "Урон режимов"),
        ],
    ),
    (
        "Развитие",
        [
            ("clones.html", "Клоны и рабочие"),
            ("skills.html", "Дерево скилов"),
            ("mastery.html", "Освоение"),
        ],
    ),
    (
        "Справочник",
        [
            ("items.html", "Предметы и рецепты"),
            ("enchantments.html", "Зачарования"),
            ("world.html", "Мир и Камуи"),
            ("structures.html", "Постройки"),
            ("config.html", "Настройки"),
            ("faq.html", "Вопросы"),
        ],
    ),
]

# Footer external links (href, text) — absolute, no prefix.
FOOT_EXTERNAL = [
    ("https://github.com/StandarterDF/Naruto-Mod", "Исходники форка"),
    ("https://github.com/sekwah41/Naruto-Mod", "Оригинал Sekwah"),
]

FOOT_TAIL = (
    "Naruto Mod 1.9.0 \u00b7 Minecraft 1.20.1 \u00b7 Forge 47.1.62. "
    "\u0412\u0438\u043a\u0438 \u0441\u043e\u0431\u0440\u0430\u043d\u0430 \u043f\u043e \u043a\u043e\u0434\u0443 "
    "\u043c\u043e\u0434\u0430; \u043d\u0430 \u0441\u0435\u0440\u0432\u0435\u0440\u0430\u0445\n"
    "    \u0441 \u0438\u0437\u043c\u0435\u043d\u0451\u043d\u043d\u044b\u043c \u043a\u043e\u043d\u0444\u0438\u0433"
    "\u043e\u043c \u0447\u0438\u0441\u043b\u0430 \u043c\u043e\u0433\u0443\u0442 \u043e\u0442\u043b\u0438\u0447"
    "\u0430\u0442\u044c\u0441\u044f."
)


def _side_link(prefix, slug, text, active):
    href = "%s%s.html" % (prefix, slug)
    if active and slug == active:
        return (
            '<a class="side__link is-active" href="%s" aria-current="page">%s</a>'
            % (href, text)
        )
    return '<a class="side__link" href="%s">%s</a>' % (href, text)


def _head_link(prefix, slug, text, active):
    href = "%s%s.html" % (prefix, slug)
    if active and slug == active:
        return '<a class="head-link" href="%s" aria-current="page">%s</a>' % (
            href,
            text,
        )
    return '<a class="head-link" href="%s">%s</a>' % (href, text)


def header(prefix="", active=""):
    lines = [
        '<header class="site-head">',
        '  <div class="site-head__inner">',
        '    <a class="brand" href="%sindex.html">' % prefix,
        '      <span class="brand__mark" aria-hidden="true">\u5fcd</span>',
        '      <span>Naruto Mod<span class="brand__sub">1.20.1 / Forge '
        "\u00b7 \u0432\u0438\u043a\u0438 \u0444\u043e\u0440\u043a\u0430</span></span>",
        "    </a>",
        '    <span class="site-head__spacer"></span>',
    ]
    for slug, text in HEAD_LINKS:
        lines.append("    " + _head_link(prefix, slug, text, active))
    lines += [
        '    <div class="search" id="search">',
        '      <div class="search__field">',
        '        <span class="search__glyph" aria-hidden="true">\u2315</span>',
        '        <input class="search__input" id="search-input" type="search" '
        'placeholder="\u041f\u043e\u0438\u0441\u043a: \u043a\u043b\u043e\u043d\u044b, '
        '\u043a\u0430\u043c\u0443\u0438, \u0440\u0435\u0446\u0435\u043f\u0442\u2026" '
        'autocomplete="off" spellcheck="false" '
        'aria-label="\u041f\u043e\u0438\u0441\u043a \u043f\u043e \u0432\u0438\u043a\u0438">',
        '        <span class="search__hint">Ctrl K</span>',
        "      </div>",
        '      <div class="search__panel" id="search-panel" role="listbox" '
        'aria-label="\u0420\u0435\u0437\u0443\u043b\u044c\u0442\u0430\u0442\u044b '
        '\u043f\u043e\u0438\u0441\u043a\u0430"></div>',
        "    </div>",
        "  </div>",
        "</header>",
    ]
    return "\n".join(lines)


def aside(prefix="", active=""):
    lines = [
        '<aside class="side" aria-label="\u0420\u0430\u0437\u0434\u0435\u043b\u044b '
        '\u0432\u0438\u043a\u0438">',
        "    <nav>",
    ]
    for label, links in SIDE_GROUPS:
        lines.append('      <div class="side__group">')
        lines.append('        <div class="side__label">%s</div>' % label)
        for slug, text in links:
            lines.append("        " + _side_link(prefix, slug, text, active))
        lines.append("      </div>")
    lines.append("    </nav>")
    lines.append(
        '    <p class="side__note">\u0412\u0435\u0440\u0441\u0438\u044f '
        "\u043c\u043e\u0434\u0430 <strong>1.9.0</strong> \u00b7 "
        "Minecraft 1.20.1 \u00b7 Forge 47.1.62.<br>\u0427\u0438\u0441\u043b\u0430 "
        "\u043d\u0430 \u0441\u0442\u0440\u0430\u043d\u0438\u0446\u0430\u0445 \u2014 "
        "\u0438\u0437 \u043a\u043e\u0434\u0430, \u0430 \u043d\u0435 \u0438\u0437 "
        "\u0441\u0442\u0430\u0440\u044b\u0445 \u0432\u0435\u0440\u0441\u0438\u0439.</p>"
    )
    lines.append("  </aside>")
    return "\n".join(lines)


def breadcrumbs(prefix, trail):
    """Breadcrumb trail for generated pages (``docs/techniques/*.html``).

    ``trail`` is a list of ``(slug, text)`` or ``(slug, text, anchor)``
    entries; the last entry is the current page (plain text,
    ``aria-current="page"``), a ``None`` slug marks a plain non-linked crumb.
    Links are ``prefix + slug + ".html"`` (plus ``#anchor`` when given).
    """
    items = []
    last = len(trail) - 1
    for i, entry in enumerate(trail):
        slug, text = entry[0], entry[1]
        anchor = entry[2] if len(entry) > 2 else ""
        if slug is None:
            if i == last:
                items.append(
                    '<li class="crumbs__current" aria-current="page">%s</li>'
                    % html.escape(text)
                )
            else:
                items.append("<li>%s</li>" % html.escape(text))
        else:
            href = "%s%s.html" % (prefix, slug)
            if anchor:
                href += "#" + anchor
            items.append('<li><a href="%s">%s</a></li>' % (href, html.escape(text)))
    return (
        '<nav class="crumbs" aria-label="\u0425\u043b\u0435\u0431\u043d\u044b\u0435 '
        '\u043a\u0440\u043e\u0448\u043a\u0438"><ol>%s</ol></nav>' % "".join(items)
    )


def footer(prefix="", updated=None):
    """Site footer. ``updated`` — optional ``DD.MM.YYYY`` last-edit date of
    this page; when given, a line is printed in the footer tail."""
    lines = ['<footer class="site-foot">', '  <div class="site-foot__inner">']
    for title, links in FOOT_COLS:
        lines.append('    <div class="site-foot__col">')
        lines.append('      <div class="site-foot__title">%s</div>' % title)
        for href, text in links:
            lines.append('      <a href="%s%s">%s</a>' % (prefix, href, text))
        lines.append("    </div>")
    lines.append('    <div class="site-foot__col">')
    lines.append(
        '      <div class="site-foot__title">\u0421\u0441\u044b\u043b\u043a\u0438</div>'
    )
    for href, text in FOOT_EXTERNAL:
        lines.append('      <a href="%s" rel="noopener">%s</a>' % (href, text))
    lines.append("    </div>")
    lines.append("  </div>")
    lines.append('  <div class="site-foot__tail">')
    lines.append("    " + FOOT_TAIL)
    if updated:
        lines.append(
            "    <div>\u041e\u0431\u043d\u043e\u0432\u043b\u0435\u043d\u043e: %s</div>"
            % updated
        )
    lines.append("  </div>")
    lines.append("</footer>")
    return "\n".join(lines)
