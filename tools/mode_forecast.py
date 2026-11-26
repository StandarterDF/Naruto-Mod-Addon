"""Forecast remaining mode time under rising drain plus residual strain.

Analysis-only synthetic: no game code is touched. It mirrors the formulas from
notes/research/progression/chakra-economy.md so the owner can check windows for
different pools, regen values, modes and combos before approving numbers.

Model per mode:
  drain(t) = B + K * (s0 + t / (1 + mastery))
where B is the starting drain (resource/s), K is the ramp (resource/s^2),
s0 is the residual strain in equivalent active seconds, mastery slows growth.

Chakra rows are percentages of the chosen chakra pool; the sage row is a
percentage of the senin pool and keeps its old beginner burn (12x at mastery 0,
1x at mastery 1). Use --resource senin to run that row with its own pool/regen.
--check re-runs the published control windows for both resources; --check-flat
re-runs the fixed-price rows (chakra fist, water walk and the constant-drain
toggles/channels). All of them pin regeneration down for the forecast, so their
seconds are current / flat rate.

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
    # Fixed-point utility rows: base/ramp are unused, FLAT_RATES below supplies the rate.
    "chakra_fist": (0.0, 0.0, 30.0, "chakra", "flat 0.4/s, regen held down"),
    "water_walk": (0.0, 0.0, 30.0, "chakra", "flat 1.333/s, one-off cast amortised"),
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
    # Constant-drain techniques: base/ramp are unused, FLAT_RATES supplies chakra/s.
    # Every row pins regeneration down while held (regen pinned -> seconds = current / rate).
    # Toggles: ToggleState reports both namespaces, the forecast canonicalises them.
    "senrigan_freecam": (0.0, 0.0, 30.0, "chakra", "flat 40/s, regen pinned"),
    "senrigan_guidance": (
        0.0,
        0.0,
        30.0,
        "chakra",
        "flat 16/s, double debit, regen pinned",
    ),
    "senrigan_evasion": (0.0, 0.0, 30.0, "chakra", "flat 10/s, regen pinned"),
    "senrigan_flight": (0.0, 0.0, 30.0, "chakra", "flat 6/s in air, regen pinned"),
    "silence": (0.0, 0.0, 30.0, "chakra", "flat 4/s, regen pinned"),
    "juken_stance": (0.0, 0.0, 30.0, "chakra", "flat 0.6/s, regen pinned"),
    "chakra_regeneration": (
        0.0,
        0.0,
        30.0,
        "chakra",
        "flat 12/s while hurt, regen pinned",
    ),
    "item_attraction": (0.0, 0.0, 30.0, "chakra", "flat 2/s base, regen pinned"),
    "beast_carry": (0.0, 0.0, 30.0, "chakra", "flat 3/s base, regen pinned"),
    "clone_sacrifice": (0.0, 0.0, 30.0, "chakra", "flat 4/s upkeep, regen pinned"),
    "clone_sparring": (0.0, 0.0, 30.0, "chakra", "flat 8/s, regen pinned"),
    "chakra_adhesion": (0.0, 0.0, 30.0, "chakra", "flat 3/s, regen pinned"),
    "body_adaptation": (0.0, 0.0, 30.0, "chakra", "flat 4/s base, regen pinned"),
    "elemental_edge": (0.0, 0.0, 30.0, "chakra", "flat 4/s, regen pinned"),
    "size_expansion": (0.0, 0.0, 30.0, "chakra", "flat 7/s, regen pinned"),
    "gudodama_guard": (0.0, 0.0, 30.0, "chakra", "flat 4/s, regen pinned"),
    "outer_armor": (0.0, 0.0, 30.0, "chakra", "flat 8/s, regen pinned"),
    "projectile_reflect": (0.0, 0.0, 30.0, "chakra", "flat 8/s, regen pinned"),
    "susanoo_kagutsuchi": (0.0, 0.0, 30.0, "chakra", "flat 8/s, regen pinned"),
    "ore_vein_mining": (0.0, 0.0, 30.0, "chakra", "flat 1/s, regen pinned"),
    # Channeled techniques: they never enter activeToggles; the forecast reads the channel id.
    "chakra_transfer": (0.0, 0.0, 30.0, "chakra", "flat 160/s channel, regen pinned"),
    "kamui": (0.0, 0.0, 30.0, "chakra", "flat 80/s channel, regen pinned"),
    "blade_rain": (0.0, 0.0, 30.0, "chakra", "flat 40/s channel, regen pinned"),
    "chibaku_tensei": (0.0, 0.0, 30.0, "chakra", "flat 40/s channel, regen pinned"),
    "outer_chains": (0.0, 0.0, 30.0, "chakra", "flat 30/s channel, regen pinned"),
    "rasenshuriken": (0.0, 0.0, 30.0, "chakra", "flat 20/s channel, regen pinned"),
    "golden_wheel": (0.0, 0.0, 30.0, "chakra", "flat 16/s channel, regen pinned"),
    "rasengan": (0.0, 0.0, 30.0, "chakra", "flat 12/s channel, regen pinned"),
    "fire_breath": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "water_breath": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "wind_breath": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "wood_breath": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "earth_wall": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "rotation": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "zero_gravity": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "yin_yang_heal": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "chakra_grip": (0.0, 0.0, 30.0, "chakra", "flat 8/s channel, regen pinned"),
    "gravity_drill": (0.0, 0.0, 30.0, "chakra", "flat 8/s channel, regen pinned"),
    "katsuyu_network": (0.0, 0.0, 30.0, "chakra", "flat 8/s channel, regen pinned"),
    "chakra_sensing": (0.0, 0.0, 30.0, "chakra", "flat 6/s channel, regen pinned"),
    "telekinesis_loot": (0.0, 0.0, 30.0, "chakra", "flat 6/s channel, regen pinned"),
    "chakra_thread": (0.0, 0.0, 30.0, "chakra", "flat 5/s channel, regen pinned"),
    "sixty_four_palms": (0.0, 0.0, 30.0, "chakra", "flat 5/s channel, regen pinned"),
    "momoshiki_absorption": (
        0.0,
        0.0,
        30.0,
        "chakra",
        "flat 4/s channel, regen pinned",
    ),
    "size_shift": (0.0, 0.0, 30.0, "chakra", "flat 3/s channel, regen pinned"),
    "byakugan_farsight": (0.0, 0.0, 30.0, "chakra", "flat 2/s channel, regen pinned"),
    # Follow-up audit: channels with constant upkeep that had no row yet.
    "genjutsu": (0.0, 0.0, 30.0, "chakra", "flat 16/s channel, regen pinned"),
    "orb_shot": (0.0, 0.0, 30.0, "chakra", "flat 7/s channel, regen pinned"),
    "tailed_ball": (0.0, 0.0, 30.0, "chakra", "flat 10/s channel, regen pinned"),
    "universal_force": (0.0, 0.0, 30.0, "chakra", "flat 40/s channel, regen pinned"),
    # Base 8/s only: the 0.035 * target max health per tick surcharge is reactive, not a row.
    "shadow_grab": (0.0, 0.0, 30.0, "chakra", "flat 8/s base channel, regen pinned"),
    # Second review pass: only the held cast is priced; amaterasu's 150 tap and cooldown are out.
    "amaterasu": (0.0, 0.0, 30.0, "chakra", "flat 40/s channel, regen pinned"),
    # 40 chakra / 10 ticks while orbs remain; the stock is finite, so 80/s lasts only that long.
    "gudodama_launch": (
        0.0,
        0.0,
        30.0,
        "chakra",
        "flat 80/s while orbs remain, regen pinned",
    ),
}

# Absolute chakra per second, mirroring ModeResourceCurve's flat rows. These are
# prices in points, not percentages of the pool, so they stay the same at 25 or
# 500 max chakra.
FLAT_RATES = {
    # ChakraFistAbility.DRAIN_PER_TICK = 0.02/tick, paid every tick while held.
    "chakra_fist": 0.02 * 20.0,
    # Heaviest one-off water-walk cast is 1.0 chakra (push-up-fast), followed by
    # a 15-tick regen pause in WaterWalkAbility: 1.0 * 20 / 15 per second.
    "water_walk": 1.0 * 20.0 / 15.0,
    # Constant-drain techniques: the per-tick price in the ability * 20 ticks, matching
    # ModeResourceCurve. Reactive/one-off costs (hits, blocks, STEP_COST, stamina) are not rows.
    # Toggles.
    "senrigan_freecam": 2.0 * 20.0,
    # Current behaviour: guidance's handleCost and performServer both debit 0.4/tick, so
    # the forecast uses twice the single source constant. The double charge is not fixed here.
    "senrigan_guidance": 0.4 * 20.0 * 2.0,
    "senrigan_evasion": 0.5 * 20.0,
    "senrigan_flight": 0.3 * 20.0,
    "silence": 0.2 * 20.0,
    "juken_stance": 0.03 * 20.0,
    "chakra_regeneration": 6.0 * 20.0 / 10.0,
    "item_attraction": 0.1 * 20.0,
    "beast_carry": 0.15 * 20.0,
    "clone_sacrifice": 0.2 * 20.0,
    "clone_sparring": 0.4 * 20.0,
    "chakra_adhesion": 0.15 * 20.0,
    "body_adaptation": 0.2 * 20.0,
    "elemental_edge": 0.2 * 20.0,
    "size_expansion": 0.35 * 20.0,
    "gudodama_guard": 0.2 * 20.0,
    "outer_armor": 0.4 * 20.0,
    "projectile_reflect": 0.4 * 20.0,
    "susanoo_kagutsuchi": 0.4 * 20.0,
    "ore_vein_mining": 0.05 * 20.0,
    # Channels (kamui here is the channel, not the kamui_phasing body mode).
    "chakra_transfer": 8.0 * 20.0,
    "kamui": 4.0 * 20.0,
    "blade_rain": 2.0 * 20.0,
    "chibaku_tensei": 2.0 * 20.0,
    "outer_chains": 1.5 * 20.0,
    "rasenshuriken": 1.0 * 20.0,
    "golden_wheel": 0.8 * 20.0,
    "rasengan": 0.6 * 20.0,
    "fire_breath": 0.5 * 20.0,
    "water_breath": 0.5 * 20.0,
    "wind_breath": 0.5 * 20.0,
    "wood_breath": 0.5 * 20.0,
    "earth_wall": 0.5 * 20.0,
    "rotation": 0.5 * 20.0,
    "zero_gravity": 0.5 * 20.0,
    "yin_yang_heal": 0.5 * 20.0,
    "chakra_grip": 0.4 * 20.0,
    "gravity_drill": 0.4 * 20.0,
    "katsuyu_network": 0.4 * 20.0,
    "chakra_sensing": 0.3 * 20.0,
    "telekinesis_loot": 0.3 * 20.0,
    "chakra_thread": 0.25 * 20.0,
    "sixty_four_palms": 0.25 * 20.0,
    "momoshiki_absorption": 0.2 * 20.0,
    "size_shift": 0.15 * 20.0,
    "byakugan_farsight": 0.1 * 20.0,
    # Follow-up audit: channels with constant upkeep.
    "genjutsu": 0.8 * 20.0,
    "orb_shot": 0.35 * 20.0,
    "tailed_ball": 0.5 * 20.0,
    "universal_force": 2.0 * 20.0,
    # Base only: the 0.035 * target max health per tick surcharge is reactive.
    "shadow_grab": 0.4 * 20.0,
    # Second review pass: 2.0/tick held, amortised periodic payment, finite orb stock.
    "amaterasu": 2.0 * 20.0,
    "gudodama_launch": 40.0 * 20.0 / 10.0,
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
    """Return (B, raw K, tau, resource) in resource points per second / second^2.

    Raw K is divided by (1 + mastery) by the forecast, never here: residual strain
    is also measured in raw active seconds, so both must use the same K.
    This mirrors ModeResourceCurve.currentDrainPerSecond on the Java side.
    """
    base_pct, ramp_pct, tau, resource, _ = MODES[name]
    if name in FLAT_RATES:
        return FLAT_RATES[name], 0.0, tau, resource
    factor = max_pool / 100.0
    if resource == "senin":
        # The sage's old beginner burn eases to the 0.4/s master rate; the new
        # ramp is what eventually makes a long practice session expensive.
        m = max(0.0, min(1.0, mastery))
        return base_pct * factor * (12.0 - 11.0 * m), ramp_pct * factor, tau, resource
    return base_pct * factor, ramp_pct * factor, tau, resource


def forecast(names, max_pool, current, regen, mastery, strains, hard_cap=None):
    """Return (seconds, drain_now, drain_end, strain_end) for a combo."""
    b_total = 0.0
    a_total = 0.0
    drains_now = []
    taus = []
    for name, s0 in zip(names, strains):
        b_abs, k_raw, _, _ = mode_abs_values(name, max_pool, mastery)
        drain_now = b_abs + k_raw * s0
        b_total += drain_now
        a_total += 0.5 * k_raw / (1.0 + mastery)
        drains_now.append(drain_now)
    b_net = b_total - regen
    if a_total <= 1e-12:
        # A flat drain empties the pool only while it outpaces regeneration; if
        # regeneration keeps up, the timer reports infinity, not zero. This now
        # matches ModeResourceCurve.forecastRemainingSeconds on the Java side.
        seconds = current / b_net if b_net > 0 else float("inf")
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
        b_abs, k_raw, _, _ = mode_abs_values(name, max_pool, mastery)
        s_end = s0 + seconds / (1.0 + mastery)
        strains_end.append(s_end)
        drain_end += b_abs + k_raw * s_end
    return seconds, drain_now, drain_end, strains_end


def decayed_strain(s_before, rest_s, tau):
    return s_before * math.exp(-rest_s / tau) if tau > 0 else 0.0


def fmt_mmss(seconds):
    if seconds != seconds or seconds == float("inf"):
        return "inf"
    total = int(math.ceil(seconds))
    return f"{total // 60:02d}:{total % 60:02d}"


def validate_resource(names, resource):
    wrong = [name for name in names if MODES[name][3] != resource]
    if wrong:
        raise SystemExit(
            f"mode(s) use a different resource than --resource {resource}: {', '.join(wrong)}. "
            f"Run them with --resource {MODES[wrong[0]][3]}"
        )
    return names


def run_check():
    """Published control windows, so a calibration edit cannot silently move them."""
    controls = [
        ("six_paths", 500.0, 25.0, "chakra", 360.0),
        ("sharingan", 500.0, 5.0, "chakra", 1199.0),
        ("perfect_cloak", 500.0, 15.0, "chakra", 422.0),
        ("sage", 100.0, 0.0, "senin", 135.4),
    ]
    ok = True
    for name, pool, regen, resource, expected in controls:
        seconds, now, end, _ = forecast([name], pool, pool, regen, 1.0, [0.0])
        tolerance = 5.0
        passed = abs(seconds - expected) <= tolerance
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} {name:14s} {resource:6s} "
            f"pool {pool:.0f} regen {regen:.0f}: {seconds:.1f}s "
            f"({fmt_mmss(seconds)}) expected {expected:.1f}s +/- {tolerance:.0f}s"
        )
    if not ok:
        raise SystemExit(
            "control windows moved: check B/K values against chakra-economy.md"
        )
    return ok


def run_check_flat():
    """Fixed-price rows: pool size must not change the rate, seconds stay finite."""
    # (mode, pool, regen, expected seconds). Every constant-drain row pins regeneration
    # down while held, so it is priced with regen 0; water walk is the old one-off cast
    # amortised over its pause and still uses the steady forecast regen.
    cases = [
        ("chakra_fist", 71.0, 0.0, 177.5),  # 71 / 0.4
        ("water_walk", 71.0, 1.0, 213.0),  # 71 / (1.3333 - 1.0)
        ("senrigan_freecam", 71.0, 0.0, 1.8),  # 71 / 40
        ("senrigan_guidance", 71.0, 0.0, 4.4),  # 71 / 16 (double debit)
        ("senrigan_evasion", 71.0, 0.0, 7.1),  # 71 / 10
        ("silence", 71.0, 0.0, 17.8),  # 71 / 4
        ("genjutsu", 71.0, 0.0, 4.4),  # 71 / 16
        ("universal_force", 71.0, 0.0, 1.8),  # 71 / 40
        ("amaterasu", 71.0, 0.0, 1.8),  # 71 / 40 (tap 150 and cooldown excluded)
        ("gudodama_launch", 71.0, 0.0, 0.9),  # 71 / 80 (while orbs remain)
    ]
    ok = True
    for name, pool, regen, expected in cases:
        seconds, drain_now, _, _ = forecast([name], pool, pool, regen, 1.0, [0.0])
        passed = abs(seconds - expected) <= 0.5
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} {name:14s} flat {drain_now:.3f}/s "
            f"pool {pool:.0f} regen {regen:.2f}: {seconds:.1f}s expected {expected:.1f}s +/- 0.5s"
        )
    if not ok:
        raise SystemExit("flat rates moved: check FLAT_RATES against ModeResourceCurve")
    return ok


def run_table(args):
    names = validate_resource(parse_modes(args.modes), args.resource)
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
    print(
        f"modes: {', '.join(names)}  resource={args.resource}  mastery={args.mastery}"
    )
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
    names = validate_resource(parse_modes(args.modes), args.resource)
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
        default=None,
        help="comma list, e.g. six_paths / six_paths,gudodama / sharingan / sage",
    )
    parser.add_argument(
        "--resource",
        choices=["chakra", "senin"],
        default="chakra",
        help="pool the modes draw on; senin defaults to the sage row and a 100-point pool",
    )
    parser.add_argument(
        "--max", type=float, default=None, help="max pool (chakra 500 / senin 100)"
    )
    parser.add_argument(
        "--current", type=float, default=None, help="current resource (default=max)"
    )
    parser.add_argument(
        "--regen",
        type=float,
        default=None,
        help="regen per second (chakra default 25, senin default 0)",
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
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify the published six_paths/sharingan/perfect_cloak/sage control windows",
    )
    parser.add_argument(
        "--check-flat",
        action="store_true",
        help="verify the fixed-price chakra_fist/water_walk and constant-drain forecast rows",
    )
    args = parser.parse_args()
    if args.resource == "senin":
        args.modes = args.modes or "sage"
        args.max = 100.0 if args.max is None else args.max
        args.regen = 0.0 if args.regen is None else args.regen
    else:
        args.modes = args.modes or "six_paths"
        args.max = 500.0 if args.max is None else args.max
        args.regen = 25.0 if args.regen is None else args.regen
    if args.current is None:
        args.current = args.max
    validate_resource(parse_modes(args.modes), args.resource)
    if args.check:
        run_check()
    elif args.check_flat:
        run_check_flat()
    elif args.sweep:
        if not args.values:
            raise SystemExit("--sweep needs --values, e.g. --values 0,5,15,25")
        run_sweep(args)
    else:
        run_table(args)


if __name__ == "__main__":
    main()
