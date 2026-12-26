"""Overlay a labeled pixel grid on a reference image crop.

Used to read off exact feature coordinates (axe edge, shovel top, seal rows, ring)
from a blueprint front view or flat screenshot before writing pixel masks.

    .venv\\Scripts\\python.exe .opencode/skills/model-reference-match/scripts/grid_overlay.py ^
        --image tmp/refs/multitool/ref2.jpg --crop 160,255,430,450 --scale 4 ^
        --out tmp/refs/multitool/head_grid.png
"""

from __future__ import annotations

import argparse
from pathlib import Path

from PIL import Image, ImageDraw


def parse_crop(text: str | None) -> tuple[int, int, int, int] | None:
    if not text:
        return None
    parts = [int(v) for v in text.split(",")]
    if len(parts) != 4:
        raise argparse.ArgumentTypeError("crop must be x0,y0,x1,y1")
    return parts[0], parts[1], parts[2], parts[3]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--image", required=True, type=Path, help="source reference image"
    )
    parser.add_argument("--out", required=True, type=Path, help="output PNG")
    parser.add_argument(
        "--crop",
        default=None,
        type=parse_crop,
        help="crop region x0,y0,x1,y1 in source pixels (default: whole image)",
    )
    parser.add_argument("--scale", type=int, default=4, help="zoom factor (default 4)")
    parser.add_argument(
        "--step", type=int, default=10, help="grid step in source pixels"
    )
    parser.add_argument(
        "--label-step", type=int, default=20, help="label every N source pixels"
    )
    parser.add_argument(
        "--major-every",
        type=int,
        default=5,
        help="draw red major lines every N grid steps",
    )
    args = parser.parse_args()

    if not args.image.exists():
        parser.error(f"image not found: {args.image}")

    im = Image.open(args.image).convert("RGB")
    if args.crop:
        x0, y0, x1, y1 = args.crop
    else:
        x0, y0, x1, y1 = 0, 0, im.width, im.height
    x0, y0 = max(0, x0), max(0, y0)
    x1, y1 = min(im.width, x1), min(im.height, y1)
    if x1 <= x0 or y1 <= y0:
        parser.error("empty crop region")

    scale = max(1, args.scale)
    crop = im.crop((x0, y0, x1, y1)).resize(
        ((x1 - x0) * scale, (y1 - y0) * scale), Image.LANCZOS
    )
    draw = ImageDraw.Draw(crop)
    step = max(1, args.step)
    major = args.major_every * step

    for x in range(x0, x1 + 1, step):
        xx = (x - x0) * scale
        color = (255, 0, 0) if x % major == 0 else (255, 170, 170)
        draw.line([(xx, 0), (xx, crop.height)], fill=color, width=1)
        if x % args.label_step == 0:
            draw.text((xx + 2, 2), str(x), fill=(255, 255, 0))
    for y in range(y0, y1 + 1, step):
        yy = (y - y0) * scale
        color = (255, 0, 0) if y % major == 0 else (255, 170, 170)
        draw.line([(0, yy), (crop.width, yy)], fill=color, width=1)
        if y % args.label_step == 0:
            draw.text((2, yy + 2), str(y), fill=(255, 255, 0))

    args.out.parent.mkdir(parents=True, exist_ok=True)
    crop.save(args.out)
    print(f"wrote {args.out} ({crop.width}x{crop.height})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
