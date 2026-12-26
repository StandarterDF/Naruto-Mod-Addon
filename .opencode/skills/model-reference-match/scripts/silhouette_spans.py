"""Extract a reference silhouette and print per-row spans in model-grid cells.

The reference must sit on a fairly uniform background (blueprint blue, dark preview
backdrop, flat inventory sheet).  The script builds a non-background mask, keeps the
largest connected object (the tool/creature/item) and maps its bounding box onto a
grid of --rows rows, with columns proportional to the real aspect ratio.  Print the
resulting row spans (row 0 = bottom, matching voxel_model coordinates) and transpose
them directly into the generator's mask tables.

    .venv\\Scripts\\python.exe .opencode/skills/model-reference-match/scripts/silhouette_spans.py ^
        --image tmp/refs/multitool/ref2.jpg --crop 150,250,440,730 --rows 96 ^
        --out tmp/refs/multitool/mask.png
"""

from __future__ import annotations

import argparse
from collections import deque
from pathlib import Path

import numpy as np
from PIL import Image


def parse_rgb(text: str | None) -> tuple[int, int, int] | None:
    if not text:
        return None
    parts = [int(v) for v in text.split(",")]
    if len(parts) != 3:
        raise argparse.ArgumentTypeError("rgb must be r,g,b")
    return parts[0], parts[1], parts[2]


def parse_crop(text: str | None) -> tuple[int, int, int, int] | None:
    if not text:
        return None
    parts = [int(v) for v in text.split(",")]
    if len(parts) != 4:
        raise argparse.ArgumentTypeError("crop must be x0,y0,x1,y1")
    return parts[0], parts[1], parts[2], parts[3]


def largest_component(mask: np.ndarray) -> np.ndarray:
    h, w = mask.shape
    seen = np.zeros_like(mask, dtype=bool)
    best: list[tuple[int, int]] = []
    for y in range(h):
        for x in range(w):
            if not mask[y, x] or seen[y, x]:
                continue
            q = deque([(y, x)])
            seen[y, x] = True
            comp: list[tuple[int, int]] = []
            while q:
                cy, cx = q.popleft()
                comp.append((cy, cx))
                for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    ny, nx = cy + dy, cx + dx
                    if (
                        0 <= ny < h
                        and 0 <= nx < w
                        and mask[ny, nx]
                        and not seen[ny, nx]
                    ):
                        seen[ny, nx] = True
                        q.append((ny, nx))
            if len(comp) > len(best):
                best = comp
    result = np.zeros_like(mask, dtype=bool)
    for y, x in best:
        result[y, x] = True
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--image", required=True, type=Path)
    parser.add_argument(
        "--crop", default=None, type=parse_crop, help="x0,y0,x1,y1 preprocessing crop"
    )
    parser.add_argument("--out", type=Path, default=None, help="optional mask PNG")
    parser.add_argument(
        "--bg",
        default=None,
        type=parse_rgb,
        help="r,g,b of the background (default: median of the crop border pixels)",
    )
    parser.add_argument("--tol", type=int, default=25, help="background tolerance")
    parser.add_argument(
        "--min-coverage",
        type=float,
        default=0.42,
        help="fraction of a cell covered by the mask to count as filled",
    )
    parser.add_argument("--rows", type=int, default=96, help="target grid height")
    parser.add_argument(
        "--no-main",
        action="store_true",
        help="keep all foreground pixels instead of only the largest component",
    )
    args = parser.parse_args()

    if not args.image.exists():
        parser.error(f"image not found: {args.image}")

    im = np.array(Image.open(args.image).convert("RGB")).astype(int)
    if args.crop:
        x0, y0, x1, y1 = args.crop
        sub = im[y0:y1, x0:x1]
    else:
        sub = im
    if sub.size == 0:
        parser.error("empty crop")

    bg = parse_rgb(args.bg)
    if bg is None:
        border = np.concatenate([sub[0, :], sub[-1, :], sub[:, 0], sub[:, -1]], axis=0)
        bg_arr = np.median(border, axis=0)
    else:
        bg_arr = np.array(bg, dtype=float)
    dist = np.abs(sub - bg_arr).sum(axis=2)
    mask = dist > args.tol * 3

    if not args.no_main:
        mask = largest_component(mask)
    if not mask.any():
        parser.error("mask is empty; adjust --bg/--tol or crop to the object")

    ys, xs = np.where(mask)
    gy0, gy1 = int(ys.min()), int(ys.max()) + 1
    gx0, gx1 = int(xs.min()), int(xs.max()) + 1
    w, h = gx1 - gx0, gy1 - gy0
    rows = args.rows
    cols = max(1, int(round(rows * w / h)))
    print(
        f"crop bbox: x {gx0}..{gx1} y {gy0}..{gy1} "
        f"(w={w}, h={h}, aspect={w / h:.3f}) -> grid {cols}x{rows} "
        f"({h / rows:.2f} px per row, {h / rows:.2f} px per col)"
    )
    print(f"background rgb: {tuple(int(round(v)) for v in bg_arr)}  tol={args.tol}")

    for rr in range(rows - 1, -1, -1):
        ya = int(round((rows - 1 - rr) * h / rows))
        yb = max(ya + 1, int(round((rows - rr) * h / rows)))
        on: list[int] = []
        for cc in range(cols):
            xa = int(round(cc * w / cols))
            xb = max(xa + 1, int(round((cc + 1) * w / cols)))
            cell = mask[gy0 + ya : gy0 + yb, gx0 + xa : gx0 + xb]
            if cell.mean() > args.min_coverage:
                on.append(cc)
        spans: list[list[int]] = []
        for c in on:
            if spans and c == spans[-1][1] + 1:
                spans[-1][1] = c
            else:
                spans.append([c, c])
        text = " ".join(f"{a}-{b}" if a != b else str(a) for a, b in spans)
        print(f"{rr:02d}: {text}".rstrip())

    if args.out is not None:
        vis = np.zeros((h, w, 3), dtype=np.uint8)
        vis[mask[gy0:gy1, gx0:gx1]] = (245, 240, 225)
        args.out.parent.mkdir(parents=True, exist_ok=True)
        Image.fromarray(vis).resize((w * 2, h * 2), Image.NEAREST).save(args.out)
        print(f"wrote {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
