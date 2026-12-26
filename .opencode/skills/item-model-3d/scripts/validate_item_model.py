"""Static validation for a 3D item model (OBJ + flat icon via forge:separate_transforms).

Checks the item model JSON chain, OBJ geometry (indices, normals, winding, UV bounds), material
and texture references, PNG headers and display transforms.  Does not launch Minecraft; the
owner still checks the hand pose and rendering in game.

    .venv\\Scripts\\python.exe .opencode\\skills\\item-model-3d\\scripts\\validate_item_model.py bone_multitool
    .venv\\Scripts\\python.exe .opencode\\skills\\item-model-3d\\scripts\\validate_item_model.py nuibari
    ... validate_item_model.py bone_multitool --assets-root src/main/resources/assets

Exit code 0 = no errors, 1 = errors found.
"""

from __future__ import annotations

import argparse
import json
import math
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
DEFAULT_ASSETS_ROOT = ROOT / "src/main/resources/assets"


class Report:
    def __init__(self, item: str):
        self.item = item
        self.errors: list[str] = []
        self.warnings: list[str] = []
        self.lines: list[str] = []

    def error(self, message: str) -> None:
        self.errors.append(message)

    def warn(self, message: str) -> None:
        self.warnings.append(message)

    def info(self, message: str) -> None:
        self.lines.append(message)

    def print(self) -> None:
        status = "PASS" if not self.errors else "FAIL"
        print(f"{status} {self.item}")
        for line in self.lines:
            print(f"  {line}")
        for warning in self.warnings:
            print(f"  WARN: {warning}")
        for error in self.errors:
            print(f"  ERROR: {error}")
        print(f"  errors: {len(self.errors)}, warnings: {len(self.warnings)}")


def read_json(path: Path, report: Report, label: str):
    if not path.exists():
        report.error(f"{label}: missing {path}")
        return None
    try:
        return json.loads(path.read_text(encoding="utf-8-sig"))
    except (ValueError, UnicodeDecodeError) as exc:
        report.error(f"{label}: invalid JSON {path}: {exc}")
        return None


def split_ref(ref: str, default_ns: str = "narutoaddon") -> tuple[str, str]:
    if ":" in ref:
        namespace, path = ref.split(":", 1)
        return namespace, path
    return default_ns, ref


def local_model_path(assets_root: Path, ref: str) -> Path | None:
    namespace, path = split_ref(ref)
    base = assets_root / namespace
    if not base.exists():
        return None  # vanilla/forge/base external namespace
    return base / "models" / (path + ".json")


def texture_path(assets_root: Path, ref: str) -> Path | None:
    namespace, path = split_ref(ref)
    return assets_root / namespace / "textures" / (path + ".png")


def obj_path(assets_root: Path, ref: str) -> Path | None:
    namespace, path = split_ref(ref)
    return assets_root / namespace / path


def png_info(path: Path, report: Report, label: str) -> tuple[int, int] | None:
    if not path.exists():
        report.error(f"{label}: texture not found: {path}")
        return None
    data = path.read_bytes()
    if len(data) < 24 or data[:8] != b"\x89PNG\r\n\x1a\n":
        report.error(f"{label}: not a PNG file: {path}")
        return None
    width, height = struct.unpack(">II", data[16:24])
    if width <= 0 or height <= 0:
        report.error(f"{label}: bad PNG size {width}x{height}: {path}")
        return None
    if width & (width - 1) or height & (height - 1):
        report.warn(
            f"{label}: texture size {width}x{height} is not a power of two: {path}"
        )
    return width, height


def check_display(model: dict, report: Report, label: str) -> None:
    display = model.get("display")
    if not isinstance(display, dict):
        report.error(f"{label}: missing display block")
        return
    for key in (
        "thirdperson_righthand",
        "thirdperson_lefthand",
        "firstperson_righthand",
        "firstperson_lefthand",
    ):
        entry = display.get(key)
        if not isinstance(entry, dict):
            report.error(f"{label}: missing display.{key}")
            continue
        for field in ("rotation", "translation", "scale"):
            value = entry.get(field)
            if not (
                isinstance(value, list)
                and len(value) == 3
                and all(isinstance(v, (int, float)) for v in value)
            ):
                report.error(f"{label}: display.{key}.{field} must be three numbers")


def check_flat_model(
    assets_root: Path, ref: str, report: Report, label: str
) -> tuple[str, tuple[int, int] | None]:
    path = local_model_path(assets_root, ref)
    if path is None:
        report.error(f"{label}: flat model '{ref}' is not in local assets")
        return "", None
    data = read_json(path, report, label)
    if data is None:
        return "", None
    textures = data.get("textures") or {}
    layer0 = textures.get("layer0")
    if not isinstance(layer0, str):
        report.error(f"{label}: flat model {path} has no textures.layer0")
        return "", None
    tex = texture_path(assets_root, layer0)
    size = png_info(tex, report, label) if tex else None
    if size and size != (16, 16):
        report.warn(
            f"{label}: flat icon is {size[0]}x{size[1]} (expected 16x16 legacy sprite)"
        )
    return layer0, size


def check_item_model(assets_root: Path, item_ref: str, report: Report) -> None:
    namespace, item = split_ref(item_ref)
    item_path = assets_root / namespace / "models/item" / (item + ".json")
    item_json = read_json(item_path, report, "item model")
    if item_json is None:
        return
    report.info(f"item model: {item_path.relative_to(assets_root)}")
    if item_json.get("loader") != "forge:separate_transforms":
        report.error(
            "item model must use loader 'forge:separate_transforms' so GUI/ground/fixed stay flat"
        )
    base = item_json.get("base")
    if not isinstance(base, dict) or not isinstance(base.get("parent"), str):
        report.error("item model: missing base.parent pointing to the 3D model")
        return
    base_ref = base["parent"]
    base_path = local_model_path(assets_root, base_ref)
    if base_path is None:
        report.error(f"base model '{base_ref}' is not in local assets")
        return
    base_json = read_json(base_path, report, "base model")
    if base_json is None:
        return
    report.info(f"base model: {base_path.relative_to(assets_root)}")

    # 3D model definition.
    if base_json.get("loader") != "forge:obj":
        report.error(
            f"base model loader must be 'forge:obj', got {base_json.get('loader')!r}"
        )
    if "flip-v" in base_json:
        report.error(
            "base model has 'flip-v' (hyphen); Forge reads 'flip_v' (underscore) and ignores the hyphen"
        )
    if base_json.get("flip_v") is not True:
        report.warn(
            "base model does not set 'flip_v': true; verify texture V orientation"
        )
    if base_json.get("automatic_culling") is not False:
        report.warn(
            "base model should set 'automatic_culling': false for custom-extruded geometry"
        )
    if base_json.get("shade_quads") is not True:
        report.warn("base model does not set 'shade_quads': true; faces may look flat")
    check_display(base_json, report, "base model")

    textures = base_json.get("textures")
    if not isinstance(textures, dict) or not textures:
        report.error("base model has no textures mapping")
        textures = {}
    if "particle" not in textures:
        report.warn("base model has no 'particle' texture key")
    base_textures: dict[str, tuple[int, int] | None] = {}
    for material, ref in textures.items():
        if not isinstance(ref, str):
            report.error(f"base model texture {material!r} is not a string")
            continue
        tex_file = texture_path(assets_root, ref)
        if tex_file is None:
            continue
        size = png_info(tex_file, report, f"material {material}")
        base_textures[material] = size
        if size:
            report.info(
                f"texture {material}: {tex_file.relative_to(assets_root)} ({size[0]}x{size[1]})"
            )

    # OBJ + MTL.
    model_ref = base_json.get("model")
    if not isinstance(model_ref, str):
        report.error("base model has no 'model' path")
        return
    obj_file = obj_path(assets_root, model_ref)
    if obj_file is None or not obj_file.exists():
        report.error(f"OBJ not found: {model_ref} -> {obj_file}")
        return
    report.info(f"obj: {obj_file.relative_to(assets_root)}")
    validate_obj(obj_file, set(textures.keys()), report)

    # Flat perspectives (GUI, ground, fixed) must point to a flat sprite model.
    perspectives = item_json.get("perspectives")
    if not isinstance(perspectives, dict):
        report.error("item model: missing perspectives block")
        return
    for view in ("gui", "ground", "fixed"):
        entry = perspectives.get(view)
        if not isinstance(entry, dict) or not isinstance(entry.get("parent"), str):
            report.error(
                f"perspectives.{view}: missing parent pointing to the flat model"
            )
            continue
        layer0, icon_size = check_flat_model(
            assets_root, entry["parent"], report, f"{view} flat"
        )
        if layer0:
            size_text = f"{icon_size[0]}x{icon_size[1]}" if icon_size else "?"
            report.info(f"{view}: {entry['parent']} -> layer0 {layer0} ({size_text})")


def validate_obj(path: Path, material_names: set[str], report: Report) -> None:
    vertices: list[tuple[float, float, float]] = []
    uvs: list[tuple[float, float]] = []
    normals: list[tuple[float, float, float]] = []
    faces: list[tuple[list[tuple[int, int, int]], str | None]] = []
    current_material: str | None = None
    usemtl: set[str] = set()
    mtllib: str | None = None
    objects: list[str] = []

    for line_no, raw in enumerate(
        path.read_text(encoding="utf-8", errors="replace").splitlines(), 1
    ):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split()
        tag = parts[0]
        try:
            if tag == "v":
                vertices.append((float(parts[1]), float(parts[2]), float(parts[3])))
            elif tag == "vt":
                uvs.append((float(parts[1]), float(parts[2])))
            elif tag == "vn":
                normals.append((float(parts[1]), float(parts[2]), float(parts[3])))
            elif tag == "f":
                face = []
                for token in parts[1:]:
                    fields = token.split("/")
                    vi = int(fields[0]) - 1
                    ti = int(fields[1]) - 1 if len(fields) > 1 and fields[1] else None
                    ni = int(fields[2]) - 1 if len(fields) > 2 and fields[2] else None
                    face.append((vi, ti, ni))
                faces.append((face, current_material))
            elif tag == "usemtl":
                current_material = parts[1] if len(parts) > 1 else ""
                usemtl.add(current_material)
            elif tag == "mtllib":
                mtllib = parts[1] if len(parts) > 1 else ""
            elif tag == "o":
                objects.append(parts[1] if len(parts) > 1 else "")
        except (IndexError, ValueError) as exc:
            report.error(f"OBJ line {line_no}: cannot parse: {line!r} ({exc})")
            return

    if not vertices or not faces:
        report.error("OBJ has no vertices or faces")
        return
    if not uvs:
        report.error("OBJ has no vt texture coordinates")
    if not normals:
        report.error("OBJ has no vn normals")
    if not usemtl:
        report.error("OBJ has no usemtl material")
    missing_materials = sorted(usemtl - material_names)
    if missing_materials:
        report.error(
            "OBJ usemtl not covered by model JSON textures: "
            + ", ".join(missing_materials)
        )
    if mtllib:
        mtl_path = path.parent / mtllib
        if not mtl_path.exists():
            report.error(f"mtllib '{mtllib}' not found next to OBJ ({mtl_path})")
    else:
        report.warn("OBJ has no mtllib reference (Forge uses JSON textures only)")

    for pt in vertices:
        if not all(math.isfinite(v) for v in pt):
            report.error(f"non-finite vertex coordinate: {pt}")
            break
    for uv in uvs:
        if not (-1e-6 <= uv[0] <= 1.0 + 1e-6 and -1e-6 <= uv[1] <= 1.0 + 1e-6):
            report.error(f"UV outside [0, 1]: {uv}")
            break
    for n in normals:
        length = math.sqrt(n[0] ** 2 + n[1] ** 2 + n[2] ** 2)
        if abs(length - 1.0) > 1e-3:
            report.error(f"normal is not unit length: {n} (|n|={length:.4f})")
            break

    degenerate = 0
    bad_winding = 0
    bad_indices = 0
    bad_face_size = 0
    for face, _material in faces:
        if len(face) not in (3, 4):
            bad_face_size += 1
            continue
        for vi, ti, ni in face:
            if not (0 <= vi < len(vertices)):
                bad_indices += 1
            if ti is None or not (0 <= ti < len(uvs)):
                bad_indices += 1
            if ni is None or not (0 <= ni < len(normals)):
                bad_indices += 1
        if len(face) < 3:
            continue
        p = [vertices[i[0]] for i in face]
        n = (
            normals[face[0][2]]
            if face[0][2] is not None and 0 <= face[0][2] < len(normals)
            else None
        )
        for k in range(1, len(face) - 1):
            a = (p[k][0] - p[0][0], p[k][1] - p[0][1], p[k][2] - p[0][2])
            b = (p[k + 1][0] - p[0][0], p[k + 1][1] - p[0][1], p[k + 1][2] - p[0][2])
            gx = a[1] * b[2] - a[2] * b[1]
            gy = a[2] * b[0] - a[0] * b[2]
            gz = a[0] * b[1] - a[1] * b[0]
            length = math.sqrt(gx * gx + gy * gy + gz * gz)
            if length < 1e-12:
                degenerate += 1
                continue
            if n is not None:
                dot = (gx * n[0] + gy * n[1] + gz * n[2]) / length
                if dot < 0.99:
                    bad_winding += 1
    if bad_face_size:
        report.error(
            f"{bad_face_size} faces have an unsupported vertex count (expected quads or triangles)"
        )
    if bad_indices:
        report.error(
            f"{bad_indices} vertex/texture/normal indices are out of range or missing"
        )
    if degenerate:
        report.error(f"{degenerate} degenerate triangles (zero area)")
    if bad_winding:
        report.error(
            f"{bad_winding} triangles have normals not aligned with winding (dot < 0.99)"
        )

    xs = [p[0] for p in vertices]
    ys = [p[1] for p in vertices]
    zs = [p[2] for p in vertices]
    report.info(
        f"obj stats: {len(vertices)} vertices, {len(uvs)} vt, {len(normals)} vn, "
        f"{len(faces)} faces, materials {sorted(usemtl)}, objects {objects or ['-']}"
    )
    report.info(
        f"obj bounds: X {min(xs):.3f}..{max(xs):.3f}, Y {min(ys):.3f}..{max(ys):.3f}, "
        f"Z {min(zs):.3f}..{max(zs):.3f}"
    )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "item", help="item id, e.g. bone_multitool or narutoaddon:bone_multitool"
    )
    parser.add_argument(
        "--assets-root",
        type=Path,
        default=DEFAULT_ASSETS_ROOT,
        help="assets directory (default: src/main/resources/assets)",
    )
    args = parser.parse_args()
    report = Report(args.item)
    check_item_model(args.assets_root, args.item, report)
    report.print()
    return 1 if report.errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
