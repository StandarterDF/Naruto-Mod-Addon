#!/usr/bin/env python3
"""Gate for the 60-minute mode ceiling and the unbounded ramp.

Owner rule (updated 23.12.2026): mastery now stretches basic modes 5x, mid eyes 3x
and strong late forms 2x on the reference build, so the ceiling moved from 30 to
60 minutes. The ramp must still not be capped, and the drain must be able to grow
past any finite regeneration. One deliberate exception sits outside this gate:
while Sage Mode is open, ModeSynergyRules gives every non-senin stance a
`sageModeUpkeepMultiplier` (default 0.8) discount, so a sage may keep a mode past
the base-curve ceiling. The numbers below are always the base curves; the discount
is a separate, conditional synergy and is not modelled here.

This script fails the build when:

  * a curve row (other than the exempt utility fallback and Divided Cloak, which
    is bounded in play by the Eight Trigrams Seal) lasts longer than 3600 s at
    m=0% or m=100% on the strongest passive build (1200 chakra, 23.6/s, 19
    mastered clones) or on the older armour-only build (14.2/s);
  * the observed tick-walk windows drift: Six Paths 6:08 -> 12:14 and Perfect
    Cloak 4:41 -> 11:23 on the ceiling build (+/- 15 s). The Six Paths target was
    updated for its 2x mastery multiplier; Perfect Cloak keeps its 2.43x curve;
  * a curve row has no ramp at all (a constant price can never overtake the inflow);
  * the Java source still clamps the drain or zeroes the ramp at full mastery;
  * the HUD horizon is too short (the closed-form forecast overestimates a legal hold, so a
    60-minute row would otherwise lose its countdown).

Run from the project root:
    .\\.venv\\Scripts\\python.exe tools\\check_mode_ceiling.py
"""

import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import mode_forecast as mf  # noqa: E402

CURVE_SOURCE = (
    ROOT / "src/main/java/com/sekwah/narutoaddon/abilities/ModeResourceCurve.java"
)
NINJA_DATA = ROOT / "src/main/java/com/sekwah/narutoaddon/capabilities/NinjaData.java"

ERRORS = []
CHECK_MASTERIES = (0.0, 1.0)
# The closed-form HUD forecast ignores the growing shared-fatigue factor and reads ~35% above
# the real hold, so the display horizon must stay above a legal 60-minute hold's estimate.
HUD_HORIZON_MIN = 4200
# Owner-set windows (seconds) for the two late modes on the ceiling build.
OWNER_TARGETS = [
    (
        "six_paths",
        0.0,
        367.0,
    ),  # 06:08 pool-cap tick walk
    (
        "six_paths",
        1.0,
        734.0,
    ),  # 12:14 pool-cap tick walk (2x target)
    ("perfect_cloak", 0.0, 281.0),  # 04:41 pool-cap tick walk
    ("perfect_cloak", 1.0, 683.0),  # 11:23 pool-cap tick walk
]


def fail(message):
    ERRORS.append("ERROR: " + message)


def read(path):
    try:
        return path.read_text(encoding="utf-8")
    except OSError as exc:
        fail(f"cannot read {path.relative_to(ROOT)}: {exc}")
        return ""


def curve_names():
    """Every mode that pays a percentage curve rather than a fixed point rate."""
    return [
        name
        for name, row in mf.MODES.items()
        if row[0] > 0 and row[3] == "chakra" and name not in mf.FLAT_RATES
    ]


def check_ceiling():
    for name in curve_names():
        if name in mf.EXEMPT_FROM_CEILING:
            continue
        for pool, regen, label in (
            (mf.CEILING_POOL, mf.CEILING_REGEN, "max build"),
            (mf.AUDIT_POOL, mf.AUDIT_REGEN, "audit build"),
        ):
            for mastery in CHECK_MASTERIES:
                if mf.is_free_upkeep(name, mastery):
                    continue
                seconds = mf.hold_seconds(
                    name, mastery, pool=pool, regen=regen, tick=0.25
                )
                if seconds > mf.CEILING_SECONDS:
                    fail(
                        f"{name} at m={mastery:.0%} on the {label} holds "
                        f"{seconds:.0f}s > {mf.CEILING_SECONDS:.0f}s"
                    )


def check_ramp_grows():
    for name in curve_names():
        ramp = mf.MODES[name][1]
        if ramp <= 0.0:
            fail(
                f"{name} has no ramp ({ramp}); a constant price never overtakes inflow"
            )
    # A linear ramp passes any finite inflow: at t the drain is B + slope*t, so it
    # exceeds a huge regeneration for every row within a finite time.
    huge_regen = 1_000_000.0
    for name in curve_names():
        base, k_raw, _tau, _resource = mf.mode_abs_values(name, mf.CEILING_POOL, 1.0)
        slope = k_raw * (1.0 + mf.CEILING_CLONE_LOAD) / 2.0
        t_cross = (huge_regen - base) / slope
        if not (0.0 <= t_cross < float("inf")):
            fail(
                f"{name}: drain never reaches {huge_regen:.0f}/s (no unbounded growth)"
            )


def check_owner_targets():
    for name, mastery, expected in OWNER_TARGETS:
        seconds = mf.hold_seconds(name, mastery, tick=0.25)
        if abs(seconds - expected) > 15.0:
            fail(
                f"{name} at m={mastery:.0%} holds {seconds:.0f}s, "
                f"owner target is {expected:.0f}s +/- 15s"
            )


def check_java_source():
    text = read(CURVE_SOURCE)
    if not text:
        return
    for needle, label in (
        ("modeFullMasterySeconds", "through-the-pool clamp config"),
        ("masteryFloor", "mastery floor field"),
        ("Math.min(drain", "drain clamp"),
        ("(1.0f - mastery)", "ramp kill at full mastery"),
    ):
        if needle in text:
            fail(f"ModeResourceCurve.java still contains {label} ({needle!r})")
    if "return base + ramp * activeSeconds;" not in text:
        fail("ModeResourceCurve.java no longer returns the uncapped base + ramp")
    if "0.5f * ramp * commonDrainFactor" not in text:
        fail("ModeResourceCurve.forecastQuadratic lost the raw ramp term")

    ninja = read(NINJA_DATA)
    match = re.search(r"MODE_FORECAST_HORIZON_SECONDS\s*=\s*(\d+);", ninja)
    if match is None:
        fail("NinjaData.java: MODE_FORECAST_HORIZON_SECONDS is missing")
    elif int(match.group(1)) < HUD_HORIZON_MIN:
        fail(
            "NinjaData.java: MODE_FORECAST_HORIZON_SECONDS "
            f"{match.group(1)} < {HUD_HORIZON_MIN}; the HUD would hide a legal hold "
            "(the closed-form forecast runs ~35% above the real hold)"
        )


def main():
    check_ceiling()
    check_ramp_grows()
    check_owner_targets()
    check_java_source()
    if ERRORS:
        for error in ERRORS:
            print(error)
        print(f"FAILED: {len(ERRORS)} check(s)")
        return 1
    print(
        "PASS: every curve row ends within "
        f"{mf.CEILING_SECONDS / 60:.0f} min on the max build (1200 chakra, "
        f"{mf.CEILING_REGEN:.1f}/s), the ramp is uncapped and the HUD horizon covers it"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
