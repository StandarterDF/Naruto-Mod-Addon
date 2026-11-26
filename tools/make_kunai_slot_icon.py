"""Rebuild the empty kunai Curios slot icon from the kunai item texture.

The slot icon must read as an empty Curios cell rather than as the item itself, so
the item texture is reduced to a flat grey contour. The kunai is a thin diagonal
shape, so the naive "paint every border pixel of the silhouette" outline from
``make_chakra_slot_icon.py`` leaves holes and broken edges at 16x16; this script
traces the *outside* of the silhouette instead - empty pixels touching the mask -
so the contour stays one continuous line and the inside stays hollow, like the
default Curios slot glyphs.

The kunai texture ships in the base mod's jar and is not unpacked into this
project, so the script reads it straight out of ``libs/NarutoMod-*-deobf.jar``.
Pass ``--source`` to use a different PNG instead.

Usage::

    .\\.venv\\Scripts\\python.exe tools/make_kunai_slot_icon.py
    .\\.venv\\Scripts\\python.exe tools/make_kunai_slot_icon.py --source path/to/kunai.png
"""

from __future__ import annotations

import argparse
import io
import zipfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
TARGET = (
    ROOT / "src/main/resources/assets/narutoaddon/textures/items/empty_kunai_slot.png"
)

# The item texture as it is packed in the base mod.
JAR_GLOB = "NarutoMod-*-deobf.jar"
JAR_ENTRY = "assets/narutomod/textures/items/weapons/kunai.png"

# Curios' own empty-slot grey.
OUTLINE = (85, 85, 85, 255)

# Alpha above this counts as part of the kunai; below it is empty pixels and anti-alias fringe.
ALPHA_CUTOFF = 10

# Eight neighbours, so a diagonal edge still closes into one continuous contour.
NEIGHBOURS = tuple((dx, dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1) if dx or dy)


def load_source(path: Path | None) -> Image.Image:
    """Open the kunai texture from an explicit path or from the base mod's jar."""
    if path is not None:
        return Image.open(path).convert("RGBA")

    jars = sorted(ROOT.glob("libs/" + JAR_GLOB))
    if not jars:
        raise SystemExit(
            f"no {JAR_GLOB} under {ROOT / 'libs'} - pass --source <kunai.png>"
        )
    for jar in jars:
        with zipfile.ZipFile(jar) as archive:
            try:
                data = archive.read(JAR_ENTRY)
            except KeyError:
                continue
            return Image.open(io.BytesIO(data)).convert("RGBA")
    raise SystemExit(f"{JAR_ENTRY} not found in {', '.join(j.name for j in jars)}")


def build(source: Image.Image) -> Image.Image:
    """Reduce the item to a slot glyph: one continuous contour around its silhouette."""
    width, height = source.size
    alpha = source.getchannel("A")

    def solid(x: int, y: int) -> bool:
        if x < 0 or y < 0 or x >= width or y >= height:
            return False
        return alpha.getpixel((x, y)) > ALPHA_CUTOFF

    icon = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    for y in range(height):
        for x in range(width):
            if solid(x, y):
                continue
            # Empty pixel touching the kunai: one step of contour around the silhouette. The
            # inside of the shape stays transparent, so the glyph reads as an empty slot.
            if any(solid(x + dx, y + dy) for dx, dy in NEIGHBOURS):
                icon.putpixel((x, y), OUTLINE)
    return icon


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--source",
        type=Path,
        default=None,
        help="kunai item texture to trace (default: read it from libs/NarutoMod-*.jar)",
    )
    args = parser.parse_args()

    icon = build(load_source(args.source))
    TARGET.parent.mkdir(parents=True, exist_ok=True)
    icon.save(TARGET)
    print(f"wrote {TARGET} ({icon.width}x{icon.height})")
    for y in range(icon.height):
        print(
            "".join("#" if icon.getpixel((x, y))[3] else "." for x in range(icon.width))
        )


if __name__ == "__main__":
    main()
