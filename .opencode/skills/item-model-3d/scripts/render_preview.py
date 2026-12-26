"""Software preview for pixel-extruded item models (OBJ + texture atlas).

Renders orthographic views and an approximate first-person held view with numpy + Pillow from
the project venv.  Use it to inspect silhouette, palette contrast, layer thickness and texture
mapping without launching Minecraft:

    .venv\\Scripts\\python.exe .opencode\\skills\\item-model-3d\\scripts\\render_preview.py --item bone_multitool

Explicit paths also work:

    .venv\\Scripts\\python.exe ...\\render_preview.py --obj path/model.obj --texture path/model_0.png --out tmp/demo

The first-person frame is an approximation of Minecraft's camera/hand transform; the owner
always confirms the real in-game hand pose.
"""

from __future__ import annotations

import argparse
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[4]


def parse_obj(path: Path):
    vs, vts, vns, faces = [], [], [], []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("v "):
            vs.append(tuple(map(float, line.split()[1:4])))
        elif line.startswith("vt "):
            vts.append(tuple(map(float, line.split()[1:3])))
        elif line.startswith("vn "):
            vns.append(tuple(map(float, line.split()[1:4])))
        elif line.startswith("f "):
            idx = []
            for token in line.split()[1:]:
                parts = token.split("/")
                idx.append((int(parts[0]) - 1, int(parts[1]) - 1, int(parts[2]) - 1))
            faces.append(idx)
    if not vs or not faces:
        raise ValueError(f"{path}: no vertices or faces")
    return np.array(vs, float), np.array(vts, float), np.array(vns, float), faces


def rot_x(angle: float) -> np.ndarray:
    c, s = math.cos(angle), math.sin(angle)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])


def rot_y(angle: float) -> np.ndarray:
    c, s = math.cos(angle), math.sin(angle)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])


def rot_z(angle: float) -> np.ndarray:
    c, s = math.cos(angle), math.sin(angle)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


class PreviewScene:
    def __init__(self, obj_path: Path, texture_path: Path):
        self.vs, self.vts, self.vns, self.faces = parse_obj(obj_path)
        self.tex = np.array(Image.open(texture_path).convert("RGB"), dtype=np.float32)
        self.th, self.tw, _ = self.tex.shape

    def render_ortho(
        self,
        out_path: Path,
        yaw: float = 0.0,
        pitch: float = 0.0,
        roll: float = 0.0,
        size: int = 700,
        bg: tuple[int, int, int] = (58, 60, 66),
        margin: float = 1.08,
    ) -> None:
        vs = self.vs.copy()
        center = (vs.min(0) + vs.max(0)) / 2
        vs -= center
        rotation = (
            rot_z(math.radians(roll))
            @ rot_x(math.radians(pitch))
            @ rot_y(math.radians(yaw))
        )
        cam = vs @ rotation.T
        span = max(np.abs(cam[:, 0]).max() * 2, np.abs(cam[:, 1]).max() * 2) * margin
        width = height = size
        img = np.zeros((height, width, 3), dtype=np.float32) + np.array(bg, np.float32)
        zbuf = np.full((height, width), -1e9, dtype=np.float32)
        light = np.array([-0.45, 0.65, 0.9], float)
        light /= np.linalg.norm(light)
        for face in self.faces:
            normal = self.vns[face[0][2]] @ rotation.T
            normal /= np.linalg.norm(normal) + 1e-12
            if normal[2] <= 0.0:
                continue
            shade = 0.62 + 0.42 * max(0.0, float(np.dot(normal, light)))
            for k in range(1, len(face) - 1):
                tri = [face[0], face[k], face[k + 1]]
                pts = [cam[i[0]] for i in tri]
                uv = [self.vts[i[1]] for i in tri]
                sx = [width / 2 + q[0] / span * width for q in pts]
                sy = [height / 2 - q[1] / span * height for q in pts]
                sz = [q[2] for q in pts]
                x0, y0, x1, y1, x2, y2 = sx[0], sy[0], sx[1], sy[1], sx[2], sy[2]
                minx = max(0, math.floor(min(x0, x1, x2)))
                maxx = min(width - 1, math.ceil(max(x0, x1, x2)))
                miny = max(0, math.floor(min(y0, y1, y2)))
                maxy = min(height - 1, math.ceil(max(y0, y1, y2)))
                if minx > maxx or miny > maxy:
                    continue
                den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
                if abs(den) < 1e-9:
                    continue
                for yy in range(miny, maxy + 1):
                    for xx in range(minx, maxx + 1):
                        px, py = xx + 0.5, yy + 0.5
                        w0 = ((y1 - y2) * (px - x2) + (x2 - x1) * (py - y2)) / den
                        w1 = ((y2 - y0) * (px - x2) + (x0 - x2) * (py - y2)) / den
                        w2 = 1.0 - w0 - w1
                        if w0 < -1e-6 or w1 < -1e-6 or w2 < -1e-6:
                            continue
                        z = w0 * sz[0] + w1 * sz[1] + w2 * sz[2]
                        if z <= zbuf[yy, xx]:
                            continue
                        u = w0 * uv[0][0] + w1 * uv[1][0] + w2 * uv[2][0]
                        v = w0 * uv[0][1] + w1 * uv[1][1] + w2 * uv[2][1]
                        tx = int(np.clip(u * self.tw, 0, self.tw - 1))
                        ty = int(np.clip((1.0 - v) * self.th, 0, self.th - 1))
                        zbuf[yy, xx] = z
                        img[yy, xx] = self.tex[ty, tx] * shade
        Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).save(out_path)

    def render_persp(
        self,
        out_path: Path,
        matrix: np.ndarray,
        size: tuple[int, int] = (900, 600),
        bg: tuple[int, int, int] = (58, 60, 66),
        fov: float = 70.0,
        light_dir: tuple[float, float, float] = (0.35, 0.7, 0.7),
    ) -> None:
        """Render with a 4x4 transform into camera space (camera looks down -Z)."""
        width, height = size
        aspect = width / height
        focal = 1.0 / math.tan(math.radians(fov) / 2.0)
        img = np.zeros((height, width, 3), dtype=np.float32) + np.array(bg, np.float32)
        zbuf = np.full((height, width), 1e9, dtype=np.float32)
        light = np.array(light_dir, float)
        light /= np.linalg.norm(light)
        for face in self.faces:
            cam_pts = []
            visible = True
            for index in face:
                point = np.append(self.vs[index[0]], 1.0)
                q = matrix @ point
                if q[2] > -0.05:
                    visible = False
                    break
                cam_pts.append(q[:3])
            if not visible:
                continue
            normal = matrix[:3, :3] @ self.vns[face[0][2]]
            normal /= np.linalg.norm(normal) + 1e-12
            shade = 0.60 + 0.45 * max(0.0, float(np.dot(normal, light)))
            for k in range(1, len(face) - 1):
                tri = [0, k, k + 1]
                pts = [cam_pts[j] for j in tri]
                uv = [self.vts[face[j][1]] for j in tri]
                scr = []
                for q in pts:
                    nx = q[0] * focal / aspect / (-q[2])
                    ny = q[1] * focal / (-q[2])
                    scr.append(
                        (
                            (nx * 0.5 + 0.5) * width,
                            (1.0 - (ny * 0.5 + 0.5)) * height,
                            q[2],
                        )
                    )
                (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = scr
                minx = max(0, math.floor(min(x0, x1, x2)))
                maxx = min(width - 1, math.ceil(max(x0, x1, x2)))
                miny = max(0, math.floor(min(y0, y1, y2)))
                maxy = min(height - 1, math.ceil(max(y0, y1, y2)))
                if minx > maxx or miny > maxy:
                    continue
                den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
                if abs(den) < 1e-9:
                    continue
                for yy in range(miny, maxy + 1):
                    for xx in range(minx, maxx + 1):
                        px, py = xx + 0.5, yy + 0.5
                        w0 = ((y1 - y2) * (px - x2) + (x2 - x1) * (py - y2)) / den
                        w1 = ((y2 - y0) * (px - x2) + (x0 - x2) * (py - y2)) / den
                        w2 = 1.0 - w0 - w1
                        if w0 < -1e-6 or w1 < -1e-6 or w2 < -1e-6:
                            continue
                        z = w0 * z0 + w1 * z1 + w2 * z2
                        if z >= zbuf[yy, xx]:
                            continue
                        u = w0 * uv[0][0] + w1 * uv[1][0] + w2 * uv[2][0]
                        v = w0 * uv[0][1] + w1 * uv[1][1] + w2 * uv[2][1]
                        tx = int(np.clip(u * self.tw, 0, self.tw - 1))
                        ty = int(np.clip((1.0 - v) * self.th, 0, self.th - 1))
                        zbuf[yy, xx] = z
                        img[yy, xx] = self.tex[ty, tx] * shade
        Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).save(out_path)


def display_matrix(display: dict) -> np.ndarray:
    translation = np.array(display.get("translation", [0, 0, 0]), float) / 16.0
    rotation = np.array(display.get("rotation", [0, 0, 0]), float)
    scale = np.array(display.get("scale", [1, 1, 1]), float)
    move = np.eye(4)
    move[:3, 3] = translation
    rot = np.eye(4)
    rot[:3, :3] = (
        rot_x(math.radians(rotation[0]))
        @ rot_y(math.radians(rotation[1]))
        @ rot_z(math.radians(rotation[2]))
    )
    zoom = np.eye(4)
    zoom[0, 0], zoom[1, 1], zoom[2, 2] = scale
    return move @ rot @ zoom


def firstperson_matrix(display: dict) -> np.ndarray:
    """Approximate the vanilla right-hand camera anchor used by earlier previews."""
    hand = np.eye(4)
    hand[:3, 3] = (0.56, -0.52, -0.72)
    center = np.eye(4)
    center[:3, 3] = (-0.5, -0.5, -0.5)
    return hand @ display_matrix(display) @ center


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--item", help="item id, e.g. bone_multitool (assets resolved automatically)"
    )
    parser.add_argument("--obj", type=Path, help="explicit path to model.obj")
    parser.add_argument(
        "--texture", type=Path, help="explicit path to texture atlas PNG"
    )
    parser.add_argument(
        "--model-json", type=Path, help="model JSON with display.firstperson_righthand"
    )
    parser.add_argument(
        "--out", type=Path, help="output directory (default: tmp/<item>_preview)"
    )
    parser.add_argument(
        "--size", type=int, default=700, help="orthographic preview size in pixels"
    )
    args = parser.parse_args()

    if args.item:
        assets = ROOT / "src/main/resources/assets/narutoaddon"
        obj_path = args.obj or assets / f"models/weapon/{args.item}.obj"
        texture_path = (
            args.texture or assets / f"textures/items/weapons/model/{args.item}_0.png"
        )
        model_json = args.model_json or assets / f"models/item/{args.item}_model.json"
        out_dir = args.out or ROOT / "tmp" / f"{args.item}_preview"
    else:
        if not args.obj or not args.texture:
            parser.error("pass --item or both --obj and --texture")
        obj_path, texture_path = args.obj, args.texture
        model_json = args.model_json
        out_dir = args.out or Path("tmp/model_preview")
    if not obj_path.exists():
        parser.error(f"OBJ not found: {obj_path}")
    if not texture_path.exists():
        parser.error(f"texture not found: {texture_path}")
    out_dir.mkdir(parents=True, exist_ok=True)
    scene = PreviewScene(obj_path, texture_path)
    for name, kwargs in (
        ("front", dict(yaw=0, pitch=0)),
        ("back", dict(yaw=180, pitch=0)),
        ("iso", dict(yaw=-35, pitch=12)),
        ("iso2", dict(yaw=40, pitch=-10)),
        ("side", dict(yaw=80, pitch=0)),
    ):
        scene.render_ortho(out_dir / f"{name}.png", size=args.size, **kwargs)
        print(f"wrote {out_dir / (name + '.png')}")
    if model_json and model_json.exists():
        display = json.loads(model_json.read_text(encoding="utf-8-sig"))["display"][
            "firstperson_righthand"
        ]
        scene.render_persp(out_dir / "fp.png", firstperson_matrix(display))
        print(f"wrote {out_dir / 'fp.png'}")
    else:
        print("firstperson_righthand display not found; fp.png skipped")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
