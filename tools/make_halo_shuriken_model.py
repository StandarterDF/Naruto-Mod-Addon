"""Builds the 3D Halo Hurricane black shuriken item model, atlas and model JSONs.

Run with the project venv:

    .venv\\Scripts\\python.exe tools\\make_halo_shuriken_model.py

The model follows the reference drawing of the weapon: four wide, angular obsidian blades with
long straight-sided sharp points and a big stepped shoulder near the hub, swept counter-clockwise
into a pinwheel; a thick octagonal ring hub with an open central hole; and four short diagonal
lugs between the blades.  It is drawn on a 64 x 64 grid (one model pixel = 0.025 blocks, so the
shuriken is 1.6 blocks across) and every part is extruded to its own thickness: the blades are
thin plates with raised bevels and a central rib, the hub ring, outer frame and inner lip step
forward to the thick hub, and the hole goes all the way through.

The flat 16 x 16 inventory icon (``textures/items/halo_hurricane_shuriken.png``) is owned by
``tools/make_weapon_icons.py`` and is not written here.

Writes:

* ``src/main/resources/assets/narutoaddon/models/weapon/halo_hurricane_shuriken.obj``
* ``src/main/resources/assets/narutoaddon/models/weapon/halo_hurricane_shuriken.mtl``
* ``src/main/resources/assets/narutoaddon/textures/items/weapons/model/halo_hurricane_shuriken_0.png``
* ``src/main/resources/assets/narutoaddon/models/item/halo_hurricane_shuriken.json``
* ``src/main/resources/assets/narutoaddon/models/item/halo_hurricane_shuriken_model.json``
* ``src/main/resources/assets/narutoaddon/models/item/halo_hurricane_shuriken_flat.json``
"""

from __future__ import annotations

import json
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
)

ITEM_ID = "halo_hurricane_shuriken"
ASSETS = ROOT / "src/main/resources/assets/narutoaddon"
MODELS = ASSETS / "models/item"

PATHS = asset_paths(ITEM_ID, ROOT)
OBJ_OUT = PATHS["obj"]
MTL_OUT = PATHS["mtl"]
ATLAS_OUT = PATHS["texture"]

GRID_W = 64
GRID_H = 64
PX = 0.025
CENTER_X = 0.5
CENTER_Z = 0.5
CX = GRID_W / 2.0
CY = GRID_H / 2.0

# Obsidian blades with cold steel bevels and a dark iron-violet hub ring.
PALETTE = {
    # Blades
    "k0": (8, 8, 11),
    "k1": (17, 18, 24),
    "k2": (26, 27, 36),
    "k3": (44, 46, 63),
    "k4": (84, 88, 116),
    "k5": (124, 129, 164),
    # Hub ring
    "r0": (10, 10, 14),
    "r1": (29, 28, 38),
    "r2": (52, 50, 70),
    "r3": (90, 88, 118),
    "r4": (128, 126, 158),
    # Atlas background
    "bg": (52, 50, 62),
}

HUB_HOLE = 2.8
HUB_OUTER = 7.3
HUB_FRAME_INNER = 5.1
HUB_LIP_OUTER = 4.4

# Canonical top blade measured from the reference front view (64 x 64 grid, row 0 at the bottom,
# hub centre between columns 31/32): row -> inclusive column span.  The convex cutting edge is on
# the left and bulges out, the right edge is concave, and the tip hooks slightly back toward the
# centre into a long sharp point.  Rows below 39 are the root tucked under the hub ring.
BLADE_ROWS = {
    62: (30, 30),
    61: (30, 31),
    60: (29, 31),
    59: (28, 31),
    58: (27, 31),
    57: (26, 31),
    56: (25, 31),
    55: (25, 30),
    54: (24, 30),
    53: (24, 30),
    52: (24, 30),
    51: (23, 30),
    50: (23, 30),
    49: (23, 30),
    48: (22, 30),
    47: (22, 30),
    46: (22, 31),
    45: (22, 31),
    44: (22, 31),
    43: (22, 31),
    42: (22, 32),
    41: (23, 32),
    40: (23, 32),
    39: ((23, 24), (28, 32)),
    38: (28, 32),
    37: (28, 32),
    36: (29, 32),
    35: (29, 31),
}
ROOT_ROW = 35
TIP_ROW = 62


def put(mask, c, r, key):
    if 0 <= c < GRID_W and 0 <= r < GRID_H:
        mask[(c, r)] = key


def rotate_ccw(c, r, steps):
    """Rotate a cell around the grid centre by 90 degrees counter-clockwise ``steps`` times."""
    for _ in range(steps % 4):
        c, r = GRID_W - 1 - r, c
    return c, r


def oct_dist(dx, dy):
    ax, ay = abs(dx), abs(dy)
    return max(ax, ay, (ax + ay) * 0.70710678)


def block_noise(c, r, size=2):
    """Deterministic blocky value noise for patchwork obsidian shading."""
    bc, br = c // size, r // size
    h = (bc * 374761393 + br * 668265263) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((h ^ (h >> 16)) & 0xFF) / 255.0


def erode_distances(cells):
    """Distance of each cell from the mask boundary: 0 on the outline, growing inward."""
    layers = {}
    current = set(cells)
    level = 0
    while current:
        boundary = {
            (c, r)
            for c, r in current
            if any(
                (c + dc, r + dr) not in current
                for dc, dr in ((1, 0), (-1, 0), (0, 1), (0, -1))
            )
        }
        for cell in current:
            layers[cell] = level
        current -= boundary
        level += 1
    return layers


def canonical_blade_cells():
    """Cells of one blade pointing up, with ``u`` across the blade and ``t`` along its length."""
    cells = {}
    for r, spans in BLADE_ROWS.items():
        if isinstance(spans[0], int):
            spans = (spans,)
        cmin = min(a for a, _ in spans)
        cmax = max(b for _, b in spans)
        width = cmax - cmin + 1
        t = (r - ROOT_ROW) / float(TIP_ROW - ROOT_ROW)
        for c0, c1 in spans:
            for c in range(c0, c1 + 1):
                u = (c - cmin + 0.5) / float(width)
                cells[(c, r)] = (u, t)
    return cells


def build_blade_layers():
    canonical = canonical_blade_cells()
    distances = erode_distances(canonical)
    base = {}
    edges = {}
    ridges = {}
    spines = {}
    for (c, r), (u, t) in canonical.items():
        dist = distances[(c, r)]
        if dist == 0:
            key = "k0"
        elif dist == 1:
            key = "k1"
        else:
            key = "k2"
            if u < 0.22 or u > 0.80:
                key = "k1"
            else:
                patch = block_noise(c, r, 2)
                if patch < 0.24:
                    key = "k1"
                elif patch > 0.79:
                    key = "k3"
        base[(c, r)] = key

        # Raised steel bevel along the convex outer edge (the left side of the top blade).
        if dist >= 1 and u < 0.30 and 0.02 < t < 0.95:
            if (u < 0.18 and dist <= 2) or (dist == 1 and u < 0.40):
                glint = (0.10 < t < 0.22) or (0.48 < t < 0.58)
                edges[(c, r)] = "k5" if glint and dist == 1 and u < 0.18 else "k4"
            else:
                edges[(c, r)] = "k3"

        # Raised central rib, broken into long lighter welded stretches.
        if dist >= 2 and 0.42 <= u <= 0.58 and 0.05 < t < 0.90:
            lit = (0.12 < t < 0.26) or (0.40 < t < 0.50) or (0.62 < t < 0.70)
            spines[(c, r)] = "k4" if lit else "k3"

        # Lower secondary ridge toward the concave inner edge.
        if dist >= 2 and 0.68 <= u <= 0.80 and 0.25 < t < 0.82:
            ridges[(c, r)] = "k3" if t < 0.55 else "k2"

    blades = {}
    blade_edges = {}
    blade_spines = {}
    blade_ridges = {}
    for step in range(4):
        for (c, r), key in base.items():
            rc, rr = rotate_ccw(c, r, step)
            put(blades, rc, rr, key)
        for (c, r), key in edges.items():
            rc, rr = rotate_ccw(c, r, step)
            put(blade_edges, rc, rr, key)
        for (c, r), key in spines.items():
            rc, rr = rotate_ccw(c, r, step)
            put(blade_spines, rc, rr, key)
        for (c, r), key in ridges.items():
            rc, rr = rotate_ccw(c, r, step)
            put(blade_ridges, rc, rr, key)
    return blades, blade_edges, blade_spines, blade_ridges


def build_hub_ring():
    mask = {}
    for r in range(GRID_H):
        dy = (r + 0.5) - CY
        for c in range(GRID_W):
            dx = (c + 0.5) - CX
            d = oct_dist(dx, dy)
            if d <= HUB_HOLE or d > HUB_OUTER + 0.1:
                continue
            light = -dx + dy
            if d > HUB_FRAME_INNER:
                key = "r1"
            elif d > HUB_LIP_OUTER:
                key = "r1" if light > 0.5 else "r0"
            elif d > 3.5:
                key = "r2"
            else:
                key = "r1"
            put(mask, c, r, key)
    return mask


def build_hub_frame():
    mask = {}
    for r in range(GRID_H):
        dy = (r + 0.5) - CY
        for c in range(GRID_W):
            dx = (c + 0.5) - CX
            d = oct_dist(dx, dy)
            if not (HUB_FRAME_INNER < d <= HUB_OUTER + 0.1):
                continue
            light = -dx + dy
            if d <= HUB_FRAME_INNER + 0.40:
                key = "r1"
            elif d > HUB_OUTER - 0.35:
                key = "r1"
            else:
                facet = int((math.atan2(dy, dx) + math.pi) / (math.pi / 4.0) + 0.5) % 8
                if light > 3.0:
                    key = "r4"
                elif light > 0.5 or facet % 2 == 0:
                    key = "r3"
                else:
                    key = "r2"
            put(mask, c, r, key)
    return mask


def build_hub_lip():
    mask = {}
    for r in range(GRID_H):
        dy = (r + 0.5) - CY
        for c in range(GRID_W):
            dx = (c + 0.5) - CX
            d = oct_dist(dx, dy)
            if not (HUB_HOLE < d <= HUB_LIP_OUTER):
                continue
            light = -dx + dy
            if d <= HUB_HOLE + 0.85:
                key = "r4" if light > 0.0 else "r3"
            elif d <= HUB_LIP_OUTER - 0.35:
                key = "r3" if light > -0.5 else "r2"
            else:
                key = "r1"
            put(mask, c, r, key)
    return mask


def build_hub_lugs():
    """Four short diagonal fins between the blades, reaching the Ø120 circle."""
    canonical = {}
    start, end = 5.2, 12.2
    diagonal = 0.70710678
    for r in range(GRID_H):
        dy = (r + 0.5) - CY
        for c in range(GRID_W):
            dx = (c + 0.5) - CX
            along = (dx + dy) * diagonal
            if along < start or along > end:
                continue
            t = (along - start) / (end - start)
            across = (-dx + dy) * diagonal
            center = 0.90 * (t**1.4)
            half = max(0.35, 2.3 * ((1.0 - t) ** 1.15))
            if abs(across - center) <= half:
                canonical[(c, r)] = ((across - center) / half, t)
    distances = erode_distances(canonical)
    keys = {}
    for (c, r), (side, t) in canonical.items():
        dist = distances[(c, r)]
        if dist == 0:
            key = "r1" if side > 0.05 else "r0"
        elif side > 0.15:
            key = "r4" if dist == 1 else "r3"
        elif side < -0.30:
            key = "r1"
        else:
            key = "r2"
        keys[(c, r)] = key
    mask = {}
    for step in range(4):
        for (c, r), key in keys.items():
            rc, rr = rotate_ccw(c, r, step)
            put(mask, rc, rr, key)
    return mask


def build_layers():
    blades, edges, spines, ridges = build_blade_layers()
    return [
        Layer("blades", blades, 0.480, 0.520),
        Layer("blade_trail_ridges", ridges, 0.475, 0.525),
        Layer("blade_edges", edges, 0.471, 0.529),
        Layer("blade_spines", spines, 0.462, 0.538),
        Layer("hub_lugs", build_hub_lugs(), 0.466, 0.534),
        Layer("hub_ring", build_hub_ring(), 0.458, 0.542),
        Layer("hub_frame", build_hub_frame(), 0.443, 0.557),
        Layer("hub_lip", build_hub_lip(), 0.432, 0.568),
    ]


# ---------------------------------------------------------------------------
# Model JSONs
# ---------------------------------------------------------------------------

MODEL_TEXTURE = f"narutoaddon:items/weapons/model/{ITEM_ID}_0"
ICON_TEXTURE = f"narutoaddon:items/{ITEM_ID}"

DISPLAY = {
    "thirdperson_righthand": {
        "rotation": [0, -55, 20],
        "translation": [0.0, 2.4, 0.0],
        "scale": [0.52, 0.52, 0.52],
    },
    "thirdperson_lefthand": {
        "rotation": [0, 55, -20],
        "translation": [0.0, 2.4, 0.0],
        "scale": [0.52, 0.52, 0.52],
    },
    "firstperson_righthand": {
        "rotation": [10, -48, 14],
        "translation": [-3.6, 1.8, -3.8],
        "scale": [0.50, 0.50, 0.50],
    },
    "firstperson_lefthand": {
        "rotation": [10, 48, -14],
        "translation": [-3.6, 1.8, -3.8],
        "scale": [0.50, 0.50, 0.50],
    },
    "ground": {
        "rotation": [0, 0, 0],
        "translation": [0, 2, 0],
        "scale": [0.5, 0.5, 0.5],
    },
    "fixed": {
        "rotation": [0, 180, 0],
        "translation": [0, 0, 0],
        "scale": [1, 1, 1],
    },
}


def write_json_models():
    wrapper = {
        "parent": "forge:item/default",
        "loader": "forge:separate_transforms",
        "textures": {"particle": ICON_TEXTURE},
        "base": {"parent": f"narutoaddon:item/{ITEM_ID}_model"},
        "perspectives": {
            "gui": {"parent": f"narutoaddon:item/{ITEM_ID}_flat"},
            "ground": {"parent": f"narutoaddon:item/{ITEM_ID}_flat"},
            "fixed": {"parent": f"narutoaddon:item/{ITEM_ID}_flat"},
        },
    }
    model = {
        "credit": "3D four-bladed Halo Hurricane black shuriken, generated by tools/make_halo_shuriken_model.py",
        "loader": "forge:obj",
        "model": f"narutoaddon:models/weapon/{ITEM_ID}.obj",
        "flip_v": True,
        "automatic_culling": False,
        "shade_quads": True,
        "emissive_ambient": False,
        "textures": {"atlas": MODEL_TEXTURE, "particle": ICON_TEXTURE},
        "display": DISPLAY,
    }
    flat = {
        "parent": "item/handheld",
        "textures": {"layer0": ICON_TEXTURE},
    }
    MODELS.mkdir(parents=True, exist_ok=True)
    for name, data in (
        (f"{ITEM_ID}.json", wrapper),
        (f"{ITEM_ID}_model.json", model),
        (f"{ITEM_ID}_flat.json", flat),
    ):
        (MODELS / name).write_text(
            json.dumps(data, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
            newline="\n",
        )


def main():
    model = VoxelModel(
        grid_w=GRID_W,
        grid_h=GRID_H,
        palette=PALETTE,
        px=PX,
        center_x=CENTER_X,
        center_z=CENTER_Z,
        background=PALETTE["bg"],
        layers=build_layers(),
    )
    stats = model.export(
        OBJ_OUT,
        ATLAS_OUT,
        MTL_OUT,
        material="atlas",
        title="Halo Hurricane black shuriken (halo_hurricane_shuriken)",
        object_name=ITEM_ID,
    )
    write_json_models()
    for warning in stats["warnings"]:
        print(f"warning: {warning}")
    tex_w, tex_h = stats["texture_size"]
    print(f"texture: {ATLAS_OUT.relative_to(ROOT)} ({tex_w}x{tex_h})")
    print(
        f"model:   {OBJ_OUT.relative_to(ROOT)} "
        f"({stats['vertices']} verts, {stats['quads']} quads, {stats['cells']} cells)"
    )


if __name__ == "__main__":
    main()
