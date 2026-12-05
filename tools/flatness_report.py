#!/usr/bin/env python3
"""Advisory report for flat numeric constants in abilities and event handlers.

The scan is deliberately syntactic: it reports primitive ``static final`` numbers whose
names contain a gameplay keyword and uses the presence of common Mastery helpers as a
file-level scaling signal. It does not attempt to prove data flow or judge balance.

Usage:
    python tools/flatness_report.py
    python tools/flatness_report.py --list
    python tools/flatness_report.py --strict

The normal mode always exits 0. ``--strict`` exits 1 when at least one flat constant is
not covered by ``tools/flatness_allowlist.txt``.
"""

import argparse
import re
import sys
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCE_ROOT = ROOT / "src/main/java/com/sekwah/narutoaddon"
SCAN_DIRS = ("abilities", "events")
ALLOWLIST_PATH = ROOT / "tools/flatness_allowlist.txt"
REPORT_PATH = ROOT / "tmp/flatness_report.md"

NAME_KEYWORD_RE = re.compile(
    r"DAMAGE|RADIUS|RANGE|TICKS|DURATION|CHANCE|HEAL|HP|COUNT|SLOW|"
    r"KNOCKBACK|BONUS|FACTOR|UPKEEP|PER_TICK|DRAIN"
)
NUMERIC_DECL_RE = re.compile(
    r"\bstatic\s+final\s+(?:byte|short|int|long|float|double)\s+"
    r"(?P<declarators>[^;{}]+);",
    re.DOTALL,
)
DECLARATOR_RE = re.compile(
    r"^\s*(?P<name>[A-Za-z_$][A-Za-z0-9_$]*)\s*=\s*(?P<value>.+?)\s*$",
    re.DOTALL,
)
MASTERY_FILE_RE = re.compile(
    r"Mastery\.(?:scaledBonus|scaledTicks|scaledInt|scaled|durationFactor)\b"
    r"|\bmasteryLevel\s*\("
)
ALLOWED_REASONS = {
    "identity",
    "QoL",
    "stamina",
    "HP-mode",
    "kills-progression",
    "anti-cheat",
    "regen",
    "config",
    "entity",
    "no-mastery-design",
}


@dataclass(frozen=True)
class Constant:
    path: str
    line: int
    name: str
    value: str
    scalable: bool


def mask_java_non_code(text):
    """Mask comments, strings and character literals while preserving offsets/newlines."""
    chars = list(text)
    index = 0
    state = "code"
    while index < len(chars):
        char = chars[index]
        following = chars[index + 1] if index + 1 < len(chars) else ""
        if state == "code":
            if char == "/" and following == "/":
                chars[index] = chars[index + 1] = " "
                index += 2
                state = "line_comment"
                continue
            if char == "/" and following == "*":
                chars[index] = chars[index + 1] = " "
                index += 2
                state = "block_comment"
                continue
            if char == '"':
                chars[index] = " "
                state = "string"
                index += 1
                continue
            if char == "'":
                chars[index] = " "
                state = "character"
                index += 1
                continue
            index += 1
            continue

        if char == "\n":
            index += 1
            if state == "line_comment":
                state = "code"
            continue
        chars[index] = " "
        if state == "block_comment" and char == "*" and following == "/":
            chars[index + 1] = " "
            index += 2
            state = "code"
            continue
        if state in ("string", "character") and char == "\\":
            index += 2
            continue
        if (state == "string" and char == '"') or (
            state == "character" and char == "'"
        ):
            state = "code"
        index += 1
    return "".join(chars)


def split_declarators(body):
    """Split a Java declaration body on commas outside nested expressions."""
    parts = []
    start = 0
    depth = 0
    for index, char in enumerate(body):
        if char in "([{":
            depth += 1
        elif char in ")]}":
            depth = max(0, depth - 1)
        elif char == "," and depth == 0:
            parts.append(body[start:index])
            start = index + 1
    parts.append(body[start:])
    return parts


def constant_near_mastery(code, name):
    """Catch a value passed close to a Mastery helper in files without a file-level hit."""
    lines = code.splitlines()
    for index, line in enumerate(lines):
        if "Mastery." not in line:
            continue
        context = "\n".join(lines[max(0, index - 1) : index + 2])
        if re.search(r"\b" + re.escape(name) + r"\b", context):
            return True
    return False


def scan_file(path):
    relative = path.relative_to(ROOT).as_posix()
    try:
        source = path.read_text(encoding="utf-8")
    except (OSError, UnicodeError) as exc:
        print(f"WARN: cannot read {relative}: {exc}", file=sys.stderr)
        return []

    code = mask_java_non_code(source)
    file_scales = MASTERY_FILE_RE.search(code) is not None
    constants = []
    for declaration in NUMERIC_DECL_RE.finditer(code):
        body = declaration.group("declarators")
        body_offset = declaration.start("declarators")
        consumed = 0
        for part in split_declarators(body):
            match = DECLARATOR_RE.match(part)
            if match is not None:
                name = match.group("name")
                if NAME_KEYWORD_RE.search(name):
                    offset = body_offset + consumed + match.start("value")
                    line = code.count("\n", 0, offset) + 1
                    value = " ".join(match.group("value").split())
                    scalable = file_scales or constant_near_mastery(code, name)
                    constants.append(Constant(relative, line, name, value, scalable))
            consumed += len(part) + 1
    return constants


def normalize_allow_path(raw_path):
    normalized = raw_path.strip().replace("\\", "/")
    while normalized.startswith("./"):
        normalized = normalized[2:]
    return normalized


def load_allowlist():
    entries = {}
    try:
        lines = ALLOWLIST_PATH.read_text(encoding="utf-8").splitlines()
    except OSError as exc:
        print(f"WARN: cannot read {ALLOWLIST_PATH.name}: {exc}", file=sys.stderr)
        return entries

    for line_number, raw_line in enumerate(lines, 1):
        content = raw_line.split("#", 1)[0].strip()
        if not content:
            continue
        if "::" not in content:
            print(
                f"WARN: {ALLOWLIST_PATH.name}:{line_number}: expected path::CONSTANT",
                file=sys.stderr,
            )
            continue
        raw_path, name = (part.strip() for part in content.split("::", 1))
        reason = raw_line.split("#", 1)[1].strip() if "#" in raw_line else ""
        key = (normalize_allow_path(raw_path), name)
        if reason not in ALLOWED_REASONS:
            print(
                f"WARN: {ALLOWLIST_PATH.name}:{line_number}: invalid reason {reason!r}",
                file=sys.stderr,
            )
            continue
        if key in entries:
            print(
                f"WARN: {ALLOWLIST_PATH.name}:{line_number}: duplicate {key[0]}::{key[1]}",
                file=sys.stderr,
            )
            continue
        entries[key] = reason
    return entries


def markdown_cell(value):
    return value.replace("|", "\\|").replace("\n", " ")


def markdown_table(constants, allowlist, include_reason=False):
    if include_reason:
        lines = [
            "| Файл | Строка | Константа | Значение | Причина |",
            "| --- | ---: | --- | --- | --- |",
        ]
    else:
        lines = [
            "| Файл | Строка | Константа | Значение |",
            "| --- | ---: | --- | --- |",
        ]
    for constant in constants:
        cells = [
            markdown_cell(constant.path),
            str(constant.line),
            markdown_cell(constant.name),
            markdown_cell(constant.value),
        ]
        if include_reason:
            cells.append(allowlist[(constant.path, constant.name)])
        lines.append("| " + " | ".join(cells) + " |")
    if len(lines) == 2:
        lines.append("| — | — | — | — |" + (" — |" if include_reason else ""))
    return lines


def write_report(constants, allowlist):
    flat = [constant for constant in constants if not constant.scalable]
    outside = [
        constant for constant in flat if (constant.path, constant.name) not in allowlist
    ]
    allowed = [
        constant for constant in flat if (constant.path, constant.name) in allowlist
    ]
    scalable = [constant for constant in constants if constant.scalable]

    lines = [
        "# Flatness report",
        "",
        "Advisory syntactic scan; mastery detection is heuristic, not a data-flow proof.",
        "",
        f"- Constants found: {len(constants)}",
        f"- Flat: {len(flat)}",
        f"- Scalable: {len(scalable)}",
        f"- Flat outside allow-list: {len(outside)}",
        "",
        "## Плоские вне allow-list",
        "",
    ]
    lines += markdown_table(outside, allowlist)
    lines += ["", "## Плоские в allow-list", ""]
    lines += markdown_table(allowed, allowlist, include_reason=True)
    lines += ["", "## Масштабируемые", ""]
    lines += markdown_table(scalable, allowlist)
    lines.append("")

    try:
        REPORT_PATH.parent.mkdir(parents=True, exist_ok=True)
        REPORT_PATH.write_text("\n".join(lines), encoding="utf-8")
    except OSError as exc:
        print(
            f"WARN: cannot write {REPORT_PATH.relative_to(ROOT)}: {exc}",
            file=sys.stderr,
        )
    return flat, outside


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--list",
        action="store_true",
        dest="list_only",
        help="print flat constants with their allow-list reasons",
    )
    parser.add_argument(
        "--strict",
        action="store_true",
        help="exit 1 when a flat constant is outside the allow-list",
    )
    args = parser.parse_args()

    constants = []
    for directory in SCAN_DIRS:
        constants.extend(
            sorted(
                (SOURCE_ROOT / directory).rglob("*.java"),
                key=lambda path: path.as_posix(),
            )
        )
    scanned = []
    for path in constants:
        scanned.extend(scan_file(path))
    scanned.sort(key=lambda constant: (constant.path, constant.line, constant.name))

    allowlist = load_allowlist()
    flat, outside = write_report(scanned, allowlist)

    if args.list_only:
        for constant in flat:
            reason = allowlist.get((constant.path, constant.name))
            suffix = f"  # allow-list: {reason}" if reason else ""
            print(
                f"{constant.path}:{constant.line}: {constant.name} = {constant.value}{suffix}"
            )
    else:
        scalable_count = len(scanned) - len(flat)
        print(f"Constants found: {len(scanned)}")
        print(f"Flat: {len(flat)}")
        print(f"Scalable: {scalable_count}")
    print(f"Flat outside allow-list: {len(outside)}")
    if not args.list_only:
        print(f"Report: {REPORT_PATH.relative_to(ROOT).as_posix()}")
    return 1 if args.strict and outside else 0


if __name__ == "__main__":
    raise SystemExit(main())
