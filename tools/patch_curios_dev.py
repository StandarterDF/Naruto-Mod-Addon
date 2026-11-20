"""Make a production Curios jar runnable in a ForgeGradle dev client.

Why this exists
---------------
Curios ships as a normal reobfuscated mod jar. In a dev run the game works on
official (Mojang) names, and Forge bridges the gap with ``mixin.env.remapRefMap``,
which remaps the *refmap* from SRG to official names. That covers methods, but a
``@Shadow`` **field** is only named in the refmap when the mod's build put it
there - Curios' refmap has none, so ``@Shadow private Player f_35978_;`` stays a
literal SRG name and Mixin fails with::

    @Shadow field f_35978_ was not located in the target class
    net.minecraft.world.entity.player.Inventory

The fix here is narrow: rename those two field constants in the mixin classes to
their official names (player, enchantment). Everything else in the jar is left
byte-identical, and ForgeGradle's normal deobf still handles the rest.

Usage (from the project root, JDK 17):
    python tools/patch_curios_dev.py <production.jar> libs/curios-forge-...-dev.jar
"""

import io
import os
import struct
import sys
import zipfile

# class entry -> {srg field name: official field name}
PATCHES = {
    "top/theillusivec4/curios/mixin/core/MixinInventory.class": {
        "f_35978_": "player",
    },
    "top/theillusivec4/curios/mixin/core/MixinApplyBonusCount.class": {
        "f_79899_": "enchantment",
    },
}


def patch_class(data, renames):
    """Rewrite Utf8 constant-pool entries in place.

    A class file has no absolute offsets: everything after the constant pool is
    read sequentially, and pool entries refer to each other by index. So changing
    the length of a Utf8 entry and shifting the rest is safe.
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
            replacement = renames.get(text)
            if replacement is None:
                out += data[pos : pos + 3 + length]
            else:
                encoded = replacement.encode("utf-8")
                out += bytes([1]) + struct.pack(">H", len(encoded)) + encoded
            pos += 3 + length
        elif tag in (7, 8, 16, 19, 20):  # one u2 index
            out += data[pos : pos + 3]
            pos += 3
        elif tag in (15,):  # MethodHandle: u1 + u2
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
            raise ValueError(f"unknown constant pool tag {tag} at index {index}")
        index += 1
    out += data[pos:]
    return bytes(out)


def main():
    if len(sys.argv) != 3:
        print(__doc__)
        return 2
    source, target = sys.argv[1], sys.argv[2]
    if not os.path.exists(source):
        print(f"missing source jar: {source}")
        return 1
    seen = set()
    with (
        zipfile.ZipFile(source) as src,
        zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as dst,
    ):
        for info in src.infolist():
            data = src.read(info.filename)
            renames = PATCHES.get(info.filename)
            if renames:
                data = patch_class(data, renames)
                seen.add(info.filename)
            dst.writestr(info, data)
    missing = sorted(set(PATCHES) - seen)
    print(f"wrote {target}")
    if missing:
        print("warning: these classes were not in the jar: " + ", ".join(missing))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
