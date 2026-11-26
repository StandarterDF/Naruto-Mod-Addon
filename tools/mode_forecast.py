"""Forecast remaining mode time under rising drain plus residual strain.

Analysis-only synthetic: no game code is touched. It mirrors the formulas from
notes/research/progression/chakra-economy.md so the owner can check windows for
different pools, regen values, modes and combos before approving numbers.

Model per mode:
  drain(t) = B + K * (s0 + t / (1 + mastery))
where B is the starting drain (resource/s), K is the ramp (resource/s^2),
s0 is the residual strain in equivalent active seconds, mastery slows growth.

While a mode is active, strain grows by t / (1 + mastery). While it is off,
strain decays exponentially: s0(rest) = s0 * exp(-rest / tau).
That is the "rest to cool down" rule: quick re-enter keeps almost full drain,
long rest returns the mode to a cheap start.

Combos sum every active mode drain. Each mode keeps its own K, mastery factor
and tau; the forecast solves the combined quadratic.
"""

import argparse
import math

# Base drain and ramp are stored as percent of max chakra per second, so the
# same row works for a 300 pool and an 800 pool. Sage uses senin instead.
MODES = {
    # name: (base_pct, ramp_pct_raw, tau_rest_s, resource, note)
    # ramp_pct_raw is RAW before mastery; effective ramp is raw/(1+mastery).
    "utility": (0.020, 0.00040, 30.0, "chakra", "utility stance"),
    "sharingan": (0.100, 0.00328, 60.0, "chakra", "simple eye 15-25 min"),
    "byakugan": (0.080, 0.00260, 60.0, "chakra", "simple eye"),
    "senrigan": (0.080, 0.00260, 60.0, "chakra", "simple eye"),
    "rinnegan": (0.120, 0.00400, 90.0, "chakra", "key of six paths"),
    "dharma": (0.100, 0.00400, 90.0, "chakra", "control eye"),
    "curse_one": (0.080, 0.00300, 60.0, "chakra", "seal I"),
    "curse_two": (0.100, 0.00400, 90.0, "chakra", "seal II replaces seal I"),
    "lightning": (0.100, 0.00500, 60.0, "chakra", "lightning mode"),
    "chakra_cloak": (0.150, 0.00600, 90.0, "chakra", "cloak"),
    "tailed_cloak": (0.200, 0.00800, 120.0, "chakra", "replaces chakra cloak"),
    "susanoo": (0.180, 0.00800, 120.0, "chakra", "auxiliary"),
    "kamui_phase": (0.250, 0.01600, 120.0, "chakra", "hard cap 120 s"),
    "six_paths": (0.280, 0.05550, 180.0, "chakra", "late 5-7.5 min"),
    "tenseigan": (0.280, 0.05550, 180.0, "chakra", "late 5-7.5 min"),
    "perfect_cloak": (0.280, 0.02800, 180.0, "chakra", "late ~7 min"),
    # Additive parts worn on top of a senior mode.
    "gudodama": (0.020, 0.01000, 180.0, "chakra", "additive over six paths"),
    "otsutsuki": (0.015, 0.00800, 180.0, "chakra", "additive over tenseigan"),
    "six_paths_sage_extra": (0.020, 0.00800, 180.0, "chakra", "sage surcharge"),
    # Senin is an absolute pool (default max 100), so percents do not apply.
    "sage": (0.400, 0.01000, 120.0, "senin", "absolute senin/s"),
}


def parse_modes(spec):
    names = [p.strip() for p in spec.split(",") if p.strip()]
    unknown = [n for n in names if n not in MODES]
    if unknown:
        raise SystemExit(
            f"unknown mode(s): {', '.join(unknown)}. Choices: {', '.join(sorted(MODES))}"
        )
    return names


def mode_abs_values(name, max_pool, mastery):
    base_pct, ramp_pct, tau, resource, _ = MODES[name]
    if resource == "senin":
        # Senin pool is small; keep absolute numbers from SageModeAbility.
        scale = 1.0 / (1.0 + mastery)
        return base_pct, ramp_pct * scale, tau, resource
    factor = max_pool / 100.0
    return base_pct * factor, ramp_pct * factor / (1.0 + mastery), tau, resource


def forecast(names, max_pool, current, regen, mastery, strains, hard_cap=None):
    """Return (seconds, drain_now, drain_end, strain_end) for a combo."""
    b_total = 0.0
    a_total = 0.0
    drains_now = []
    taus = []
    for name, s0 in zip(names, strains):
        base_pct, ramp_pct, tau, resource, _ = MODES[name]
        if resource != "chakra":
            raise SystemExit(
                f"mode {name} uses senin; run it separately with --resource senin"
            )
        b_abs, k_eff, _, _ = mode_abs_values(name, max_pool, mastery)
        b_total += b_abs + (ramp_pct * max_pool / 100.0) * s0
        a_total += 0.5 * (ramp_pct * max_pool / 100.0) / (1.0 + mastery)
        drains_now.append(b_abs + (ramp_pct * max_pool / 100.0) * s0)
        taus.append(tau)
    b_net = b_total - regen
    if a_total <= 1e-12:
        if b_net >= 0:
            return 0.0, sum(drains_now), sum(drains_now), list(strains)
        seconds = current / (-b_net)
    else:
        disc = b_net * b_net + 4.0 * a_total * current
        seconds = (-b_net + math.sqrt(disc)) / (2.0 * a_total)
    if hard_cap is not None:
        seconds = min(seconds, hard_cap)
    drain_now = sum(drains_now)
    # Drain at the end of the forecast window.
    drain_end = 0.0
    strains_end = []
    for name, s0 in zip(names, strains):
        _, k_eff, _, _ = mode_abs_values(name, max_pool, mastery)
        # k_eff already includes 1/(1+mastery); recover raw K for strain update.
        base_pct, ramp_pct, tau, _, _ = MODES[name]
        raw_k = ramp_pct * max_pool / 100.0
        s_end = s0 + seconds / (1.0 + mastery)
        strains_end.append(s_end)
        b_abs = base_pct * max_pool / 100.0
        drain_end += b_abs + raw_k * s_end
    return seconds, drain_now, drain_end, strains_end


def decayed_strain(s_before, rest_s, tau):
    return s_before * math.exp(-rest_s / tau) if tau > 0 else 0.0


def fmt_mmss(seconds):
    if seconds != seconds or seconds == float("inf"):
        return "inf"
    total = int(math.ceil(seconds))
    return f"{total // 60:02d}:{total % 60:02d}"


def run_table(args):
    names = parse_modes(args.modes)
    strains = [args.strain] * len(names)
    if args.rest > 0:
        decayed = []
        for name, s0 in zip(names, strains):
            tau = MODES[name][2]
            decayed.append(decayed_strain(s0, args.rest, tau))
        strains = decayed
    seconds, drain_now, drain_end, strains_end = forecast(
        names,
        args.max,
        args.current,
        args.regen,
        args.mastery,
        strains,
        hard_cap=args.hard_cap,
    )
    print(f"modes: {', '.join(names)}  mastery={args.mastery}")
    print(
        f"pool: {args.current:.0f}/{args.max:.0f}  regen={args.regen:.2f}/s  strain0={strains}"
    )
    print(
        f"forecast: {seconds:.1f}s ({fmt_mmss(seconds)})  "
        f"drain now {drain_now:.2f}/s -> end {drain_end:.2f}/s"
    )
    print(f"strain after run: {[round(s, 1) for s in strains_end]}")
    if args.hard_cap is not None:
        print(f"(hard cap {args.hard_cap:.0f}s applied)")


def run_sweep(args):
    names = parse_modes(args.modes)
    if args.sweep == "regen":
        values = [float(v) for v in args.values.split(",")]
        print("regen/s, seconds, mm:ss, drain_now/s, drain_end/s")
        for regen in values:
            strains = [args.strain] * len(names)
            seconds, now, end, _ = forecast(
                names,
                args.max,
                args.current,
                regen,
                args.mastery,
                strains,
                hard_cap=args.hard_cap,
            )
            print(
                f"{regen:.2f}, {seconds:.1f}, {fmt_mmss(seconds)}, {now:.2f}, {end:.2f}"
            )
    elif args.sweep == "max":
        values = [float(v) for v in args.values.split(",")]
        print("max_pool, seconds, mm:ss (current=max, regen fixed)")
        for max_pool in values:
            strains = [args.strain] * len(names)
            seconds, _, _, _ = forecast(
                names,
                max_pool,
                max_pool,
                args.regen,
                args.mastery,
                strains,
                hard_cap=args.hard_cap,
            )
            print(f"{max_pool:.0f}, {seconds:.1f}, {fmt_mmss(seconds)}")
    elif args.sweep == "rest":
        values = [float(v) for v in args.values.split(",")]
        print("rest_s, strained_s0_after_rest, seconds, mm:ss")
        for rest in values:
            strains = []
            for name in names:
                tau = MODES[name][2]
                strains.append(decayed_strain(args.strain, rest, tau))
            seconds, _, _, _ = forecast(
                names,
                args.max,
                args.current,
                args.regen,
                args.mastery,
                strains,
                hard_cap=args.hard_cap,
            )
            print(
                f"{rest:.0f}, {[round(s, 1) for s in strains]}, {seconds:.1f}, {fmt_mmss(seconds)}"
            )
    else:
        raise SystemExit("--sweep must be regen, max or rest")


def main():
    parser = argparse.ArgumentParser(
        description="Forecast mode uptime under rising drain."
    )
    parser.add_argument(
        "--modes",
        default="six_paths",
        help="comma list, e.g. six_paths / six_paths,gudodama / sharingan",
    )
    parser.add_argument("--max", type=float, default=500.0, help="max chakra")
    parser.add_argument(
        "--current", type=float, default=None, help="current chakra (default=max)"
    )
    parser.add_argument(
        "--regen", type=float, default=25.0, help="chakra regen per second"
    )
    parser.add_argument("--mastery", type=float, default=1.0, help="0..1")
    parser.add_argument(
        "--strain",
        type=float,
        default=0.0,
        help="residual strain in equivalent active seconds",
    )
    parser.add_argument(
        "--rest",
        type=float,
        default=0.0,
        help="rest seconds before this run (decays --strain)",
    )
    parser.add_argument(
        "--hard-cap", type=float, default=None, help="e.g. 120 for kamui phase"
    )
    parser.add_argument("--sweep", choices=["regen", "max", "rest"], default=None)
    parser.add_argument("--values", default="", help="comma values for --sweep")
    args = parser.parse_args()
    if args.current is None:
        args.current = args.max
    if args.sweep:
        if not args.values:
            raise SystemExit("--sweep needs --values, e.g. --values 0,5,15,25")
        run_sweep(args)
    else:
        run_table(args)


if __name__ == "__main__":
    main()
