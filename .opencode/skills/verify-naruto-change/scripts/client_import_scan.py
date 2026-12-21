#!/usr/bin/env python3
"""Find client-only imports outside client code (read-only).

A dedicated server has no net.minecraft.client classes. An Ability, event
handler or packet that imports one loads fine in run-client and dies with
NoClassDefFoundError in run-server. Prints ERROR lines and exits 1 on any hit.

Usage:
    python client_import_scan.py
"""

import argparse
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
JAVA = ROOT / "src/main/java/com/sekwah/narutoaddon"
OUT = ROOT / "tmp/client_import_scan.md"

# Files that are deliberately client-side; everything else is server-safe.
ALLOWED_PARTS = ("/client/", "\\client\\", "/client\\", "\\mixin/client/")
PATTERNS = [
    (re.compile(r"\bimport\s+net\.minecraft\.client\."), "client class import"),
    (re.compile(r"\bMinecraft\.getInstance\s*\("), "Minecraft.getInstance()"),
    (re.compile(r"\bnet\.minecraft\.client\.player\.LocalPlayer\b"), "LocalPlayer"),
    (
        re.compile(r"\bimport\s+com\.sekwah\.narutoaddon\.client\."),
        "addon client import",
    ),
]
# Explicit, justified exceptions: path fragment -> reason.
ALLOW = {
    "util/GuiUtils.java": "GUI drawing helper, only called from client screens",
    "datagen/": "data generators run on the client-side toolchain, never in dedicated-server gameplay",
}
# A shared enum that happens to live under client/ but contains no client classes itself.
ALLOW_LINES = {
    "com.sekwah.narutoaddon.client.renderer.ModeAura": "shared aura-code enum, server-safe",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    args = parser.parse_args()

    violations = []
    for path in sorted(JAVA.rglob("*.java")):
        rel = path.relative_to(ROOT).as_posix()
        if any(part in rel for part in ALLOWED_PARTS):
            continue
        reason_override = next((r for p, r in ALLOW.items() if p in rel), None)
        for number, line in enumerate(
            path.read_text(encoding="utf-8", errors="replace").splitlines(), 1
        ):
            line_allow = next((r for p, r in ALLOW_LINES.items() if p in line), None)
            if reason_override or line_allow:
                continue
            for pattern, reason in PATTERNS:
                if pattern.search(line):
                    # S2C handlers may call plain client data-holder helpers from inside
                    # DistExecutor.unsafeRunWhenOn, but directly naming vanilla client classes or
                    # GUI screens in the packet class is fatal: the JVM verifies the Handler lambda
                    # when PacketHandler registers the packet on a dedicated server.
                    if (
                        "network/s2c/" in rel
                        and reason == "addon client import"
                        and ".client.gui." not in line
                    ):
                        continue
                    violations.append((rel, number, reason, line.strip()))

    lines = [
        "# Client import scan",
        "",
        f"- Scanned: {JAVA.relative_to(ROOT).as_posix()}",
        f"- Violations: **{len(violations)}**",
        "",
        "| File | Line | Reason | Code |",
        "| --- | ---: | --- | --- |",
    ]
    lines += [f"| {p} | {n} | {r} | `{c[:120]}` |" for p, n, r, c in violations] or [
        "| - | - | none | - |"
    ]
    if ALLOW or ALLOW_LINES:
        lines += ["", "## Explicit exceptions", ""]
        lines += [f"- {p}: {r}" for p, r in ALLOW.items()]
        lines += [f"- line {p}: {r}" for p, r in ALLOW_LINES.items()]

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    for path, number, reason, _ in violations:
        print(f"ERROR: {path}:{number}: {reason}")
    print(f"wrote {OUT.relative_to(ROOT)}: {len(violations)} violations")
    return 1 if violations else 0


if __name__ == "__main__":
    raise SystemExit(main())
