#!/usr/bin/env python3
"""Audit notes/WEBChanges.md (queue of docs edits) against docs/ pages.

Read-only: reads notes/WEBChanges.md and docs/**, writes a Markdown report.

Usage:
    python tools/webchanges_audit.py [--out tmp/webchanges_audit.md] [--fail-on-stale]

Exit codes:
    0  always (report mode)
    1  with --fail-on-stale and at least one STALE row
"""

import argparse
import bisect
import re
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WEBCHANGES = ROOT / "notes" / "WEBChanges.md"
DOCS = ROOT / "docs"

TEXT_EXT = {".html", ".js", ".json", ".css"}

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
            # collapsed tag-stripped text + offset -> line mapping
            stripped_parts = []
            offsets = []
            pos = 0
            for l in lines:
                offsets.append(pos)
                part = collapse(normalize(TAG_RE.sub("", l)))
                stripped_parts.append(part)
                pos += len(part) + 1  # +1 for the newline
            self.files.append((rel, norm_lines, " ".join(stripped_parts), offsets))

    def search(self, needle_c: str):
        """Return list of (relpath, line, kind) for a normalized collapsed needle."""
        hits = []
        for rel, norm_lines, stripped_c, offsets in self.files:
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
    """Yield (title, body) for every `## ...` section."""
    matches = list(HEADING_RE.finditer(text))
    for i, m in enumerate(matches):
        end = matches[i + 1].start() if i + 1 < len(matches) else len(text)
        yield m.group(1).strip(), text[m.end() : end]


def extract_doc_tokens(body: str):
    """Docs files mentioned in a section, resolved against docs/."""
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


def extract_candidates(body: str):
    """'Old' values to look for in docs: quoted phrases, 'было X', 'X → Y',
    edit verbs + «...». Returns normalized collapsed strings, deduped."""
    raws = []
    raws.extend(m.group(1) for m in QUOTED_RE.finditer(body))
    raws.extend(m.group(1) for m in BYLO_RE.finditer(body))
    raws.extend(m.group(1) for m in ARROW_RE.finditer(body))
    raws.extend(m.group(1) for m in VERB_RE.finditer(body))

    out = []
    seen = set()
    for raw in raws:
        raw = raw.replace("*", "").replace("`", "").strip()
        c = norm_collapse(raw)
        if len(c) < 4:
            continue
        # A candidate is worth searching only if it is distinctive: it carries a
        # number (old prices/durations/percentages) or it is a long phrase.
        # Bare topic words ("сусаноо", "додзюцу", "вовсе") match everywhere and
        # are not staleness signals, so they are dropped.
        if not any(ch.isdigit() for ch in c) and len(c) < 16:
            continue
        if c in seen:
            continue
        seen.add(c)
        out.append(c)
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
    cache = {}  # needle_c -> hits

    queue_rows = []  # (section, date, pages, candidate, status, where)
    unverified = []  # queue sections with nothing extracted
    applied = []  # Применено/Сделано/other section titles
    n_queue = n_applied = n_other = 0
    pages_mentioned = set()
    stale = ok = 0

    for title, body in split_sections(text):
        kind = classify(title)
        if kind == "queue":
            n_queue += 1
            date_m = DATE_RE.search(title)
            date = date_m.group(1) if date_m else "—"
            pages = extract_doc_tokens(body)
            for tok, resolved in pages:
                pages_mentioned.add(tok)
            pages_str = ", ".join(f"`{tok}`" for tok, _ in pages) or "—"
            candidates = extract_candidates(body)
            if not candidates:
                unverified.append(title)
                queue_rows.append((title, date, pages_str, "—", "не проверено", ""))
                continue
            for c in candidates:
                if c not in cache:
                    cache[c] = corpus.search(c)
                hits = cache[c]
                if hits:
                    stale += 1
                    where = "; ".join(
                        f"{rel}:{ln} ({kind})" for rel, ln, kind in hits[:3]
                    )
                    queue_rows.append((title, date, pages_str, c, "STALE", where))
                else:
                    ok += 1
                    queue_rows.append((title, date, pages_str, c, "OK", ""))
        else:
            if kind in ("applied", "done"):
                n_applied += 1
            else:
                n_other += 1
            applied.append(f"{title} [{kind}]")

    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    lines = []
    lines.append("# Аудит WEBChanges.md → docs/")
    lines.append("")
    lines.append(f"- Вход: `notes/WEBChanges.md` ({len(text.splitlines())} строк)")
    lines.append(f"- Корпус: `docs/**` ({len(corpus.files)} текстовых файлов)")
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
    lines.append(
        f"- Не удалось проверить (секции без извлечённых значений): {len(unverified)}"
    )
    lines.append("")
    lines.append("## Очередь: что искать на страницах")
    lines.append("")
    lines.append(
        "| Секция | Дата | Страница | Старое значение | Статус | Где найдено |"
    )
    lines.append("|---|---|---|---|---|---|")
    for sec, date, pages, cand, status, where in queue_rows:
        lines.append(
            f"| {md_escape(sec)} | {date} | {pages} | {md_escape(cand)} | {status} | {where} |"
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
        f"pages mentioned: {len(pages_mentioned)}; STALE={stale} OK={ok} unverified={len(unverified)}"
    )
    if args.fail_on_stale and stale > 0:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
