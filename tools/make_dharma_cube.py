"""Generates the procedural textures of the Dharma cube.

Pure standard library on purpose, like the other texture scripts:

    .venv\\Scripts\\python.exe tools\\make_dharma_cube.py

Writes three RGBA textures under
``src/main/resources/assets/narutoaddon/textures/entity/``:

* ``dharma_cube_face.png``  - static glowing frame and seal drawn on every face;
* ``dharma_cube_veil.png``  - tiling dark-chakra energy scrolled over the shell;
* ``dharma_cube_sigil.png`` - ground landing seal, rotated under the falling cube.

All three are white with an alpha mask so the renderer can tint and pulse them
with the vertex colour instead of baking one colour into the art.
"""

import math
import struct
import zlib
from pathlib import Path

ENTITY = (
    Path(__file__).resolve().parent.parent
    / "src/main/resources/assets/narutoaddon/textures/entity"
)

# Dark-chakra violet used as the reference on the texture sheets. The real tint
# is applied per vertex in DharmaCubeRenderer, this only previews the alpha.
PREVIEW = (218, 194, 255)


def clamp01(value: float) -> float:
    return 0.0 if value < 0.0 else 1.0 if value > 1.0 else value


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    """Works for either edge order: edge0 > edge1 fades from full to zero."""
    if edge0 == edge1:
        return 0.0 if x < edge0 else 1.0
    t = clamp01((x - edge0) / (edge1 - edge0))
    return t * t * (3.0 - 2.0 * t)


def glowing_line(
    distance: float, half_width: float, glow_width: float, glow_alpha: float = 0.36
) -> float:
    """Sharp line plus a soft halo around it, both measured from the centre."""
    core = smoothstep(half_width + 0.65, half_width - 0.65, distance)
    halo = glow_alpha * smoothstep(half_width + glow_width, half_width, distance)
    return max(core, halo)


def hash2(x: int, y: int, seed: int, lattice: int) -> float:
    n = (x % lattice) * 374761393 + (y % lattice) * 668265263 + seed * 2246822519
    n = (n ^ (n >> 13)) * 1274126177
    return ((n ^ (n >> 16)) & 0xFFFFFF) / float(0xFFFFFF)


def value_noise(u: float, v: float, seed: int, lattice: int = 8) -> float:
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


def face_alpha(px: float, py: float) -> float:
    """A seal on one 64x64 face: frame, inset square, diamond, centre ring."""
    dx, dy = px - 32.0, py - 32.0
    ax, ay = abs(dx), abs(dy)

    # Frame along the face edge: adjacent faces meet here and draw the cube's
    # glowing edges together with one pass per face.
    edge = min(px, 64.0 - px, py, 64.0 - py)
    alpha = glowing_line(abs(edge - 1.15), 0.8, 3.5)

    # Inset square and the diamond inscribed between it and the centre ring.
    square = abs(max(ax, ay) - 24.0)
    alpha = max(alpha, glowing_line(square, 0.65, 3.0) * 0.95)

    diamond = abs(ax + ay - 20.0) / math.sqrt(2.0)
    alpha = max(alpha, glowing_line(diamond, 0.65, 3.0) * 0.95)

    radius = math.hypot(dx, dy)
    alpha = max(alpha, glowing_line(abs(radius - 7.8), 0.75, 3.0))
    alpha = max(alpha, smoothstep(2.4, 1.5, radius))

    # Four beads where the square meets the axes.
    for nx, ny in ((24.0, 0.0), (-24.0, 0.0), (0.0, 24.0), (0.0, -24.0)):
        dist = math.hypot(dx - nx, dy - ny)
        alpha = max(alpha, smoothstep(2.2, 1.4, dist))

    return clamp01(alpha)


def veil_alpha(px: float, py: float) -> float:
    """Tileable ridged noise: dark energy wisps with a faint plasma haze."""
    u, v = px / 64.0, py / 64.0

    # Warp the lookup with a slow noise so the veins curl instead of running
    # in straight lattice rows. Four cells across 64 pixels keeps the bands
    # broad enough to read as flowing chakra rather than static.
    warp_u = value_noise(u, v, 301, 4) - 0.5
    warp_v = value_noise(u, v, 302, 4) - 0.5
    wu, wv = u + 0.12 * warp_u, v + 0.12 * warp_v

    broad = 0.72 * value_noise(wu, wv, 101, 4) + 0.28 * value_noise(
        wu * 2.0, wv * 2.0, 102, 4
    )
    fine = 0.65 * value_noise(wu * 2.0, wv * 2.0, 201, 4) + 0.35 * value_noise(
        wu * 4.0, wv * 4.0, 202, 4
    )

    # Ridges are where the noise crosses its mid-line: curved, connected veins.
    veins = smoothstep(0.76, 0.98, 1.0 - abs(2.0 * broad - 1.0))
    crackle = smoothstep(0.88, 0.995, 1.0 - abs(2.0 * fine - 1.0))
    haze = smoothstep(0.40, 0.90, broad) * 0.08

    return clamp01(max(veins * 0.88, crackle * 0.35, haze))


def sigil_alpha(px: float, py: float) -> float:
    """A 128x128 landing seal: rings, radial ticks, diamond and inner star."""
    dx, dy = px - 64.0, py - 64.0
    ax, ay = abs(dx), abs(dy)
    radius = math.hypot(dx, dy)

    # Outer double ring.
    alpha = glowing_line(abs(radius - 58.5), 1.0, 4.0)
    alpha = max(alpha, glowing_line(abs(radius - 54.0), 0.6, 3.0) * 0.75)

    # Radial ticks between the outer rings and the diamond's tips.
    angle = math.atan2(dy, dx)
    sectors = 24
    step = 2.0 * math.pi / sectors
    offset = ((angle + step * 0.5) % step) - step * 0.5
    arc = abs(offset) * radius
    if 46.5 <= radius <= 52.0:
        span = smoothstep(46.2, 47.4, radius) * smoothstep(52.3, 51.1, radius)
        alpha = max(alpha, glowing_line(arc, 0.45, 1.6) * span * 0.85)

    # Diamond seal and inner ring with eight beads.
    diamond = abs(ax + ay - 42.0) / math.sqrt(2.0)
    alpha = max(alpha, glowing_line(diamond, 0.9, 4.0) * 0.95)

    alpha = max(alpha, glowing_line(abs(radius - 27.0), 0.8, 3.5) * 0.9)
    for k in range(8):
        bead_angle = k * math.pi / 4.0
        bx = math.cos(bead_angle) * 35.0
        by = math.sin(bead_angle) * 35.0
        dist = math.hypot(dx - bx, dy - by)
        alpha = max(alpha, smoothstep(2.3, 1.5, dist) * 0.95)

    # Centre dial: ring, dot and four cardinal spokes to the inner ring.
    alpha = max(alpha, glowing_line(abs(radius - 9.5), 0.75, 3.0) * 0.95)
    alpha = max(alpha, smoothstep(2.6, 1.7, radius))

    spoke_span = smoothstep(11.0, 12.5, radius) * smoothstep(24.5, 23.0, radius)
    spoke_axis = min(ax, ay)
    alpha = max(alpha, glowing_line(spoke_axis, 0.55, 2.2) * spoke_span * 0.8)

    return clamp01(alpha)


def build_png(size: int, alpha_at) -> bytes:
    raw = bytearray()
    totals = 0.0
    covered = 0
    for y in range(size):
        raw.append(0)  # filter type 0 (None)
        for x in range(size):
            alpha = clamp01(alpha_at(x + 0.5, y + 0.5))
            totals += alpha
            if alpha > 0.15:
                covered += 1
            raw.extend(
                (
                    PREVIEW[0],
                    PREVIEW[1],
                    PREVIEW[2],
                    int(round(alpha * 255.0)),
                )
            )
    mean = totals / (size * size)
    coverage = 100.0 * covered / (size * size)
    print(f"  {size}x{size}: mean alpha {mean:.2f}, coverage {coverage:.0f}%")

    def chunk(tag: bytes, payload: bytes) -> bytes:
        return (
            struct.pack(">I", len(payload))
            + tag
            + payload
            + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )


def main() -> None:
    ENTITY.mkdir(parents=True, exist_ok=True)
    targets = (
        ("dharma_cube_face.png", 64, face_alpha),
        ("dharma_cube_veil.png", 64, veil_alpha),
        ("dharma_cube_sigil.png", 128, sigil_alpha),
    )
    for name, size, alpha_at in targets:
        print(name)
        out = ENTITY / name
        out.write_bytes(build_png(size, alpha_at))
        print(f"wrote {out}")


if __name__ == "__main__":
    main()
