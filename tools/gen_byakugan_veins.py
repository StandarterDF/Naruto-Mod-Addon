"""Generates assets/narutoaddon/textures/gui/byakugan_veins.png.

The Byakugan overlay is a single screen-sized RGBA texture: swollen chakra veins growing in from
the corners, a cold vignette that darkens the rim and a fully transparent centre so the middle of
the screen stays readable. Written with the standard library only (no Pillow in the project venv).

Run from the project root:
    .\\.venv\\Scripts\\python.exe tmp\\gen_byakugan_veins.py
"""

import math
import random
import struct
import zlib
from pathlib import Path

SIZE = 1024
SEED = 20261105

# Vein colours: a pale lavender body with a brighter core, the canon Byakugan look.
# The buffer is 0..1, so the palette is written the same way.
VEIN_RGB = (176 / 255, 150 / 255, 214 / 255)
VEIN_CORE_RGB = (228 / 255, 214 / 255, 1.0)
# The vignette is a dark blue rather than black, so unlit corners still read as chakra, not mud.
VIGNETTE_RGB = (6 / 255, 10 / 255, 24 / 255)

ROOT = Path(__file__).resolve().parent.parent
OUT = (
    ROOT
    / "src"
    / "main"
    / "resources"
    / "assets"
    / "narutoaddon"
    / "textures"
    / "gui"
    / "byakugan_veins.png"
)

# RGBA, float 0..1, premultiplied by nothing - plain source-over compositing.
pixels = [[0.0, 0.0, 0.0, 0.0] for _ in range(SIZE * SIZE)]


def blend(x: int, y: int, rgb: tuple, alpha: float) -> None:
    if alpha <= 0.0 or x < 0 or y < 0 or x >= SIZE or y >= SIZE:
        return
    index = y * SIZE + x
    pixel = pixels[index]
    out_a = alpha + pixel[3] * (1.0 - alpha)
    if out_a <= 0.0:
        return
    for channel in range(3):
        pixel[channel] = (
            rgb[channel] * alpha + pixel[channel] * pixel[3] * (1.0 - alpha)
        ) / out_a
    pixel[3] = out_a


def stamp(
    cx: float, cy: float, radius: float, rgb: tuple, alpha: float, softness: float = 1.0
) -> None:
    """A round soft brush: alpha falls off from the centre to the rim."""
    r = int(math.ceil(radius))
    for oy in range(-r, r + 1):
        for ox in range(-r, r + 1):
            distance = math.hypot(ox, oy)
            if distance > radius:
                continue
            falloff = (1.0 - distance / radius) ** softness
            blend(int(cx) + ox, int(cy) + oy, rgb, alpha * falloff)


def grow(
    rng: random.Random,
    x: float,
    y: float,
    angle: float,
    steps: int,
    width: float,
    depth: int,
) -> None:
    """Walks a meandering vein inwards, dropping soft stamps and occasionally forking."""
    step = 2.5
    for i in range(steps):
        angle += rng.uniform(-0.28, 0.28)
        x += math.cos(angle) * step
        y += math.sin(angle) * step
        # Veins live at the rim: stop before the centre so the middle of the screen stays clear.
        radius = math.hypot(x - SIZE / 2.0, y - SIZE / 2.0) / (SIZE / 2.0)
        if radius < 0.34:
            return
        if x < -20 or y < -20 or x > SIZE + 20 or y > SIZE + 20:
            return
        thin = width * (0.35 + 0.65 * (radius - 0.34) / 0.66)
        stamp(x, y, max(2.4, thin * 2.4), VEIN_RGB, 0.22, softness=1.4)
        stamp(x, y, max(1.2, thin * 0.8), VEIN_CORE_RGB, 0.24, softness=1.1)
        if depth > 0 and rng.random() < 0.05:
            grow(
                rng,
                x,
                y,
                angle + rng.choice((-1.0, 1.0)) * rng.uniform(0.5, 1.1),
                rng.randint(18, 48),
                width * 0.6,
                depth - 1,
            )


def draw_veins() -> None:
    rng = random.Random(SEED)
    # Roots sit just outside the frame, so every vein enters from an edge rather than starting in view.
    roots = 26
    for _ in range(roots):
        side = rng.randrange(4)
        if side == 0:  # top
            x, y, angle = rng.uniform(0, SIZE), rng.uniform(-60, 0), math.pi / 2
        elif side == 1:  # bottom
            x, y, angle = (
                rng.uniform(0, SIZE),
                rng.uniform(SIZE, SIZE + 60),
                -math.pi / 2,
            )
        elif side == 2:  # left
            x, y, angle = rng.uniform(-60, 0), rng.uniform(0, SIZE), 0.0
        else:  # right
            x, y, angle = rng.uniform(SIZE, SIZE + 60), rng.uniform(0, SIZE), math.pi
        angle += rng.uniform(-0.5, 0.5)
        grow(rng, x, y, angle, rng.randint(40, 95), rng.uniform(2.2, 4.2), depth=2)


def draw_vignette() -> None:
    half = SIZE / 2.0
    for y in range(SIZE):
        for x in range(SIZE):
            dx = (x - half) / half
            dy = (y - half) / half
            radius = math.hypot(dx, dy)
            # Nothing in the middle, full strength in the corners, smooth in between.
            t = max(0.0, min(1.0, (radius - 0.62) / 0.62))
            alpha = (t * t * (3.0 - 2.0 * t)) * 0.72
            if alpha > 0.0:
                blend(x, y, VIGNETTE_RGB, alpha)


def write_png(path: Path) -> None:
    raw = bytearray()
    for y in range(SIZE):
        raw.append(0)  # filter type: none
        row = y * SIZE
        for x in range(SIZE):
            pixel = pixels[row + x]
            raw.extend(
                (
                    max(0, min(255, int(pixel[0] * 255 + 0.5))),
                    max(0, min(255, int(pixel[1] * 255 + 0.5))),
                    max(0, min(255, int(pixel[2] * 255 + 0.5))),
                    max(0, min(255, int(pixel[3] * 255 + 0.5))),
                )
            )

    def chunk(tag: bytes, data: bytes) -> bytes:
        return (
            struct.pack(">I", len(data))
            + tag
            + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", SIZE, SIZE, 8, 6, 0, 0, 0)
    png = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


draw_veins()
draw_vignette()
write_png(OUT)
print(f"wrote {OUT} ({OUT.stat().st_size} bytes)")
