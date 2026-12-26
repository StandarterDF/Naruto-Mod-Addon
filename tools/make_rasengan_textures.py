"""Generates the procedural textures of the Rasengan sphere.

Pure standard library on purpose, like the other texture scripts:

    .venv\\Scripts\\python.exe tools\\make_rasengan_textures.py

Writes three white RGBA textures (alpha carries the pattern, so the renderer can tint every layer
and let the active coating recolour the whole sphere) under
``src/main/resources/assets/narutoaddon/textures/entity/``:

* ``rasengan_swirl.png`` - tileable woven swirl of chakra filaments, mapped onto the shells;
* ``rasengan_glow.png``  - soft radial glow used for the outer halo and the hot core flare;
* ``rasengan_band.png``  - flowing ribbon with soft edges, wrapped around the sphere as spinning rings.
"""

import math
import struct
import zlib
from pathlib import Path

ENTITY = (
    Path(__file__).resolve().parent.parent
    / "src/main/resources/assets/narutoaddon/textures/entity"
)


def clamp01(value: float) -> float:
    return 0.0 if value < 0.0 else 1.0 if value > 1.0 else value


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    if edge0 == edge1:
        return 0.0 if x < edge0 else 1.0
    t = clamp01((x - edge0) / (edge1 - edge0))
    return t * t * (3.0 - 2.0 * t)


def hash2(x: int, y: int, seed: int, lattice: int) -> float:
    n = (x % lattice) * 374761393 + (y % lattice) * 668265263 + seed * 2246822519
    n = (n ^ (n >> 13)) * 1274126177
    return ((n ^ (n >> 16)) & 0xFFFFFF) / float(0xFFFFFF)


def value_noise(u: float, v: float, seed: int, lattice: int) -> float:
    x = u * lattice
    y = v * lattice
    x0, y0 = math.floor(x), math.floor(y)
    tx, ty = x - x0, y - y0
    tx = tx * tx * (3.0 - 2.0 * tx)
    ty = ty * ty * (3.0 - 2.0 * ty)
    a = hash2(x0, y0, seed, lattice)
    b = hash2(x0 + 1, y0, seed, lattice)
    c = hash2(x0, y0 + 1, seed, lattice)
    d = hash2(x0 + 1, y0 + 1, seed, lattice)
    return (a + (b - a) * tx) * (1.0 - ty) + (c + (d - c) * tx) * ty


def filament(phase: float, sharpness: float) -> float:
    return max(0.0, 1.0 - abs(math.sin(phase))) ** sharpness


def swirl_pixel(x: int, y: int) -> tuple[int, int, int, int]:
    """Tileable criss-cross of thin filaments over a soft plasma haze."""
    u = (x + 0.5) / 128.0
    v = (y + 0.5) / 128.0

    warp1 = value_noise(u, v, 31, 4) - 0.5
    warp2 = value_noise(u, v, 32, 4) - 0.5

    # Two opposite diagonal families plus finer strands crossing them. The integer multipliers on
    # u and v keep every family periodic at the texture edges, so the seams never show on the sphere.
    a = math.pi * (4.0 * u + 6.0 * v) + 2.6 * warp1
    b = math.pi * (4.0 * u - 6.0 * v) + 2.6 * warp2
    c = math.pi * (9.0 * u + 3.0 * v) + 1.8 * (warp2 - warp1)
    d = math.pi * (2.0 * u - 5.0 * v) + 1.5 * warp1

    line = min(
        1.0,
        filament(a, 10.0)
        + filament(b, 12.0) * 0.9
        + filament(c, 26.0) * 0.65
        + filament(d, 30.0) * 0.45,
    )
    haze = (
        0.55 * value_noise(u, v, 101, 6)
        + 0.30 * value_noise(u, v, 102, 12)
        + 0.15 * value_noise(u, v, 103, 24)
    )
    haze = smoothstep(0.25, 0.85, haze)

    alpha = clamp01(0.12 + 0.36 * haze + 0.78 * line)
    value = int(round(255.0 * (0.74 + 0.26 * min(1.0, line + haze * 0.35))))
    return value, value, value, int(round(alpha * 255.0))


def glow_pixel(x: int, y: int) -> tuple[int, int, int, int]:
    dx = (x + 0.5) / 64.0 * 2.0 - 1.0
    dy = (y + 0.5) / 64.0 * 2.0 - 1.0
    distance = min(1.0, math.hypot(dx, dy))
    core = 1.0 - smoothstep(0.0, 1.0, distance)
    alpha = clamp01(core**1.8)
    return 255, 255, 255, int(round(alpha * 255.0))


def band_pixel(x: int, y: int) -> tuple[int, int, int, int]:
    u = (x + 0.5) / 64.0
    v = (y + 0.5) / 16.0
    across = math.sin(math.pi * v) ** 1.25
    noise = 0.60 * value_noise(u, v * 0.5, 51, 8) + 0.40 * value_noise(
        u, v * 0.5, 52, 16
    )
    streak = smoothstep(0.25, 0.85, noise)
    warp = value_noise(u, v, 53, 4)
    flow = 0.60 + 0.40 * math.sin(2.0 * math.pi * (2.0 * u + 0.35 * warp))
    alpha = clamp01(across * (0.28 + 0.72 * streak) * flow)
    value = int(round(210.0 + 45.0 * streak))
    return value, value, value, int(round(alpha * 255.0))


def build_png(width: int, height: int, pixel) -> bytes:
    raw = bytearray()
    for y in range(height):
        raw.append(0)
        for x in range(width):
            raw.extend(pixel(x, y))

    def chunk(tag: bytes, payload: bytes) -> bytes:
        return (
            struct.pack(">I", len(payload))
            + tag
            + payload
            + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )


def main() -> None:
    ENTITY.mkdir(parents=True, exist_ok=True)
    outputs = [
        ("rasengan_swirl.png", 128, 128, swirl_pixel),
        ("rasengan_glow.png", 64, 64, glow_pixel),
        ("rasengan_band.png", 64, 16, band_pixel),
    ]
    for name, width, height, pixel in outputs:
        path = ENTITY / name
        path.write_bytes(build_png(width, height, pixel))
        print(f"wrote {path} ({path.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
