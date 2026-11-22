"""Validate the new site JSONs: biome tags, loot item ids, structure_set placement."""

import io
import json
import os
import re
import zipfile

CLIENT_JAR = os.path.expanduser(
    r"~\.gradle\caches\forge_gradle\minecraft_repo\versions\1.20.1\client.jar"
)
DATA = r"src\main\resources\data\narutoaddon"
SITES = [
    "inari_shrine",
    "swordsmith_forge",
    "anbu_camp",
    "ramen_stand",
    "naka_shrine",
    "samurai_dojo",
]


def vanilla_biomes():
    with zipfile.ZipFile(CLIENT_JAR) as jar:
        ids = set()
        for name in jar.namelist():
            match = re.match(r"data/minecraft/worldgen/biome/(.+)\.json$", name)
            if match:
                ids.add("minecraft:" + match.group(1))
        tags = set()
        for name in jar.namelist():
            match = re.match(r"data/minecraft/tags/worldgen/biome/(.+)\.json$", name)
            if match:
                tags.add("#minecraft:" + match.group(1))
        return ids, tags


def vanilla_items():
    with zipfile.ZipFile(CLIENT_JAR) as jar:
        ids = set()
        for name in jar.namelist():
            match = re.match(r"assets/minecraft/models/item/(.+)\.json$", name)
            if match:
                ids.add("minecraft:" + match.group(1))
        return ids


def mod_items():
    ids = set()
    # addon: read the literal names registered in NarutoItems
    with io.open(
        r"src\main\java\com\sekwah\narutoaddon\item\NarutoItems.java", encoding="utf-8"
    ) as handle:
        text = handle.read()
    for name in re.findall(r'"([a-z0-9_]+)"', text):
        ids.add("narutoaddon:" + name)
    # base mod: registered names from its sources
    base = os.environ.get(
        "NARUTO_BASE_ITEMS",
        r"E:\DefaultDF\Programming\Qwen\Projects\_naruto_sources\base_sources_narutomod-1.8.1\com\sekwah\narutomod\item\NarutoItems.java",
    )
    if os.path.exists(base):
        with io.open(base, encoding="utf-8") as handle:
            text = handle.read()
        for name in re.findall(r'register(?:Item|BlockItem)?\w*\("([a-z0-9_]+)"', text):
            ids.add("narutomod:" + name)
        for name in re.findall(r'Item\.Builder[^;]*?\("([a-z0-9_]+)"', text):
            ids.add("narutomod:" + name)
    return ids


def item_ids_in(table):
    found = []
    for pool in table.get("pools", []):
        for entry in pool.get("entries", []):
            name = entry.get("name")
            if name:
                found.append(name)
    return found


def main():
    biomes, biome_tags = vanilla_biomes()
    vanilla = vanilla_items()
    mods = mod_items()
    problems = []

    for site in SITES:
        tag_path = os.path.join(
            DATA, "tags", "worldgen", "biome", "has_structure", site + ".json"
        )
        with io.open(tag_path, encoding="utf-8-sig") as handle:
            tag = json.load(handle)
        for value in tag.get("values", []):
            if value.startswith("#"):
                if value not in biome_tags:
                    problems.append(f"{site}: unknown biome tag {value}")
            elif value not in biomes:
                problems.append(f"{site}: unknown biome {value}")

        struct_path = os.path.join(DATA, "worldgen", "structure", site + ".json")
        with io.open(struct_path, encoding="utf-8-sig") as handle:
            structure = json.load(handle)
        for key in ("type", "biomes", "step", "spawn_overrides", "terrain_adaptation"):
            if key not in structure:
                problems.append(f"{site}: structure json missing {key}")
        if structure.get("type") != f"narutoaddon:{site}":
            problems.append(f"{site}: structure type is {structure.get('type')}")
        if structure.get("terrain_adaptation") != "none":
            problems.append(
                f"{site}: terrain_adaptation is {structure.get('terrain_adaptation')}"
            )

        set_path = os.path.join(DATA, "worldgen", "structure_set", site + ".json")
        with io.open(set_path, encoding="utf-8-sig") as handle:
            placement = json.load(handle)
        place = placement.get("placement", {})
        spacing = place.get("spacing")
        separation = place.get("separation")
        if not isinstance(spacing, int) or not isinstance(separation, int):
            problems.append(f"{site}: spacing/separation must be ints")
        elif separation >= spacing:
            problems.append(f"{site}: separation {separation} >= spacing {spacing}")

        loot_path = os.path.join(DATA, "loot_tables", "chests", site + ".json")
        with io.open(loot_path, encoding="utf-8-sig") as handle:
            loot = json.load(handle)
        bad = []
        for item in item_ids_in(loot):
            if item.startswith("minecraft:"):
                if item not in vanilla:
                    bad.append(item)
            elif item.startswith("narutoaddon:"):
                if item not in mods:
                    bad.append(item)
            elif item.startswith("narutomod:"):
                if item not in mods:
                    bad.append(item)
            else:
                bad.append(item)
        if bad:
            problems.append(f"{site}: loot items not found: {sorted(set(bad))}")

    if problems:
        for problem in problems:
            print("PROBLEM", problem)
    else:
        print("all site JSONs look valid")
    print(
        "vanilla biomes:",
        len(biomes),
        "biome tags:",
        len(biome_tags),
        "vanilla items:",
        len(vanilla),
        "mod items:",
        len(mods),
    )


if __name__ == "__main__":
    main()
