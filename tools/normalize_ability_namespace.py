#!/usr/bin/env python3
"""Normalize ability ResourceLocation namespace from 'narutomod' to 'narutoaddon'."""

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DIRS = [
    ROOT
    / "src"
    / "main"
    / "java"
    / "com"
    / "sekwah"
    / "narutoaddon"
    / "abilities"
    / "jutsus",
    ROOT
    / "src"
    / "main"
    / "java"
    / "com"
    / "sekwah"
    / "narutoaddon"
    / "abilities"
    / "utility",
]

PATTERN = re.compile(r'(new\s+ResourceLocation\s*\(\s*)"narutomod"')


def iter_java_files():
    for d in DIRS:
        if not d.is_dir():
            continue
        for path in sorted(d.rglob("*.java")):
            yield path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="Do not write; exit 0 if no matches remain, 1 otherwise.",
    )
    args = parser.parse_args()

    files_changed = 0
    replacements = 0
    remaining = 0
    remaining_files = []

    for path in iter_java_files():
        data = path.read_bytes()
        text = data.decode("utf-8")
        matches = len(PATTERN.findall(text))

        if args.check:
            if matches:
                remaining += matches
                remaining_files.append((path, matches))
            continue

        new_text, n = PATTERN.subn(r'\1"narutoaddon"', text)
        if n:
            path.write_bytes(new_text.encode("utf-8"))
            files_changed += 1
            replacements += n

    if args.check:
        if remaining_files:
            for path, m in remaining_files:
                print(f"{path}: {m} match(es)")
            print(f"remaining matches: {remaining}")
            sys.exit(1)
        print("no matches remain")
        sys.exit(0)

    print(f"changed {files_changed} files, {replacements} replacements")


if __name__ == "__main__":
    main()
