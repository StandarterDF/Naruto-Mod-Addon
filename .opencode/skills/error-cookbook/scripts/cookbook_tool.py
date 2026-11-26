#!/usr/bin/env python3
"""Index, search and validate the error cookbook in notes/cookbook/.

Pure stdlib, read-only except for regenerating notes/cookbook/INDEX.md on `index`.

Usage:
    python cookbook_tool.py search "No refMap loaded" [--top 5]
    python cookbook_tool.py index
    python cookbook_tool.py validate
"""

import argparse
import re
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
BOOK = ROOT / "notes/cookbook"
INDEX = BOOK / "INDEX.md"
SECTIONS = (
    "## Инвариант",
    "## Симптом → Причина → Рецепт",
    "## Общие правила профилактики",
)
REQUIRED = ("domain", "title", "tags", "signatures", "updated")


def chapters():
    return sorted(p for p in BOOK.glob("*.md") if p.name != "INDEX.md")


def parse(path):
    text = path.read_text(encoding="utf-8", errors="replace")
    match = re.match(r"\A---\s*\n(.*?)\n---\s*\n?(.*)\Z", text, re.S)
    if not match:
        return None, text, ["missing frontmatter"]
    head, body = match.group(1), match.group(2)
    meta = {}
    lines = head.splitlines()
    index = 0
    while index < len(lines):
        line = lines[index]
        if ":" not in line:
            index += 1
            continue
        key, value = line.split(":", 1)
        key, value = key.strip(), value.strip()
        index += 1
        if not value:
            items = []
            while index < len(lines) and lines[index].strip().startswith("- "):
                items.append(lines[index].strip()[2:].strip())
                index += 1
            value = " ".join(items)
        meta[key] = value
    problems = []
    for field in REQUIRED:
        if field not in meta or not meta[field]:
            problems.append(f"missing frontmatter field: {field}")
    if meta.get("domain") and meta["domain"] != path.stem:
        problems.append(f"domain {meta['domain']} does not match file name {path.stem}")
    for section in SECTIONS:
        if section not in body:
            problems.append(f"missing section: {section}")
    return meta, body, problems


def search(args):
    query = args.query.lower()
    found = []
    for path in chapters():
        meta, body, problems = parse(path)
        if meta is None:
            continue
        signatures = [
            s.strip().strip('"')
            for s in re.findall(r'"([^"]+)"', meta.get("signatures", ""))
        ]
        tags = [
            t.strip().strip('"') for t in re.findall(r'"([^"]+)"', meta.get("tags", ""))
        ]
        score = 0.0
        score += 5.0 * sum(1 for s in signatures if query in s.lower())
        score += 2.0 * sum(1 for t in tags if query in t.lower())
        score += 3.0 * sum(1 for line in body.splitlines() if query in line.lower())
        if path.stem in query or meta.get("title", "").lower() in query:
            score += 3.0
        if score <= 0:
            continue
        rows = [
            line.strip()
            for line in body.splitlines()
            if line.strip().startswith("|")
            and query in line.lower()
            and "---" not in line
            and "Симптом" not in line
        ][:3]
        found.append(
            (score, meta.get("domain", path.stem), meta.get("title", ""), rows)
        )
    found.sort(key=lambda item: -item[0])
    if not found:
        print("no matches. existing domains:")
        for path in chapters():
            meta, _, _ = parse(path)
            if meta:
                print(f"- {meta.get('domain', path.stem)} — {meta.get('title', '')}")
        return 0
    for score, domain, title, rows in found[: args.top]:
        print(f"[{score:.1f}] {domain} — {title}")
        for row in rows:
            print(f"    {row}")
    return 0


def index(args):
    BOOK.mkdir(parents=True, exist_ok=True)
    lines = [
        "# Error cookbook — index",
        "",
        "Сгенерировано `cookbook_tool.py index`. Не править руками.",
        "",
        "| Домен | Теги | Заголовок | Сигнатур | Обновлён |",
        "| --- | --- | --- | ---: | --- |",
    ]
    for path in chapters():
        meta, _, _ = parse(path)
        if not meta:
            continue
        signatures = re.findall(r'"([^"]+)"', meta.get("signatures", ""))
        tags = ", ".join(
            t.strip().strip('"') for t in re.findall(r'"([^"]+)"', meta.get("tags", ""))
        )
        lines.append(
            f"| {meta.get('domain', path.stem)} | {tags} | {meta.get('title', '')} | "
            f"{len(signatures)} | {meta.get('updated', '')} |"
        )
    INDEX.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"wrote {INDEX.relative_to(ROOT)}: {len(chapters())} chapters")
    return 0


def validate(args):
    errors = []
    warnings = []
    files = chapters()
    if len(files) > 12:
        warnings.append(
            f"{len(files)} chapters - consider merging instead of splitting further"
        )
    for path in files:
        meta, body, problems = parse(path)
        errors += [f"{path.name}: {p}" for p in problems]
        if len(body.splitlines()) > 180:
            warnings.append(
                f"{path.name}: more than 180 lines - generalize and merge similar rows"
            )
        if (
            meta
            and meta.get("updated")
            and not re.fullmatch(r"\d{4}-\d{2}-\d{2}", meta["updated"])
        ):
            warnings.append(f"{path.name}: updated is not YYYY-MM-DD")
    for message in errors:
        print(f"ERROR: {message}")
    for message in warnings:
        print(f"WARN: {message}")
    print(
        f"validate: {len(files)} chapters, {len(errors)} errors, {len(warnings)} warnings"
    )
    return 1 if errors else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    p_search = sub.add_parser("search")
    p_search.add_argument("query")
    p_search.add_argument("--top", type=int, default=5)
    sub.add_parser("index")
    sub.add_parser("validate")
    args = parser.parse_args()
    return {"search": search, "index": index, "validate": validate}[args.command](args)


if __name__ == "__main__":
    raise SystemExit(main())
