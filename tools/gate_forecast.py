"""Forecast the eight gates' rising health drain and verify the published curve.

Analysis only - no game code is touched. The formulas mirror
``EightGatesAbility.currentDamagePerSecond`` / ``totalDamage`` so the numbers the
owner approved in notes/research/progression/gates-rework.md sec 3 stay in step with
the implementation:

    x        = effectiveElapsed / ((1 + 3 * mastery) * rampSeconds)
    DPS(t)   = growth * expm1(x) / (1 + 3 * mastery)
    total(t) = growth * rampSeconds * (expm1(x) - x)

``effectiveElapsed`` is the hold's own elapsed time plus the residual strain it
started with. expm1 is used rather than exp(x) - 1 so the tiny early rates keep
their precision; the exponent is clamped at 100, the same overflow guard the Java
side uses, which is far beyond any reachable in-game value.

The published table is:

    gate: (ramp_s, growth, target_s, first_whole_hp_s)

Target time is the safety close at 1 HP from 20 HP (19 HP of damage) on full
mastery, no regeneration. ``--check`` re-verifies that table, its strict
monotonicity, the 8th gate's 180-second target and the partial-mastery / regen
regressions. The numbers are taken from gates-rework.md sec 3.2-3.4 and
balance-change-plan.md sec 3.1.
"""

import argparse
import math

# gates-rework.md sec 3.1/sec 3.3 now use this canonical divisor (1 + 3m) too;
# the older DPS examples were twice as large. Target times in sec 3.2 and the
# total-damage integral in sec 9 are the authoritative regression numbers.
GATES = {
    1: (1500.0, 1.9291e-10, 30.0 * 3600.0, 25.1 * 3600.0),
    2: (500.0, 5.7874e-10, 10.0 * 3600.0, 8.4 * 3600.0),
    3: (125.0, 2.3150e-9, 2.5 * 3600.0, 2.09 * 3600.0),
    4: (33.33, 8.6811e-9, 40.0 * 60.0, 33.5 * 60.0),
    5: (10.0, 2.8937e-8, 12.0 * 60.0, 10.0 * 60.0),
    6: (5.83, 4.9606e-8, 7.0 * 60.0, 5.9 * 60.0),
    7: (4.17, 6.9449e-8, 5.0 * 60.0, 4.2 * 60.0),
    8: (2.5, 1.1575e-7, 180.0, 150.6),
}

SAFETY_DAMAGE = 19.0  # 20 HP down to the 1 HP floor
MAX_EXPONENT = 100.0  # overflow guard shared with the Java implementation


def mastery_divisor(mastery):
    return 1.0 + 3.0 * max(0.0, min(1.0, mastery))


def exponent(elapsed, ramp, mastery):
    return min(MAX_EXPONENT, max(0.0, elapsed) / (mastery_divisor(mastery) * ramp))


def dps(gate, elapsed, mastery=1.0, strain=0.0):
    """Current damage per second at ``elapsed + strain`` effective seconds."""
    ramp, growth, _, _ = GATES[gate]
    effective = elapsed + strain
    return (
        growth
        * math.expm1(exponent(effective, ramp, mastery))
        / mastery_divisor(mastery)
    )


def total(gate, elapsed, mastery=1.0, strain=0.0):
    """Damage integral from a fresh (or strain-shifted) start to ``elapsed``."""
    ramp, growth, _, _ = GATES[gate]
    x = exponent(elapsed + strain, ramp, mastery)
    return growth * ramp * (math.expm1(x) - x)


def time_to_damage(gate, damage, mastery=1.0, regen=0.0):
    """Seconds until ``total(t) - regen * t`` reaches ``damage`` (bisection)."""
    ramp, _, _, _ = GATES[gate]
    lo, hi = 0.0, 100.0 * mastery_divisor(mastery) * ramp
    for _ in range(200):
        mid = (lo + hi) / 2.0
        if total(gate, mid, mastery) - regen * mid < damage:
            lo = mid
        else:
            hi = mid
    return (lo + hi) / 2.0


def fmt_duration(seconds):
    if seconds >= 3600.0:
        return f"{seconds / 3600.0:.2f} h"
    if seconds >= 60.0:
        return f"{seconds / 60.0:.2f} min"
    return f"{seconds:.1f} s"


def close_enough(actual, expected, rel=0.015, abs_tol=0.5):
    return math.isclose(actual, expected, rel_tol=rel, abs_tol=abs_tol)


def run_check():
    ok = True

    # The older a gate is not allowed to be the safer it gets: strict decreasing
    # target times from gate 1 through gate 8.
    targets = [GATES[g][2] for g in range(1, 9)]
    monotonic = all(a > b for a, b in zip(targets, targets[1:]))
    ok &= monotonic
    print(
        f"{'OK  ' if monotonic else 'FAIL'} monotonic targets: "
        + " > ".join(fmt_duration(t) for t in targets)
    )

    # Every published target time, recomputed from the ramp/growth table.
    for gate, (_, _, target, _) in GATES.items():
        computed = time_to_damage(gate, SAFETY_DAMAGE)
        passed = close_enough(computed, target)
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} gate {gate}: safety close "
            f"{computed:.2f}s, published {target:.2f}s"
        )

    # The owner's headline requirement: eight gates on full mastery hold at
    # least three minutes, with the calibrated target exactly 180 s.
    eighth = time_to_damage(8, SAFETY_DAMAGE)
    eighth_ok = (
        close_enough(eighth, 180.0, rel=0.0, abs_tol=0.5) and eighth >= 180.0 - 0.5
    )
    ok &= eighth_ok
    print(
        f"{'OK  ' if eighth_ok else 'FAIL'} 8th gate = 180 s at full mastery "
        f"({eighth:.3f}s)"
    )

    # First whole point of health (the bar first visibly moves).
    for gate, (_, _, _, first_hp) in GATES.items():
        computed = time_to_damage(gate, 1.0)
        passed = close_enough(computed, first_hp)
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} gate {gate}: first whole HP "
            f"{computed:.2f}s, published {first_hp:.2f}s"
        )

    # Partial mastery on gate 8: T(m) = T_full * (1 + 3m) / 4.
    for mastery, expected in (
        (0.25, 78.8),
        (0.5, 112.5),
        (0.8, 153.0),
        (0.9, 166.5),
        (1.0, 180.0),
    ):
        computed = time_to_damage(8, SAFETY_DAMAGE, mastery)
        passed = close_enough(computed, expected)
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} gate 8 mastery {mastery:.2f}: "
            f"{computed:.2f}s, published {expected:.2f}s"
        )

    # Regeneration from sec 3.4: the model lets a constant 2 HP/s run for the whole
    # hold, so the drain has to repay 19 + 2*t damage before the safety floor.
    regen_time = time_to_damage(8, SAFETY_DAMAGE, 1.0, regen=2.0)
    regen_ok = close_enough(regen_time, 211.5)
    ok &= regen_ok
    print(
        f"{'OK  ' if regen_ok else 'FAIL'} gate 8 with 2 HP/s regen: "
        f"{regen_time:.2f}s, published 211.5s"
    )

    # Strain hygiene: re-entering without rest starts further up the curve, a
    # full 180 s rest at tau 180 brings it back to ~37% of the residue.
    tau = 180.0
    after_rest = 100.0 * math.exp(-180.0 / tau)
    strain_ok = dps(8, 0.0) < dps(8, 90.0, strain=90.0)
    ok &= strain_ok
    print(
        f"{'OK  ' if strain_ok else 'FAIL'} strain: fresh DPS {dps(8, 0.0):.3g} "
        f"< re-entry after 90 s {dps(8, 90.0, strain=90.0):.3g}; "
        f"180 s rest keeps {after_rest:.1f}% of the residue"
    )

    if not ok:
        raise SystemExit(
            "gate curve regressions moved: check ramp/growth against gates-rework.md sec 3"
        )
    return True


def run_table(args):
    mastery = max(0.0, min(1.0, args.mastery))
    gate = args.gate
    ramp, growth, target, first_hp = GATES[gate]
    print(f"gate {gate}: ramp {ramp} s, growth {growth:.4g}, mastery {mastery:.2f}")
    if args.strain:
        print(f"residual strain {args.strain:.1f}s -> effective elapsed starts there")
    for seconds in args.times or [0.0, 30.0, 90.0, 120.0, 150.0, 180.0]:
        effective = seconds + args.strain
        print(
            f"t={seconds:8.1f}s  x={exponent(effective, ramp, mastery):8.3f}  "
            f"DPS={dps(gate, effective, mastery):12.6g}  "
            f"total={total(gate, effective, mastery):12.6g} HP"
        )
    close_time = time_to_damage(gate, SAFETY_DAMAGE, mastery)
    print(
        f"safety close: {close_time:.2f}s ({fmt_duration(close_time)}) "
        f"vs published {fmt_duration(target)}, first HP {fmt_duration(first_hp)}"
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify every published gate-curve regression",
    )
    parser.add_argument("--gate", type=int, choices=sorted(GATES), default=8)
    parser.add_argument("--mastery", type=float, default=1.0, help="0..1")
    parser.add_argument(
        "--strain",
        type=float,
        default=0.0,
        help="residual strain added to the hold's elapsed time",
    )
    parser.add_argument(
        "--times", default="", help="comma-separated seconds to print in the table"
    )
    args = parser.parse_args()
    if args.check:
        run_check()
    else:
        args.times = [float(v) for v in args.times.split(",") if v.strip()]
        run_table(args)


if __name__ == "__main__":
    main()
