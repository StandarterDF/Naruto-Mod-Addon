"""Reusable toolkit for pixel-extruded voxel item models (Minecraft Forge 1.20.1).

Model shape is painted as 2D pixel masks on a grid (one cell = one model pixel; +X right,
+Y up, row 0 at the bottom).  Every layer is extruded between ``z0`` and ``z1`` around the
front plane ``z = 0.5``:

* front/back faces show one pixel-art texel per cell;
* exposed side walls show a generated 2x2 swatch (top / bottom / +X / -X) for the cell colour;
* the texture atlas holds the design region plus the swatches, all sampled at texel centres.

``VoxelModel.export`` writes the OBJ, MTL and texture PNG.  The OBJ uses 4-vertex quads with
explicit normals and outward winding, which Forge's ``forge:obj`` loader bakes directly.
Only the Python standard library is required.
"""

from __future__ import annotations

import math
import struct
import zlib
from dataclasses import dataclass, field
from pathlib import Path
from typing import Mapping, Sequence

RGB = tuple[int, int, int]
RGBA = tuple[int, int, int, int]

DESIGN_X = 8
DESIGN_Y = 8
SWATCH_GAP = 8

DEFAULT_BACKGROUND: RGB = (128, 128, 128)


# ---------------------------------------------------------------------------
# Mask drawing helpers
# ---------------------------------------------------------------------------


def put(mask, c: int, r: int, key: str, bounds=None) -> None:
    """Set one cell; with ``bounds=(width, height)`` out-of-grid cells are ignored."""
    if bounds is not None:
        width, height = bounds
        if not (0 <= c < width and 0 <= r < height):
            return
    mask[(c, r)] = key


def span(mask, r: int, c0: int, c1: int, key: str, bounds=None) -> None:
    for c in range(c0, c1 + 1):
        put(mask, c, r, key, bounds)


def fill(mask, c0: int, c1: int, r0: int, r1: int, key: str, bounds=None) -> None:
    for r in range(r0, r1 + 1):
        span(mask, r, c0, c1, key, bounds)


def line(mask, c0: int, r0: int, c1: int, r1: int, key: str, bounds=None) -> None:
    """Bresenham line, inclusive at both ends."""
    dc = abs(c1 - c0)
    dr = abs(r1 - r0)
    sc = 1 if c0 < c1 else -1
    sr = 1 if r0 < r1 else -1
    err = dc - dr
    c, r = c0, r0
    while True:
        put(mask, c, r, key, bounds)
        if c == c1 and r == r1:
            break
        e2 = 2 * err
        if e2 > -dr:
            err -= dr
            c += sc
        if e2 < dc:
            err += dc
            r += sr


def shade_rgb(rgb: RGB, factor: float) -> RGB:
    return tuple(max(0, min(255, int(round(channel * factor)))) for channel in rgb)


def next_pow2(value: int) -> int:
    result = 1
    while result < value:
        result *= 2
    return result


def fmt_number(value: float) -> str:
    text = f"{value:.5f}".rstrip("0").rstrip(".")
    return "0" if text in ("", "-0") else text


# ---------------------------------------------------------------------------
# Model
# ---------------------------------------------------------------------------


@dataclass
class Layer:
    """One extruded pixel mask.

    ``mask`` maps ``(column, row)`` to a palette key.  Row 0 is the bottom model row.
    ``z0``/``z1`` are the back and front planes of the extrusion (``z1 > z0``).
    """

    name: str
    mask: dict
    z0: float
    z1: float


@dataclass
class VoxelModel:
    grid_w: int
    grid_h: int
    palette: Mapping[str, RGB]
    px: float = 0.025
    center_x: float = 0.5
    center_z: float = 0.5
    background: RGB = DEFAULT_BACKGROUND
    layers: list[Layer] = field(default_factory=list)

    def add_layer(self, name: str, mask: dict, z0: float, z1: float) -> Layer:
        layer = Layer(name=name, mask=dict(mask), z0=float(z0), z1=float(z1))
        self.layers.append(layer)
        return layer

    def validate(self) -> list[str]:
        """Return warnings; raise ``ValueError`` for hard mistakes."""
        problems: list[str] = []
        for layer in self.layers:
            if layer.z1 <= layer.z0:
                raise ValueError(
                    f"{layer.name}: z1 ({layer.z1}) must be above z0 ({layer.z0})"
                )
            if not layer.mask:
                problems.append(f"{layer.name}: empty mask")
            for (c, r), key in layer.mask.items():
                if not (0 <= c < self.grid_w and 0 <= r < self.grid_h):
                    raise ValueError(
                        f"{layer.name}: cell ({c}, {r}) is outside the "
                        f"{self.grid_w}x{self.grid_h} grid"
                    )
                if key not in self.palette:
                    raise ValueError(
                        f"{layer.name}: unknown palette key {key!r} at ({c}, {r})"
                    )
        problems.extend(self.z_fighting())
        return problems

    def z_fighting(self) -> list[str]:
        """Report overlapping layers that share a z plane (visible flicker in game)."""
        reports: list[str] = []
        for i, first in enumerate(self.layers):
            for second in self.layers[i + 1 :]:
                shared = not (first.z1 <= second.z0 or second.z1 <= first.z0)
                if not shared:
                    continue
                common = first.mask.keys() & second.mask.keys()
                if common:
                    planes = []
                    if math.isclose(first.z0, second.z0):
                        planes.append("z0")
                    if math.isclose(first.z1, second.z1):
                        planes.append("z1")
                    if math.isclose(first.z1, second.z0):
                        planes.append("first.z1==second.z0")
                    if math.isclose(second.z1, first.z0):
                        planes.append("second.z1==first.z0")
                    if planes:
                        reports.append(
                            f"{first.name} / {second.name}: {len(common)} overlapping cells "
                            f"on shared {', '.join(planes)}"
                        )
        return reports

    def collect_colors(self) -> list[str]:
        used: list[str] = []
        seen: set[str] = set()
        for layer in self.layers:
            for key in layer.mask.values():
                if key not in seen:
                    seen.add(key)
                    used.append(key)
        return used

    def _atlas_layout(self, color_count: int) -> dict:
        swatch_x = DESIGN_X + self.grid_w + SWATCH_GAP
        tex_w = next_pow2(max(128, swatch_x + 8))
        tex_h = next_pow2(max(128, DESIGN_Y + self.grid_h + 8))
        while True:
            swatch_cols = max(1, (tex_w - swatch_x) // 2)
            swatch_rows = max(1, (color_count + swatch_cols - 1) // swatch_cols)
            needed_h = DESIGN_Y + max(self.grid_h + 8, swatch_rows * 2 + 8)
            if needed_h <= tex_h:
                break
            tex_h = next_pow2(needed_h)
        return {
            "width": tex_w,
            "height": tex_h,
            "design_x": DESIGN_X,
            "design_y": DESIGN_Y,
            "swatch_x": swatch_x,
            "swatch_y": DESIGN_Y,
            "swatch_cols": swatch_cols,
            "swatch_rows": swatch_rows,
        }

    def build_atlas(self) -> tuple[list[list[RGB]], dict, dict]:
        """Build the RGBA texture rows, colour -> swatch texel map, and layout."""
        self.validate()
        colors = self.collect_colors()
        layout = self._atlas_layout(len(colors))
        tex_w, tex_h = layout["width"], layout["height"]
        img: list[list[RGB]] = [
            [self.background for _ in range(tex_w)] for _ in range(tex_h)
        ]

        # Pale border around the design keeps mip sampling inside the artwork.
        for y in range(DESIGN_Y - 1, DESIGN_Y + self.grid_h + 1):
            for x in range(DESIGN_X - 1, DESIGN_X + self.grid_w + 1):
                if 0 <= x < tex_w and 0 <= y < tex_h:
                    img[y][x] = self.background

        for layer in self.layers:
            for (c, r), key in layer.mask.items():
                px = DESIGN_X + c
                py = DESIGN_Y + (self.grid_h - 1 - r)
                img[py][px] = self.palette[key]

        swatch_texel: dict[str, tuple[int, int]] = {}
        for index, key in enumerate(colors):
            block_col = index % layout["swatch_cols"]
            block_row = index // layout["swatch_cols"]
            sx = layout["swatch_x"] + block_col * 2
            sy = layout["swatch_y"] + block_row * 2
            swatch_texel[key] = (sx, sy)
            rgb = self.palette[key]
            swatches = {
                (sx, sy): shade_rgb(rgb, 1.10),  # +Y top
                (sx + 1, sy): shade_rgb(rgb, 0.70),  # -Y bottom
                (sx, sy + 1): shade_rgb(rgb, 0.84),  # +X right
                (sx + 1, sy + 1): shade_rgb(rgb, 0.74),  # -X left
            }
            for (x, y), color in swatches.items():
                if 0 <= x < tex_w and 0 <= y < tex_h:
                    img[y][x] = color
        return img, swatch_texel, layout

    def cell_x(self, c: int) -> float:
        return self.center_x + (c - self.grid_w / 2.0) * self.px

    def cell_y(self, r: int) -> float:
        return r * self.px

    def build_obj(
        self, swatch_texel: Mapping[str, tuple[int, int]], layout: Mapping
    ) -> "ObjBuilder":
        builder = ObjBuilder(self, swatch_texel, layout)
        for layer in self.layers:
            builder.emit_layer(layer)
        return builder

    def export(
        self,
        obj_path: Path,
        tex_path: Path,
        mtl_path: Path | None = None,
        *,
        material: str = "bone",
        title: str | None = None,
        object_name: str | None = None,
    ) -> dict:
        """Write OBJ/MTL/texture and return a stats dictionary.

        ``material`` must match the OBJ ``usemtl`` and the JSON ``textures`` key.
        """
        img, swatch_texel, layout = self.build_atlas()
        write_png(tex_path, layout["width"], layout["height"], img)
        builder = self.build_obj(swatch_texel, layout)
        obj_path.parent.mkdir(parents=True, exist_ok=True)
        mtllib = mtl_path.name if mtl_path is not None else ""
        if mtl_path is not None:
            write_mtl(mtl_path, material)
        builder.write(
            obj_path,
            title=title or obj_path.stem,
            mtllib=mtllib,
            material=material,
            object_name=object_name or obj_path.stem,
        )
        return {
            "vertices": len(builder.vertices),
            "quads": len(builder.faces),
            "cells": sum(len(layer.mask) for layer in self.layers),
            "colors": len(self.collect_colors()),
            "texture_size": (layout["width"], layout["height"]),
            "warnings": self.validate(),
        }


# ---------------------------------------------------------------------------
# OBJ writer
# ---------------------------------------------------------------------------


class ObjBuilder:
    def __init__(
        self,
        model: VoxelModel,
        swatch_texel: Mapping[str, tuple[int, int]],
        layout: Mapping,
    ):
        self.model = model
        self.layout = layout
        self.swatch_texel = swatch_texel
        self.vertices: list[tuple[float, float, float]] = []
        self.v_index: dict[tuple[float, float, float], int] = {}
        self.uvs: list[tuple[float, float]] = []
        self.uv_index: dict[tuple[float, float], int] = {}
        self.normals = [
            (0.0, 0.0, 1.0),  # front
            (0.0, 0.0, -1.0),  # back
            (1.0, 0.0, 0.0),  # +X
            (-1.0, 0.0, 0.0),  # -X
            (0.0, 1.0, 0.0),  # +Y
            (0.0, -1.0, 0.0),  # -Y
        ]
        self.faces: list[tuple[int, int, int, int, int, int]] = []

    def vertex(self, x: float, y: float, z: float) -> int:
        key = (round(x, 5), round(y, 5), round(z, 5))
        index = self.v_index.get(key)
        if index is None:
            self.vertices.append(key)
            index = len(self.vertices)
            self.v_index[key] = index
        return index

    def uv(self, u: float, v: float) -> int:
        key = (round(u, 7), round(v, 7))
        index = self.uv_index.get(key)
        if index is None:
            self.uvs.append(key)
            index = len(self.uvs)
            self.uv_index[key] = index
        return index

    def texel_uv(self, px: int, py: int) -> int:
        """UV of the centre of atlas pixel (px, py); OBJ v grows upward."""
        return self.uv(
            (px + 0.5) / self.layout["width"],
            1.0 - (py + 0.5) / self.layout["height"],
        )

    def quad(self, pts, normal_index: int, uv_index: int) -> None:
        nx, ny, nz = self.normals[normal_index]
        p0, p1, p2, p3 = pts
        ab = (p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2])
        ac = (p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2])
        cx = ab[1] * ac[2] - ab[2] * ac[1]
        cy = ab[2] * ac[0] - ab[0] * ac[2]
        cz = ab[0] * ac[1] - ab[1] * ac[0]
        if cx * nx + cy * ny + cz * nz <= 0:
            raise ValueError(f"bad quad winding for normal {(nx, ny, nz)}: {pts}")
        vi = [self.vertex(*p) for p in pts]
        self.faces.append((vi[0], vi[1], vi[2], vi[3], normal_index, uv_index))

    def emit_layer(self, layer: Layer) -> None:
        model = self.model
        mask = layer.mask
        cells = set(mask)
        z0, z1 = layer.z0, layer.z1
        for c, r in sorted(cells):
            key = mask[(c, r)]
            x0 = model.cell_x(c)
            x1 = x0 + model.px
            y0 = model.cell_y(r)
            y1 = y0 + model.px
            px = DESIGN_X + c
            py = DESIGN_Y + (model.grid_h - 1 - r)
            uv = self.texel_uv(px, py)
            self.quad(
                [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)],
                0,
                uv,
            )
            self.quad(
                [(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)],
                1,
                uv,
            )
            sx, sy = self.swatch_texel[key]
            if (c, r + 1) not in cells:
                self.quad(
                    [(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)],
                    4,
                    self.texel_uv(sx, sy),
                )
            if (c, r - 1) not in cells:
                self.quad(
                    [(x0, y0, z1), (x0, y0, z0), (x1, y0, z0), (x1, y0, z1)],
                    5,
                    self.texel_uv(sx + 1, sy),
                )
            if (c + 1, r) not in cells:
                self.quad(
                    [(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)],
                    2,
                    self.texel_uv(sx, sy + 1),
                )
            if (c - 1, r) not in cells:
                self.quad(
                    [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)],
                    3,
                    self.texel_uv(sx + 1, sy + 1),
                )

    def write(
        self,
        path: Path,
        *,
        title: str,
        mtllib: str,
        material: str,
        object_name: str,
    ) -> None:
        lines = [
            f"# {title}",
            (
                "# Coordinates: +X = weapon right, +Y = up, +Z = front face; "
                f"{fmt_number(self.model.px)} units per pixel."
            ),
        ]
        if mtllib:
            lines.append(f"mtllib {mtllib}")
        lines.append(f"o {object_name}")
        for x, y, z in self.vertices:
            lines.append(f"v {fmt_number(x)} {fmt_number(y)} {fmt_number(z)}")
        for u, v in self.uvs:
            lines.append(f"vt {fmt_number(u)} {fmt_number(v)}")
        for nx, ny, nz in self.normals:
            lines.append(f"vn {fmt_number(nx)} {fmt_number(ny)} {fmt_number(nz)}")
        lines.append(f"usemtl {material}")
        for a, b, c, d, normal, uv in self.faces:
            n = normal + 1
            lines.append(f"f {a}/{uv}/{n} {b}/{uv}/{n} {c}/{uv}/{n} {d}/{uv}/{n}")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


# ---------------------------------------------------------------------------
# PNG / MTL output
# ---------------------------------------------------------------------------


def write_png(
    path: Path, width: int, height: int, rows: Sequence[Sequence[RGB | RGBA]]
) -> None:
    """Write an 8-bit RGB/RGBA PNG (alpha 255 added to RGB tuples)."""
    raw = bytearray()
    for row in rows:
        raw.append(0)
        for pixel in row:
            if len(pixel) == 3:
                raw.extend((pixel[0], pixel[1], pixel[2], 255))
            else:
                raw.extend(pixel)

    def chunk(tag: bytes, payload: bytes) -> bytes:
        return (
            struct.pack(">I", len(payload))
            + tag
            + payload
            + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    data = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def icon_rows(
    rows: Sequence[str],
    palette: Mapping[str, RGB],
    key_map: Mapping[str, str],
) -> list[list[RGBA]]:
    """Convert a 16x16 ASCII sprite to RGBA rows; ``.`` is transparent."""
    result: list[list[RGBA]] = []
    for y, line in enumerate(rows):
        row: list[RGBA] = []
        for x, ch in enumerate(line):
            if ch == ".":
                row.append((0, 0, 0, 0))
                continue
            if ch not in key_map:
                raise ValueError(f"icon ({x}, {y}): no palette key for {ch!r}")
            rgb = palette[key_map[ch]]
            row.append((rgb[0], rgb[1], rgb[2], 255))
        result.append(row)
    return result


def write_mtl(path: Path, material: str = "bone") -> None:
    body = (
        f"newmtl {material}\n"
        "Ka 1 1 1\n"
        "Kd 1 1 1\n"
        f"map_Kd #{material}\n"
        "Ks 0 0 0\n"
        "d 1\n"
        "illum 2\n"
    )
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(body, encoding="utf-8", newline="\n")


def asset_paths(
    item_id: str, root: Path, namespace: str = "narutoaddon"
) -> dict[str, Path]:
    """Default output paths for a new weapon model in this project."""
    assets = root / "src/main/resources/assets" / namespace
    return {
        "obj": assets / "models/weapon" / f"{item_id}.obj",
        "mtl": assets / "models/weapon" / f"{item_id}.mtl",
        "texture": assets / "textures/items/weapons/model" / f"{item_id}_0.png",
        "icon": assets / "textures/items/weapons" / f"{item_id}.png",
    }
