"""List mod items and where they are already used in loot, so we can wire unused ones in."""

import io
import json
import os
import re

ADDON_ITEMS = r"src\main\java\com\sekwah\narutoaddon\item\NarutoItems.java"
BASE_ITEMS = os.environ.get(
    "NARUTO_BASE_ITEMS",
    r"E:\DefaultDF\Programming\Qwen\Projects\_naruto_sources\base_sources_narutomod-1.8.1\com\sekwah\narutomod\item\NarutoItems.java",
)
LOOT_DIRS = [
    r"src\main\resources\data\narutoaddon\loot_tables",
    r"src\main\resources\data\narutoaddon\loot_modifiers",
    r"src\main\resources\data\forge\loot_modifiers",
]


def registered(path, namespace):
    if not os.path.exists(path):
        return set()
    with io.open(path, encoding="utf-8") as handle:
        text = handle.read()
    names = set()
    for match in re.finditer(r"\.register\(\s*\"([a-z0-9_]+)\"", text):
        names.add(namespace + ":" + match.group(1))
    for match in re.finditer(r'ITEMS\.register\("([a-z0-9_]+)"', text):
        names.add(namespace + ":" + match.group(1))
    return names


def used_ids():
    used = {}
    for folder in LOOT_DIRS:
        for root, _, files in os.walk(folder):
            for name in files:
                if not name.endswith(".json"):
                    continue
                path = os.path.join(root, name)
                try:
                    with io.open(path, encoding="utf-8-sig") as handle:
                        data = json.load(handle)
                except Exception:  # noqa: BLE001
                    continue
                text = json.dumps(data)
                for item in re.findall(r'"(narutoaddon|narutomod):([a-z0-9_]+)"', text):
                    key = item[0] + ":" + item[1]
                    used.setdefault(key, set()).add(os.path.basename(path))
    return used


def main():
    addon = registered(ADDON_ITEMS, "narutoaddon")
    base = registered(BASE_ITEMS, "narutomod")
    used = used_ids()
    print(
        "addon items:", len(addon), "base items:", len(base), "used in loot:", len(used)
    )
    print()
    for label, items in (("NARUTOADDON", addon), ("NARUTOMOD", base)):
        unused = sorted(i for i in items if i not in used)
        print(f"=== {label}: {len(unused)} not in loot")
        print("  " + ", ".join(i.split(":")[1] for i in unused))
        print()
    print("=== used ids (sample by table)")
    for key in sorted(used):
        pass
    interesting = [k for k in used if k.startswith(("narutoaddon", "narutomod"))]
    print("  " + ", ".join(sorted(i.split(":")[1] for i in interesting)))


if __name__ == "__main__":
    main()
