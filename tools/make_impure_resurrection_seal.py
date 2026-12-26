"""Generates the black ground seal drawn while an impure summon rises from its scroll.

Pure standard library, like ``make_kubikiribocho_arc.py``. Run with the project venv:

    .venv\\Scripts\\python.exe tools\\make_impure_resurrection_seal.py

The seal lies flat on the ground (drawn as a translucent quad by
``ImpureResurrectionSealRenderer``): a jagged outer ring, a smaller rippling inner ring and eight
zigzag rays reaching outwards. The texture is ink-black with a transparent background, so the
renderer only fades and scales the shape.
"""

import math
import struct
import zlib
from pathlib import Path

SIZE = 256
OUT = (
    Path(__file__).resolve().parent.parent
    / "src/main/resources/assets/narutoaddon/textures/entity/impure_resurrection_seal.png"
)

PX = SIZE / 2.0
AA = 0.9  # edge softness in pixels

# Each segment is (ax, ay, vx, vy, inv_len2, near, far) with near/far in pixels.
SEGMENTS: list[tuple[float, float, float, float, float, float, float]] = []


def hash01(a: int, b: int = 0) -> float:
    n = (a * 374761393 + b * 668265263) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    n ^= n >> 16
    return (n & 0xFFFFFF) / float(0xFFFFFF)


def add_segment(ax: float, ay: float, bx: float, by: float, half: float) -> None:
    vx, vy = bx - ax, by - ay
    length2 = vx * vx + vy * vy
    if length2 <= 1.0e-9:
        return
    SEGMENTS.append((ax, ay, vx, vy, 1.0 / length2, half - AA, half + AA))


def add_polyline(
    points: list[tuple[float, float]], half: float, closed: bool = False
) -> None:
    for i in range(len(points) - 1):
        add_segment(
            points[i][0], points[i][1], points[i + 1][0], points[i + 1][1], half
        )
    if closed and len(points) > 2:
        add_segment(points[-1][0], points[-1][1], points[0][0], points[0][1], half)


def circle_point(angle: float, radius: float) -> tuple[float, float]:
    return PX + math.cos(angle) * radius * PX, PX + math.sin(angle) * radius * PX


def build_segments() -> None:
    # Jagged outer ring: alternating long and short teeth with a little hand-drawn jitter.
    outer = []
    teeth = 44
    for i in range(teeth):
        angle = math.tau * i / teeth
        base = 0.600 if i % 2 == 0 else 0.520
        radius = base + (hash01(i, 1) - 0.5) * 0.028
        outer.append(circle_point(angle, radius))
    add_polyline(outer, 0.016 * SIZE, closed=True)

    # Smaller inner ring: gentler ripple so the middle stays readable under the summon.
    inner = []
    teeth = 30
    for i in range(teeth):
        angle = math.tau * i / teeth
        base = 0.370 if i % 2 == 0 else 0.318
        radius = base + (hash01(i, 2) - 0.5) * 0.015
        inner.append(circle_point(angle, radius))
    add_polyline(inner, 0.0095 * SIZE, closed=True)

    # Eight lightning-like rays: the four cardinal ones reach further than the diagonals.
    for k in range(8):
        angle = k * math.pi / 4.0 + (hash01(k, 3) - 0.5) * 0.12
        start = 0.515 + (hash01(k, 4) - 0.5) * 0.025
        end = (0.945 if k % 2 == 0 else 0.840) + (hash01(k, 5) - 0.5) * 0.03
        points = []
        steps = 8
        for j in range(steps + 1):
            t = j / steps
            radius = start + (end - start) * t
            # Alternate each vertex to either side of the ray, with growing amplitude.
            side = 1.0 if j % 2 == 0 else -1.0
            wobble = (0.014 + 0.030 * t) * side * (0.55 + 0.75 * hash01(k * 17 + j, 6))
            a = angle + wobble / max(radius, 0.15)
            points.append(circle_point(a, radius))
        add_polyline(points, 0.0125 * SIZE)


def pixel(x: int, y: int) -> tuple[int, int, int, int]:
    px, py = x + 0.5, y + 0.5
    coverage = 0.0
    for ax, ay, vx, vy, inv_len2, near, far in SEGMENTS:
        wx, wy = px - ax, py - ay
        t = (wx * vx + wy * vy) * inv_len2
        if t < 0.0:
            t = 0.0
        elif t > 1.0:
            t = 1.0
        dx = wx - t * vx
        dy = wy - t * vy
        d2 = dx * dx + dy * dy
        if d2 >= far * far:
            continue
        d = math.sqrt(d2)
        if d <= near:
            return 9, 8, 11, 238
        cov = 1.0 - (d - near) / (far - near)
        if cov > coverage:
            coverage = cov
    if coverage <= 0.0:
        return 0, 0, 0, 0
    alpha = int(round(min(1.0, coverage * 1.04) * 238.0))
    return 9, 8, 11, alpha


def build_png() -> bytes:
    build_segments()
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
