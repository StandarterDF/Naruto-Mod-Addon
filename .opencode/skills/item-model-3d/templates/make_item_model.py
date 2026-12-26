"""Шаблон генератора 3D-модели предмета.

Скопируй в ``tools/make_<item>_model.py``, замени ``ITEM``, палитру, маски, иконку и
``Layer(...)``. Запуск из корня проекта:

    .venv\\Scripts\\python.exe tools\\make_<item>_model.py

Скрипт перезаписывает OBJ/MTL/атлас/иконку в ``src/main/resources/assets/narutoaddon/...``.
JSON-модели предмета (``item.json``, ``item_model.json``, ``item_flat.json``) сделай по
шаблонам из ``templates/`` скила ``item-model-3d``.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / ".opencode/skills/item-model-3d/scripts"))

from voxel_model import (  # noqa: E402
    Layer,
    VoxelModel,
    asset_paths,
    icon_rows,
    put,
    span,
    write_png,
)

ITEM = "example_item"
GRID_W = 24
GRID_H = 48
PX = 0.05

PALETTE = {
    "hi": (253, 251, 244),
    "bone": (244, 240, 228),
    "shade": (211, 204, 187),
    "dark": (160, 152, 134),
    "grip": (130, 100, 155),
    "grip_d": (86, 63, 108),
    "seal": (38, 32, 46),
}


def make_blade():
    """Пример: длинное лезвие с остриём и тёмной линией по центру."""
    mask = {}
    for r in range(16, 47):
        left = 10 if r < 42 else 10 + (r - 41)
        right = 13 if r < 42 else 13 - (r - 41)
        for c in range(left, right + 1):
            key = "hi" if c == left else "bone" if c <= 11 else "shade"
            put(mask, c, r, key)
    for r in range(18, 42):
        put(mask, 12, r, "dark")
    return mask


def make_grip():
    """Пример: короткая фиолетовая рукоять."""
    mask = {}
    for r in range(4, 16):
        span(mask, r, 10, 13, "grip")
        put(mask, 10, r, "grip_d")
        put(mask, 13, r, "grip_d")
    return mask


def make_guard():
    """Пример: тёмная печать-накладка над рукоятью (толще остальных слоёв)."""
    mask = {}
    for r in range(15, 19):
        span(mask, r, 9, 14, "bone")
    for c in range(11, 13):
        put(mask, c, 16, "seal")
        put(mask, c, 17, "seal")
    return mask


ICON_ROWS = [
    "................",
    "...........hh...",
    "..........hbb...",
    ".........hbs....",
    "........hbs.....",
    ".......hbs......",
    "......hbs.......",
    ".....hbs........",
    "....hbs.........",
    "...sSSb.........",
    "...sSSb.........",
    "..dgGGd.........",
    "..dgGGd.........",
    "...dgGd.........",
    "....dd..........",
    "................",
]
ICON_KEYS = {
    "h": "hi",
    "b": "bone",
    "s": "shade",
    "S": "seal",
    "G": "grip",
    "g": "grip_d",
    "d": "dark",
}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--out-root",
        type=Path,
        default=ROOT,
        help="project root to write assets under (default: repository root)",
    )
    args = parser.parse_args()
    paths = asset_paths(ITEM, args.out_root.resolve())
    model = VoxelModel(
        grid_w=GRID_W,
        grid_h=GRID_H,
        palette=PALETTE,
        px=PX,
        center_x=0.5,
        center_z=0.5,
        background=PALETTE["bone"],
        layers=[
            Layer("grip", make_grip(), 0.44, 0.56),
            Layer("blade", make_blade(), 0.46, 0.54),
            Layer("guard", make_guard(), 0.42, 0.58),
        ],
    )
    stats = model.export(
        paths["obj"],
        paths["texture"],
        paths["mtl"],
        material="bone",
        title=f"{ITEM} 3D model",
        object_name=ITEM,
    )
    write_png(paths["icon"], 16, 16, icon_rows(ICON_ROWS, PALETTE, ICON_KEYS))
    for warning in stats["warnings"]:
        print(f"warning: {warning}")
    print(f"wrote {paths['obj']}")
    print(f"wrote {paths['texture']}")
    print(f"wrote {paths['icon']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
