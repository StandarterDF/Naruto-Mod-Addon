#!/usr/bin/env python3
"""Audit notes/WEBChanges.md (queue of docs edits) against docs/ pages.

Read-only: reads notes/WEBChanges.md and docs/**, writes a Markdown report.

v2 rules (review 649):
  1. Primary search is restricted to the docs files the section itself declares
     ("Страницы." block / *.html / data-file mentions). A global docs/** search
     runs separately as a "найдено вне заявленных страниц" column and does not
     affect status.
  2. Candidates that are names (jutsu-data.json / skills-tree-data.js /
     search-index.js / recipes-data.js) are not STALE; they are reported as
     "имя" and only counted STALE if the same wording survives on a declared page.
  3. Bare numbers / short values ("20 с", "80 чакры", "было 1") count STALE only
     when an anchor keyword (technique/section name from the section title) sits
     in the same line of a declared page. Short values are kept, not dropped.
  4. Report is grouped by page, with an "правило извлечения" column.

Usage:
    python tools/webchanges_audit.py [--out tmp/webchanges_audit.md] [--fail-on-stale]

Exit codes:
    0  always (report mode)
    1  with --fail-on-stale and at least one STALE row
"""

import argparse
import bisect
import json
import re
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WEBCHANGES = ROOT / "notes" / "WEBChanges.md"
DOCS = ROOT / "docs"

TEXT_EXT = {".html", ".js", ".json", ".css"}

# Generated data files: hits here are index/data noise, not page prose, so they
# do not count as declared pages for STALE status (rule 1).
DATA_FILES = {
    "jutsu-data.json",
    "jutsu-facts.json",
    "jutsu-mechanics.json",
    "search-index.js",
    "skills-tree-data.js",
    "recipes-data.js",
}

# Quote normalisation: guillemets/curly quotes -> plain ones, case folded.
QUOTE_MAP = str.maketrans(
    {
        "«": '"',
        "»": '"',
        "“": '"',
        "”": '"',
        "‘": "'",
        "’": "'",
        "‹": "<",
        "›": ">",
    }
)

TAG_RE = re.compile(r"<[^>]*>")
WS_RE = re.compile(r"\s+")


def normalize(s: str) -> str:
    return s.translate(QUOTE_MAP).lower()


def collapse(s: str) -> str:
    return WS_RE.sub(" ", s).strip()


def norm_collapse(s: str) -> str:
    return collapse(normalize(s))


# ---------------------------------------------------------------------------
# docs corpus
# ---------------------------------------------------------------------------


class DocsCorpus:
    """Normalized text of docs/** for substring search, with line attribution."""

    def __init__(self, root: Path):
        self.files = []  # (relpath, norm_lines, collapsed_stripped, offsets)
        self.by_rel = {}
        for p in sorted(root.rglob("*")):
            if not p.is_file() or p.suffix.lower() not in TEXT_EXT:
                continue
            try:
                raw = p.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            rel = p.relative_to(root).as_posix()
            lines = raw.splitlines()
            norm_lines = [norm_collapse(l) for l in lines]
            stripped_parts = []
            offsets = []
            pos = 0
            for l in lines:
                offsets.append(pos)
                part = collapse(normalize(TAG_RE.sub("", l)))
                stripped_parts.append(part)
                pos += len(part) + 1
            self.files.append((rel, norm_lines, " ".join(stripped_parts), offsets))
            self.by_rel[rel] = (norm_lines, " ".join(stripped_parts), offsets)

    def search(self, needle_c: str, only=None):
        """Return list of (relpath, line, kind) for a normalized collapsed needle.

        ``only`` restricts the search to a set of relpaths (declared pages).
        """
        hits = []
        files = self.files if only is None else [f for f in self.files if f[0] in only]
        for rel, norm_lines, stripped_c, offsets in files:
            for i, ln in enumerate(norm_lines):
                if needle_c in ln:
                    hits.append((rel, i + 1, "raw"))
                    break
            else:
                idx = stripped_c.find(needle_c)
                if idx >= 0:
                    line = bisect.bisect_right(offsets, idx)
                    hits.append((rel, line, "stripped"))
        return hits

    def search_anchored(self, needle_c: str, anchors, only):
        """Lines of declared files that contain both the needle and an anchor.

        Pure-numeric needles match on word boundaries so "1" does not hit "15".
        """
        hits = []
        numeric = re.fullmatch(r"\d+(?:[.,]\d+)?", needle_c)
        files = [f for f in self.files if f[0] in only]
        for rel, norm_lines, _stripped, _offs in files:
            for i, ln in enumerate(norm_lines):
                if numeric:
                    found = re.search(
                        r"(?<![\d.,])" + re.escape(needle_c) + r"(?![\d.,])", ln
                    )
                else:
                    found = needle_c in ln
                if found and any(a in ln for a in anchors):
                    hits.append((rel, i + 1))
                    break
        return hits


# ---------------------------------------------------------------------------
# name set from data files (rule 2)
# ---------------------------------------------------------------------------


def build_names(corpus: DocsCorpus):
    """Normalized names/titles from jutsu-data.json, skills-tree-data.js,
    search-index.js and recipes-data.js. A candidate equal to one of these is a
    name, not a stale wording."""
    names = set()

    def add(s):
        if not s:
            return
        c = norm_collapse(str(s))
        if len(c) >= 3:
            names.add(c)

    jutsu = corpus.by_rel.get("jutsu-data.json")
    if jutsu:
        try:
            data = json.loads((DOCS / "jutsu-data.json").read_text(encoding="utf-8"))
            for t in data.get("techniques", []):
                add(t.get("name"))
                add(t.get("nameEn"))
                add(t.get("slug"))
                add(t.get("id"))
            for cat in data.get("categories", []):
                if isinstance(cat, dict):
                    add(cat.get("name"))
        except (OSError, ValueError):
            pass

    tree = corpus.by_rel.get("skills-tree-data.js")
    if tree:
        try:
            raw = (DOCS / "skills-tree-data.js").read_text(encoding="utf-8")
            for m in re.finditer(r'"name(?:En)?":"([^"]{3,80})"', raw):
                add(m.group(1))
        except OSError:
            pass

    idx = corpus.by_rel.get("search-index.js")
    if idx:
        try:
            raw = (DOCS / "search-index.js").read_text(encoding="utf-8")
            m = re.search(r'"pages":\s*\[(.*?)\]', raw, re.DOTALL)
            if m:
                for s in re.findall(r'"([^"]{3,80})"', m.group(1)):
                    add(s)
        except OSError:
            pass

    recipes = corpus.by_rel.get("recipes-data.js")
    if recipes:
        try:
            raw = (DOCS / "recipes-data.js").read_text(encoding="utf-8")
            m = re.search(r'"aliases":\s*\{(.*?)\}', raw, re.DOTALL)
            if m:
                for s in re.findall(r'"([^"]{3,80})"\s*:', m.group(1)):
                    add(s)
        except OSError:
            pass

    return names


# ---------------------------------------------------------------------------
# WEBChanges.md parsing
# ---------------------------------------------------------------------------

HEADING_RE = re.compile(r"^##\s+(.*)$", re.MULTILINE)
DATE_RE = re.compile(r"\(([^)]+)\)\s*$")
DOC_TOKEN_RE = re.compile(r"[\w./\\-]+\.(?:html|js|json|css)")
QUOTED_RE = re.compile(r"«([^»]{2,150})»")
BYLO_RE = re.compile(r"было\s+([^).,;•\n]{1,80})", re.IGNORECASE)
ARROW_RE = re.compile(r"([^()\n]{2,80}?)\s*(?:→|->|⇒)\s*")
VERB_RE = re.compile(
    r"(?:убрать|заменить|поправить|исправить|переписать|обновить|удалить|"
    r"дописать|скорректировать)[^.]{0,150}?«([^»]{2,150})»"
)

ANCHOR_STOP = {
    "очередь",
    "техник",
    "техники",
    "техника",
    "все",
    "всех",
    "всё",
    "больше",
    "более",
    "было",
    "стало",
    "можно",
    "нужно",
    "если",
    "для",
    "или",
    "как",
    "что",
    "это",
    "чем",
    "при",
    "без",
    "onto",
    "уже",
    "так",
    "там",
    "тоже",
    "также",
    "можно",
    "новое",
    "новые",
    "старое",
    "старые",
    "общий",
    "общая",
}


def classify(title: str) -> str:
    t = re.sub(r"^\d+\.\s*", "", title).strip().lower()
    if t.startswith("очередь"):
        return "queue"
    if t.startswith("применено"):
        return "applied"
    if t.startswith("сделано"):
        return "done"
    return "other"


def split_sections(text: str):
    matches = list(HEADING_RE.finditer(text))
    for i, m in enumerate(matches):
        end = matches[i + 1].start() if i + 1 < len(matches) else len(text)
        yield m.group(1).strip(), text[m.end() : end]


def extract_doc_tokens(body: str):
    out = []
    seen = set()
    for m in DOC_TOKEN_RE.finditer(body):
        tok = m.group(0).replace("\\", "/").lstrip("./")
        if tok.startswith("docs/"):
            tok = tok[len("docs/") :]
        if tok in seen:
            continue
        seen.add(tok)
        candidates = [DOCS / tok]
        if "/" not in tok:
            candidates.append(DOCS / "techniques" / tok)
        resolved = next((c for c in candidates if c.is_file()), None)
        out.append((tok, resolved))
    return out


def title_anchors(title: str, names):
    """Anchor keywords for numeric candidates: title words (len >= 4, not stop)
    that occur inside a known technique/mode name. Falls back to all title words
    when none match a name, so short values are still checked."""
    words = [
        w
        for w in re.findall(r"[а-яА-ЯёЁa-zA-Z]{4,}", title.lower())
        if w not in ANCHOR_STOP
    ]
    named = [w for w in words if any(w in n for n in names)]
    return named or words


def extract_candidates(body: str):
    """(candidate_c, rule) pairs. Rules: цитата / было X / X → Y / глагол-правка /
    число. Deduped by candidate, first rule wins."""
    raws = []
    raws.extend(("цитата", m.group(1)) for m in QUOTED_RE.finditer(body))
    raws.extend(("было X", m.group(1)) for m in BYLO_RE.finditer(body))
    raws.extend(("X → Y", m.group(1)) for m in ARROW_RE.finditer(body))
    raws.extend(("глагол-правка", m.group(1)) for m in VERB_RE.finditer(body))

    out = []
    seen = set()
    for rule, raw in raws:
        raw = raw.replace("*", "").replace("`", "").strip()
        c = norm_collapse(raw)
        if not c or c in seen:
            continue
        # Keep numeric/short candidates (rule 3: "было 1", "было 60"); keep
        # phrases >= 16 chars. Drop bare topic words without a number.
        has_digit = any(ch.isdigit() for ch in c)
        if not has_digit and len(c) < 16:
            continue
        if len(c) < 2 and not has_digit:
            continue
        seen.add(c)
        out.append((c, rule))
    return out


# ---------------------------------------------------------------------------
# report
# ---------------------------------------------------------------------------


def md_escape(s: str) -> str:
    return s.replace("|", "\\|").replace("\n", " ")


def main() -> int:
    ap = argparse.ArgumentParser(description="Audit WEBChanges.md queue against docs/")
    ap.add_argument("--out", default=str(ROOT / "tmp" / "webchanges_audit.md"))
    ap.add_argument(
        "--fail-on-stale", action="store_true", help="exit 1 if any STALE row found"
    )
    args = ap.parse_args()

    t0 = time.time()
    if not WEBCHANGES.is_file():
        print(f"ERROR: {WEBCHANGES} not found", file=sys.stderr)
        return 0
    text = WEBCHANGES.read_text(encoding="utf-8-sig", errors="replace")

    corpus = DocsCorpus(DOCS)
    names = build_names(corpus)

    # rows grouped by page: page -> list of (section, date, candidate, rule,
    # status, where, outside)
    by_page = {}
    unverified = []  # queue sections with nothing extracted
    applied = []
    n_queue = n_applied = n_other = 0
    pages_mentioned = set()
    stale = ok = name_rows = 0

    for title, body in split_sections(text):
        kind = classify(title)
        if kind != "queue":
            if kind in ("applied", "done"):
                n_applied += 1
            else:
                n_other += 1
            applied.append(f"{title} [{kind}]")
            continue

        n_queue += 1
        date_m = DATE_RE.search(title)
        date = date_m.group(1) if date_m else "—"
        pages = extract_doc_tokens(body)
        for tok, _ in pages:
            pages_mentioned.add(tok)
        declared = {
            tok
            for tok, resolved in pages
            if resolved is not None and tok not in DATA_FILES
        }

        candidates = extract_candidates(body)
        if not candidates:
            unverified.append(title)
            continue
        anchors = title_anchors(title, names)

        for cand, rule in candidates:
            outside = ""
            where = ""
            if not declared:
                status = "не проверено"
                outside = ""
            elif cand in names:
                # Name candidate (rule 2): a name is not a stale wording. Report
                # as "имя"; note where it appears on declared pages, never STALE.
                hits = corpus.search(cand, only=declared)
                status = "имя"
                where = "; ".join(f"{r}:{l}" for r, l, _ in hits[:2])
                name_rows += 1
            elif any(ch.isdigit() for ch in cand) and len(cand) < 16:
                # Bare number / short value: require an anchor in the same line.
                if not anchors:
                    status = "не проверено"
                    where = ""
                else:
                    hits = corpus.search_anchored(cand, anchors, declared)
                    if hits:
                        status = "STALE"
                        where = "; ".join(f"{r}:{l}" for r, l in hits[:2])
                        stale += 1
                    else:
                        status = "OK"
                        ok += 1
            else:
                hits = corpus.search(cand, only=declared)
                if hits:
                    status = "STALE"
                    where = "; ".join(f"{r}:{l}" for r, l, _ in hits[:2])
                    stale += 1
                else:
                    status = "OK"
                    ok += 1

            # Global column: found outside declared pages (does not affect status).
            if declared and cand not in names:
                ghits = [h for h in corpus.search(cand) if h[0] not in declared]
                if ghits:
                    outside = "; ".join(f"{r}:{l}" for r, l, _ in ghits[:2])

            row = (title, date, cand, rule, status, where, outside)
            if declared:
                for page in sorted(declared):
                    by_page.setdefault(page, []).append(row)
            else:
                by_page.setdefault("(без заявленных страниц)", []).append(row)

    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    lines = []
    lines.append("# Аудит WEBChanges.md → docs/ (v2)")
    lines.append("")
    lines.append(f"- Вход: `notes/WEBChanges.md` ({len(text.splitlines())} строк)")
    lines.append(f"- Корпус: `docs/**` ({len(corpus.files)} текстовых файлов)")
    lines.append(
        f"- Имена из данных: {len(names)} (jutsu-data/skills-tree/search-index/recipes)"
    )
    lines.append(f"- Время прогона: {time.time() - t0:.1f} с")
    lines.append("")
    lines.append("## Сводка")
    lines.append("")
    lines.append(f"- Секций «Очередь»: {n_queue}")
    lines.append(f"- Секций «Применено»/«Сделано»: {n_applied} (не проверялись)")
    lines.append(f"- Прочих секций: {n_other}")
    lines.append(f"- Страниц затронуто: {len(pages_mentioned)}")
    lines.append(f"- STALE: {stale}")
    lines.append(f"- OK: {ok}")
    lines.append(f"- Имя (не STALE): {name_rows}")
    lines.append(
        f"- Не удалось проверить (нет извлечённых значений/страниц): {len(unverified)}"
    )
    lines.append("")
    lines.append("## Очередь по страницам")
    lines.append("")
    for page_key in sorted(by_page):
        rows = by_page[page_key]
        lines.append(f"### `{page_key}` → {len(rows)} пунктов")
        lines.append("")
        lines.append(
            "| Секция | Дата | Значение | Правило | Статус | Где найдено | Вне заявленных |"
        )
        lines.append("|---|---|---|---|---|---|---|")
        for sec, date, cand, rule, status, where, outside in rows:
            lines.append(
                f"| {md_escape(sec)} | {date} | {md_escape(cand)} | {rule} | {status} | {where} | {outside} |"
            )
        lines.append("")
    if unverified:
        lines.append("## Не удалось проверить")
        lines.append("")
        for t in unverified:
            lines.append(f"- {t}")
        lines.append("")
    lines.append("## Применено / Сделано (вне очереди)")
    lines.append("")
    for t in applied:
        lines.append(f"- {t}")
    lines.append("")

    out_path.write_text("\n".join(lines), encoding="utf-8")
    print(f"Report: {out_path}")
    print(f"sections: queue={n_queue} applied/done={n_applied} other={n_other}")
    print(
        f"pages mentioned: {len(pages_mentioned)}; STALE={stale} OK={ok} "
        f"имя={name_rows} unverified={len(unverified)}"
    )
    if args.fail_on_stale and stale > 0:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
