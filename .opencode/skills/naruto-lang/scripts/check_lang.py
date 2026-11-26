#!/usr/bin/env python3
"""Check the addon's language files and look for hardcoded player strings.

Read-only. Writes tmp/lang_report.md with: missing keys in each file, abilities
and skills without descriptions, suspicious untranslated values, and a list of
Java literals that look like player messages (for manual review).

Usage:
    python check_lang.py
"""

import argparse
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
LANG = ROOT / "src/main/resources/assets/narutoaddon/lang"
JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon"
OUT = ROOT / "tmp/lang_report.md"

LITERAL_RE = re.compile(r'Component\.literal\(\s*"([^"]{4,})"')
MESSAGE_RE = re.compile(
    r"(?:displayClientMessage|sendSystemMessage)\s*\(\s*Component\.literal\("
)
HUMAN_WORD = re.compile(r"\s")
# Minecraft's TranslatableContents understands %s, %N$s and %% only. Any other bare percent
# (notably "95% mastery") makes the whole component fall back to the raw template, leaving a
# literal %s on screen. Only strings that also carry a placeholder are broken for the player;
# the rest are fragile and reported as a warning.
FORMAT_RE = re.compile(r"%(?:(\d+)\$)?([A-Za-z%]|$)")
PLACEHOLDER_RE = re.compile(r"%(?:\d+\$)?s")


def invalid_percent_sequences(value):
    """True when the string contains a % that TranslatableContents cannot parse."""
    last = 0
    for match in FORMAT_RE.finditer(value):
        if "%" in value[last : match.start()]:
            return True
        if match.group(2) not in ("s", "%"):
            return True
        last = match.end()
    return "%" in value[last:]


def load(name):
    path = LANG / name
    if not path.exists():
        return {}
    return json.loads(path.read_text(encoding="utf-8"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--no-java", action="store_true", help="skip the Java literal heuristic"
    )
    args = parser.parse_args()

    en, ru = load("en_us.json"), load("ru_ru.json")
    lines = [
        "# Language report",
        "",
        f"- en_us keys: **{len(en)}**, ru_ru keys: **{len(ru)}**",
        "",
    ]

    missing_ru = sorted(set(en) - set(ru))
    missing_en = sorted(set(ru) - set(en))
    lines += ["## Key parity", ""]
    lines += [f"- Missing in ru_ru: `{key}`" for key in missing_ru] or [
        "- Missing in ru_ru: none"
    ]
    lines += [f"- Missing in en_us: `{key}`" for key in missing_en] or [
        "- Missing in en_us: none"
    ]

    lines += ["", "## Invalid % formatting", ""]
    format_broken = []
    format_fragile = []
    for name, data in (("en_us", en), ("ru_ru", ru)):
        for key, value in data.items():
            if isinstance(value, str) and invalid_percent_sequences(value):
                target = (
                    format_broken if PLACEHOLDER_RE.search(value) else format_fragile
                )
                target.append((name, key, value))
    lines += [
        f"- With a placeholder (shown literally to the player): `{name}:{key}`"
        for name, key, _ in format_broken
    ] or ["- With a placeholder: none"]
    lines += [
        f"- Without a placeholder (fragile, falls back to raw text): `{name}:{key}`"
        for name, key, _ in format_fragile
    ] or ["- Without a placeholder: none"]

    lines += ["", "## Missing ability / skill descriptions", ""]
    registry = (
        ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/NarutoAbilities.java"
    )
    registered = (
        set(
            re.findall(
                r'ABILITY\.register\(\s*"([a-z0-9_]+)"',
                registry.read_text(encoding="utf-8", errors="replace"),
            )
        )
        if registry.exists()
        else set()
    )
    no_desc = []
    for path in sorted(registered):
        for suffix in ("", ".desc"):
            key = f"narutoaddon:{path}{suffix}"
            if key not in en:
                no_desc.append(f"{key} (EN)")
            if key not in ru:
                no_desc.append(f"{key} (RU)")
    for key in sorted(
        k for k in en if k.startswith("naruto.skill.") and k.endswith(".name")
    ):
        desc = key[:-5] + ".desc"
        if desc not in en:
            no_desc.append(f"{desc} (EN)")
        if desc not in ru:
            no_desc.append(f"{desc} (RU)")

    # Enchantment Descriptions looks up enchantment.<namespace>.<path>.desc; without it the raw
    # key is printed in the tooltip (seen with senin_regen).
    enchantments = (
        ROOT
        / "src/main/java/com/sekwah/narutoaddon/enchantment/NarutoEnchantments.java"
    )
    if enchantments.exists():
        for path in re.findall(
            r'ENCHANTMENTS\.register\(\s*"([a-z0-9_]+)"',
            enchantments.read_text(encoding="utf-8", errors="replace"),
        ):
            for suffix in ("", ".desc"):
                key = f"enchantment.narutoaddon.{path}{suffix}"
                if key not in en:
                    no_desc.append(f"{key} (EN)")
                if key not in ru:
                    no_desc.append(f"{key} (RU)")
    lines += [f"- `{key}`" for key in no_desc] or ["- none"]

    items_without_detail = [
        key
        for key in sorted(en)
        if re.fullmatch(r"item\.(?:narutoaddon|narutomod)\.[a-z0-9_]+", key)
        and not any(other.startswith(key + ".") for other in en)
    ]
    lines += [
        "",
        f"## Items name-only (informational: {len(items_without_detail)})",
        "",
    ]

    lines += ["", "## Possibly untranslated (identical EN/RU)", ""]
    same = [(k, v) for k, v in en.items() if ru.get(k) == v and len(v) > 12]
    for key, value in sorted(same)[:80]:
        lines.append(f"- `{key}`: {value}")
    if len(same) > 80:
        lines.append(f"- ... and {len(same) - 80} more")

    if not args.no_java:
        lines += ["", "## Java literals (manual review)", ""]
        found = []
        for path in sorted(JAVA.rglob("*.java")):
            for number, line in enumerate(
                path.read_text(encoding="utf-8", errors="replace").splitlines(), 1
            ):
                match = LITERAL_RE.search(line)
                if match and (
                    HUMAN_WORD.search(match.group(1)) or MESSAGE_RE.search(line)
                ):
                    found.append(
                        f"- `{path.relative_to(ROOT).as_posix()}:{number}`: {match.group(1)[:100]}"
                    )
        lines += found[:120] or ["- none"]
        if len(found) > 120:
            lines.append(f"- ... and {len(found) - 120} more")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    hard = []
    if not (LANG / "en_us.json").exists() or not (LANG / "ru_ru.json").exists():
        hard.append("missing en_us.json or ru_ru.json")
    hard += [f"missing in ru_ru: {k}" for k in missing_ru]
    hard += [f"missing in en_us: {k}" for k in missing_en]
    hard += [f"missing ability/skill description: {k}" for k in no_desc]
    hard += [
        f"unescaped % in a formatted string ({name}:{key}): {value}"
        for name, key, value in format_broken
    ]
    for item in hard:
        print(f"ERROR: {item}")
    for key, value in same[:10]:
        print(f"WARN: identical EN/RU: {key}")
    if len(same) > 10:
        print(f"WARN: ... and {len(same) - 10} more identical values")
    if format_fragile:
        print(
            f"WARN: {len(format_fragile)} translation strings contain an unescaped % "
            f"(no placeholder, currently falls back to raw text); see {OUT.relative_to(ROOT)}"
        )
    if not args.no_java and found:
        print(
            f"WARN: {len(found)} hardcoded-string candidates (see {OUT.relative_to(ROOT)})"
        )
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(missing_ru)} missing RU, "
        f"{len(missing_en)} missing EN, {len(set(no_desc))} missing descriptions"
    )
    return 1 if hard else 0


if __name__ == "__main__":
    raise SystemExit(main())
