#!/usr/bin/env python3
"""Check that every formatted language string is called with the arguments it asks for.

Minecraft's ``TranslatableContents`` understands ``%s``, ``%N$s`` and ``%%`` only. When a
translation holds a placeholder but the call site passes no argument, the whole component falls
back to the raw template, so the player reads a literal ``%s`` instead of the text (seen with
``jutsu.fail.flesh_rupture.notarget``). A bare ``%`` such as ``95%`` breaks the same way, and when
the string also carries a placeholder the real text is lost.

The check reads the two real sources, not a copy: ``lang/en_us.json`` and ``lang/ru_ru.json`` for
the templates, and every ``Component.translatable(...)`` call in the addon's Java for the argument
count. Only literal keys are checked; a key built from a variable cannot be resolved statically and
is left to the in-game review.

Usage:
    python tools/check_lang_args.py
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon"
LANG = ROOT / "src/main/resources/assets/narutoaddon/lang"

CALL_RE = re.compile(r"Component\.translatable(WithFallback)?\s*\(")
PLACEHOLDER_RE = re.compile(r"%(?:(\d+)\$)?s")
FORMAT_TOKEN_RE = re.compile(r"%(?:(\d+)\$)?([A-Za-z%])")


def load(name: str) -> dict[str, str]:
    path = LANG / name
    if not path.exists():
        return {}
    return json.loads(path.read_text(encoding="utf-8"))


def literals(text: str) -> dict[str, str]:
    """What each template asks for: required argument count and whether a bare % is present."""
    required = 0
    sequential = 0
    for match in PLACEHOLDER_RE.finditer(text):
        if match.group(1) is not None:
            required = max(required, int(match.group(1)))
        else:
            sequential += 1
    required = max(required, sequential)
    bare_percent = False
    for match in FORMAT_TOKEN_RE.finditer(text):
        if match.group(2) not in ("s", "%"):
            bare_percent = True
    # A % that is not part of any token at all (for example "95% mastery").
    stripped = FORMAT_TOKEN_RE.sub("", text)
    if "%" in stripped:
        bare_percent = True
    return {"args": required, "bare_percent": bare_percent}


def java_string(source: str, start: int) -> tuple[str | None, int]:
    """Reads a Java string literal beginning at ``start`` (which must be a quote)."""
    if start >= len(source) or source[start] != '"':
        return None, start
    out = []
    i = start + 1
    while i < len(source):
        ch = source[i]
        if ch == "\\" and i + 1 < len(source):
            out.append(source[i + 1])
            i += 2
            continue
        if ch == '"':
            return "".join(out), i + 1
        out.append(ch)
        i += 1
    return None, start


def split_arguments(source: str, open_paren: int) -> list[str] | None:
    """Splits the arguments of a call, respecting nested brackets, braces and strings."""
    args: list[str] = []
    current = []
    depth = 0
    i = open_paren + 1
    while i < len(source):
        ch = source[i]
        if ch == '"':
            end = i + 1
            while end < len(source):
                if source[end] == "\\":
                    end += 2
                    continue
                if source[end] == '"':
                    end += 1
                    break
                end += 1
            current.append(source[i:end])
            i = end
            continue
        if ch in "([{":
            depth += 1
        elif ch in ")]}":
            if depth == 0 and ch == ")":
                args.append("".join(current).strip())
                return args
            depth -= 1
        elif ch == "," and depth == 0:
            args.append("".join(current).strip())
            current = []
            i += 1
            continue
        current.append(ch)
        i += 1
    return None


def main() -> int:
    en = load("en_us.json")
    ru = load("ru_ru.json")
    problems: list[str] = []
    warnings: list[str] = []

    # The templates themselves must be parseable in both languages.
    for name, data in (("en_us", en), ("ru_ru", ru)):
        for key, value in data.items():
            if not isinstance(value, str):
                continue
            info = literals(value)
            if info["bare_percent"]:
                level = "placeholder" if info["args"] > 0 else "no placeholder"
                message = f"{name}:{key} has an unescaped % ({level}): {value}"
                if info["args"] > 0:
                    problems.append(message)
                else:
                    warnings.append(message)

    for path in sorted(JAVA.rglob("*.java")):
        source = path.read_text(encoding="utf-8", errors="replace")
        for call in CALL_RE.finditer(source):
            args = split_arguments(source, call.end() - 1)
            if not args or not args[0].startswith('"'):
                continue
            key, end = java_string(args[0], 0)
            # A key built by concatenation ("naruto.boss." + id) cannot be resolved statically.
            if key is None or args[0][end:].strip():
                continue
            values = []
            for lang_name, data in (("en_us", en), ("ru_ru", ru)):
                if key in data:
                    values.append((lang_name, data[key]))
            if not values:
                continue
            supplied = len(args) - 1
            if call.group(1):  # translatableWithFallback(key, fallback, args...)
                supplied = max(0, supplied - 1)
            # A varargs array cannot be counted; do not guess.
            if supplied == 1 and args[1].lstrip().startswith("new "):
                continue
            need = max(literals(value)["args"] for _, value in values)
            line = source.count("\n", 0, call.start()) + 1
            where = f"{path.relative_to(ROOT).as_posix()}:{line}"
            if supplied < need:
                problems.append(
                    f"{where} {key} needs {need} argument(s) but the call passes "
                    f"{supplied} - the player will read a literal %s"
                )
            elif supplied > need:
                warnings.append(
                    f"{where} {key} takes {need} argument(s) but the call passes {supplied}"
                )

    for warning in warnings:
        print(f"WARN: {warning}")
    for problem in problems:
        print(f"ERROR: {problem}")
    if problems:
        print(f"FAILED: {len(problems)} language argument problem(s)")
        return 1
    print(
        f"PASS: language placeholders match their call sites ({len(warnings)} warning(s))"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
