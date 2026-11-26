#!/usr/bin/env python3
"""Cross-check registries against models, textures, lang, data and JSON validity.

Read-only. Prints ERROR/WARN and exits 1 on hard errors. Report: tmp/asset_registry_check.md
"""

import argparse
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SRC = ROOT / "src/main/java/com/sekwah/narutoaddon"
RES = ROOT / "src/main/resources"
ITEMS_JAVA = SRC / "item/NarutoItems.java"
TABS_JAVA = SRC / "item/NarutoCreativeTabs.java"
DAMAGE_JAVA = SRC / "damagetypes/NarutoDamageTypes.java"
LANG = RES / "assets/narutoaddon/lang"
OUT = ROOT / "tmp/asset_registry_check.md"

REGISTER_RE = re.compile(
    r"public\s+static\s+final\s+RegistryObject<[^>]+>\s+(\w+)\s*=\s*ITEMS\.register\(\s*\"([a-z0-9_]+)\""
)
ALIAS_RE = re.compile(
    r"public\s+static\s+final\s+RegistryObject<Item>\s+(\w+)\s*=\s*com\.sekwah\.narutomod\.item\.NarutoItems\.(\w+)"
)
DAMAGE_RE = re.compile(r"\bcreate\(\s*\"([a-z0-9_]+)\"\s*\)")
LAYER0_RE = re.compile(r'"layer0"\s*:\s*"([^"]+)"')

errors = []
warnings = []


def read(path):
    return path.read_text(encoding="utf-8", errors="replace") if path.exists() else ""


def read_json(path):
    """Some resource JSON files were saved with a UTF-8 BOM by editors."""
    return json.loads(path.read_text(encoding="utf-8-sig"))


def no_duplicates(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            warnings.append(f"duplicate JSON key {key}")
        result[key] = value
    return result


def lang_value(data, key):
    return data.get(key)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.parse_args()

    en_path, ru_path = LANG / "en_us.json", LANG / "ru_ru.json"
    en = read_json(en_path) if en_path.exists() else {}
    ru = read_json(ru_path) if ru_path.exists() else {}
    if not en or not ru:
        errors.append("missing or empty lang files")

    tabs = read(TABS_JAVA)
    items_text = read(ITEMS_JAVA)
    registered = REGISTER_RE.findall(items_text)
    aliases = ALIAS_RE.findall(items_text)
    if not registered and not aliases:
        errors.append("no item registrations parsed from NarutoItems.java")

    for field, path in registered:
        model = RES / f"assets/narutoaddon/models/item/{path}.json"
        if not model.exists():
            errors.append(f"item {path}: missing {model.relative_to(ROOT)}")
            continue
        model_data = read_json(model)
        match = LAYER0_RE.search(read(model))
        if not match:
            warnings.append(f"item {path}: no layer0 in model")
        else:
            texture_id = match.group(1)
            namespace, _, texture_path = texture_id.partition(":")
            if namespace == "narutoaddon":
                texture_file = RES / f"assets/narutoaddon/textures/{texture_path}.png"
                if not texture_file.exists():
                    errors.append(f"item {path}: texture {texture_id} not found")
            # Vanilla/base-mod textures (minecraft:, narutomod:) live in their jars, not here.
        if f"acceptOwn(event, NarutoItems.{field}.get())" not in tabs:
            # Some items are intentionally trade/loot-only (stat scrolls), so this is a warning.
            warnings.append(f"item {path}: not in NarutoCreativeTabs ({field})")
        for key in (f"item.narutoaddon.{path}",):
            if key not in en:
                errors.append(f"item {path}: missing {key} in en_us")
            if key not in ru:
                errors.append(f"item {path}: missing {key} in ru_ru")
    for field, base in aliases:
        warnings.append(f"aliased base item {field} -> {base} (no own model expected)")

    damage_text = read(DAMAGE_JAVA)
    damage_keys = sorted(set(DAMAGE_RE.findall(damage_text)))
    if damage_text and not damage_keys:
        warnings.append("no damage keys parsed from NarutoDamageTypes.java")
    for key in damage_keys:
        data_file = RES / f"data/narutoaddon/damage_type/{key}.json"
        if not data_file.exists():
            errors.append(f"damage type {key}: missing {data_file.relative_to(ROOT)}")
        for suffix in ("", ".player"):
            lang_key = f"death.attack.narutomod.{key}{suffix}"
            if lang_key not in en:
                errors.append(f"damage type {key}: missing {lang_key} in en_us")
            if lang_key not in ru:
                errors.append(f"damage type {key}: missing {lang_key} in ru_ru")

    checked = 0
    for path in sorted(RES.rglob("*.json")):
        checked += 1
        try:
            json.loads(
                path.read_text(encoding="utf-8-sig"), object_pairs_hook=no_duplicates
            )
        except (ValueError, UnicodeDecodeError) as exc:
            errors.append(f"invalid JSON {path.relative_to(ROOT)}: {exc}")

    lines = [
        "# Asset / registry check",
        "",
        f"- Items: {len(registered)} own + {len(aliases)} aliases, damage types: {len(damage_keys)}, JSON files: {checked}",
        f"- Errors: **{len(errors)}**, warnings: **{len(warnings)}**",
        "",
        "## Errors",
        "",
    ]
    lines += [f"- {m}" for m in errors[:80]] or ["- none"]
    if len(errors) > 80:
        lines.append(f"- ... and {len(errors) - 80} more")
    lines += ["", "## Warnings", ""]
    lines += [f"- {m}" for m in warnings[:40]] or ["- none"]
    if len(warnings) > 40:
        lines.append(f"- ... and {len(warnings) - 40} more")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for m in errors[:20]:
        print(f"ERROR: {m}")
    if len(errors) > 20:
        print(f"ERROR: ... and {len(errors) - 20} more")
    for m in warnings[:10]:
        print(f"WARN: {m}")
    if len(warnings) > 10:
        print(f"WARN: ... and {len(warnings) - 10} more")
    print(
        f"wrote {OUT.relative_to(ROOT)}: {len(errors)} errors, {len(warnings)} warnings"
    )
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
