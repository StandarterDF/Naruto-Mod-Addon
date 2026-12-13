"""Forecast the eight gates' rising health drain and verify the staged mastery curve.

Analysis only - no game code is touched. The formulas mirror
``EightGatesAbility.currentDamagePerSecond`` / ``totalDamage`` so the numbers the
owner approved in notes/research/progression/gates-rework.md sec 3 stay in step with
the implementation:

    u        = min(1, mastery / FULL_LEVEL)
    divisor  = 1 / (1 - u)          gates 1-3   (infinite at FULL_LEVEL: free)
             = 1 + 5 * u^2          gates 4-7
             = 1 + 3 * u^2          gate 8
    base     = 18 * rampSeconds     (the window at zero mastery)
    window   = base * divisor

    x        = effectiveElapsed / (divisor * rampSeconds)
    DPS(t)   = growth * expm1(x) / divisor
    total(t) = growth * rampSeconds * (expm1(x) - x)

``effectiveElapsed`` is the hold's own elapsed time plus the residual strain it
started with, and it only advances while a *paying* tier is open: once the first
three gates are free, wearing them is not a hold. expm1 is used rather than
exp(x) - 1 so the tiny early rates keep their precision; the exponent is clamped at
100, the same overflow guard the Java side uses.

The published table is:

    gate: (ramp_s, growth, target_zero_mastery_s, target_full_mastery_s)

``target_full_mastery_s`` is ``None`` for gates 1-3 because they are free there.
``--check`` re-verifies the table, the strict monotonicity of both ends, the
eighth gate's 180-second ceiling, the free tiers and the partial-mastery / regen
regressions. The numbers are taken from gates-rework.md sec 3.2-3.4.
"""

import argparse
import math

FULL_LEVEL = 0.95
FREE_GATES = 3
SAFETY_DAMAGE = 19.0  # 20 HP down to the 1 HP floor
MAX_EXPONENT = 100.0  # overflow guard shared with the Java implementation

# gates-rework.md sec 3.2. growth = 19 / (ramp * (e^18 - 1 - 18)), so the safety
# close lands exactly at x = 18 and ramp alone sets a tier's window.
GATES = {
    1: (33.333333, 8.681091e-9, 600.0, None),
    2: (23.023599, 1.256840e-8, 414.4, None),
    3: (15.902583, 1.819640e-8, 286.2, None),
    4: (10.984041, 2.634456e-8, 197.7, 1186.3),
    5: (7.586765, 3.814138e-8, 136.6, 819.4),
    6: (5.240239, 5.522071e-8, 94.3, 565.9),
    7: (3.619475, 7.994798e-8, 65.2, 390.9),
    8: (2.5, 1.157479e-7, 45.0, 180.0),
}


def mastery_share(mastery):
    return max(0.0, min(1.0, mastery / FULL_LEVEL))


def mastery_divisor(gate, mastery):
    u = mastery_share(mastery)
    if gate <= FREE_GATES:
        return math.inf if u >= 1.0 else 1.0 / (1.0 - u)
    cap = 6.0 if gate < 8 else 4.0
    return 1.0 + (cap - 1.0) * u * u


def is_free(gate, mastery):
    return math.isinf(mastery_divisor(gate, mastery))


def exponent(elapsed, ramp, gate, mastery):
    divisor = mastery_divisor(gate, mastery)
    if math.isinf(divisor):
        return 0.0
    return min(MAX_EXPONENT, max(0.0, elapsed) / (divisor * ramp))


def dps(gate, elapsed, mastery=1.0, strain=0.0):
    """Current damage per second at ``elapsed + strain`` effective seconds."""
    ramp, growth, _, _ = GATES[gate]
    if is_free(gate, mastery):
        return 0.0
    x = exponent(elapsed + strain, ramp, gate, mastery)
    return growth * math.expm1(x) / mastery_divisor(gate, mastery)


def total(gate, elapsed, mastery=1.0, strain=0.0):
    """Damage integral from a fresh (or strain-shifted) start to ``elapsed``."""
    ramp, growth, _, _ = GATES[gate]
    if is_free(gate, mastery):
        return 0.0
    x = exponent(elapsed + strain, ramp, gate, mastery)
    return growth * ramp * (math.expm1(x) - x)


def time_to_damage(gate, damage, mastery=1.0, regen=0.0):
    """Seconds until ``total(t) - regen * t`` reaches ``damage`` (bisection)."""
    ramp, _, _, _ = GATES[gate]
    divisor = mastery_divisor(gate, mastery)
    if math.isinf(divisor):
        return math.inf
    lo, hi = 0.0, 100.0 * divisor * ramp
    for _ in range(200):
        mid = (lo + hi) / 2.0
        if total(gate, mid, mastery) - regen * mid < damage:
            lo = mid
        else:
            hi = mid
    return (lo + hi) / 2.0


def fmt_duration(seconds):
    if seconds == math.inf:
        return "free"
    if seconds >= 3600.0:
        return f"{seconds / 3600.0:.2f} h"
    if seconds >= 60.0:
        return f"{seconds / 60.0:.2f} min"
    return f"{seconds:.1f} s"


def close_enough(actual, expected, rel=0.015, abs_tol=0.5):
    return math.isclose(actual, expected, rel_tol=rel, abs_tol=abs_tol)


def run_check():
    ok = True

    # Zero mastery: the ladder must be strictly shorter with every gate, from ten
    # minutes at the first to forty-five seconds at the eighth.
    zero = [time_to_damage(g, SAFETY_DAMAGE, 0.0) for g in range(1, 9)]
    monotonic = all(a > b for a, b in zip(zero, zero[1:]))
    ok &= monotonic
    print(
        f"{'OK  ' if monotonic else 'FAIL'} zero-mastery windows decreasing: "
        + " > ".join(fmt_duration(t) for t in zero)
    )

    for gate, (_, _, target, _) in GATES.items():
        computed = time_to_damage(gate, SAFETY_DAMAGE, 0.0)
        passed = close_enough(computed, target)
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} gate {gate} at 0%: safety close "
            f"{computed:.2f}s, published {target:.2f}s"
        )

    # Fully mastered: gates 1-3 cost nothing, 4-7 are 1.5x their old windows and
    # the eighth keeps its three-minute ceiling.
    for gate, (_, _, _, target) in GATES.items():
        computed = time_to_damage(gate, SAFETY_DAMAGE, FULL_LEVEL)
        if target is None:
            passed = math.isinf(computed) and dps(gate, 600.0, FULL_LEVEL) == 0.0
            expected = "free"
        else:
            passed = close_enough(computed, target) and not math.isinf(computed)
            expected = f"{target:.2f}s"
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} gate {gate} at {FULL_LEVEL:.0%}: "
            f"{fmt_duration(computed)}, published {expected}"
        )

    # Strictly shorter with every gate at full mastery too (free tiers excluded).
    full = [time_to_damage(g, SAFETY_DAMAGE, FULL_LEVEL) for g in range(4, 9)]
    full_monotonic = all(a > b for a, b in zip(full, full[1:]))
    ok &= full_monotonic
    print(
        f"{'OK  ' if full_monotonic else 'FAIL'} full-mastery windows decreasing: "
        + " > ".join(fmt_duration(t) for t in full)
    )

    # The eighth gate's headline ceiling: exactly three minutes at full mastery.
    eighth = time_to_damage(8, SAFETY_DAMAGE, FULL_LEVEL)
    eighth_ok = close_enough(eighth, 180.0, rel=0.0, abs_tol=0.5)
    ok &= eighth_ok
    print(
        f"{'OK  ' if eighth_ok else 'FAIL'} 8th gate = 180 s at full mastery "
        f"({eighth:.3f}s)"
    )

    # The free tiers must switch on exactly at FULL_LEVEL, not one step earlier.
    for gate in range(1, FREE_GATES + 1):
        just_below = time_to_damage(gate, SAFETY_DAMAGE, FULL_LEVEL - 0.01)
        free_now = time_to_damage(gate, SAFETY_DAMAGE, FULL_LEVEL)
        passed = math.isfinite(just_below) and math.isinf(free_now)
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} gate {gate} free switch: "
            f"{fmt_duration(just_below)} at {FULL_LEVEL - 0.01:.0%} -> "
            f"{fmt_duration(free_now)} at {FULL_LEVEL:.0%}"
        )

    # First whole point of health on the first gate at zero mastery: the bar first
    # visibly moves around eight and a half minutes in.
    first_hp = time_to_damage(1, 1.0, 0.0)
    first_ok = close_enough(first_hp, 502.0, rel=0.01, abs_tol=1.0)
    ok &= first_ok
    print(
        f"{'OK  ' if first_ok else 'FAIL'} gate 1 first whole HP at 0%: "
        f"{first_hp:.2f}s, published 502.00s"
    )

    # Partial mastery on gate 8: window = 45 s * (1 + 3u^2).
    for mastery, expected in (
        (0.25, 54.3),
        (0.5, 82.4),
        (0.8, 140.7),
        (0.9, 166.2),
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
    regen_time = time_to_damage(8, SAFETY_DAMAGE, FULL_LEVEL, regen=2.0)
    regen_ok = close_enough(regen_time, 211.5)
    ok &= regen_ok
    print(
        f"{'OK  ' if regen_ok else 'FAIL'} gate 8 with 2 HP/s regen: "
        f"{regen_time:.2f}s, published 211.5s"
    )

    # Strain hygiene: re-entering without rest starts further up the curve.
    strain_ok = dps(8, 0.0) < dps(8, 90.0, strain=90.0)
    ok &= strain_ok
    print(
        f"{'OK  ' if strain_ok else 'FAIL'} strain: fresh DPS {dps(8, 0.0):.3g} "
        f"< re-entry after 90 s {dps(8, 90.0, strain=90.0):.3g}"
    )

    if not ok:
        raise SystemExit(
            "gate curve regressions moved: check ramp/growth against gates-rework.md sec 3"
        )
    return True


def run_table(args):
    mastery = max(0.0, min(1.0, args.mastery))
    gate = args.gate
    ramp, growth, target, target_full = GATES[gate]
    divisor = mastery_divisor(gate, mastery)
    print(
        f"gate {gate}: ramp {ramp} s, growth {growth:.4g}, mastery {mastery:.2f}, "
        f"divisor {'free' if math.isinf(divisor) else f'{divisor:.3f}'}"
    )
    if args.strain:
        print(f"residual strain {args.strain:.1f}s -> effective elapsed starts there")
    for seconds in args.times or [0.0, 30.0, 90.0, 120.0, 150.0, 180.0]:
        effective = seconds + args.strain
        print(
            f"t={seconds:8.1f}s  x={exponent(effective, ramp, gate, mastery):8.3f}  "
            f"DPS={dps(gate, effective, mastery):12.6g}  "
            f"total={total(gate, effective, mastery):12.6g} HP"
        )
    close_time = time_to_damage(gate, SAFETY_DAMAGE, mastery)
    print(
        f"safety close: {close_time:.2f}s ({fmt_duration(close_time)}) "
        f"vs published {fmt_duration(target)} at 0%, "
        f"{fmt_duration(target_full) if target_full is not None else 'free'} at full"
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
