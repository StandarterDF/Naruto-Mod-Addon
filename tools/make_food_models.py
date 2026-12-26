#!/usr/bin/env python3
"""Build 3D food item models (OBJ + atlas), flat 16x16 icons and item JSONs.

Run from the project root with the project venv:
    .\\.venv\\Scripts\\python.exe tools\\make_food_models.py

The generated item JSONs follow the project's ``item-model-3d`` skill:
  * in hand / on a mob   -> <id>_model.json (forge:obj, true 3D voxel bowls/food)
  * GUI, ground, frame   -> <id>_flat.json  (16x16 flat icon, item/generated)

Outputs per item:
  * models/item/<id>.json, <id>_model.json, <id>_flat.json
  * models/item/<id>.obj, <id>.mtl
  * textures/items/food/<id>_model.png  (RGBA atlas used by the OBJ)
  * textures/items/food/<id>.png (or textures/items/ramen.png) - flat icon
"""

from __future__ import annotations

import json
import math
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SKILL_SCRIPTS = ROOT / ".opencode/skills/item-model-3d/scripts"
sys.path.insert(0, str(SKILL_SCRIPTS))

from voxel_model import fmt_number, write_mtl  # noqa: E402

ASSETS = ROOT / "src/main/resources/assets/narutoaddon"
MODELS = ASSETS / "models/item"
TEX = ASSETS / "textures/items"
OUT_MODEL_DIR = TEX / "food"

CENTER = 8.0
TEX_PAD = 1
PACK_WIDTH = 128


# ---------------------------------------------------------------------------
# Colour / texture helpers
# ---------------------------------------------------------------------------


def rgb(value: str):
    value = value.lstrip("#")
    return tuple(int(value[i : i + 2], 16) for i in (0, 2, 4))


def mottled(
    size,
    base: str,
    light: str,
    dark: str,
    seed: int = 0,
    cluster: int = 2,
    light_p: float = 0.14,
    dark_p: float = 0.14,
):
    """Tile with blocky patches and a few single-pixel speckles."""
    width, height = (size, size) if isinstance(size, int) else size
    base_c, light_c, dark_c = rgb(base), rgb(light), rgb(dark)
    img = Image.new("RGBA", (width, height), base_c + (255,))
    px = img.load()
    rng = random.Random(seed)
    gw = max(1, (width + cluster - 1) // cluster)
    gh = max(1, (height + cluster - 1) // cluster)
    grid = [[rng.random() for _ in range(gw)] for _ in range(gh)]
    for y in range(height):
        for x in range(width):
            value = grid[y // cluster][x // cluster] * 0.75 + rng.random() * 0.25
            if value < dark_p:
                col = dark_c
            elif value > 1.0 - light_p:
                col = light_c
            else:
                col = base_c
            px[x, y] = col + (255,)
    return img


def put_px(px, x, y, color, w, h):
    if 0 <= x < w and 0 <= y < h:
        px[x, y] = color + (255,)


def draw_scallion(px, x, y, w, h, dark: str, light: str, small=False):
    dark_c, light_c = rgb(dark), rgb(light)
    if small:
        for dx, dy, col in (
            (0, 0, dark_c),
            (1, 0, light_c),
            (0, 1, light_c),
            (1, 1, dark_c),
        ):
            put_px(px, x + dx, y + dy, col, w, h)
        return
    for dx, dy in ((1, 0), (0, 1), (2, 1), (1, 2)):
        put_px(px, x + dx, y + dy, dark_c, w, h)
    put_px(px, x + 1, y + 1, light_c, w, h)


def broth_tile(
    size: int,
    palette: dict,
    seed: int,
    swirls: int = 2,
    scallions: int = 5,
    small_scallions: int = 3,
    chunks: int = 0,
):
    """Top-down bowl surface: radial broth ramp, noodle swirls and toppings."""
    ramp = [rgb(palette[k]) for k in ("edge", "dark", "base", "light", "highlight")]
    edge_c, dark_c, base_c, light_c, high_c = ramp
    img = Image.new("RGBA", (size, size), base_c + (255,))
    px = img.load()
    rng = random.Random(seed)
    half = size / 2.0
    # low-frequency variation to avoid a sterile uniform fill
    wave_phase = rng.random() * math.tau
    for y in range(size):
        for x in range(size):
            edge_dist = min(x, y, size - 1 - x, size - 1 - y)
            dx, dy = (x + 0.5 - half) / half, (y + 0.5 - half) / half
            radius = math.sqrt(dx * dx + dy * dy)
            wave = math.sin(dx * 3.1 + wave_phase) * math.cos(dy * 2.7 - wave_phase)
            value = (
                (1.0 - min(1.0, radius) * 0.78) * 3.1
                + wave * 0.45
                + (rng.random() - 0.5) * 0.75
            )
            if edge_dist < 1:
                col = edge_c
            elif edge_dist < 2:
                col = dark_c if rng.random() < 0.6 else edge_c
            else:
                col = ramp[max(0, min(4, int(value)))]
            px[x, y] = col + (255,)

    noodle_main = rgb(palette.get("noodle", palette["light"]))
    noodle_hi = rgb(palette["highlight"])
    draw = ImageDraw.Draw(img)
    swirl_rng = random.Random(seed + 17)
    for i in range(swirls):
        cx = size * (0.28 + 0.44 * swirl_rng.random())
        cy = size * (0.28 + 0.44 * swirl_rng.random())
        base_r = size * (0.16 + 0.07 * swirl_rng.random())
        amp = size * (0.045 + 0.025 * swirl_rng.random())
        phase = swirl_rng.random() * math.tau
        points = []
        steps = 44
        for step in range(steps + 1):
            angle = phase + step / steps * math.tau * (1.15 + 0.3 * swirl_rng.random())
            r = base_r + amp * math.sin(2.6 * angle + phase * 0.7)
            x = cx + math.cos(angle) * r
            y = cy + math.sin(angle) * r * 0.92
            if 2 <= x < size - 2 and 2 <= y < size - 2:
                points.append((x, y))
        if len(points) > 2:
            draw.line(points, fill=noodle_main + (255,), width=1)
            if i % 2 == 0:
                hi_points = [(x + 0.6, y - 0.6) for x, y in points[::2]]
                if len(hi_points) > 1:
                    draw.line(hi_points, fill=noodle_hi + (255,), width=1)

    # spoonfuls of solid bits (curry vegetables, chili flakes)
    for _ in range(chunks):
        x = rng.randrange(3, size - 5)
        y = rng.randrange(3, size - 5)
        col = rgb(rng.choice(palette["chunk_colors"]))
        for dx in range(rng.choice((2, 2, 3))):
            for dy in range(2):
                if rng.random() < 0.2 and dx not in (0, 1):
                    continue
                put_px(px, x + dx, y + dy, col, size, size)

    sc_rng = random.Random(seed + 101)
    for _ in range(scallions):
        x = sc_rng.randrange(3, size - 5)
        y = sc_rng.randrange(3, size - 5)
        draw_scallion(
            px,
            x,
            y,
            size,
            size,
            palette.get("scallion_dark", "#356B2A"),
            palette.get("scallion_light", "#B6D77C"),
        )
    for _ in range(small_scallions):
        x = sc_rng.randrange(2, size - 4)
        y = sc_rng.randrange(2, size - 4)
        draw_scallion(
            px,
            x,
            y,
            size,
            size,
            palette.get("scallion_dark", "#356B2A"),
            palette.get("scallion_light", "#C7E28F"),
            small=True,
        )
    return img


def narutomaki_top(size=12):
    img = Image.new("RGBA", (size, size), rgb("#F7F1EB") + (255,))
    px = img.load()
    cx = cy = (size - 1) / 2.0
    max_r = size / 2.0 - 0.3
    pink, pink_dark, white, pink_light = (
        rgb("#EA8FAC"),
        rgb("#C96688"),
        rgb("#FAF5EF"),
        rgb("#F7B7CA"),
    )
    for y in range(size):
        for x in range(size):
            dx, dy = (x - cx) / max_r, (y - cy) / max_r
            r = math.sqrt(dx * dx + dy * dy)
            angle = math.atan2(dy, dx)
            scallop = 0.07 * math.sin(angle * 8.0)
            if r > 1.0:
                col = white
            elif r > 0.78 + scallop:
                col = pink_dark if r > 0.92 + scallop else pink
            else:
                col = white
            px[x, y] = col + (255,)
    # pink swirl
    draw = ImageDraw.Draw(img)
    pts = []
    for step in range(70):
        t = step / 69.0
        angle = t * math.tau * 1.55 + 0.4
        r = max_r * (0.10 + 0.60 * t)
        pts.append((cx + 0.5 + math.cos(angle) * r, cy + 0.5 + math.sin(angle) * r))
    draw.line(pts, fill=pink_dark + (255,), width=2)
    draw.line(
        [(x + 0.4, y - 0.3) for x, y in pts[:-8]], fill=pink_light + (255,), width=1
    )
    return img


def chashu_top(size=(14, 10), seed=31):
    width, height = size
    img = Image.new("RGBA", size, rgb("#B96E5E") + (255,))
    px = img.load()
    base, light, dark, rim, fat, char = (
        rgb("#BD7262"),
        rgb("#D28A77"),
        rgb("#A4574B"),
        rgb("#7F4038"),
        rgb("#F0CDBF"),
        rgb("#69372F"),
    )
    rng = random.Random(seed)
    cx, cy = (width - 1) / 2.0, (height - 1) / 2.0
    for y in range(height):
        for x in range(width):
            dx, dy = (x - cx) / (width / 2.0), (y - cy) / (height / 2.0)
            r = math.sqrt(dx * dx + dy * dy)
            value = rng.random()
            if r > 0.86:
                col = rim
            elif r > 0.72:
                col = dark if value < 0.55 else base
            elif r > 0.44:
                col = base if value < 0.6 else light
            else:
                col = light if value < 0.6 else base
            if r > 0.72 and value > 0.9:
                col = char
            px[x, y] = col + (255,)
    # rolled fat spirals
    draw = ImageDraw.Draw(img)
    for off_x, off_y, rad, flip in ((0.0, 0.0, 0.34, 1), (0.48, 0.24, 0.25, -1)):
        pts = []
        for step in range(36):
            t = step / 35.0
            angle = t * math.tau * 1.25 + (0.4 if flip > 0 else 2.6)
            r = rad * (0.45 + 0.85 * t)
            x = cx + 0.5 + dx_scale(off_x, width) + math.cos(angle) * r * width / 2.0
            y = cy + 0.5 + off_y * height + math.sin(angle) * r * height / 2.0
            pts.append((x, y))
        draw.line(pts, fill=fat + (255,), width=1)
    return img


def dx_scale(off, width):
    return off * width * 0.35


def nori_tile(size=(12, 14), seed=5):
    width, height = size
    img = mottled(
        size,
        "#1B2A21",
        "#274034",
        "#0D1511",
        seed=seed,
        cluster=2,
        light_p=0.16,
        dark_p=0.2,
    )
    px = img.load()
    rng = random.Random(seed + 9)
    for _ in range(5):
        y = rng.randrange(height)
        for x in range(width):
            if rng.random() < 0.7:
                cur = px[x, y][:3]
                if sum(cur) < sum(rgb("#233A2D")):
                    px[x, y] = rgb("#2C4738") + (255,)
    return img


def nori_band_tile(size=(12, 8), seed=8):
    return mottled(
        size,
        "#1C2B23",
        "#294234",
        "#0E1612",
        seed=seed,
        cluster=2,
        light_p=0.13,
        dark_p=0.2,
    )


def chili_top(size=8):
    img = mottled(
        size,
        "#D4422E",
        "#EC6A4B",
        "#A9271B",
        seed=44,
        cluster=2,
        light_p=0.18,
        dark_p=0.2,
    )
    px = img.load()
    cx = cy = (size - 1) // 2
    for dx, dy in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
        put_px(px, cx + dx, cy + dy, rgb("#8F2018"), size, size)
    for x, y in ((cx, cy - 2), (cx - 2, cy), (cx + 2, cy), (cx, cy + 2)):
        put_px(px, x, y, rgb("#F1D69B"), size, size)
    put_px(px, cx, cy, rgb("#F6E3B4"), size, size)
    return img


def uniform_mat(size, base, light, dark, seed, cluster=2, light_p=0.12, dark_p=0.12):
    return mottled(
        size,
        base,
        light,
        dark,
        seed=seed,
        cluster=cluster,
        light_p=light_p,
        dark_p=dark_p,
    )


def bamboo_top(size=(10, 4), seed=61):
    width, height = size
    base, light, dark, line = (
        rgb("#D2A14F"),
        rgb("#E6BD70"),
        rgb("#AE7F3A"),
        rgb("#94642A"),
    )
    img = Image.new("RGBA", size, base + (255,))
    px = img.load()
    rng = random.Random(seed)
    for y in range(height):
        for x in range(width):
            col = base
            if y == 0:
                col = light if x not in (0, width - 1) else dark
            elif y == height - 1:
                col = dark if rng.random() < 0.6 else base
            elif rng.random() < 0.16:
                col = light if rng.random() < 0.6 else dark
            if x in (0, width - 1):
                col = dark
            if y == height // 2 and 1 < x < width - 2 and rng.random() < 0.55:
                col = line
            px[x, y] = col + (255,)
    return img


def ration_top(size=(24, 12), seed=71):
    width, height = size
    img = Image.new("RGBA", size, rgb("#C9953F") + (255,))
    px = img.load()
    rng = random.Random(seed)
    ramp = [rgb(c) for c in ("#8B5A25", "#AA742F", "#C5903C", "#D6A54B", "#E4B95E")]
    gw, gh = 6, 3
    grid = [[rng.random() for _ in range(gw)] for _ in range(gh)]
    for y in range(height):
        for x in range(width):
            dx, dy = (
                (x + 0.5 - width / 2) / (width / 2),
                (y + 0.5 - height / 2) / (height / 2),
            )
            r = min(1.0, math.sqrt(dx * dx * 0.85 + dy * dy))
            value = (
                (1.0 - r * 0.6) * 3.0
                + (grid[y * gh // height][x * gw // width] - 0.5) * 1.7
                + (rng.random() - 0.5) * 0.9
            )
            col = ramp[max(0, min(4, int(value)))]
            if r > 0.9:
                col = ramp[0]
            px[x, y] = col + (255,)
    # toasted score lines / creases
    draw = ImageDraw.Draw(img)
    for k in range(1, 4):
        x = int(width * k / 4)
        pts = [(x + (1 if (yy // 3) % 2 else 0), yy) for yy in range(1, height - 1)]
        draw.line(pts, fill=rgb("#9A6528") + (255,), width=1)
    for _ in range(14):
        x = rng.randrange(2, width - 3)
        y = rng.randrange(2, height - 3)
        col = rgb(rng.choice(("#E8C477", "#F0D492", "#8A5924")))
        put_px(px, x, y, col, width, height)
    return img


def ration_crust(size=(20, 10), seed=73):
    width, height = size
    img = mottled(
        size,
        "#A06C31",
        "#BC8642",
        "#7C5123",
        seed=seed,
        cluster=2,
        light_p=0.18,
        dark_p=0.2,
    )
    px = img.load()
    rng = random.Random(seed + 5)
    for _ in range(12):
        x = rng.randrange(1, width - 2)
        y = rng.randrange(1, height - 1)
        col = rgb(rng.choice(("#D19A52", "#8A5929")))
        put_px(px, x, y, col, width, height)
        put_px(px, x + 1, y, col, width, height)
    return img


def ration_band_tile(size=(10, 10), seed=79):
    return mottled(
        size,
        "#4D3028",
        "#654337",
        "#32201B",
        seed=seed,
        cluster=2,
        light_p=0.16,
        dark_p=0.18,
    )


def rice_tile(size=(10, 10), seed=91):
    width, height = size
    img = mottled(
        size,
        "#F0EDE2",
        "#FBF9F1",
        "#DCD7C8",
        seed=seed,
        cluster=2,
        light_p=0.17,
        dark_p=0.16,
    )
    px = img.load()
    rng = random.Random(seed + 4)
    for _ in range(8):
        x = rng.randrange(0, width - 1)
        y = rng.randrange(0, height)
        col = rgb(rng.choice(("#FCFBF6", "#E3DED0", "#EAE6DB")))
        put_px(px, x, y, col, width, height)
        put_px(px, x + 1, y, col, width, height)
    return img


def dango_tile(base, light, dark, seed):
    return mottled(
        10, base, light, dark, seed=seed, cluster=2, light_p=0.2, dark_p=0.18
    )


# ---------------------------------------------------------------------------
# Model builder
# ---------------------------------------------------------------------------


def chamfer_rects(cx, cz, hx, hz, cut):
    """Partition a chamfered rectangle into three non-overlapping rectangles."""
    x1, x2 = cx - hx, cx + hx
    z1, z2 = cz - hz, cz + hz
    return [
        (x1 + cut, z1, x2 - cut, z1 + cut),
        (x1, z1 + cut, x2, z2 - cut),
        (x1 + cut, z2 - cut, x2 - cut, z2),
    ]


def chamfer_strips(cx, cz, hx, hz, cut):
    """Partition a chamfered rectangle into side strips + centre (for rings)."""
    return chamfer_rects(cx, cz, hx, hz, cut)


def grid_rects(step, half, predicate):
    """Greedy-merge a boolean grid whose cell centres run from -half to +half."""
    n = int(round(2 * half / step))
    grid = [[False] * n for _ in range(n)]
    for j in range(n):
        z = (j + 0.5) * step - half
        for i in range(n):
            x = (i + 0.5) * step - half
            grid[j][i] = bool(predicate(x, z))
    rects = []
    for j in range(n):
        i = 0
        while i < n:
            if not grid[j][i]:
                i += 1
                continue
            i2 = i
            while i2 + 1 < n and grid[j][i2 + 1]:
                i2 += 1
            j2 = j
            while j2 + 1 < n and all(grid[j2 + 1][k] for k in range(i, i2 + 1)):
                j2 += 1
            x1 = i * step - half
            x2 = (i2 + 1) * step - half
            z1 = j * step - half
            z2 = (j2 + 1) * step - half
            rects.append((x1, z1, x2, z2))
            for jj in range(j, j2 + 1):
                for ii in range(i, i2 + 1):
                    grid[jj][ii] = False
            i = i2 + 1
    return rects


def disc_rects(cx, cz, radius, step=0.5):
    rects = grid_rects(
        step, radius + step, lambda x, z: x * x + z * z <= radius * radius
    )
    return [(cx + x1, cz + z1, cx + x2, cz + z2) for x1, z1, x2, z2 in rects]


def ring_disc_rects(cx, cz, outer_radius, inner_radius, step=0.5):
    def inside(x, z):
        r2 = x * x + z * z
        return (
            radius_ok(r2, outer_radius * outer_radius)
            and r2 > inner_radius * inner_radius
        )

    rects = grid_rects(step, outer_radius + step, inside)
    return [(cx + x1, cz + z1, cx + x2, cz + z2) for x1, z1, x2, z2 in rects]


def radius_ok(r2, limit):
    return r2 <= limit


class Builder:
    def __init__(self, item_id):
        self.item_id = item_id
        self.tiles = {}
        self.elements = []

    def tile(self, name, image):
        self.tiles[name] = image.convert("RGBA")
        return name

    def _auto_name(self, prefix="part"):
        return f"{prefix}_{len(self.elements)}"

    def box(
        self,
        x1,
        y1,
        z1,
        x2,
        y2,
        z2,
        mat,
        faces=None,
        rotation=None,
        name=None,
    ):
        """Add a cuboid. faces maps a face key to (material, frac) or (material, frac, ...).

        frac is (a0, b0, a1, b1) inside the material tile; None means the whole tile.
        """
        if x1 > x2:
            x1, x2 = x2, x1
        if y1 > y2:
            y1, y2 = y2, y1
        if z1 > z2:
            z1, z2 = z2, z1
        spec_faces = {}
        for face in ("north", "south", "east", "west", "up", "down"):
            override = faces.get(face) if faces else None
            if override is None:
                spec_faces[face] = {"mat": mat, "frac": (0.0, 0.0, 1.0, 1.0)}
            elif isinstance(override, str):
                spec_faces[face] = {"mat": override, "frac": (0.0, 0.0, 1.0, 1.0)}
            else:
                face_mat, face_frac = override
                spec_faces[face] = {
                    "mat": face_mat,
                    "frac": face_frac or (0.0, 0.0, 1.0, 1.0),
                }
        element = {
            "name": name or self._auto_name("box"),
            "from": [round(x1, 4), round(y1, 4), round(z1, 4)],
            "to": [round(x2, 4), round(y2, 4), round(z2, 4)],
            "faces": spec_faces,
        }
        if rotation:
            element["rotation"] = rotation
        self.elements.append(element)
        return element

    def box_size(self, cx, cz, y0, y1, sx, sz, mat, **kwargs):
        return self.box(
            cx - sx / 2, y0, cz - sz / 2, cx + sx / 2, y1, cz + sz / 2, mat, **kwargs
        )

    def layer(
        self,
        cx,
        cz,
        hx,
        hz,
        cut,
        y0,
        y1,
        side_mat,
        top_mat=None,
        bottom_mat=None,
        top_bounds=None,
        rotation=None,
        name=None,
    ):
        """Chamfered slab; optionally maps top/bottom textures across the whole slab."""
        bounds = top_bounds or (cx - hx, cz - hz, cx + hx, cz + hz)
        bx1, bz1, bx2, bz2 = bounds
        for idx, (x1, z1, x2, z2) in enumerate(chamfer_rects(cx, cz, hx, hz, cut)):
            faces = {}
            up_override = None
            if top_mat:
                a0 = (x1 - bx1) / (bx2 - bx1)
                a1 = (x2 - bx1) / (bx2 - bx1)
                b0 = (z1 - bz1) / (bz2 - bz1)
                b1 = (z2 - bz1) / (bz2 - bz1)
                up_override = (top_mat, (a0, b0, a1, b1))
            down_override = None
            if bottom_mat:
                # DOWN face U runs with +X from the north edge and V grows toward north.
                a0 = (x1 - bx1) / (bx2 - bx1)
                a1 = (x2 - bx1) / (bx2 - bx1)
                b0 = (z2 - bz1) / (bz2 - bz1)
                b1 = (z1 - bz1) / (bz2 - bz1)
                down_override = (bottom_mat, (a0, b1, a1, b0))
            faces["up"] = up_override
            faces["down"] = down_override
            self.box(
                x1,
                y0,
                z1,
                x2,
                y1,
                z2,
                side_mat,
                faces=faces,
                rotation=rotation,
                name=f"{name or 'layer'}_{idx}",
            )


# ---------------------------------------------------------------------------
# Atlas packing and JSON output
# ---------------------------------------------------------------------------


def next_pow2(value):
    result = 1
    while result < value:
        result *= 2
    return result


def pack_atlas(tiles):
    """Shelf-pack tiles (with 1px replicated padding) into a power-of-two RGBA image.

    Returns (image, {name: (u0, v0, u1, v1)}) where UVs are in the 0..16 model space.
    """
    items = sorted(tiles.items(), key=lambda kv: (-kv[1].height, -kv[1].width, kv[0]))
    positions = {}
    x = y = row_h = 0
    used_w = 0
    for name, tile in items:
        w, h = tile.size
        cw, ch = w + 2 * TEX_PAD, h + 2 * TEX_PAD
        if x > 0 and x + cw > PACK_WIDTH:
            x = 0
            y += row_h
            row_h = 0
        positions[name] = (x, y)
        x += cw
        row_h = max(row_h, ch)
        used_w = max(used_w, x)
    total_h = y + row_h
    width = next_pow2(max(32, used_w))
    height = next_pow2(max(32, total_h))
    atlas = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    for name, (px, py) in positions.items():
        tile = tiles[name]
        w, h = tile.size
        padded = Image.new("RGBA", (w + 2 * TEX_PAD, h + 2 * TEX_PAD), (0, 0, 0, 0))
        padded.paste(tile, (TEX_PAD, TEX_PAD))
        # replicate edge pixels into the padding to keep mipmaps free of halos
        top = tile.crop((0, 0, w, 1))
        bottom = tile.crop((0, h - 1, w, h))
        left = tile.crop((0, 0, 1, h))
        right = tile.crop((w - 1, 0, w, h))
        padded.paste(top, (TEX_PAD, 0))
        padded.paste(bottom, (TEX_PAD, TEX_PAD + h))
        padded.paste(left, (0, TEX_PAD))
        padded.paste(right, (TEX_PAD + w, TEX_PAD))
        padded.putpixel((0, 0), tile.getpixel((0, 0)))
        padded.putpixel((w + 1, 0), tile.getpixel((w - 1, 0)))
        padded.putpixel((0, h + 1), tile.getpixel((0, h - 1)))
        padded.putpixel((w + 1, h + 1), tile.getpixel((w - 1, h - 1)))
        atlas.paste(padded, (px, py))
    uvs = {}
    for name, (px, py) in positions.items():
        w, h = tiles[name].size
        cx = px + TEX_PAD
        cy = py + TEX_PAD
        uvs[name] = (
            cx / width * 16.0,
            cy / height * 16.0,
            (cx + w) / width * 16.0,
            (cy + h) / height * 16.0,
        )
    return atlas, uvs


def food_display(kind):
    presets = {
        "bowl": {
            "fp_rot": [33, -90, 0],
            "fp_trans": [-4.0, 4.0, -3.0],
            "fp_scale": 0.72,
            "tp_rot": [22, -90, 0],
            "tp_trans": [0, 3.2, 0.8],
            "tp_scale": 0.50,
        },
        "onigiri": {
            "fp_rot": [14, -30, 0],
            "fp_trans": [-4.2, 4.2, -3.5],
            "fp_scale": 0.80,
            "tp_rot": [10, -30, 0],
            "tp_trans": [0, 3.6, 0.5],
            "tp_scale": 0.58,
        },
        "ration": {
            "fp_rot": [22, -30, -35],
            "fp_trans": [-4.0, 3.5, -3.5],
            "fp_scale": 0.78,
            "tp_rot": [15, -35, -25],
            "tp_trans": [0, 3.6, 0.5],
            "tp_scale": 0.58,
        },
        "dango": {
            "fp_rot": [15, -25, 0],
            "fp_trans": [-4.5, 3.5, -3.5],
            "fp_scale": 0.84,
            "tp_rot": [10, -25, 0],
            "tp_trans": [0, 3.8, 0.5],
            "tp_scale": 0.58,
        },
    }
    p = presets[kind]
    frx, fry, frz = p["fp_rot"]
    trx, try_, trz = p["tp_rot"]
    return {
        "thirdperson_righthand": {
            "rotation": [trx, try_, trz],
            "translation": p["tp_trans"],
            "scale": [p["tp_scale"]] * 3,
        },
        "thirdperson_lefthand": {
            "rotation": [trx, -try_, -trz],
            "translation": p["tp_trans"],
            "scale": [p["tp_scale"]] * 3,
        },
        "firstperson_righthand": {
            "rotation": [frx, fry, frz],
            "translation": p["fp_trans"],
            "scale": [p["fp_scale"]] * 3,
        },
        "firstperson_lefthand": {
            "rotation": [frx, -fry, -frz],
            "translation": p["fp_trans"],
            "scale": [p["fp_scale"]] * 3,
        },
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [1, 1, 1]},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "head": {
            "rotation": [0, 180, 0],
            "translation": [0, 13, 7],
            "scale": [1, 1, 1],
        },
    }


def flat_texture_ref(item_id):
    if item_id == "ramen":
        return "narutoaddon:items/ramen"
    return f"narutoaddon:items/food/{item_id}"


def icon_texture_path(item_id):
    if item_id == "ramen":
        return TEX / "ramen.png"
    return TEX / "food" / f"{item_id}.png"


# ---------------------------------------------------------------------------
# Geometry helpers shared by OBJ export and the software icon renderer
# ---------------------------------------------------------------------------

FACE_NORMALS = {
    "north": np.array([0.0, 0.0, -1.0]),
    "south": np.array([0.0, 0.0, 1.0]),
    "west": np.array([-1.0, 0.0, 0.0]),
    "east": np.array([1.0, 0.0, 0.0]),
    "up": np.array([0.0, 1.0, 0.0]),
    "down": np.array([0.0, -1.0, 0.0]),
}


def rot_axis(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    if axis == "x":
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]], dtype=float)
    if axis == "y":
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]], dtype=float)
    if axis == "z":
        return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]], dtype=float)
    raise ValueError(axis)


def face_corners(face, x1, y1, z1, x2, y2, z2):
    """Four cuboid corners in Minecraft face-UV order: TL, BL, BR, TR (outward winding)."""
    if face == "north":
        return [(x2, y2, z1), (x2, y1, z1), (x1, y1, z1), (x1, y2, z1)]
    if face == "south":
        return [(x1, y2, z2), (x1, y1, z2), (x2, y1, z2), (x2, y2, z2)]
    if face == "west":
        return [(x1, y2, z1), (x1, y1, z1), (x1, y1, z2), (x1, y2, z2)]
    if face == "east":
        return [(x2, y2, z2), (x2, y1, z2), (x2, y1, z1), (x2, y2, z1)]
    if face == "up":
        return [(x1, y2, z1), (x1, y2, z2), (x2, y2, z2), (x2, y2, z1)]
    if face == "down":
        return [(x1, y1, z2), (x1, y1, z1), (x2, y1, z1), (x2, y1, z2)]
    raise ValueError(face)


def element_rotation(element):
    rot = element.get("rotation")
    if not rot:
        return None
    return rot_axis(rot["axis"], rot["angle"]), np.array(rot["origin"], dtype=float)


def transform_point(point, rotation):
    if rotation is None:
        return np.array(point, dtype=float)
    r, origin = rotation
    return r @ (np.array(point, dtype=float) - origin) + origin


def transform_normal(normal, rotation):
    if rotation is None:
        return np.array(normal, dtype=float)
    return rotation[0] @ normal


def face_uv_box(uvs, mat, frac):
    mu0, mv0, mu1, mv1 = uvs[mat]
    a0, b0, a1, b1 = frac
    return (
        mu0 + (mu1 - mu0) * a0,
        mv0 + (mv1 - mv0) * b0,
        mu0 + (mu1 - mu0) * a1,
        mv0 + (mv1 - mv0) * b1,
    )


# ---------------------------------------------------------------------------
# OBJ / MTL export
# ---------------------------------------------------------------------------


def write_obj(builder, uvs, obj_path, mtl_path, item_id):
    """Write the cuboid set as an OBJ in Forge item coordinates (blocks, 0..1)."""
    vertices = []
    v_index = {}
    texcoords = []
    vt_index = {}
    normals = []
    vn_index = {}
    face_lines = []

    def vertex_index(point):
        key = tuple(round(float(c) / 16.0, 5) for c in point)
        if key not in v_index:
            vertices.append(key)
            v_index[key] = len(vertices)
        return v_index[key]

    def vt_index_for(u_model, v_model):
        key = (
            round(u_model / 16.0, 6),
            round(1.0 - v_model / 16.0, 6),
        )
        if key not in vt_index:
            texcoords.append(key)
            vt_index[key] = len(texcoords)
        return vt_index[key]

    def vn_index_for(normal):
        normal = np.array(normal, dtype=float)
        normal = normal / np.linalg.norm(normal)
        key = tuple(round(float(c), 5) for c in normal)
        if key not in vn_index:
            normals.append(key)
            vn_index[key] = len(normals)
        return vn_index[key]

    for element in builder.elements:
        x1, y1, z1 = element["from"]
        x2, y2, z2 = element["to"]
        rotation = element_rotation(element)
        for face, spec in element["faces"].items():
            mat, frac = spec["mat"], spec["frac"]
            if mat not in uvs:
                raise KeyError(f"{item_id}: unknown material {mat}")
            u0, v0, u1, v1 = face_uv_box(uvs, mat, frac)
            corners = face_corners(face, x1, y1, z1, x2, y2, z2)
            corner_uvs = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
            normal = transform_normal(FACE_NORMALS[face], rotation)
            indices = []
            for point, (u, v) in zip(corners, corner_uvs):
                world = transform_point(point, rotation)
                indices.append(
                    f"{vertex_index(world)}/{vt_index_for(u, v)}/{vn_index_for(normal)}"
                )
            face_lines.append("f " + " ".join(indices))

    lines = [
        f"# {item_id} - true 3D voxel food model, generated by tools/make_food_models.py",
        f"mtllib {mtl_path.name}",
        f"o {item_id}",
    ]
    lines += [
        f"v {fmt_number(x)} {fmt_number(y)} {fmt_number(z)}" for x, y, z in vertices
    ]
    lines += [f"vt {fmt_number(u)} {fmt_number(v)}" for u, v in texcoords]
    lines += [
        f"vn {fmt_number(x)} {fmt_number(y)} {fmt_number(z)}" for x, y, z in normals
    ]
    lines.append("usemtl atlas")
    lines += face_lines
    obj_path.parent.mkdir(parents=True, exist_ok=True)
    obj_path.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    write_mtl(mtl_path, "atlas")


# ---------------------------------------------------------------------------
# Software orthographic renderer for the flat 16x16 inventory icon
# ---------------------------------------------------------------------------


def _build_icon_triangles(builder, uvs):
    triangles = []
    for element in builder.elements:
        x1, y1, z1 = element["from"]
        x2, y2, z2 = element["to"]
        rotation = element_rotation(element)
        for face, spec in element["faces"].items():
            mat, frac = spec["mat"], spec["frac"]
            if mat not in uvs:
                raise KeyError(f"{builder.item_id}: unknown material {mat}")
            u0, v0, u1, v1 = face_uv_box(uvs, mat, frac)
            corners = [
                transform_point(p, rotation)
                for p in face_corners(face, x1, y1, z1, x2, y2, z2)
            ]
            corner_uvs = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
            normal = transform_normal(FACE_NORMALS[face], rotation)
            for tri in ((0, 1, 2), (0, 2, 3)):
                triangles.append(
                    (
                        np.array([corners[i] for i in tri], dtype=float),
                        np.array([corner_uvs[i] for i in tri], dtype=float),
                        normal,
                    )
                )
    return triangles


def _raster_icon_triangle(img, zbuf, sx, sy, depth, uvs, shade, atlas):
    size = img.shape[0]
    minx = max(0, int(math.floor(min(sx))))
    maxx = min(size - 1, int(math.ceil(max(sx))))
    miny = max(0, int(math.floor(min(sy))))
    maxy = min(size - 1, int(math.ceil(max(sy))))
    if minx > maxx or miny > maxy:
        return
    x0, y0 = sx[0], sy[0]
    x1, y1 = sx[1], sy[1]
    x2, y2 = sx[2], sy[2]
    den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
    if abs(den) < 1e-9:
        return
    th, tw = atlas.shape[0], atlas.shape[1]
    for yy in range(miny, maxy + 1):
        py = yy + 0.5
        for xx in range(minx, maxx + 1):
            px = xx + 0.5
            l0 = ((y1 - y2) * (px - x2) + (x2 - x1) * (py - y2)) / den
            l1 = ((y2 - y0) * (px - x2) + (x0 - x2) * (py - y2)) / den
            l2 = 1.0 - l0 - l1
            if l0 < -1e-5 or l1 < -1e-5 or l2 < -1e-5:
                continue
            d = l0 * depth[0] + l1 * depth[1] + l2 * depth[2]
            if d >= zbuf[yy, xx]:
                continue
            u = l0 * uvs[0, 0] + l1 * uvs[1, 0] + l2 * uvs[2, 0]
            v = l0 * uvs[0, 1] + l1 * uvs[1, 1] + l2 * uvs[2, 1]
            tx = int(np.clip(u / 16.0 * tw, 0, tw - 1))
            ty = int(np.clip(v / 16.0 * th, 0, th - 1))
            r, g, b, a = atlas[ty, tx]
            if a < 128:
                continue
            zbuf[yy, xx] = d
            img[yy, xx, 0] = r * shade
            img[yy, xx, 1] = g * shade
            img[yy, xx, 2] = b * shade
            img[yy, xx, 3] = 255


def render_icon(
    builder, uvs, atlas_image, size=16, yaw_deg=20.0, pitch_deg=32.0, margin=2.0
):
    """Orthographic three-quarter view rendered from the voxel model (flat GUI sprite)."""
    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    cam_dir = np.array(
        [
            math.sin(yaw) * math.cos(pitch),
            math.sin(pitch),
            math.cos(yaw) * math.cos(pitch),
        ],
        dtype=float,
    )
    cam_dir /= np.linalg.norm(cam_dir)
    forward = -cam_dir
    right = np.cross(forward, np.array([0.0, 1.0, 0.0]))
    right /= np.linalg.norm(right)
    up_cam = np.cross(right, forward)
    up_cam /= np.linalg.norm(up_cam)

    triangles = _build_icon_triangles(builder, uvs)
    all_px, all_py = [], []
    for pts, _, _ in triangles:
        centered = pts - 8.0
        all_px.extend((centered @ right).tolist())
        all_py.extend((centered @ up_cam).tolist())
    span_x = max(max(all_px) - min(all_px), 1e-6)
    span_y = max(max(all_py) - min(all_py), 1e-6)
    usable = size - 2.0 * margin
    scale = min(usable / span_x, usable / span_y)
    mid_x = (max(all_px) + min(all_px)) / 2.0
    mid_y = (max(all_py) + min(all_py)) / 2.0

    atlas = np.array(atlas_image.convert("RGBA"), dtype=np.float32)
    img = np.zeros((size, size, 4), dtype=np.float32)
    zbuf = np.full((size, size), 1e9, dtype=np.float32)
    light = np.array([-0.28, 0.62, 0.73], dtype=float)
    light /= np.linalg.norm(light)

    for pts, corner_uvs, normal in triangles:
        if np.dot(normal, cam_dir) <= 0:
            continue
        centered = pts - 8.0
        px = (centered @ right - mid_x) * scale + size / 2.0
        py = size / 2.0 - (centered @ up_cam - mid_y) * scale
        depth = -(centered @ cam_dir)
        n_view = np.array(
            [np.dot(normal, right), np.dot(normal, up_cam), np.dot(normal, cam_dir)]
        )
        shade = 0.68 + 0.34 * max(0.0, float(np.dot(n_view, light)))
        _raster_icon_triangle(img, zbuf, px, py, depth, corner_uvs, shade, atlas)
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), "RGBA")


# ---------------------------------------------------------------------------
# Asset writing
# ---------------------------------------------------------------------------


def write_item(item_id, builder, display=None):
    atlas, uvs = pack_atlas(builder.tiles)
    OUT_MODEL_DIR.mkdir(parents=True, exist_ok=True)
    TEX.mkdir(parents=True, exist_ok=True)
    MODELS.mkdir(parents=True, exist_ok=True)
    atlas.save(OUT_MODEL_DIR / f"{item_id}_model.png")

    obj_path = MODELS / f"{item_id}.obj"
    mtl_path = obj_path.with_suffix(".mtl")
    write_obj(builder, uvs, obj_path, mtl_path, item_id)

    model_tex = f"narutoaddon:items/food/{item_id}_model"
    # The particle texture must be a compact square sprite, not the multi-tile atlas:
    # BreakingItemParticle crops random 1/4 regions of it (eating/breaking particles).
    particle_tex = flat_texture_ref(item_id)
    model_json = {
        "credit": "3D voxel food model generated by tools/make_food_models.py",
        "loader": "forge:obj",
        "model": f"narutoaddon:models/item/{item_id}.obj",
        "flip_v": True,
        "automatic_culling": False,
        "shade_quads": True,
        "emissive_ambient": False,
        "textures": {"atlas": model_tex, "particle": particle_tex},
        "display": display or food_display("bowl"),
    }
    (MODELS / f"{item_id}_model.json").write_text(
        json.dumps(model_json, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
        newline="\n",
    )

    flat = {
        "parent": "item/generated",
        "textures": {"layer0": flat_texture_ref(item_id)},
    }
    (MODELS / f"{item_id}_flat.json").write_text(
        json.dumps(flat, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
        newline="\n",
    )

    wrapper = {
        "parent": "forge:item/default",
        "loader": "forge:separate_transforms",
        # The loader resolves the particle sprite from the wrapper's own material map:
        # without this the eating/breaking particles render as missing magenta cubes.
        "textures": {"particle": flat_texture_ref(item_id)},
        "base": {"parent": f"narutoaddon:item/{item_id}_model"},
        "perspectives": {
            "gui": {"parent": f"narutoaddon:item/{item_id}_flat"},
            "ground": {"parent": f"narutoaddon:item/{item_id}_flat"},
            "fixed": {"parent": f"narutoaddon:item/{item_id}_flat"},
        },
    }
    (MODELS / f"{item_id}.json").write_text(
        json.dumps(wrapper, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
        newline="\n",
    )

    icon = render_icon(builder, uvs, atlas, size=16)
    icon_path = icon_texture_path(item_id)
    icon_path.parent.mkdir(parents=True, exist_ok=True)
    icon.save(icon_path)


# ---------------------------------------------------------------------------
# Reusable bowl construction
# ---------------------------------------------------------------------------


WHITE_BOWL = {
    "rim": ("#F3F4F5", "#FFFFFF", "#DBDEE3", 11),
    "mid": ("#E9EBEE", "#F8F9FA", "#D2D6DD", 12),
    "low": ("#D8DCE2", "#EAECEF", "#BEC4CD", 13),
}

BROWN_BOWL = {
    "rim": ("#B7783A", "#D59B56", "#935B29", 21),
    "mid": ("#8C5427", "#A86A35", "#6E3E1B", 22),
    "low": ("#653A1A", "#7F4C25", "#4A2711", 23),
}


def add_bowl_materials(builder, palette):
    tiles = {}
    for key, (base, light, dark, seed) in palette.items():
        tiles[key] = builder.tile(
            f"bowl_{key}",
            uniform_mat(
                16, base, light, dark, seed=seed, cluster=3, light_p=0.13, dark_p=0.13
            ),
        )
    return tiles


def add_disc_layer(
    builder,
    cx,
    cz,
    radius,
    y0,
    y1,
    side_mat,
    top_mat=None,
    bottom_mat=None,
    step=0.5,
    name="disc",
):
    """Voxel-circle slab; top/bottom textures map continuously across the bounding square."""
    bounds = (cx - radius, cz - radius, cx + radius, cz + radius)
    bx1, bz1, bx2, bz2 = bounds
    for idx, (x1, z1, x2, z2) in enumerate(disc_rects(cx, cz, radius, step=step)):
        faces = {}
        if top_mat:
            a0, a1 = (x1 - bx1) / (bx2 - bx1), (x2 - bx1) / (bx2 - bx1)
            b0, b1 = (z1 - bz1) / (bz2 - bz1), (z2 - bz1) / (bz2 - bz1)
            faces["up"] = (top_mat, (a0, b0, a1, b1))
        if bottom_mat:
            a0, a1 = (x1 - bx1) / (bx2 - bx1), (x2 - bx1) / (bx2 - bx1)
            b0, b1 = (z2 - bz1) / (bz2 - bz1), (z1 - bz1) / (bz2 - bz1)
            faces["down"] = (bottom_mat, (a0, b1, a1, b0))
        builder.box(x1, y0, z1, x2, y1, z2, side_mat, faces=faces, name=f"{name}_{idx}")


def build_bowl_shell(
    builder, palette, broth_top, broth_side_color, broth_edge_color, toppings_fn=None
):
    mats = add_bowl_materials(builder, palette)
    side_tile = mottled(
        8,
        broth_side_color,
        broth_edge_color,
        broth_edge_color,
        seed=3,
        cluster=2,
        light_p=0.1,
        dark_p=0.1,
    )
    builder.tile("broth_side", side_tile)
    builder.tile("broth_top", broth_top)

    # stepped circular body (bottom y=4.3, rim top y=10.2)
    layers = [
        (3.4, 4.3, 5.3, mats["low"]),
        (4.95, 5.3, 6.6, mats["low"]),
        (6.15, 6.6, 7.9, mats["mid"]),
        (6.95, 7.9, 9.0, mats["mid"]),
    ]
    for idx, (radius, y0, y1, mat) in enumerate(layers):
        add_disc_layer(
            builder,
            CENTER,
            CENTER,
            radius,
            y0,
            y1,
            mat,
            step=0.5,
            name=f"bowl_layer_{idx}",
        )

    # rounded rim ring: circular outer silhouette minus circular opening
    y0, y1 = 9.0, 10.2
    rim = mats["rim"]
    for idx, (x1, z1, x2, z2) in enumerate(
        ring_disc_rects(CENTER, CENTER, 7.35, 5.35, step=0.5)
    ):
        builder.box(x1, y0, z1, x2, y1, z2, rim, name=f"rim_{idx}")

    # soup surface just below the rim lip, cut to the same circular opening
    add_disc_layer(
        builder,
        CENTER,
        CENTER,
        5.35,
        8.9,
        9.56,
        "broth_side",
        top_mat="broth_top",
        bottom_mat="broth_side",
        step=0.5,
        name="broth",
    )
    if toppings_fn:
        toppings_fn(builder, bowl_surface_y=9.56)


def scallion_tile(size=4, dark="#3A702D", light="#B9D982"):
    img = Image.new("RGBA", (size, size), rgb(dark) + (255,))
    px = img.load()
    for x in range(size):
        for y in range(size):
            if x in (0, size - 1) or y in (0, size - 1):
                px[x, y] = rgb(light) + (255,)
    return img


def build_miso_soup():
    b = Builder("ramen_miso")
    broth = broth_tile(
        24,
        {
            "edge": "#B9A27B",
            "dark": "#D4BE94",
            "base": "#E6D3AA",
            "light": "#F1E1BC",
            "highlight": "#FAF0D6",
            "noodle": "#D9C397",
            "scallion_dark": "#4D7A3A",
            "scallion_light": "#C7DD98",
        },
        seed=101,
        swirls=2,
        scallions=2,
        small_scallions=3,
    )
    b.tile(
        "tofu_top",
        uniform_mat(
            8,
            "#F3E8CB",
            "#FCF4DF",
            "#D8C7A2",
            seed=41,
            cluster=2,
            light_p=0.16,
            dark_p=0.12,
        ),
    )
    b.tile(
        "tofu_side",
        uniform_mat(
            8,
            "#E6D8B7",
            "#F3E8CB",
            "#C9B792",
            seed=42,
            cluster=2,
            light_p=0.12,
            dark_p=0.16,
        ),
    )
    b.tile("scallion", scallion_tile(4))

    def toppings(builder, bowl_surface_y):
        y = bowl_surface_y - 0.06
        tofu_faces = {"up": "tofu_top", "down": "tofu_side"}
        builder.box_size(
            6.3,
            9.65,
            y,
            y + 0.72,
            1.25,
            1.25,
            "tofu_side",
            faces=tofu_faces,
            name="tofu_1",
        )
        builder.box_size(
            9.85,
            7.1,
            y,
            y + 0.68,
            1.15,
            1.15,
            "tofu_side",
            faces=tofu_faces,
            name="tofu_2",
        )
        builder.box_size(
            8.25,
            11.0,
            y,
            y + 0.64,
            1.1,
            1.1,
            "tofu_side",
            faces=tofu_faces,
            name="tofu_3",
        )
        for idx, (x, z) in enumerate(((10.6, 10.7), (5.7, 7.1), (7.8, 6.2))):
            builder.box_size(
                x, z, y, y + 0.22, 0.5, 0.5, "scallion", name=f"scallion_{idx}"
            )

    build_bowl_shell(b, BROWN_BOWL, broth, "#CBB58C", "#9F8760", toppings)
    write_item("ramen_miso", b, food_display("bowl"))


def build_vegetable_ramen():
    b = Builder("ramen_seafood")
    broth = broth_tile(
        24,
        {
            "edge": "#9C6A24",
            "dark": "#BE8A35",
            "base": "#D8A746",
            "light": "#E8BD5C",
            "highlight": "#F4D17E",
            "noodle": "#F0CE79",
            "scallion_dark": "#376C2B",
            "scallion_light": "#C0DF85",
        },
        seed=201,
        swirls=3,
        scallions=8,
        small_scallions=4,
    )
    bamboo = b.tile("bamboo", bamboo_top((10, 4), seed=61))
    bamboo_side = b.tile(
        "bamboo_side",
        mottled(
            (8, 4),
            "#C9A05A",
            "#E0C07F",
            "#A5793A",
            seed=63,
            cluster=2,
            light_p=0.18,
            dark_p=0.18,
        ),
    )
    b.tile("scallion", scallion_tile(4))

    def toppings(builder, bowl_surface_y):
        y = bowl_surface_y - 0.06
        for idx, (cx, cz, angle) in enumerate(
            ((9.75, 6.15, 22.5), (10.1, 8.0, 22.5), (9.7, 9.85, 22.5))
        ):
            rot = {
                "origin": [round(cx, 3), round(y, 3), round(cz, 3)],
                "axis": "y",
                "angle": angle,
            }
            builder.box(
                cx - 1.55,
                y,
                cz - 0.42,
                cx + 1.55,
                y + 0.34,
                cz + 0.42,
                "bamboo",
                faces={"down": "bamboo_side"},
                rotation=rot,
                name=f"bamboo_{idx}",
            )
        for idx, (x, z) in enumerate(
            ((6.2, 7.2), (7.0, 9.7), (5.9, 10.6), (11.5, 11.0))
        ):
            builder.box_size(
                x, z, y, y + 0.2, 0.48, 0.48, "scallion", name=f"scallion_top_{idx}"
            )

    build_bowl_shell(b, WHITE_BOWL, broth, "#D8A746", "#9C6A24", toppings)
    write_item("ramen_seafood", b, food_display("bowl"))


def build_ichiraku_ramen():
    b = Builder("ramen_pork")
    broth = broth_tile(
        24,
        {
            "edge": "#996620",
            "dark": "#BC8731",
            "base": "#D8A441",
            "light": "#E8BB5B",
            "highlight": "#F3D07C",
            "noodle": "#F1CF7B",
            "scallion_dark": "#376C2B",
            "scallion_light": "#C4E08D",
        },
        seed=301,
        swirls=3,
        scallions=6,
        small_scallions=4,
    )
    b.tile("naruto_top", narutomaki_top(12))
    b.tile(
        "naruto_side",
        mottled(
            (8, 4),
            "#F3ECE5",
            "#FCF8F3",
            "#E68EAD",
            seed=51,
            cluster=1,
            light_p=0.25,
            dark_p=0.3,
        ),
    )
    b.tile("chashu_top", chashu_top((14, 10), seed=31))
    b.tile(
        "chashu_side",
        mottled(
            (8, 4),
            "#9C5749",
            "#D49B88",
            "#7A3D34",
            seed=33,
            cluster=2,
            light_p=0.22,
            dark_p=0.2,
        ),
    )
    b.tile("scallion", scallion_tile(4))

    def toppings(builder, bowl_surface_y):
        y = bowl_surface_y - 0.06
        builder.layer(
            6.0,
            8.0,
            1.55,
            1.55,
            0.55,
            y,
            y + 0.46,
            "naruto_side",
            top_mat="naruto_top",
            bottom_mat="naruto_side",
            name="narutomaki",
        )
        builder.layer(
            10.15,
            7.55,
            1.95,
            1.45,
            0.62,
            y,
            y + 0.38,
            "chashu_side",
            top_mat="chashu_top",
            bottom_mat="chashu_side",
            name="chashu_1",
        )
        builder.layer(
            10.15,
            10.25,
            1.65,
            1.22,
            0.54,
            y + 0.03,
            y + 0.36,
            "chashu_side",
            top_mat="chashu_top",
            bottom_mat="chashu_side",
            name="chashu_2",
        )
        for idx, (x, z) in enumerate(
            ((5.8, 10.9), (7.6, 6.0), (12.1, 8.8), (8.6, 11.7))
        ):
            builder.box_size(
                x, z, y, y + 0.2, 0.46, 0.46, "scallion", name=f"scallion_top_{idx}"
            )

    build_bowl_shell(b, WHITE_BOWL, broth, "#D8A441", "#996620", toppings)
    write_item("ramen_pork", b, food_display("bowl"))


def build_spicy_ramen():
    b = Builder("ramen")
    palette = {
        "edge": "#7E2410",
        "dark": "#A53517",
        "base": "#C4481F",
        "light": "#DE642A",
        "highlight": "#F0843B",
        "noodle": "#F0B25A",
        "scallion_dark": "#386C2C",
        "scallion_light": "#C0DF85",
        "chunk_colors": ["#E9A62E", "#F1C04C", "#9E2418", "#D8502C"],
    }
    broth = broth_tile(
        24, palette, seed=401, swirls=3, scallions=6, small_scallions=4, chunks=7
    )
    b.tile("nori", nori_tile((12, 14), seed=5))
    b.tile("chili_top", chili_top(8))
    b.tile(
        "chili_side",
        mottled(
            8,
            "#B93424",
            "#DD5B3D",
            "#8E1F17",
            seed=46,
            cluster=2,
            light_p=0.18,
            dark_p=0.2,
        ),
    )
    b.tile("scallion", scallion_tile(4, "#3A702D", "#B9D982"))

    def toppings(builder, bowl_surface_y):
        y = bowl_surface_y - 0.06
        # standing nori sheet at the back-right of the bowl
        builder.box(9.0, y, 5.45, 12.6, y + 4.15, 5.82, "nori", name="nori_sheet")
        for idx, (cx, cz) in enumerate(
            ((5.7, 7.1), (7.5, 9.8), (10.1, 9.1), (6.0, 10.6))
        ):
            builder.layer(
                cx,
                cz,
                0.68,
                0.68,
                0.25,
                y,
                y + 0.28,
                "chili_side",
                top_mat="chili_top",
                bottom_mat="chili_side",
                name=f"chili_{idx}",
            )
        for idx, (x, z) in enumerate(
            ((7.4, 6.4), (8.7, 8.3), (12.0, 8.4), (5.6, 11.4), (10.7, 11.5))
        ):
            builder.box_size(
                x, z, y, y + 0.22, 0.48, 0.48, "scallion", name=f"scallion_top_{idx}"
            )

    build_bowl_shell(b, WHITE_BOWL, broth, "#B33A1B", "#7E2410", toppings)
    write_item("ramen", b, food_display("bowl"))


def build_curry():
    b = Builder("curry")
    broth = broth_tile(
        24,
        {
            "edge": "#7C3A0D",
            "dark": "#9F5318",
            "base": "#C26A20",
            "light": "#D8852B",
            "highlight": "#EBA246",
            "noodle": "#E9A345",
            "scallion_dark": "#3E722D",
            "scallion_light": "#C0DF85",
            "chunk_colors": ["#A84C15", "#DF8E2D", "#8D3D10", "#E6B24C"],
        },
        seed=501,
        swirls=0,
        scallions=0,
        small_scallions=0,
        chunks=12,
    )
    b.tile(
        "potato_top",
        uniform_mat(
            8,
            "#E7CB76",
            "#F5E19B",
            "#C7A650",
            seed=111,
            cluster=2,
            light_p=0.18,
            dark_p=0.14,
        ),
    )
    b.tile(
        "potato_side",
        uniform_mat(
            8,
            "#D4B45E",
            "#E7CB76",
            "#B18F42",
            seed=112,
            cluster=2,
            light_p=0.14,
            dark_p=0.16,
        ),
    )
    b.tile(
        "carrot_top",
        uniform_mat(
            8,
            "#E8812B",
            "#F5A34B",
            "#BC5C1C",
            seed=113,
            cluster=2,
            light_p=0.18,
            dark_p=0.16,
        ),
    )
    b.tile(
        "carrot_side",
        uniform_mat(
            8,
            "#D36E22",
            "#EC8E3C",
            "#A94E18",
            seed=114,
            cluster=2,
            light_p=0.14,
            dark_p=0.16,
        ),
    )
    b.tile(
        "pea",
        uniform_mat(
            6,
            "#7CAB4A",
            "#A8D174",
            "#55802F",
            seed=115,
            cluster=2,
            light_p=0.2,
            dark_p=0.16,
        ),
    )
    b.tile("chili_top", chili_top(8))
    b.tile(
        "chili_side",
        mottled(
            8,
            "#B93424",
            "#DD5B3D",
            "#8E1F17",
            seed=46,
            cluster=2,
            light_p=0.18,
            dark_p=0.2,
        ),
    )

    def cube(builder, name, cx, cz, y, sx, sz, h, side, top, cut=0.28):
        builder.layer(
            cx,
            cz,
            sx / 2,
            sz / 2,
            cut,
            y,
            y + h,
            side,
            top_mat=top,
            bottom_mat=side,
            name=name,
        )

    def toppings(builder, bowl_surface_y):
        y = bowl_surface_y - 0.06
        cube(
            builder,
            "potato_1",
            6.2,
            7.1,
            y,
            1.5,
            1.15,
            0.72,
            "potato_side",
            "potato_top",
            cut=0.34,
        )
        cube(
            builder,
            "potato_2",
            10.2,
            9.9,
            y + 0.03,
            1.35,
            1.2,
            0.68,
            "potato_side",
            "potato_top",
            cut=0.32,
        )
        cube(
            builder,
            "carrot_1",
            9.7,
            6.5,
            y,
            1.0,
            1.0,
            0.6,
            "carrot_side",
            "carrot_top",
            cut=0.22,
        )
        cube(
            builder,
            "carrot_2",
            6.4,
            10.3,
            y + 0.02,
            1.05,
            1.05,
            0.62,
            "carrot_side",
            "carrot_top",
            cut=0.22,
        )
        cube(
            builder,
            "chili_1",
            8.2,
            10.8,
            y,
            0.85,
            0.85,
            0.42,
            "chili_side",
            "chili_top",
            cut=0.2,
        )
        cube(
            builder,
            "chili_2",
            11.0,
            7.9,
            y,
            0.85,
            0.85,
            0.42,
            "chili_side",
            "chili_top",
            cut=0.2,
        )
        for idx, (x, z) in enumerate(
            ((8.1, 8.7), (5.45, 8.9), (10.7, 11.6), (8.3, 6.0))
        ):
            builder.box_size(x, z, y, y + 0.38, 0.62, 0.62, "pea", name=f"pea_{idx}")

    build_bowl_shell(b, WHITE_BOWL, broth, "#B9631C", "#7C3A0D", toppings)
    write_item("curry", b, food_display("bowl"))


def build_onigiri():
    b = Builder("onigiri")
    rice = b.tile("rice", rice_tile((10, 10), seed=91))
    rice_side = b.tile("rice_side", rice_tile((10, 8), seed=93))
    nori = b.tile("nori_band", nori_band_tile((12, 8), seed=8))

    # stepped triangular rice prism, bottom y=3.9 .. top y=12.1
    layers_spec = [
        (4.6, 2.3, 0.85, 3.9, 4.9),
        (4.4, 2.2, 0.82, 4.9, 5.9),
        (4.0, 2.1, 0.75, 5.9, 6.9),
        (3.5, 2.0, 0.68, 6.9, 7.9),
        (3.0, 1.9, 0.62, 7.9, 8.9),
        (2.4, 1.75, 0.55, 8.9, 9.9),
        (1.8, 1.5, 0.45, 9.9, 10.7),
        (1.2, 1.2, 0.35, 10.7, 11.4),
        (0.78, 0.9, 0.25, 11.4, 12.0),
    ]
    for idx, (hx, hz, cut, y0, y1) in enumerate(layers_spec):
        # flat tops of each step read as rice; sides get a slightly different tile
        b.layer(
            CENTER,
            CENTER,
            hx,
            hz,
            cut,
            y0,
            y1,
            rice_side,
            top_mat=rice,
            bottom_mat=rice_side,
            name=f"rice_{idx}",
        )

    # nori wrap: front, back and a thin strip under the base
    y0 = 3.86
    b.box(5.45, y0, 5.58, 10.55, 6.9, 5.84, nori, name="nori_front")
    b.box(5.45, y0, 10.16, 10.55, 6.9, 10.42, nori, name="nori_back")
    b.box(5.45, 3.82, 5.58, 10.55, 3.97, 10.42, nori, name="nori_bottom")

    write_item("onigiri", b, food_display("onigiri"))


def build_dango():
    b = Builder("dango")
    rot = {"origin": [CENTER, CENTER, CENTER], "axis": "z", "angle": 45}
    stick_side = b.tile(
        "stick",
        mottled(
            (4, 8),
            "#C99B52",
            "#E2BD78",
            "#A07436",
            seed=131,
            cluster=2,
            light_p=0.16,
            dark_p=0.16,
        ),
    )
    stick_end = b.tile(
        "stick_end",
        uniform_mat(
            4,
            "#D2A45A",
            "#E7C47F",
            "#AD7D3D",
            seed=132,
            cluster=2,
            light_p=0.15,
            dark_p=0.15,
        ),
    )
    pink = b.tile("pink", dango_tile("#EFA4C0", "#FFD2E2", "#D67D9E", 141))
    white = b.tile("white", dango_tile("#F2EEE3", "#FFFFFF", "#D6D0C1", 142))
    green = b.tile("green", dango_tile("#A8D389", "#CEF0B2", "#7FB164", 143))

    # bamboo skewer, top and bottom ends stick out
    b.box(
        8 - 0.34,
        1.75,
        8 - 0.34,
        8 + 0.34,
        13.3,
        8 + 0.34,
        "stick",
        faces={"up": "stick_end", "down": "stick_end"},
        rotation=rot,
        name="skewer",
    )

    balls = [
        ("pink", pink, 10.85),
        ("white", white, 7.45),
        ("green", green, 4.05),
    ]
    for idx, (name, mat, cy) in enumerate(balls):
        # three stacked slabs per ball give a rounded voxel profile
        for j, (hy0, hy1, half, cut) in enumerate(
            (
                (-1.5, -0.85, 1.22, 0.5),
                (-0.85, 0.85, 1.7, 0.7),
                (0.85, 1.5, 1.22, 0.5),
            )
        ):
            b.layer(
                CENTER,
                CENTER,
                half,
                half,
                cut,
                cy + hy0,
                cy + hy1,
                mat,
                top_mat=mat,
                bottom_mat=mat,
                rotation=rot,
                name=f"dango_{name}_{j}",
            )
    write_item("dango", b, food_display("dango"))


def build_ninja_ration():
    b = Builder("ninja_ration")
    top = b.tile("ration_top", ration_top((24, 12), seed=71))
    crust = b.tile("ration_crust", ration_crust((20, 10), seed=73))
    band = b.tile("ration_band", ration_band_tile((10, 10), seed=79))

    # three stacked chamfered layers; top layer maps the baked top texture over the whole bar
    cx, cz = CENTER, CENTER
    b.layer(
        cx,
        cz,
        4.75,
        2.55,
        0.9,
        5.35,
        6.15,
        crust,
        top_mat=crust,
        bottom_mat=crust,
        name="ration_base",
    )
    b.layer(
        cx,
        cz,
        5.15,
        2.8,
        0.9,
        6.15,
        10.15,
        crust,
        top_mat=crust,
        bottom_mat=crust,
        name="ration_body",
    )
    b.layer(
        cx,
        cz,
        4.85,
        2.45,
        0.85,
        10.15,
        10.75,
        crust,
        top_mat=top,
        bottom_mat=crust,
        top_bounds=(cx - 4.85, cz - 2.45, cx + 4.85, cz + 2.45),
        name="ration_top_layer",
    )
    # paper wrapper band around the left part, tilted to read as a diagonal sleeve
    band_rot = {"origin": [6.15, 8.05, 8.0], "axis": "z", "angle": 22.5}
    b.box(
        5.65,
        5.12,
        4.95,
        6.65,
        10.98,
        11.05,
        band,
        rotation=band_rot,
        name="ration_wrap",
    )

    write_item("ninja_ration", b, food_display("ration"))


def main():
    build_miso_soup()
    build_vegetable_ramen()
    build_ichiraku_ramen()
    build_spicy_ramen()
    build_curry()
    build_onigiri()
    build_dango()
    build_ninja_ration()
    print("Wrote 8 3D food models (OBJ/MTL/atlas), 16x16 flat icons and item JSONs.")


if __name__ == "__main__":
    main()
