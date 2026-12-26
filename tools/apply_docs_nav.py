# -*- coding: utf-8 -*-
"""Stamp the shared docs shell (header/sidebar/footer) onto every docs page.

The shell markup lives in ``tools/docs_nav.py``. This script wraps the blocks
in markers and replaces them across ``docs/**/*.html``:

* ``<!-- NAV:START -->`` / ``<!-- NAV:END -->``   — the site header
* ``<!-- SIDE:START -->`` / ``<!-- SIDE:END -->`` — the sidebar
* ``<!-- FOOT:START -->`` / ``<!-- FOOT:END -->`` — the footer

(header and sidebar are kept in separate pairs because ``<div class="layout">``
sits between them and must not be moved.)

Modes:
* ``--apply``    rewrite files in place
* ``--check``    only compare; exit 1 if any page diverges from the module
* ``--dry-run``  print the list of files that would change

The operation is idempotent: a second ``--apply`` changes nothing.
"""

import argparse
import io
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import docs_nav

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"

NAV_RE = re.compile(r"<!-- NAV:START -->.*?<!-- NAV:END -->", re.DOTALL)
SIDE_RE = re.compile(r"<!-- SIDE:START -->.*?<!-- SIDE:END -->", re.DOTALL)
FOOT_RE = re.compile(r"<!-- FOOT:START -->.*?<!-- FOOT:END -->", re.DOTALL)

HEADER_RE = re.compile(r'<header class="site-head">.*?</header>', re.DOTALL)
ASIDE_RE = re.compile(r'<aside class="side".*?</aside>', re.DOTALL)
FOOTER_RE = re.compile(r'<footer class="site-foot">.*?</footer>', re.DOTALL)


def prefix_for(path):
    """``""`` for ``docs/*.html``, ``"../"`` per folder level below ``docs/``."""
    depth = len(path.relative_to(DOCS).parts) - 1
    return "../" * depth


def page_date(path):
    """Last-edit date of ``path`` as ``DD.MM.YYYY`` for the footer.

    Date of the last commit touching the file; falls back to today when the
    file has no history yet or carries uncommitted changes.
    """
    rel = path.relative_to(ROOT).as_posix()
    committed = ""
    dirty = True
    try:
        log = subprocess.run(
            ["git", "log", "-1", "--format=%cs", "--", rel],
            cwd=str(ROOT),
            capture_output=True,
        )
        committed = log.stdout.decode("utf-8").strip()
        status = subprocess.run(
            ["git", "status", "--porcelain", "--", rel],
            cwd=str(ROOT),
            capture_output=True,
        )
        dirty = bool(status.stdout.strip())
    except OSError:
        pass
    if not committed or dirty:
        return docs_nav.today()
    year, month, day = committed.split("-")
    return "%s.%s.%s" % (day, month, year)


def regions(text, prefix, active, updated=None):
    """Return the three expected marker-wrapped regions for a page."""
    return {
        "nav": "<!-- NAV:START -->\n%s\n<!-- NAV:END -->"
        % docs_nav.header(prefix, active),
        "side": "<!-- SIDE:START -->\n%s\n<!-- SIDE:END -->"
        % docs_nav.aside(prefix, active),
        "foot": "<!-- FOOT:START -->\n%s\n<!-- FOOT:END -->"
        % docs_nav.footer(prefix, updated),
    }


def apply_to(text, prefix, active, missing, updated=None):
    """Return the text with the shell stamped; record blocks that are absent.

    ``missing`` collects the shell blocks found neither as markers nor as
    markup. Such a page cannot be stamped and must fail the check, so the
    caller treats a non-empty ``missing`` as divergent (exit 1).
    """
    exp = regions(text, prefix, active, updated)
    changed = False

    # nav (header)
    if NAV_RE.search(text):
        new = NAV_RE.sub(lambda m: exp["nav"], text)
        changed = changed or new != text
        text = new
    else:
        m = HEADER_RE.search(text)
        if m is None:
            missing.append("site-head")
        else:
            new = HEADER_RE.sub(lambda m: exp["nav"], text, count=1)
            changed = changed or new != text
            text = new

    # side (sidebar)
    if SIDE_RE.search(text):
        new = SIDE_RE.sub(lambda m: exp["side"], text)
        changed = changed or new != text
        text = new
    else:
        m = ASIDE_RE.search(text)
        if m is None:
            missing.append("side")
        else:
            new = ASIDE_RE.sub(lambda m: exp["side"], text, count=1)
            changed = changed or new != text
            text = new

    # foot (footer)
    if FOOT_RE.search(text):
        new = FOOT_RE.sub(lambda m: exp["foot"], text)
        changed = changed or new != text
        text = new
    else:
        m = FOOTER_RE.search(text)
        if m is None:
            missing.append("site-foot")
        else:
            new = FOOTER_RE.sub(lambda m: exp["foot"], text, count=1)
            changed = changed or new != text
            text = new

    return text, changed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--apply", action="store_true", help="rewrite files in place")
    mode.add_argument(
        "--check",
        action="store_true",
        help="exit 1 if any page diverges from the module",
    )
    mode.add_argument(
        "--dry-run", action="store_true", help="print files that would change"
    )
    args = parser.parse_args()

    files = sorted(DOCS.rglob("*.html"))
    changed_files = []
    broken = []  # (label, missing blocks) — pages the shell cannot be stamped onto
    divergent = 0

    for path in files:
        label = path.relative_to(ROOT).as_posix()
        prefix = prefix_for(path)
        active = "techniques" if path.parent == DOCS / "techniques" else path.stem
        text = io.open(path, encoding="utf-8", newline="").read()
        missing = []
        new, changed = apply_to(text, prefix, active, missing, page_date(path))
        if missing:
            broken.append((label, missing))
        if changed:
            changed_files.append(label)
            if args.apply:
                io.open(path, "w", encoding="utf-8", newline="").write(new)

    for label, missing in broken:
        print("broken: %s (missing %s)" % (label, ", ".join(missing)))

    if args.check:
        # recompute divergence: a file is divergent if stamping would change it
        # or if a shell block is missing entirely
        for path in files:
            prefix = prefix_for(path)
            active = "techniques" if path.parent == DOCS / "techniques" else path.stem
            text = io.open(path, encoding="utf-8", newline="").read()
            missing = []
            new, changed = apply_to(text, prefix, active, missing, page_date(path))
            if missing or changed:
                divergent += 1
        print("pages: %d   divergent: %d" % (len(files), divergent))
        return 1 if divergent else 0

    if args.dry_run:
        print("would change %d file(s):" % len(changed_files))
        for f in changed_files:
            print("  %s" % f)
        return 1 if broken else 0

    if args.apply:
        print("changed %d file(s)" % len(changed_files))
        return 1 if broken else 0

    parser.print_help()
    return 0


if __name__ == "__main__":
    sys.exit(main())
