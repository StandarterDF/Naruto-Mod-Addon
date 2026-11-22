"""Count biome palettes across the world's region files (read-only).

Run from the repo root: python tools/scan_biomes.py "<save dir>"
"""

import collections
import os
import struct
import sys
import zlib
import glob

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from scan_entities import read_nbt  # noqa: E402


def chunk_roots(path):
    with open(path, "rb") as handle:
        header = handle.read(4096)
        if len(header) < 4096:
            return
        for i in range(1024):
            offset = int.from_bytes(header[i * 4 : i * 4 + 3], "big")
            sectors = header[i * 4 + 3]
            if offset == 0 or sectors == 0:
                continue
            handle.seek(offset * 4096)
            length = struct.unpack(">I", handle.read(4))[0]
            if length <= 1 or length > 64 * 1024 * 1024:
                continue
            compression = handle.read(1)[0]
            payload = handle.read(length - 1)
            try:
                if compression == 2:
                    payload = zlib.decompress(payload)
                elif compression == 1:
                    import gzip

                    payload = gzip.decompress(payload)
                else:
                    continue
                root, _ = read_nbt(payload)
            except Exception:
                continue
            yield root


def walk(node, out):
    if isinstance(node, dict):
        biomes = node.get("biomes")
        if isinstance(biomes, dict):
            palette = biomes.get("palette")
            if isinstance(palette, list):
                out.extend(p for p in palette if isinstance(p, str))
        for value in node.values():
            walk(value, out)
    elif isinstance(node, list):
        for item in node:
            walk(item, out)


def main(save):
    counts = collections.Counter()
    chunks = 0
    for path in sorted(glob.glob(os.path.join(save, "region", "*.mca"))):
        for root in chunk_roots(path):
            chunks += 1
            found = []
            walk(root, found)
            counts.update(found)
    total = sum(counts.values()) or 1
    print("chunks scanned:", chunks)
    for biome, count in counts.most_common(30):
        print("  %-55s %5.1f%%" % (biome, 100.0 * count / total))


if __name__ == "__main__":
    main(sys.argv[1])
