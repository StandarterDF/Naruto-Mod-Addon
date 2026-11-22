"""Generates the flowing noise texture used by the mode aura shell.

The aura is drawn with RenderType.energySwirl, which tiles this texture additively and scrolls
its UVs over time, so the texture has to read as soft plasma rather than as a picture.

    .venv\\Scripts\\python.exe tmp\\make_mode_aura.py
"""

import math
import struct
import zlib
from pathlib import Path

SIZE = 64
OUT = (
    Path(__file__).resolve().parent.parent
    / "src/main/resources/assets/narutoaddon/textures/entity/mode_aura.png"
)

LATTICE = 8  # noise cells across the texture, must divide SIZE


def lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t


def smooth(t: float) -> float:
    return t * t * (3.0 - 2.0 * t)


def hash2(x: int, y: int, seed: int) -> float:
    """Deterministic pseudo random in 0..1 for a lattice point, wrapping for tiling."""
    n = (x % LATTICE) * 374761393 + (y % LATTICE) * 668265263 + seed * 2246822519
    n = (n ^ (n >> 13)) * 1274126177
    return ((n ^ (n >> 16)) & 0xFFFFFF) / float(0xFFFFFF)


def value_noise(u: float, v: float, seed: int) -> float:
    x = u * LATTICE
    y = v * LATTICE
    x0, y0 = math.floor(x), math.floor(y)
    tx, ty = smooth(x - x0), smooth(y - y0)
    a = lerp(hash2(x0, y0, seed), hash2(x0 + 1, y0, seed), tx)
    b = lerp(hash2(x0, y0 + 1, seed), hash2(x0 + 1, y0 + 1, seed), tx)
    return lerp(a, b, ty)


def pixel(x: int, y: int) -> tuple[int, int, int, int]:
    u, v = x / SIZE, y / SIZE
    # Three octaves of tileable value noise: broad blobs with a fine crackle on top.
    n = (
        0.6 * value_noise(u, v, 1)
        + 0.3 * value_noise(u * 2, v * 2, 2)
        + 0.1 * value_noise(u * 4, v * 4, 3)
    )
    # Soft energy, not lava: low contrast and a dim floor, so the additive pass reads as chakra
    # moving over the body instead of washing the skin out.
    n = max(0.0, min(1.0, (n - 0.20) / 0.70))
    value = int(round(255 * (0.28 + 0.50 * n)))
    return value, value, value, value


def build_png() -> bytes:
    raw = bytearray()
    for y in range(SIZE):
        raw.append(0)
        for x in range(SIZE):
            raw.extend(pixel(x, y))

    def chunk(tag: bytes, payload: bytes) -> bytes:
        return (
            struct.pack(">I", len(payload))
            + tag
            + payload
            + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", SIZE, SIZE, 8, 6, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )


OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_bytes(build_png())
print(f"wrote {OUT} ({OUT.stat().st_size} bytes)")
