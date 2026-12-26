"""Build a side-by-side comparison of a reference image and a rendered preview.

Both sides are scaled to the same height so proportions, silhouette and part spacing
can be checked at a glance.  The preview side is auto-cropped to its foreground
(pixels differing from the corner background color).

    .venv\\Scripts\\python.exe .opencode/skills/model-reference-match/scripts/compare_preview.py ^
        --ref tmp/refs/multitool/ref2.jpg --ref-crop 160,258,412,728 ^
        --ours tmp/bone_multitool_preview/front.png ^
        --out tmp/bone_multitool_preview/compare.png
"""

from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
from PIL import Image


def parse_crop(text: str | None) -> tuple[int, int, int, int] | None:
    if not text:
        return None
    parts = [int(v) for v in text.split(",")]
    if len(parts) != 4:
        raise argparse.ArgumentTypeError("crop must be x0,y0,x1,y1")
    return parts[0], parts[1], parts[2], parts[3]


def trim_preview(im: Image.Image, threshold: int = 30, pad: int = 8) -> Image.Image:
    arr = np.array(im.convert("RGB")).astype(int)
    bg = arr[0, 0]
    mask = np.abs(arr - bg).sum(axis=2) > threshold
    if not mask.any():
        return im
    ys, xs = np.where(mask)
    x0 = max(0, int(xs.min()) - pad)
    y0 = max(0, int(ys.min()) - pad)
    x1 = min(im.width, int(xs.max()) + 1 + pad)
    y1 = min(im.height, int(ys.max()) + 1 + pad)
    return im.crop((x0, y0, x1, y1))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref", required=True, type=Path, help="reference image")
    parser.add_argument(
        "--ref-crop",
        default=None,
        type=parse_crop,
        help="x0,y0,x1,y1 crop of the reference",
    )
    parser.add_argument(
        "--ours", required=True, type=Path, help="rendered preview image (front/iso)"
    )
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--height", type=int, default=900)
    parser.add_argument("--gap", type=int, default=20)
    parser.add_argument(
        "--bg", default="40,40,44", help="comparison canvas rgb (default dark grey)"
    )
    args = parser.parse_args()

    for path in (args.ref, args.ours):
        if not path.exists():
            parser.error(f"file not found: {path}")

    ref = Image.open(args.ref).convert("RGB")
    crop = args.ref_crop
    if crop:
        x0, y0, x1, y1 = crop
        ref = ref.crop(
            (max(0, x0), max(0, y0), min(ref.width, x1), min(ref.height, y1))
        )
    ours = trim_preview(Image.open(args.ours))

    height = max(64, args.height)
    ref = ref.resize(
        (max(1, round(ref.width * height / ref.height)), height), Image.LANCZOS
    )
    ours = ours.resize(
        (max(1, round(ours.width * height / ours.height)), height), Image.LANCZOS
    )

    bg = tuple(int(v) for v in args.bg.split(","))
    canvas = Image.new("RGB", (ref.width + args.gap + ours.width, height), bg)
    canvas.paste(ref, (0, 0))
    canvas.paste(ours, (ref.width + args.gap, 0))
    args.out.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(args.out)
    print(f"wrote {args.out} ({canvas.width}x{canvas.height})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
