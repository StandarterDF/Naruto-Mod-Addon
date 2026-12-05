#!/usr/bin/env python3
"""Single static gate for content changes.

Runs every read-only checker with the current (venv) interpreter and fails if any
of them fails. Until this exits 0, the change is not finished.

Usage:
    python verify_all.py
    python verify_all.py --skip asset_registry_check
"""

import argparse
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
OUT = ROOT / "tmp/verify_all.md"

CHECKS = [
    ("check_lang", ".opencode/skills/naruto-lang/scripts/check_lang.py", []),
    # A placeholder with no argument renders as a literal %s in the player's message. This has
    # bitten the technique failure lines more than once, so it runs with the language check.
    ("lang_args", "tools/check_lang_args.py", []),
    ("combos", ".opencode/skills/add-jutsu/scripts/combo_report.py", ["--check"]),
    ("skill_tree", "tools/skilltree_preview.py", ["--check"]),
    (
        "client_imports",
        ".opencode/skills/verify-naruto-change/scripts/client_import_scan.py",
        [],
    ),
    (
        "assets",
        ".opencode/skills/verify-naruto-change/scripts/asset_registry_check.py",
        [],
    ),
    ("damage_floor", "tools/check_damage_floor.py", []),
    ("mode_haste", "tools/check_mode_haste.py", []),
    ("mode_ceiling", "tools/check_mode_ceiling.py", []),
    ("gate_curve", "tools/gate_forecast.py", ["--check"]),
    ("branch_gating", "tools/verify_branch_gating.py", []),
    ("scroll_sources", "tools/check_scroll_sources.py", []),
    ("advancements", "tools/check_advancements.py", []),
    ("flatness", "tools/flatness_report.py", []),
]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--skip", action="append", default=[], help="skip a check by name"
    )
    args = parser.parse_args()

    results = []
    for name, script, extra in CHECKS:
        if name in args.skip:
            results.append((name, "SKIP", 0, ""))
            continue
        path = ROOT / script
        if not path.exists():
            results.append((name, "FAIL", 2, f"ERROR: missing {script}"))
            continue
        try:
            proc = subprocess.run(
                [sys.executable, script, *extra],
                cwd=ROOT,
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                timeout=300,
            )
        except (OSError, subprocess.TimeoutExpired) as exc:
            results.append((name, "FAIL", 2, f"ERROR: {exc}"))
            continue
        output = (proc.stdout or "") + (proc.stderr or "")
        results.append(
            (name, "PASS" if proc.returncode == 0 else "FAIL", proc.returncode, output)
        )

    lines = ["# Verify all", "", "| Check | Status | Exit |", "| --- | --- | ---: |"]
    lines += [f"| {n} | {s} | {c} |" for n, s, c, _ in results]
    lines += ["", "## Failed output", ""]
    failed = [r for r in results if r[1] == "FAIL"]
    for name, _, _, output in failed:
        lines += [
            f"### {name}",
            "",
            "```",
            "\n".join(output.splitlines()[-30:]),
            "```",
            "",
        ]
    if not failed:
        lines.append("- all checks passed")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("CHECK | STATUS | EXIT")
    for name, status, code, _ in results:
        print(f"{name} | {status} | {code}")
        if status == "FAIL":
            tail = "\n".join(
                [l for l in _.splitlines() if l.startswith(("ERROR:", "WARN:"))][-10:]
            )
            if tail:
                print(tail)
    print(f"wrote {OUT.relative_to(ROOT)}")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
