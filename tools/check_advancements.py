#!/usr/bin/env python3
"""Static checks for the addon's advancement JSON.

Reported bug this guards against: a mastery criterion written without `ability` or
`while_mode` completes on any technique, so mode achievements ("reach 95% on the path
of the Eight Gates") fired for unrelated casts.

Checks:
* every criterion `trigger` under data/narutoaddon/advancements is a registered
  narutoaddon trigger (unknown ones make the whole advancement fail to load);
* `jutsu_cast.ability`, `mastery.ability` and `mastery.while_mode` point at
  registered ability ids (narutomod ids are base-mod abilities and are left alone);
* a `mastery` criterion inside `modes/` narrows itself with `ability` or
  `while_mode`, so a generic threshold cannot complete a mode achievement;
* every `parent` points at an advancement file that exists;
* every `addon_event` criterion inside `modes/` names an event and a value
  (the root of the tab is the only one allowed to accept any value).

Usage:
    python tools/check_advancements.py
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "src/main/resources/data/narutoaddon/advancements"
JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon"
LANG = ROOT / "src/main/resources/assets/narutoaddon/lang"

MOD_TRIGGERS = {
    "narutoaddon:jutsu_cast",
    "narutoaddon:scroll_found",
    "narutoaddon:mastery",
    "narutoaddon:ninja_awakened",
    "narutoaddon:ninja_rank",
    "narutoaddon:addon_event",
}

REGISTER_RE = re.compile(r'ABILITY\.register\(\s*"([^"]+)"')
BASE_REGISTER_RE = re.compile(r'register\(\s*"([^"]+)"')


def ability_ids() -> set[str]:
    names = set()
    for path in JAVA.rglob("*.java"):
        text = path.read_text(encoding="utf-8", errors="replace")
        names.update(REGISTER_RE.findall(text))
    return {"narutoaddon:" + name for name in names}


def json_files() -> list[Path]:
    return sorted(DATA.rglob("*.json"))


def main() -> int:
    problems: list[str] = []
    ids = ability_ids()
    files = json_files()
    known_paths = {p.relative_to(DATA).with_suffix("").as_posix() for p in files}
    # A display title or description whose key is missing from a language file is shown to the
    # player as the raw key, both in the advancement screen and in the toast.
    languages: dict[str, dict[str, str]] = {}
    for name in ("en_us.json", "ru_ru.json"):
        path = LANG / name
        if path.exists():
            languages[name] = json.loads(path.read_text(encoding="utf-8"))

    for path in files:
        rel = path.relative_to(DATA).as_posix()
        in_modes = rel.startswith("modes/")
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:
            problems.append(f"{rel}: invalid JSON: {exc}")
            continue

        display = data.get("display") or {}
        for field in ("title", "description"):
            node = display.get(field)
            if isinstance(node, dict) and "translate" in node:
                key = node["translate"]
                for language, values in languages.items():
                    if key not in values:
                        problems.append(
                            f"{rel}: display {field} key '{key}' is missing in {language}"
                        )

        parent = data.get("parent")
        if parent and parent.startswith("narutoaddon:"):
            parent_path = parent.split(":", 1)[-1]
            if parent_path not in known_paths:
                problems.append(f"{rel}: parent '{parent}' has no advancement file")

        criteria = data.get("criteria") or {}
        for name, criterion in criteria.items():
            trigger = criterion.get("trigger", "")
            conditions = criterion.get("conditions") or {}
            where = f"{rel}[{name}]"

            if trigger.startswith("narutoaddon:") and trigger not in MOD_TRIGGERS:
                problems.append(f"{where}: unknown addon trigger '{trigger}'")

            if trigger == "narutoaddon:jutsu_cast":
                ability = conditions.get("ability")
                if (
                    ability
                    and ability.startswith("narutoaddon:")
                    and ability not in ids
                ):
                    problems.append(f"{where}: unknown ability '{ability}'")

            if trigger == "narutoaddon:mastery":
                ability = conditions.get("ability")
                mode = conditions.get("while_mode")
                if (
                    ability
                    and ability.startswith("narutoaddon:")
                    and ability not in ids
                ):
                    problems.append(f"{where}: unknown ability '{ability}'")
                if in_modes and not ability and not mode:
                    problems.append(
                        f"{where}: mastery under modes/ has neither ability nor "
                        f"while_mode - any technique will complete it"
                    )
                if mode and mode != "eight_gates" and not mode.startswith("narutomod:"):
                    mode_id = mode if ":" in mode else f"narutoaddon:{mode}"
                    if mode_id not in ids:
                        problems.append(f"{where}: unknown while_mode '{mode}'")

            if trigger == "narutoaddon:addon_event":
                if "event" not in conditions:
                    problems.append(f"{where}: addon_event without 'event'")
                if in_modes and rel != "modes/root.json" and "value" not in conditions:
                    problems.append(
                        f"{where}: addon_event under modes/ has no value - it fires "
                        f"on every mode activation"
                    )

    if problems:
        print("ADVANCEMENTS: FAIL")
        for problem in problems:
            print(f"ERROR: {problem}")
        return 1

    print(f"ADVANCEMENTS: OK ({len(files)} files)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
