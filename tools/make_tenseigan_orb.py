"""Generates the soft glow texture used by the Tenseigan truth-orb halo.

Pure standard library on purpose: the project has no image deps and the texture is
four lines of maths. Run with the project venv:

    .venv\\Scripts\\python.exe tmp\\make_tenseigan_orb.py
"""

import struct
import zlib
from pathlib import Path

SIZE = 64
OUT = (
    Path(__file__).resolve().parent.parent
    / "src/main/resources/assets/narutoaddon/textures/entity/tenseigan_orb.png"
)


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    t = max(0.0, min(1.0, (x - edge0) / (edge1 - edge0)))
    return t * t * (3.0 - 2.0 * t)


def pixel(u: float, v: float) -> tuple[int, int, int, int]:
    # Distance from the centre of the sprite, 0 at the middle and 1 at the rim.
    dx = (u + 0.5) / SIZE * 2.0 - 1.0
    dy = (v + 0.5) / SIZE * 2.0 - 1.0
    d = min(1.0, (dx * dx + dy * dy) ** 0.5)
    # Solid core, then a soft shoulder fading to nothing at the rim.
    alpha = 1.0 - smoothstep(0.35, 1.0, d)
    # Slightly brighter in the middle so the orb reads as a light source.
    value = 235 + int(20 * (1.0 - d))
    return value, value, value, int(round(alpha * 255))


def build_png() -> bytes:
    raw = bytearray()
    for y in range(SIZE):
        raw.append(0)  # filter type 0 (None)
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
