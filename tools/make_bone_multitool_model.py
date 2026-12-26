"""Builds the 3D bone multitool item model, texture atlas and flat GUI icon.

Run with the project venv:

    .venv\\Scripts\\python.exe tools\\make_bone_multitool_model.py

This is the reference generator for the project skill ``item-model-3d``: it uses the reusable
``voxel_model`` library from ``.opencode/skills/item-model-3d/scripts/`` and keeps only the
bone multitool artwork (palette, pixel masks, layer depths, icon) in this file.

Writes:

* ``src/main/resources/assets/narutoaddon/models/weapon/bone_multitool.obj``
* ``src/main/resources/assets/narutoaddon/models/weapon/bone_multitool.mtl``
* ``src/main/resources/assets/narutoaddon/textures/items/weapons/model/bone_multitool_0.png``
* ``src/main/resources/assets/narutoaddon/textures/items/weapons/bone_multitool.png``

The weapon is drawn on a 52 x 96 grid (one model pixel = 0.025 blocks, so it is 2.4 blocks
tall and 1.25 blocks wide like the concept sheet's 660 x 1250 mm proportions).  The handle
axis sits on the grid centre (cols 25/26): the tall broad axe blade hangs to the left, the
stepped pick arm reaches to the right, the shovel head crowns the spine, the curved hoe
claw hangs off the lower seal, and two crossed bone straps (X brace) lock the head to the
vertebrae-wrapped handle.  Blades are extruded thin, the X brace and raised shovel tongue
sit proud, and the seals, spine and ring are the thickest parts.
"""

import sys
from collections import deque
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

PATHS = asset_paths("bone_multitool", ROOT)
OBJ_OUT = PATHS["obj"]
MTL_OUT = PATHS["mtl"]
TEX_OUT = PATHS["texture"]
ICON_OUT = PATHS["icon"]

# 16 x 16 flat inventory sprite: ready-made X-shaped bone multitool icon copied from the
# transparent source image (scaled down to the legacy 16x16 sprite).
ICON_PIXELS = """
. . . . . . . . . . . . . 615947 615b47 .
. . . . . 605946 625a47 . . . . 615a47 fff9e8 dad0ab dad1ad 40392d
. . . . . . 3d372c fff9e7 fffae8 . 3c382a dbd0ae aea282 aa9f7f e5dab9 3f3a2e
. . . . . . . 3e3a2c c7b68c f5ebc9 3d392c d2c7a2 f5ecc8 aea082 f6edca .
. . . . . . . 3d392c c7b489 655d49 dbd1af e4d9b9 a5987a dbceab 403b2d .
. . . . . . . . . 635e49 fff9e9 c9b78e 3e392c 3b382c . .
. . . . . . . . 645d48 655d49 655d48 675f4c c8b78b . . .
. . . . . . . f5ecce f5eac7 423c2f . c7b68c c9b88d e3d8b7 e0d5b2 3e3a2c
. . . . . . 645c49 f4e9c8 cab992 . . 413c2d c8b88d c5b58d f5ebca 403c2e
. . . fff8e5 635d49 615b46 f4ebc9 3e392c . . . 433d2e e3d6b4 b2a887 fffae9 .
. . . 655c49 e4d9b5 635d49 3c372c . . . . dbcfad dcd1af fffae8 . .
. . . 9d6a31 66411b c7b588 3f3a2b . . . fff9e8 fff9e8 403b2d . . .
. . 5a3818 643d1b 7d5327 3e382c c8b98d . . . 3e3a2d 3d382b . . . .
625b49 f5ecca 67411e 3b240d . . . . . . . . . . . .
. 81775e e7dbb9 . . . . . . . . . . . . .
. . 3c382b . . . . . . . . . . . . .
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


GRID_W = 52
GRID_H = 96
PX = 0.025
CENTER_X = 0.5
CENTER_Z = 0.5

# Warm ivory bone, muted linen wrappings, purple grip, dark seal ink and crimson tassel.
PALETTE = {
    # Bone
    "b0": (253, 251, 244),
    "b1": (244, 240, 228),
    "b2": (229, 224, 209),
    "b3": (211, 204, 187),
    "b4": (188, 180, 162),
    "b5": (160, 152, 134),
    "b6": (128, 120, 104),
    "bc1": (232, 230, 222),
    "bc2": (210, 208, 199),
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
    # Purple grip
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


def rows_to_cells(row_spans):
    cells = set()
    for r, spans in row_spans.items():
        if isinstance(spans[0], int):
            spans = [spans]
        for c0, c1 in spans:
            for c in range(c0, c1 + 1):
                cells.add((c, r))
    return cells


def edge_depth(cells):
    """4-neighbour BFS distance from the patch border (0 = border cell)."""
    dist = {}
    q = deque()
    for c, r in cells:
        if any(
            (c + dc, r + dr) not in cells
            for dc, dr in ((1, 0), (-1, 0), (0, 1), (0, -1))
        ):
            dist[(c, r)] = 0
            q.append((c, r))
    while q:
        c, r = q.popleft()
        for dc, dr in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nb = (c + dc, r + dr)
            if nb in cells and nb not in dist:
                dist[nb] = dist[(c, r)] + 1
                q.append(nb)
    return dist


def draw_lug(m, c0, c1, r0, r1):
    """A small vertebra wing knob (light top, dark underside)."""
    for r in range(r0, r1 + 1):
        for c in range(c0, c1 + 1):
            if r == r1:
                key = "b1" if c == c0 else "b0"
            elif r == r0:
                key = "b4" if c == c0 else "b3"
            else:
                key = "b2" if c == c0 else "b1"
            put(m, c, r, key)


# ---------------------------------------------------------------------------
# Handle parts (cols centred on the 25/26 axis)
# ---------------------------------------------------------------------------


def make_tassel():
    """Crimson tassel with a purple tie under the ring (rows 0-10, cols 23-28)."""
    m = {}
    # Two crimson ribbon tails (rows 0-5), tapering to a point at the bottom.
    for r in range(0, 6):
        cells = [(23, "r2"), (24, "r3"), (26, "r3"), (27, "r2")]
        if r == 0:
            cells = [(24, "r3"), (26, "r3")]
        elif r == 1:
            cells = [(23, "r2"), (24, "r3"), (26, "r3"), (27, "r2")]
        elif r >= 4:
            cells = [(23, "r1"), (24, "r2"), (26, "r2"), (27, "r1")]
        for c, key in cells:
            put(m, c, r, key)
    # Purple tie band (row 6).
    for c, key in (
        (23, "p3"),
        (24, "p2"),
        (25, "p1"),
        (26, "p1"),
        (27, "p2"),
        (28, "p4"),
    ):
        put(m, c, 6, key)
    # Wrapped stem between tie and ring (rows 7-10, cols 24-27).
    stem = [
        (7, ((24, "p4"), (25, "p3"), (26, "p3"), (27, "p4"))),
        (8, ((24, "p3"), (25, "p2"), (26, "p2"), (27, "p4"))),
        (9, ((24, "p3"), (25, "p1"), (26, "p2"), (27, "p4"))),
        (10, ((24, "p4"), (25, "p3"), (26, "p3"), (27, "p5"))),
    ]
    for r, cells in stem:
        for c, key in cells:
            put(m, c, r, key)
    return m


def make_ring():
    """Chunky rounded bone kunai ring (rows 11-20, cols 21-30)."""
    outer_rows = {
        20: (23, 28),
        19: (22, 29),
        18: (21, 30),
        17: (21, 30),
        16: (21, 30),
        15: (21, 30),
        14: (21, 30),
        13: (22, 29),
        12: (22, 29),
        11: (23, 28),
    }
    hole_rows = {
        18: (25, 27),
        17: (23, 28),
        16: (23, 28),
        15: (23, 28),
        14: (24, 27),
    }
    cells = set()
    for r, (c0, c1) in outer_rows.items():
        h0, h1 = hole_rows.get(r, (None, None))
        for c in range(c0, c1 + 1):
            if h0 is not None and h0 <= c <= h1:
                continue
            cells.add((c, r))
    m = {}
    for c, r in cells:
        above = (c, r + 1) in cells
        below = (c, r - 1) in cells
        left = (c - 1, r) in cells
        right = (c + 1, r) in cells
        if not above:
            key = "b0" if c <= 25 else "b1"
        elif not left:
            key = "b1" if r >= 15 else "b0"
        elif not below:
            key = "b3" if c <= 26 else "b4"
        elif not right:
            key = "b3" if r <= 15 else "b4"
        else:
            key = "b2"
            if r >= 16 and c <= 24:
                key = "b1"
            elif r <= 13 and c >= 26:
                key = "b3"
        m[(c, r)] = key
    # Inner hole rim: shadow under the top lip, light on the bottom lip.
    for c in range(24, 28):
        if (c, 18) in cells:
            put(m, c, 18, "b4" if c <= 25 else "b3")
        if (c, 13) in cells:
            put(m, c, 13, "b1")
    for r in range(14, 18):
        if (22, r) in cells:
            put(m, 22, r, "b3")
        if (29, r) in cells:
            put(m, 29, r, "b1")
    for c, r, key in [(22, 14, "b3"), (23, 12, "b4"), (29, 14, "b2"), (29, 18, "b4")]:
        if (c, r) in cells:
            put(m, c, r, key)
    put(m, 25, 12, "b2")
    return m


def make_ferrules():
    """Bone collar between ring and grip (row 21, cols 22-29)."""
    m = {}
    span(m, 21, 22, 29, "b1")
    for c, key in (
        (22, "b3"),
        (23, "b2"),
        (24, "b1"),
        (25, "b0"),
        (26, "b0"),
        (27, "b1"),
        (28, "b2"),
        (29, "b4"),
    ):
        put(m, c, 21, key)
    return m


def make_grip():
    """Purple wrapped grip (rows 22-35, cols 23-28)."""
    m = {}
    for r in range(22, 36):
        for c in range(23, 29):
            idx = c - 23
            base = ["p4", "p3", "p1", "p1", "p2", "p4"][idx]
            phase = (idx + (r - 22) * 2) % 6
            if phase == 0:
                base = "p5" if idx >= 3 else "p4"
            elif phase == 1:
                base = "p2" if idx <= 2 else "p3"
            elif phase == 4 and idx in (1, 2, 3, 4):
                base = "p0"
            if r == 22:
                base = "p4" if idx in (0, 5) else "p2"
            if r == 35:
                base = "p4" if idx in (0, 5) else "p3"
            m[(c, r)] = base
    return m


def make_grip_bands():
    """Two darker leather straps wrapped around the grip (cols 22-29)."""
    m = {}
    for r0 in (26, 32):
        for r in (r0, r0 + 1):
            for c in range(22, 30):
                idx = c - 22
                if r == r0:
                    key = "p4" if idx in (0, 7) else "p3"
                else:
                    key = "p5" if idx in (0, 7) else "p4"
                put(m, c, r, key)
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
            if d <= 1.0:
                key = "s1" if (c + r) % 2 == 0 else "s0"
            elif d == 3.0:
                key = "s0"
            elif (dx == 3.5 and dy == 0.5) or (dx == 0.5 and dy == 3.5):
                key = "s2"
            elif (dx == 2.5 and dy == 1.5) or (dx == 1.5 and dy == 2.5):
                key = "s0" if (c + r) % 2 == 0 else "s2"
            if key is not None:
                put(m, c0 + c, r0 + r, key)
    # Darker upper-right rim for a chiselled plate.
    for r in (h - 2, h - 3):
        if (c0 + w - 2, r0 + r) in m:
            put(m, c0 + w - 2, r0 + r, "sp2")
    return m


def make_lower_seal():
    """Lower seal plate with side lugs (rows 36-43, cols 20-31)."""
    m = {}
    draw_seal(m, 22, 36, 8, 8)
    draw_lug(m, 20, 21, 39, 41)
    draw_lug(m, 30, 31, 39, 41)
    put(m, 22, 41, "b1")
    put(m, 29, 38, "sp2")
    return m


def make_upper_seal():
    """Upper seal plate with side lugs (rows 61-68, cols 20-31)."""
    m = {}
    draw_seal(m, 22, 61, 8, 8)
    draw_lug(m, 20, 21, 64, 66)
    draw_lug(m, 30, 31, 64, 66)
    put(m, 22, 66, "b1")
    put(m, 29, 63, "sp2")
    return m


def make_spine():
    """Vertebrae column wrapped in crossed linen bandages (rows 44-60, cols 23-28)."""
    m = {}
    for r in range(44, 61):
        for c in range(23, 29):
            idx = c - 23
            if r == 60:
                key = ["b4", "b2", "b1", "b0", "b1", "b4"][idx]
            else:
                seg = (r - 44) % 3
                if seg == 0:
                    key = ["b5", "b4", "b4", "b4", "b4", "b5"][idx]
                elif seg == 1:
                    key = ["b4", "b2", "b1", "b1", "b2", "b4"][idx]
                else:
                    key = ["b4", "b1", "b0", "b0", "b1", "b4"][idx]
            m[(c, r)] = key
    # Vertebra wing knobs.
    for r0 in (44, 48, 52, 56):
        draw_lug(m, 21, 22, r0, r0 + 1)
        draw_lug(m, 29, 30, r0, r0 + 1)
    draw_lug(m, 21, 22, 60, 60)
    draw_lug(m, 29, 30, 60, 60)

    # Linen bandages: two thin X wraps crossing the column.
    def cloth_x(top_row, bottom_row):
        band = {}
        height = bottom_row - top_row
        for c in range(23, 29):
            r_up = top_row + int(round((c - 23) * height / 5.0))
            r_down = bottom_row - int(round((c - 23) * height / 5.0))
            band.setdefault((c, r_up), set()).add("a")
            band.setdefault((c, r_down), set()).add("b")
        # Darken the bone directly under the cloth so it reads as a raised strip.
        for c, r in list(band):
            for dc, dr in ((0, -1), (1, -1), (1, 0)):
                nc, nr = c + dc, r + dr
                if (nc, nr) not in band and 23 <= nc <= 28 and 44 <= nr <= 60:
                    put(m, nc, nr, "b5")
        for (c, r), kinds in band.items():
            if not (23 <= c <= 28 and 44 <= r <= 60):
                continue
            if "a" in kinds and "b" in kinds:
                put(m, c, r, "w0")
            else:
                put(m, c, r, "w1" if (c + r) % 2 else "w0")

    cloth_x(45, 51)
    cloth_x(52, 58)
    # Horizontal binding cords at the joints.
    span(m, 44, 23, 28, "w2")
    span(m, 51, 23, 28, "w2")
    span(m, 52, 23, 28, "w2")
    span(m, 59, 23, 28, "w2")
    for c in (23, 28):
        for r in (44, 51, 52, 59):
            put(m, c, r, "w3")
    return m


def make_hoe_claw():
    """Curved bone hoe claw hanging left of the lower seal (rows 30-40, cols 9-22)."""
    claw_rows = {
        40: (17, 22),
        39: (15, 21),
        38: (13, 21),
        37: (11, 21),
        36: (10, 15),
        35: (10, 14),
        34: (10, 13),
        33: (9, 12),
        32: (9, 11),
        31: (9, 10),
        30: (9, 10),
    }
    cells = rows_to_cells(claw_rows)
    m = {}
    for c, r in cells:
        above = (c, r + 1) in cells
        below = (c, r - 1) in cells
        left = (c - 1, r) in cells
        right = (c + 1, r) in cells
        if not left:
            key = "b0" if r >= 32 else "b3"
        elif not above:
            key = "b1" if r >= 33 else "b3"
        elif not right:
            key = "b4" if r >= 34 else "b3"
        elif not below:
            key = "b4"
        else:
            key = "b2"
            if r >= 37 and c >= 15:
                key = "b1"
            elif r <= 33:
                key = "b3"
        # Root cells that tuck behind the seal edge are shaded.
        if c >= 19 and r <= 40:
            key = "b3" if (c + r) % 2 else "b4"
        m[(c, r)] = key
    put(m, 10, 30, "b4")
    put(m, 11, 34, "b1")
    return m


# ---------------------------------------------------------------------------
# Head: axe, shovel, pick arm, trim
# ---------------------------------------------------------------------------

# Tall bearded cleaver: top horn at rows 80-84, cutting edge hanging to row 53.
AXE_ROWS = {
    84: (5, 6),
    83: (4, 6),
    82: (3, 6),
    81: (3, 6),
    80: (3, 8),
    79: (3, 9),
    78: (3, 9),
    77: (2, 10),
    76: (2, 12),
    75: (2, 23),
    74: (2, 23),
    73: (2, 23),
    72: (2, 23),
    71: (2, 23),
    70: (2, 22),
    69: (2, 20),
    68: (2, 18),
    67: (3, 13),
    66: (4, 13),
    65: (4, 12),
    64: (3, 11),
    63: (3, 11),
    62: (4, 10),
    61: (5, 10),
    60: (5, 10),
    59: (6, 10),
    58: (6, 10),
    57: (6, 11),
    56: (7, 11),
    55: (8, 11),
    54: (9, 11),
    53: (10, 11),
}

SHOVEL_ROWS = {
    95: (24, 28),
    94: (23, 29),
    93: (22, 30),
    92: (21, 31),
    91: (20, 32),
    90: (19, 33),
    89: (18, 33),
    88: (18, 33),
    87: (18, 33),
    86: (18, 33),
    85: (18, 33),
    84: (18, 33),
    83: (18, 33),
    82: (18, 33),
    81: (18, 33),
    80: (18, 33),
}

ARM_ROWS = {
    76: (32, 39),
    75: (32, 39),
    74: (32, 43),
    73: (32, 43),
    72: (32, 47),
    71: (32, 47),
    70: ((32, 39), (44, 51)),
    69: (48, 51),
}


def make_head_plates():
    """Axe blade, shovel head, right pick arm and the neck behind the X brace."""
    m = {}

    # ---- Tall bearded axe blade (cols 2..23, rows 53..84) ----
    axe_cells = rows_to_cells(AXE_ROWS)
    for c, r in axe_cells:
        c0, c1 = AXE_ROWS[r]
        dist_edge = c - c0
        above = (c, r + 1) in axe_cells
        below = (c, r - 1) in axe_cells
        left = (c - 1, r) in axe_cells
        right = (c + 1, r) in axe_cells
        if not left:
            key = "b0"
        elif not above:
            key = "b0" if r >= 77 else "b1"
        elif not below:
            key = "b4" if r <= 57 else "b3"
        elif 69 <= r <= 75 and c >= 13:
            # Horizontal socket bar that joins the axe to the X brace: kept
            # recessed and darker so the bright X straps read clearly on top.
            if r >= 74:
                key = "b2" if r == 75 else "b3"
            elif r <= 70:
                key = "b5" if r == 69 else "b4"
            else:
                key = "b4" if (c + r) % 2 else "b3"
        elif not right:
            key = "b4"
        elif dist_edge == 1:
            key = "b0"
        elif dist_edge == 2:
            key = "b0"
        elif dist_edge == 3:
            key = "b1"
        elif dist_edge == 4:
            key = "b1"
        elif dist_edge == 5:
            key = "b5"
        else:
            key = "b2"
            if 8 <= c <= 13 and 73 <= r <= 77:
                key = "b1" if (c + r) % 2 == 0 else "b2"
            elif r >= 74 and c <= 15:
                key = "b1"
            elif r <= 64 and c >= 8:
                key = "b3"
            elif r <= 60:
                key = "b3" if c >= 7 else "b2"
        m[(c, r)] = key
    # Small chipped dents on the cutting edge.
    for c, r, key in [(3, 60, "b4"), (6, 56, "b4"), (10, 53, "b3")]:
        if (c, r) in axe_cells:
            put(m, c, r, key)
    # Carved cracks and incised squares across the flat blade face.
    line(m, 13, 76, 9, 72, "b4")
    line(m, 9, 65, 6, 63, "b4")
    line(m, 11, 81, 9, 79, "b3")
    for sc, sr in ((14, 72), (15, 74), (11, 69), (12, 68)):
        if (sc, sr) in axe_cells:
            put(m, sc, sr, "b3")
    put(m, 10, 71, "b0")
    put(m, 7, 67, "b1")
    put(m, 4, 78, "b1")

    # ---- Broad rounded shovel head (cols 18..33, rows 80..95) ----
    shovel_cells = rows_to_cells(SHOVEL_ROWS)
    depth = edge_depth(shovel_cells)
    for c, r in shovel_cells:
        above = (c, r + 1) in shovel_cells
        below = (c, r - 1) in shovel_cells
        left = (c - 1, r) in shovel_cells
        right = (c + 1, r) in shovel_cells
        d = depth[(c, r)]
        if d == 0:
            if not above:
                key = "b0"
            elif not left:
                key = "b0" if r >= 83 else "b1"
            elif not right:
                key = "b4" if r <= 88 else "b3"
            else:
                key = "b4" if c >= 26 else "b3"
        elif d == 1:
            if not above or not left:
                key = "b1"
            elif not right or not below:
                key = "b3"
            else:
                key = "b2"
        elif d == 2:
            key = "b1" if r >= 90 else "b3"
        else:
            key = "b2"
            if r >= 88 and c <= 25:
                key = "b1"
            elif r <= 86 or c >= 27:
                key = "b3"
        m[(c, r)] = key

    # ---- Neck core behind the X brace (cols 23..28, rows 69..79) ----
    for r in range(69, 80):
        for c in range(23, 29):
            if c in (23, 28):
                key = "b5"
            elif c in (24, 27):
                key = "b4"
            elif c == 25:
                key = "b3"
            else:
                key = "b3"
            m[(c, r)] = key

    # ---- Stepped right pick arm (cols 32..51, rows 69..76) ----
    arm_cells = rows_to_cells(ARM_ROWS)
    for c, r in arm_cells:
        above = (c, r + 1) in arm_cells
        below = (c, r - 1) in arm_cells
        left = (c - 1, r) in arm_cells
        right = (c + 1, r) in arm_cells
        if not above:
            key = "b0" if c >= 40 else "b1"
        elif not right:
            key = "b0" if r <= 70 else "b1"
        elif not below:
            key = "b4"
        elif not left:
            key = "b3"
        else:
            if c <= 39:
                # Root block: slightly recessed face so the X tips pop.
                key = "b2"
                if r >= 75:
                    key = "b1"
            else:
                key = "b2"
                if r >= 72 and c <= 44:
                    key = "b1"
                elif r <= 71 and c >= 44:
                    key = "b0" if c >= 49 else "b1"
                elif c >= 44 and r == 72:
                    key = "b3"
            if c == 40 and 70 <= r <= 74:
                key = "b3"
        m[(c, r)] = key
    # Carved socket square on the arm root block.
    line(m, 34, 71, 34, 74, "b3")
    line(m, 34, 74, 37, 74, "b3")
    line(m, 37, 72, 37, 74, "b4")
    line(m, 35, 72, 36, 72, "b4")
    put(m, 35, 73, "b1")
    put(m, 36, 73, "b1")
    put(m, 50, 70, "b0")
    return m


def make_head_trim():
    """Crossed X brace and the raised shovel tongue."""
    m = {}

    # ---- Crossed bone X brace (cols 19..32, rows 69..78) ----
    marks = {}
    for c in range(19, 33):
        t = (c - 19) / 13.0
        r_a = int(round(70 + t * 7))
        r_b = int(round(77 - t * 7))
        for off in (-1, 0, 1):
            marks.setdefault((c, r_a + off), set()).add(off)
            marks.setdefault((c, r_b + off), set()).add(off)
    for (c, r), offsets in marks.items():
        if not (69 <= r <= 78):
            continue
        if len(offsets) > 1:
            best = min(offsets)
            if best == -1:
                key = "b0"
            elif best == 0:
                key = "b0"
            else:
                key = "b3"
        else:
            off = next(iter(offsets))
            if off == -1:
                key = "b0"
            elif off == 0:
                key = "b1"
            else:
                key = "b4"
        put(m, c, r, key)

    # ---- Raised shovel tongue inside the head (cols 23..28, rows 80..85) ----
    for r in range(80, 86):
        for c in range(23, 29):
            if c == 23:
                key = "b1"
            elif c == 28:
                key = "b3"
            else:
                key = "b2"
            if r == 85:
                key = "b0" if c <= 26 else "b1"
            if r == 80:
                key = "b3" if c >= 25 else "b2"
            put(m, c, r, key)
    return m


TRIM_SHADE = {
    "b0": "b2",
    "b1": "b3",
    "b2": "b4",
    "b3": "b5",
    "b4": "b6",
    "b5": "b6",
    "b6": "b6",
    "bc1": "bc2",
    "bc2": "b4",
    "w0": "w2",
    "w1": "w2",
    "w2": "w3",
    "w3": "b5",
}


def bake_trim_shadow(plates, trim):
    """Paint a 1-px contact shadow on the plates around the raised trim."""
    for c, r in trim:
        for dc, dr in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nc, nr = c + dc, r + dr
            if (nc, nr) in plates and (nc, nr) not in trim:
                key = plates[(nc, nr)]
                if key in TRIM_SHADE:
                    plates[(nc, nr)] = TRIM_SHADE[key]


def build_layers():
    head_plates = make_head_plates()
    head_trim = make_head_trim()
    bake_trim_shadow(head_plates, head_trim)
    layers = []
    layers.append(Layer("tassel", make_tassel(), 0.488, 0.512))
    layers.append(Layer("ring", make_ring(), 0.466, 0.534))
    layers.append(Layer("ferrules", make_ferrules(), 0.462, 0.538))
    layers.append(Layer("grip", make_grip(), 0.470, 0.530))
    layers.append(Layer("grip_bands", make_grip_bands(), 0.460, 0.540))
    layers.append(Layer("lower_seal", make_lower_seal(), 0.446, 0.554))
    layers.append(Layer("claw", make_hoe_claw(), 0.480, 0.520))
    layers.append(Layer("spine", make_spine(), 0.452, 0.548))
    layers.append(Layer("upper_seal", make_upper_seal(), 0.442, 0.558))
    layers.append(Layer("head_plates", head_plates, 0.484, 0.516))
    layers.append(Layer("head_trim", head_trim, 0.472, 0.528))
    return layers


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
        title="Bone multitool (bone_multitool)",
        object_name="bone_multitool",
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
