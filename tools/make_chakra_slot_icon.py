"""Rebuild the empty chakra-seal Curios slot icon from the seal item texture.

The slot icon must read as an empty Curios cell: a flat grey outline, not the
coloured item. So the item texture is reduced to its silhouette (alpha mask),
and only the border of that silhouette is painted, in the same grey Curios uses
for its own default slot icons.
"""

from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/resources/assets/narutoaddon/textures/items/chakra_seal.png"
TARGET = (
    ROOT
    / "src/main/resources/assets/narutoaddon/textures/items/empty_chakra_seal_slot.png"
)

GREY = (85, 85, 85, 255)


def main() -> None:
    source = Image.open(SOURCE).convert("RGBA")
    width, height = source.size
    alpha = source.getchannel("A")

    def solid(x: int, y: int) -> bool:
        if x < 0 or y < 0 or x >= width or y >= height:
            return False
        return alpha.getpixel((x, y)) > 10

    icon = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    for y in range(height):
        for x in range(width):
            if not solid(x, y):
                continue
            inside = all(
                solid(x + dx, y + dy)
                for dx in (-1, 0, 1)
                for dy in (-1, 0, 1)
                if dx or dy
            )
            if inside:
                continue
            icon.putpixel((x, y), GREY)

    icon.save(TARGET)
    print(f"wrote {TARGET} ({width}x{height})")
    for y in range(height):
        print("".join("#" if icon.getpixel((x, y))[3] else "." for x in range(width)))


if __name__ == "__main__":
    main()
