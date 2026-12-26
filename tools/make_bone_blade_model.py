"""Builds the 3D bone katana (bone_blade) item model, texture atlas and flat GUI icon.

Run with the project venv:

    .venv\\Scripts\\python.exe tools\\make_bone_blade_model.py

The blade is drawn on a 44 x 144 grid (one model pixel = 0.025 blocks, so the weapon is 3.6
blocks tall — much longer than the 2.4-block swords).  It is a slender curved katana: a long thin
blade with a raised midrib and a raised serrated spine, a compact round seal boss with short
swept wing quillons, a linen-wrapped grip with a seal plate, a small pommel ring and a crimson
tassel.

Writes:

* ``src/main/resources/assets/narutoaddon/models/weapon/bone_blade.obj``
* ``src/main/resources/assets/narutoaddon/models/weapon/bone_blade.mtl``
* ``src/main/resources/assets/narutoaddon/textures/items/weapons/model/bone_blade_0.png``
* ``src/main/resources/assets/narutoaddon/textures/items/weapons/bone_blade.png``
"""

import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SKILL_SCRIPTS = ROOT / ".opencode/skills/item-model-3d/scripts"
sys.path.insert(0, str(SKILL_SCRIPTS))

from voxel_model import (  # noqa: E402
    Layer,
    VoxelModel,
    asset_paths,
    fill as vm_fill,
    line as vm_line,
    put as vm_put,
    span as vm_span,
    write_png,
)

PATHS = asset_paths("bone_blade", ROOT)
OBJ_OUT = PATHS["obj"]
MTL_OUT = PATHS["mtl"]
TEX_OUT = PATHS["texture"]
ICON_OUT = PATHS["icon"]

GRID_W = 44
GRID_H = 144
PX = 0.025
CENTER_X = 0.5
CENTER_Z = 0.5
CX = 21.5

# Warm ivory bone, muted linen wrappings, purple grip ties, dark seal ink and crimson tassel.
PALETTE = {
    # Bone
    "b0": (253, 251, 244),
    "b1": (244, 240, 228),
    "b2": (229, 224, 209),
    "b3": (211, 204, 187),
    "b4": (188, 180, 162),
    "b5": (160, 152, 134),
    "b6": (128, 120, 104),
    # Cursed seal ink and plate
    "s0": (38, 32, 46),
    "s1": (25, 21, 33),
    "s2": (70, 60, 80),
    "sp0": (247, 243, 232),
    "sp1": (234, 229, 216),
    "sp2": (212, 206, 191),
    # Linen bandages
    "w0": (252, 251, 247),
    "w1": (234, 232, 225),
    "w2": (205, 202, 194),
    "w3": (170, 166, 158),
    # Purple grip ties
    "p0": (178, 148, 201),
    "p1": (154, 123, 179),
    "p2": (130, 100, 155),
    "p3": (108, 81, 132),
    "p4": (86, 63, 108),
    "p5": (64, 46, 82),
    # Crimson tassel
    "r0": (205, 82, 96),
    "r1": (172, 54, 72),
    "r2": (138, 36, 55),
    "r3": (106, 26, 43),
    "r4": (78, 20, 35),
}


def put(mask, c, r, key):
    vm_put(mask, c, r, key, bounds=(GRID_W, GRID_H))


def span(mask, r, c0, c1, key):
    vm_span(mask, r, c0, c1, key, bounds=(GRID_W, GRID_H))


def fill(mask, c0, c1, r0, r1, key):
    vm_fill(mask, c0, c1, r0, r1, key, bounds=(GRID_W, GRID_H))


def line(mask, c0, r0, c1, r1, key):
    vm_line(mask, c0, r0, c1, r1, key, bounds=(GRID_W, GRID_H))


def mirror_c(c):
    return GRID_W - 1 - c


# ---------------------------------------------------------------------------
# Hilt (rows 0..31, centred on CX = 21.5, gripping width cols 18..25)
# ---------------------------------------------------------------------------


def make_tassel():
    """Crimson tassel hanging under the pommel ring (rows 0-5)."""
    m = {}
    ribbons = {
        0: ((19, "r2"), (20, "r3"), (23, "r3"), (24, "r2")),
        1: ((19, "r1"), (20, "r2"), (23, "r2"), (24, "r1")),
        2: ((19, "r1"), (20, "r2"), (23, "r2"), (24, "r1")),
        3: ((19, "r2"), (20, "r3"), (23, "r3"), (24, "r2")),
    }
    for r, cells in ribbons.items():
        for c, key in cells:
            put(m, c, r, key)
    # Purple tie band.
    span(m, 4, 19, 24, "p3")
    put(m, 19, 4, "p2")
    put(m, 20, 4, "p1")
    put(m, 21, 4, "p4")
    put(m, 22, 4, "p4")
    put(m, 23, 4, "p2")
    put(m, 24, 4, "p4")
    # Knot connecting the tassel to the ring.
    span(m, 5, 20, 23, "r2")
    put(m, 20, 5, "r3")
    put(m, 21, 5, "r0")
    put(m, 22, 5, "r1")
    put(m, 23, 5, "r4")
    return m


def make_ring():
    """Chunky bone pommel ring (rows 6-14, cols 15-28)."""
    cells = set()
    for r in range(6, 15):
        for c in range(15, 29):
            if r in (6, 14) and c in (15, 16, 27, 28):
                continue
            if r in (7, 13) and c in (15, 28):
                continue
            if 18 <= c <= 25 and 8 <= r <= 12:
                if r in (8, 12) and c in (18, 25):
                    continue
                continue
            cells.add((c, r))
    m = {}
    for c, r in cells:
        above = (c, r + 1) in cells
        below = (c, r - 1) in cells
        left = (c - 1, r) in cells
        right = (c + 1, r) in cells
        if not above:
            key = "b0" if c <= 22 else "b1"
        elif not left:
            key = "b1" if r >= 10 else "b0"
        elif not below:
            key = "b3" if c <= 23 else "b4"
        elif not right:
            key = "b3" if r <= 10 else "b4"
        else:
            key = "b2"
            if r >= 10 and c <= 20:
                key = "b1"
            elif r <= 8 and c >= 22:
                key = "b3"
        if r == 13 and 18 <= c <= 25:
            key = "b4" if c <= 23 else "b3"
        if r == 7 and 18 <= c <= 25:
            key = "b1"
        if c == 18 and 9 <= r <= 11:
            key = "b3"
        if c == 25 and 9 <= r <= 11:
            key = "b1"
        m[(c, r)] = key
    put(m, 16, 10, "b3")
    put(m, 17, 11, "b4")
    put(m, 26, 10, "b2")
    put(m, 26, 12, "b4")
    put(m, 21, 7, "b2")
    return m


def make_collars():
    """Bone collars above the pommel ring and below the guard."""
    m = {}
    # Lower collar, rows 15-16.
    span(m, 15, 17, 26, "b3")
    span(m, 16, 17, 26, "b0")
    put(m, 17, 15, "b4")
    put(m, 26, 15, "b5")
    put(m, 17, 16, "b2")
    put(m, 26, 16, "b4")
    put(m, 19, 15, "b4")
    put(m, 24, 15, "b4")
    put(m, 20, 16, "b1")
    put(m, 21, 16, "b1")
    put(m, 22, 16, "b2")
    put(m, 23, 16, "b2")
    # Upper collar, rows 30-31.
    span(m, 30, 17, 26, "b2")
    span(m, 31, 17, 26, "b0")
    put(m, 17, 30, "b3")
    put(m, 26, 30, "b4")
    put(m, 17, 31, "b1")
    put(m, 26, 31, "b3")
    put(m, 19, 30, "b3")
    put(m, 24, 30, "b3")
    put(m, 20, 31, "b0")
    put(m, 23, 31, "b1")
    return m


def draw_seal(m, c0, r0, w, h):
    """Bone plate with the dark diamond eye seal; (c0, r0) is its bottom-left pixel."""
    for r in range(h):
        for c in range(w):
            if c in (0, w - 1) and r in (0, h - 1):
                continue
            on_rim = c in (0, w - 1) or r in (0, h - 1)
            if on_rim:
                if r == h - 1:
                    key = "sp0" if c <= w // 2 else "b1"
                elif c == 0:
                    key = "sp0" if r >= h // 2 else "b1"
                elif c == w - 1:
                    key = "sp2" if r <= h // 2 else "sp1"
                else:
                    key = "sp2"
            else:
                key = "sp1" if (c < w // 2 and r >= h // 2) else "b2"
            put(m, c0 + c, r0 + r, key)

    cx = (w - 1) / 2.0
    cy = (h - 1) / 2.0
    for r in range(1, h - 1):
        for c in range(1, w - 1):
            dx = abs(c - cx)
            dy = abs(r - cy)
            d = dx + dy
            key = None
            if d <= 2.0:
                key = "s1" if (c + r) % 2 == 0 else "s0"
            elif d <= 3.0:
                key = "s2" if (c + r) % 4 == 0 else "s0"
            elif dx >= 2.5 and dy >= 2.0:
                key = "s2"
            if key is not None:
                put(m, c0 + c, r0 + r, key)
    for r in (h - 2, h - 3):
        if (c0 + w - 2, r0 + r) in m:
            put(m, c0 + w - 2, r0 + r, "sp2")
    return m


def make_handle_seal():
    """Small bone seal plate on the lower grip (rows 16-22, cols 18-25)."""
    m = {}
    draw_seal(m, 18, 16, 8, 7)
    put(m, 18, 20, "b1")
    put(m, 25, 18, "sp2")
    return m


def make_grip():
    """Linen-wrapped grip (rows 23-29, cols 18-25) with purple ties."""
    m = {}
    shades = ["w2", "w1", "w0", "w0", "w0", "w0", "w1", "w2"]
    for r in range(23, 30):
        for c in range(18, 26):
            idx = c - 18
            key = shades[idx]
            phase = (idx + (r - 23) * 2) % 8
            if phase == 0:
                key = "w2" if idx >= 4 else "w3"
            elif phase == 1:
                key = "w1" if idx <= 4 else "w2"
            if r in (24, 25, 28, 29):
                if r in (25, 29):
                    key = "p4" if idx in (0, 7) else "p3" if idx in (1, 6) else "p2"
                else:
                    key = (
                        "p3" if idx in (0, 7) else "p2" if idx in (1, 2, 5, 6) else "p1"
                    )
                if r in (24, 28) and idx in (2, 3, 4, 5):
                    key = "p0"
            m[(c, r)] = key
    return m


# ---------------------------------------------------------------------------
# Guard (compact round boss with short swept wing quillons, rows 32-44)
# ---------------------------------------------------------------------------


def guard_boss_cells():
    cells = set()
    for r in range(32, 43):
        for c in range(16, 27):
            dx = c - CX
            dy = r - 37.0
            if dx * dx + dy * dy <= 4.3 * 4.3:
                cells.add((c, r))
    return cells


WING_ROWS = {
    34: (17, 19),
    35: (15, 18),
    36: (14, 17),
    37: (13, 16),
    38: (12, 15),
    39: (11, 14),
    40: (10, 13),
    41: (10, 12),
    42: (9, 11),
    43: (9, 10),
    44: (9, 9),
}


def make_guard():
    """Round bone boss with two swept wing quillons (rows 32-45, cols 9-34)."""
    m = {}
    boss = guard_boss_cells()
    wings = set()
    for r, (c0, c1) in WING_ROWS.items():
        for c in range(c0, c1 + 1):
            wings.add((c, r))
            wings.add((mirror_c(c), r))

    # Wings shading: light upper edge, dark underside, aged tips.
    for c, r in wings:
        above = (c, r + 1) in wings
        below = (c, r - 1) in wings
        left = (c - 1, r) in wings
        right = (c + 1, r) in wings
        if r >= 42:
            key = "b2" if not above else "b3" if not below else "b4"
        elif not below:
            key = "b4"
        elif not above:
            key = "b0" if c <= CX else "b1"
        elif not left and c < CX:
            key = "b1"
        elif not right and c > CX:
            key = "b3"
        else:
            key = "b1" if (c + r) % 2 == 0 else "b2"
        m[(c, r)] = key

    # Boss disc on top of the wing roots.
    for c, r in sorted(boss):
        above = (c, r + 1) in boss
        below = (c, r - 1) in boss
        left = (c - 1, r) in boss
        right = (c + 1, r) in boss
        if not above:
            key = "b0" if c <= 21 else "b1"
        elif not left:
            key = "b0" if r >= 36 else "b1"
        elif not below:
            key = "b3" if c <= 22 else "b4"
        elif not right:
            key = "b4" if r >= 36 else "b3"
        else:
            key = "b2" if (c + r) % 3 else "b1"
        m[(c, r)] = key

    # Cheek notches between the boss and the wing roots.
    for c, r, key in [
        (16, 35, "b4"),
        (17, 34, "b3"),
        (27, 35, "b4"),
        (26, 34, "b3"),
    ]:
        if (c, r) in m:
            put(m, c, r, key)
    return m


def make_guard_seal():
    """Raised octagonal seal plate on the guard boss (rows 34-40, cols 18-25)."""
    m = {}
    draw_seal(m, 18, 34, 8, 7)
    put(m, 18, 38, "b1")
    put(m, 25, 36, "sp2")
    return m


# ---------------------------------------------------------------------------
# Blade (rows 36..111, long slender curve)
# ---------------------------------------------------------------------------


BLADE_Y0 = 36
BLADE_Y1 = GRID_H - 1


def blade_line(r):
    """Return (c0, c1, t) for blade row r: serrated spine c0, cutting edge c1.

    The blade bows to +X (away from the holder in first person): the convex cutting edge
    faces outward and the concave serrated spine faces the player.
    """
    t = max(0.0, min(1.0, (r - BLADE_Y0) / float(BLADE_Y1 - BLADE_Y0)))
    center = CX + 5.0 * t + 10.0 * t * t
    half = 2.6 * ((1.0 - t) ** 0.70) + 0.4
    c0 = int(math.floor(center - half + 0.5))
    c1 = int(math.floor(center + half + 0.5))
    if t >= 0.97:
        c1 = c0
    if c1 < c0:
        c1 = c0
    return c0, c1, t


def make_blade():
    """Slender curved bone katana blade: serrated spine left, bright cutting edge right."""
    m = {}
    for r in range(BLADE_Y0, BLADE_Y1 + 1):
        c0, c1, t = blade_line(r)
        width = c1 - c0 + 1
        for c in range(c0, c1 + 1):
            d = c1 - c
            if c == c1:
                key = "b0"
            elif c == c1 - 1:
                key = "b0" if t > 0.72 else "b1"
            elif c == c0:
                key = "b4"
            elif c == c0 + 1:
                key = "b3"
            elif width >= 6 and c == c0 + 2 and t < 0.55:
                key = "b5"
            else:
                key = "b1" if d <= 2 else "b2"
                if (c + r * 2) % 13 == 0:
                    key = "b1" if key == "b2" else "b2"
            # Old, slightly greyer bone near the tip.
            if t > 0.9:
                if key in ("b3", "b4"):
                    key = "b3"
                elif key == "b2":
                    key = "b1"
            m[(c, r)] = key
    # A few hairline cracks near the root.
    for c, r in [(24, 47), (24, 48), (23, 48), (23, 49), (18, 45), (19, 45)]:
        if (c, r) in m:
            put(m, c, r, "b4")
    line(m, 22, 51, 22, 56, "b4")
    line(m, 26, 62, 25, 66, "b4")
    return m


def make_blade_spine():
    """Thin raised spine ridge with a fine row of bone teeth along the concave back."""
    m = {}
    for r in range(38, BLADE_Y1 - 8):
        c0, c1, t = blade_line(r)
        # Raised spine ridge: one pixel along the spine edge.
        put(m, c0, r, "b1" if r % 3 else "b2")
        # Fine teeth: one-pixel bump every second row along the spine.
        if r % 2 == 0:
            put(m, c0 - 1, r, "b1" if r % 4 == 0 else "b2")
        if r % 5 == 0 and (c0 + 1, r) in m:
            pass
    return m


def make_blade_ridge():
    """Thin raised midrib running up the blade, one pixel wide."""
    m = {}
    for r in range(40, BLADE_Y1 - 10):
        c0, c1, t = blade_line(r)
        center = CX + 5.0 * t + 10.0 * t * t
        base = int(round(center + 0.4))
        if base < c0 + 1:
            base = c0 + 1
        if base > c1 - 2:
            continue
        put(m, base, r, "b0" if r % 4 else "b1")
    return m


# ---------------------------------------------------------------------------
# Layers and icon
# ---------------------------------------------------------------------------

TRIM_SHADE = {
    "b0": "b2",
    "b1": "b3",
    "b2": "b4",
    "b3": "b5",
    "b4": "b6",
    "b5": "b6",
    "b6": "b6",
    "w0": "w2",
    "w1": "w2",
    "w2": "w3",
    "w3": "b5",
}


def bake_trim_shadow(under, trim):
    """Paint a 1-px contact shadow on ``under`` around the raised ``trim``."""
    for c, r in trim:
        for dc, dr in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nc, nr = c + dc, r + dr
            if (nc, nr) in under and (nc, nr) not in trim:
                key = under[(nc, nr)]
                if key in TRIM_SHADE:
                    under[(nc, nr)] = TRIM_SHADE[key]


def build_layers():
    guard = make_guard()
    guard_seal = make_guard_seal()
    bake_trim_shadow(guard, guard_seal)
    return [
        Layer("tassel", make_tassel(), 0.466, 0.534),
        Layer("ring", make_ring(), 0.452, 0.548),
        Layer("collars", make_collars(), 0.456, 0.544),
        Layer("handle_seal", make_handle_seal(), 0.448, 0.552),
        Layer("grip", make_grip(), 0.460, 0.540),
        Layer("blade", make_blade(), 0.485, 0.515),
        Layer("blade_spine", make_blade_spine(), 0.475, 0.525),
        Layer("blade_ridge", make_blade_ridge(), 0.480, 0.520),
        Layer("guard", guard, 0.450, 0.550),
        Layer("guard_seal", guard_seal, 0.440, 0.560),
    ]


# 16 x 16 flat inventory sprite: ready-made bone blade (sword) sprite copied as-is.
ICON_PIXELS = """
. . . . . . . . . . . 706751 706751 706751 . .
. . . . . . . . . . . 6e644e fefcf3 6b624d 6b624d .
. . . . . . . . . 6b624d 706751 6e644e fefcf3 6b624d 706751 665d48
. . . . . . . . . 706751 fefcf3 b5ac8d f7f0d6 b5ac8d e8e0c2 665d48
. . . . . . . 6e644e 706751 706751 fefcf3 e8e0c2 d2c9a9 69604b 665d48 665d48
. . . . . . . 69604b fefcf3 b5ac8d f7f0d6 d2c9a9 665d48 69604b 69604b .
. . . . . . 6e644e 706751 d2c9a9 f7f0d6 d2c9a9 665d48 69604b 69604b . .
. . . 6e644e 706751 . 6e644e fefcf3 f7f0d6 d2c9a9 665d48 e8e0c2 6b624d . . .
. . 6b624d e8e0c2 b5ac8d 706751 706751 e8e0c2 665d48 d2c9a9 6b624d 665d48 . . . .
. . . 6b624d fefcf3 d2c9a9 f7f0d6 d2c9a9 5f5642 665d48 69604b . . . . .
. . . 6e644e e8e0c2 fefcf3 b5ac8d 69604b . . . . . . . .
. . . 2e2114 8c6938 d2c9a9 e8e0c2 b5ac8d 69604b . . . . . . .
. 5f5642 514634 8c6938 2e2114 514634 514634 665d48 665d48 665d48 . . . . . .
6e644e fefcf3 f7f0d6 2e2114 . . . 665d48 665d48 . . . . . . .
6b624d b5ac8d d2c9a9 5f5642 . . . . . . . . . . . .
69604b 5f5642 5f5642 5f5642 . . . . . . . . . . . .
"""


def parse_icon_rows(text):
    rows = []
    for line in text.strip().splitlines():
        tokens = line.split()
        assert len(tokens) == 16, f"icon row has {len(tokens)} pixels: {line!r}"
        row = []
        for token in tokens:
            if token == ".":
                row.append((0, 0, 0, 0))
            else:
                row.append(
                    (
                        int(token[0:2], 16),
                        int(token[2:4], 16),
                        int(token[4:6], 16),
                        255,
                    )
                )
        rows.append(row)
    assert len(rows) == 16, f"icon has {len(rows)} rows"
    return rows


def main():
    model = VoxelModel(
        grid_w=GRID_W,
        grid_h=GRID_H,
        palette=PALETTE,
        px=PX,
        center_x=CENTER_X,
        center_z=CENTER_Z,
        background=PALETTE["b2"],
        layers=build_layers(),
    )
    stats = model.export(
        OBJ_OUT,
        TEX_OUT,
        MTL_OUT,
        material="bone",
        title="Bone blade (bone_blade)",
        object_name="bone_blade",
    )
    write_png(ICON_OUT, 16, 16, parse_icon_rows(ICON_PIXELS))
    for warning in stats["warnings"]:
        print(f"warning: {warning}")
    tex_w, tex_h = stats["texture_size"]
    print(f"texture: {TEX_OUT.relative_to(ROOT)} ({tex_w}x{tex_h})")
    print(f"icon:    {ICON_OUT.relative_to(ROOT)} (16x16)")
    print(
        f"model:   {OBJ_OUT.relative_to(ROOT)} "
        f"({stats['vertices']} verts, {stats['quads']} quads, {stats['cells']} cells)"
    )


if __name__ == "__main__":
    main()
