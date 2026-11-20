"""Make a production Curios jar runnable in a ForgeGradle dev client.

Why this exists
---------------
Curios ships reobfuscated: its classes reference members by SRG names (``f_35978_``,
``m_36063_``), while a dev client runs on official (Mojang) names. ForgeGradle's
deobf does not rewrite a mod jar that is added as a raw file, and the runtime
refmap bridge only covers members listed in the mod's mixin refmap. Two things
break:

* ``@Shadow private Player f_35978_;`` is looked up literally and Mixin aborts
  during bootstrap ("@Shadow field f_35978_ was not located in ... Inventory");
* ordinary code such as ``CuriosRegistry`` hits ``NoSuchFieldError: f_256982_``
  when it touches ``Registries.f_256982_``.

The fix is deliberately small: take the official SRG->official table that
ForgeGradle already generated (``build/createSrgToMcp/output.srg`` or MCP's
``srg_to_official_1.20.1.tsrg``), build a name map, and rewrite the matching
UTF-8 constants in every class file. SRG ids are unique per member, so a plain
name map is enough - no inheritance or descriptor resolution is involved.
Everything else in the jar stays byte-identical.

Usage (from the project root, JDK 17):
    python tools/patch_curios_dev.py <production.jar> libs/curios-forge-...-dev.jar
    python tools/patch_curios_dev.py <production.jar> <out.jar> --tsrg <srg_to_official.tsrg>
"""

import io
import json
import os
import struct
import sys
import zipfile


def drop_refmap(data):
    """Remove the refmap reference from a mixin config: all names are official now."""
    config = json.loads(data.decode("utf-8"))
    config.pop("refmap", None)
    return json.dumps(config, indent=2).encode("utf-8")


def parse_tsrg2(path):
    """Return {srg name: official name} for fields and methods of a TSRG2 file."""
    field_map = {}
    method_map = {}
    with io.open(path, encoding="utf-8") as handle:
        for line in handle:
            if not line.strip() or line.startswith("tsrg2 "):
                continue
            if not line.startswith("\t"):
                continue
            body = line.lstrip("\t").split()
            if not body or body[0] in ("static",) or body[0].isdigit():
                continue
            if len(body) == 2:
                # field: srg official
                field_map[body[0]] = body[1]
            elif len(body) >= 3:
                # method: srg descriptor official
                method_map[body[0]] = body[2]
    return field_map, method_map


def parse_srg(path):
    """Same map from an SRG file (FD:/MD: lines). Used when no TSRG is supplied."""
    field_map = {}
    method_map = {}
    with io.open(path, encoding="utf-8") as handle:
        for line in handle:
            parts = line.split()
            if not parts:
                continue
            if parts[0] == "FD:" and len(parts) >= 3:
                old = parts[1].rsplit("/", 1)[-1]
                new = parts[2].rsplit("/", 1)[-1]
                field_map[old] = new
            elif parts[0] == "MD:" and len(parts) >= 5:
                old = parts[1].rsplit("/", 1)[-1]
                new = parts[3].rsplit("/", 1)[-1]
                method_map[old] = new
    return field_map, method_map


def patch_class(data, field_map, method_map):
    """Rewrite SRG member-name constants in the class constant pool.

    A class file has no absolute offsets after the constant pool: entries refer
    to each other by index, and everything after the pool is read sequentially.
    So changing the length of a UTF-8 entry and shifting the remainder is safe.
    """
    if data[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("not a class file")
    pos = 8  # magic, minor, major
    (count,) = struct.unpack_from(">H", data, pos)
    pos += 2
    out = bytearray(data[:pos])
    index = 1
    while index < count:
        tag = data[pos]
        if tag == 1:  # CONSTANT_Utf8
            (length,) = struct.unpack_from(">H", data, pos + 1)
            raw = data[pos + 3 : pos + 3 + length]
            text = raw.decode("utf-8", "surrogatepass")
            replacement = field_map.get(text) or method_map.get(text)
            if replacement is None:
                out += data[pos : pos + 3 + length]
            else:
                encoded = replacement.encode("utf-8")
                out += bytes([1]) + struct.pack(">H", len(encoded)) + encoded
            pos += 3 + length
        elif tag in (7, 8, 16, 19, 20):  # one u2 index
            out += data[pos : pos + 3]
            pos += 3
        elif tag == 15:  # MethodHandle: u1 + u2
            out += data[pos : pos + 4]
            pos += 4
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):  # four bytes
            out += data[pos : pos + 5]
            pos += 5
        elif tag in (5, 6):  # long/double take two slots
            out += data[pos : pos + 9]
            pos += 9
            index += 1
        else:
            raise ValueError("unknown constant pool tag %d at index %d" % (tag, index))
        index += 1
    out += data[pos:]
    return bytes(out)


def default_tsrg():
    """MCP's bundled SRG->official table, if this machine has run Gradle once."""
    cache = os.path.expanduser("~/.gradle/caches/forge_gradle/bundeled_repo")
    if not os.path.isdir(cache):
        return None
    for root, _dirs, files in os.walk(cache):
        for name in files:
            if name == "srg_to_official_1.20.1.tsrg":
                return os.path.join(root, name)
    return None


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    source, target = argv[1], argv[2]
    mapping = None
    if "--tsrg" in argv:
        mapping = argv[argv.index("--tsrg") + 1]
    if mapping is None:
        mapping = default_tsrg()
    if mapping is None:
        mapping = os.path.join("build", "createSrgToMcp", "output.srg")
    if not os.path.exists(source):
        print("missing source jar: " + source)
        return 1
    if not os.path.exists(mapping):
        print("missing mapping file: " + mapping)
        return 1
    if mapping.endswith(".tsrg"):
        field_map, method_map = parse_tsrg2(mapping)
    else:
        field_map, method_map = parse_srg(mapping)
    if not field_map and not method_map:
        print("mapping file had no members: " + mapping)
        return 1

    renamed = 0
    with (
        zipfile.ZipFile(source) as src,
        zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as dst,
    ):
        for info in src.infolist():
            if info.filename == "curios.refmap.json":
                # Every member name is official now, so the refmap is worse than useless: Mixin
                # would still try to remap its entries a second time.
                continue
            data = src.read(info.filename)
            if info.filename.endswith(".class"):
                patched = patch_class(data, field_map, method_map)
                if patched != data:
                    renamed += 1
                data = patched
            elif info.filename == "curios.mixins.json":
                data = drop_refmap(data)
            dst.writestr(info, data)
    print(
        "wrote %s (%d classes changed, %d fields, %d methods in the map)"
        % (target, renamed, len(field_map), len(method_map))
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
