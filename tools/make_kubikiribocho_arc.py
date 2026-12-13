"""Generates the vertical crescent drawn by the Executioner's Blade wave.

Pure standard library, like ``make_tenseigan_orb.py``: the project has no image deps and the
shape is a handful of lines of maths. Run with the project venv:

    .venv\\Scripts\\python.exe tools\\make_kubikiribocho_arc.py

The sprite is a standing blade: a thin bright band along a curve that bulges at the middle and
tapers to points at the top and bottom, with a soft glow around it. It is drawn as a world-space
quad perpendicular to the flight, so the crescent is seen face-on by the caster instead of the
horizontal vanilla sweep sprites stacked in a line.
"""

import struct
import zlib
from pathlib import Path

WIDTH = 64
HEIGHT = 128
OUT = (
    Path(__file__).resolve().parent.parent
    / "src/main/resources/assets/narutoaddon/textures/entity/kubikiribocho_arc.png"
)


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    t = max(0.0, min(1.0, (x - edge0) / (edge1 - edge0)))
    return t * t * (3.0 - 2.0 * t)


def pixel(u: float, v: float) -> tuple[int, int, int, int]:
    # u is across the sprite, v is down it; both run from -1 to 1.
    # The blade's belly is at +u: the renderer maps +u to the direction of travel, so the middle
    # of the crescent leads the wave and its tips trail behind the caster.
    curve = 0.35 * (1.0 - v * v)
    half = 0.06 + 0.08 * (1.0 - v * v)
    d = abs(u - curve)
    core = 1.0 - smoothstep(half * 0.55, half, d)
    glow = 1.0 - smoothstep(0.0, half * 3.4, d)
    # Points at the top and bottom fade out, so the band reads as a crescent and not a rod.
    tips = smoothstep(1.0, 0.84, abs(v))
    alpha = (core * 0.98 + glow * 0.24) * tips
    # Cold steel-white; the renderer tints it, the texture stays neutral.
    value = 244 + int(11 * core)
    return value, value, 255, int(round(min(1.0, alpha) * 255))


def build_png() -> bytes:
    raw = bytearray()
    for y in range(HEIGHT):
        raw.append(0)  # filter type 0 (None)
        v = (y + 0.5) / HEIGHT * 2.0 - 1.0
        for x in range(WIDTH):
            u = (x + 0.5) / WIDTH * 2.0 - 1.0
            raw.extend(pixel(u, v))

    def chunk(tag: bytes, payload: bytes) -> bytes:
        return (
            struct.pack(">I", len(payload))
            + tag
            + payload
            + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", WIDTH, HEIGHT, 8, 6, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )


OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_bytes(build_png())
print(f"wrote {OUT} ({OUT.stat().st_size} bytes)")
