"""Forecast remaining mode time under rising drain plus residual strain.

Analysis-only synthetic: no game code is touched. It mirrors the formulas from
notes/research/progression/chakra-economy.md so the owner can check windows for
different pools, regen values, modes and combos before approving numbers.

Model per mode:
  drain(t) = B + K * (s0 + t / mastery_time_divisor)
where B is the starting drain (resource/s), K is the ramp (resource/s^2),
s0 is the residual strain in equivalent active seconds, mastery slows growth.
There is no cap on the ramp and no through-the-pool clamp: the drain keeps
rising and passes any finite regeneration, which is what makes every curve row
end. The calibrated ramp table keeps the strongest passive build (1200 chakra,
23.6/s) under a 60-minute hold at full mastery - see hold_seconds() and
tools/check_mode_ceiling.py.

Chakra rows are percentages of the chosen chakra pool; the sage row is a
percentage of the senin pool with a beginner burn of 120x at mastery 0 falling
as (1-m)^5 to 1x at mastery 1. Use --resource senin to run that row with its own
pool/regen.
--check re-runs the published control windows plus the converted
percentage toggles (Senrigan flight, Kagutsuchi, the pinned sub-stances);
--check-flat re-runs the genuinely fixed-price rows (water walk, silence,
channels). Flat and pinned rows block passive regeneration while held, so
they are priced with regen 0.

While a mode is active, strain grows by t / mastery_time_divisor. While it is off,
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
    # ramp_pct_raw is RAW before mastery; effective ramp is raw / mastery_time_divisor().
    "utility": (
        0.020,
        0.00040,
        30.0,
        "chakra",
        "utility stance",
    ),  # Fixed-point utility rows: base/ramp are unused, FLAT_RATES below supplies the rate.
    "divided_cloak": (
        0.020,
        0.00040,
        30.0,
        "chakra",
        "basic support cloak; 5x own row on the reference build",
    ),
    "chakra_fist": (
        0.080,
        0.00100,
        60.0,
        "chakra",
        "curve 0.08% pool/s + ramp, regen pinned",
    ),
    "water_walk": (
        0.0,
        0.0,
        30.0,
        "chakra",
        "live 2.4/s steady, 20/s fast push-up, 0 dry",
    ),
    "sharingan": (0.100, 0.00380, 60.0, "chakra", "simple eye 15-25 min"),
    "byakugan": (0.080, 0.00380, 60.0, "chakra", "simple eye"),
    "senrigan": (0.080, 0.00380, 60.0, "chakra", "simple eye"),
    "rinnegan": (0.120, 0.00400, 90.0, "chakra", "key of six paths"),
    "dharma": (0.100, 0.00400, 90.0, "chakra", "control eye"),
    "curse_one": (0.090, 0.00900, 60.0, "chakra", "seal I"),
    "curse_two": (0.100, 0.00400, 90.0, "chakra", "seal II replaces seal I"),
    "lightning": (0.100, 0.00500, 60.0, "chakra", "lightning mode"),
    "chakra_cloak": (0.150, 0.00600, 90.0, "chakra", "cloak"),
    "tailed_cloak": (0.200, 0.00800, 120.0, "chakra", "replaces chakra cloak"),
    "susanoo": (
        0.180,
        0.00320,
        120.0,
        "chakra",
        "eye cap off past 90%; base fades to half; combo with Sharingan capped at its old mastered window",
    ),
    "kamui_phase": (1.000, 0.05000, 120.0, "chakra", "hard cap 120 s"),
    "six_paths": (1.23100, 0.00394, 180.0, "chakra", "late 7-12 min"),
    "tenseigan": (
        0.280,
        0.00550,
        180.0,
        "chakra",
        "late eye: steep start, ramp ends it; no mastery floor",
    ),
    "perfect_cloak": (
        1.48880,
        0.00468,
        180.0,
        "chakra",
        "late 5-15 min, base fades to half at full mastery",
    ),
    # Additive parts worn on top of a senior mode.
    "gudodama": (0.020, 0.01000, 180.0, "chakra", "additive over six paths"),
    "otsutsuki": (0.015, 0.00800, 180.0, "chakra", "additive over tenseigan"),
    "six_paths_sage_extra": (0.020, 0.00800, 180.0, "chakra", "sage surcharge"),
    # Senin is an absolute pool (default max 100), so percents do not apply.
    "sage": (0.040, 0.00007111, 120.0, "senin", "absolute senin/s"),
    # Constant-drain techniques: base/ramp are unused, FLAT_RATES supplies chakra/s.
    # Every row pins regeneration down while held (regen pinned -> seconds = current / rate).
    # Toggles: ToggleState reports both namespaces, the forecast canonicalises them.
    # Curved toggles converted from old fixed point prices: percentages of the current pool,
    # each with its own ramp. Only rows whose upkeep tick still re-arms the regeneration pause
    # (pinsRegen) are priced with regen 0; the fast sub-stances below pay with delay 0 and let
    # passive regeneration work. Mirrors ModeResourceCurve.CURVES.
    "senrigan_freecam": (
        1.200,
        0.00300,
        90.0,
        "chakra",
        "curve 1.2% pool/s + ramp, regen allowed",
    ),
    "senrigan_guidance": (
        1.250,
        0.00300,
        90.0,
        "chakra",
        "curve 1.25% pool/s + ramp, regen allowed",
    ),
    "senrigan_evasion": (
        1.250,
        0.00300,
        90.0,
        "chakra",
        "curve 1.25% pool/s + ramp, regen allowed",
    ),
    "senrigan_flight": (
        1.200,
        0.00300,
        90.0,
        "chakra",
        "curve 1.2% pool/s + ramp while airborne, regen allowed",
    ),
    "silence": (0.0, 0.0, 30.0, "chakra", "flat 4/s, regen pinned"),
    "juken_stance": (
        0.120,
        0.00100,
        60.0,
        "chakra",
        "curve 0.12% pool/s, free at mastery >= 50%",
    ),
    "chakra_regeneration": (
        0.0,
        0.0,
        30.0,
        "chakra",
        "special periodic heal price ~12/s while hurt, regen pinned",
    ),
    "item_attraction": (
        0.400,
        0.00100,
        60.0,
        "chakra",
        "curve 0.4% pool/s + ramp, + per-item surcharge outside the row",
    ),
    "beast_carry": (
        0.600,
        0.00300,
        90.0,
        "chakra",
        "curve 0.6% pool/s + ramp, regen pinned",
    ),
    "clone_sacrifice": (0.0, 0.0, 30.0, "chakra", "flat 4/s upkeep, regen pinned"),
    "clone_sparring": (
        1.600,
        0.00300,
        90.0,
        "chakra",
        "curve 1.6% pool/s + ramp, regen allowed",
    ),
    "chakra_adhesion": (0.0, 0.0, 30.0, "chakra", "flat 3/s, regen pinned"),
    "body_adaptation": (0.0, 0.0, 30.0, "chakra", "flat 4/s base, regen pinned"),
    "elemental_edge": (
        0.800,
        0.00300,
        90.0,
        "chakra",
        "curve 0.8% pool/s + ramp, regen pinned",
    ),
    "size_expansion": (
        1.400,
        0.00300,
        90.0,
        "chakra",
        "curve 1.4% pool/s + ramp, regen allowed",
    ),
    "gudodama_guard": (
        0.100,
        0.00300,
        90.0,
        "chakra",
        "curve 0.1% pool/s + ramp, regen allowed",
    ),
    "outer_armor": (
        1.200,
        0.00300,
        90.0,
        "chakra",
        "curve 1.2% pool/s + ramp, regen allowed",
    ),
    "projectile_reflect": (
        0.850,
        0.00300,
        90.0,
        "chakra",
        "curve 0.85% pool/s + ramp, regen allowed",
    ),
    "susanoo_kagutsuchi": (
        0.750,
        0.00300,
        90.0,
        "chakra",
        "curve 0.75% pool/s + ramp, regen allowed",
    ),
    "ore_vein_mining": (
        0.200,
        0.00100,
        60.0,
        "chakra",
        "curve 0.2% pool/s + ramp, regen pinned",
    ),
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
    "space_drill": (
        0.0,
        0.0,
        30.0,
        "chakra",
        "flat 10/s base, drop 24/s, regen pinned",
    ),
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

# Share of the *starting price* still paid at full mastery. Mirrors
# Curve.baseMasteryFloor in ModeResourceCurve. Rows absent from this table keep 1.0.
BASE_MASTERY_FLOORS = {
    "divided_cloak": 0.2,
    "chakra_fist": 0.2,
    "sharingan": 0.2,
    "byakugan": 0.2,
    "senrigan": 1.0 / 3.0,
    "rinnegan": 1.0 / 3.0,
    "dharma": 1.0 / 3.0,
    "curse_one": 0.2,
    "curse_two": 1.0 / 3.0,
    "lightning": 0.2,
    "chakra_cloak": 0.2,
    "tailed_cloak": 1.0 / 3.0,
    "susanoo": 0.5,
    "kamui_phase": 0.5,
    "six_paths": 0.5,
    "tenseigan": 1.0 / 3.0,
    "perfect_cloak": 0.5,
    "gudodama": 0.5,
    "otsutsuki": 0.5,
    "six_paths_sage_extra": 0.5,
    "senrigan_freecam": 1.0 / 3.0,
    "senrigan_guidance": 1.0 / 3.0,
    "senrigan_evasion": 1.0 / 3.0,
    "senrigan_flight": 1.0 / 3.0,
    "item_attraction": 0.2,
    "beast_carry": 0.2,
    "clone_sparring": 0.2,
    "elemental_edge": 0.2,
    "size_expansion": 0.2,
    "gudodama_guard": 0.5,
    "outer_armor": 1.0 / 3.0,
    "projectile_reflect": 1.0 / 3.0,
    "susanoo_kagutsuchi": 0.5,
    "ore_vein_mining": 0.2,
}

# Ramp divider at full mastery; the effective divisor at mastery m is
# 1 + m * (divisor - 1). Rows absent keep the legacy 2.0 (halved ramp at 100%).
# Mirrors Curve.rampMasteryDivisor in ModeResourceCurve; values are calibrated on the
# reference build (1200 chakra, 23.6/s regen, 19 clones) by tools/mode_hold_report.py.
RAMP_MASTERY_DIVISORS = {
    "divided_cloak": 6.369,
    "chakra_fist": 29.305,
    "sharingan": 7.881,
    "byakugan": 7.932,
    "senrigan": 4.103,
    "rinnegan": 4.059,
    "dharma": 4.081,
    "curse_one": 8.004,
    "curse_two": 4.081,
    "lightning": 7.909,
    "chakra_cloak": 7.804,
    "tailed_cloak": 4.010,
    "susanoo": 1.018,
    "kamui_phase": 2.404,
    "six_paths": 1.719,
    "tenseigan": 3.894,
    "perfect_cloak": 2.0,
    "gudodama": 2.484,
    "otsutsuki": 2.474,
    "six_paths_sage_extra": 2.472,
    "senrigan_freecam": 1.913,
    "senrigan_guidance": 1.839,
    "senrigan_evasion": 1.839,
    "senrigan_flight": 1.913,
    "item_attraction": 27.748,
    "beast_carry": 26.844,
    "clone_sparring": 3.442,
    "elemental_edge": 26.619,
    "size_expansion": 4.086,
    "gudodama_guard": 1.775,
    "outer_armor": 1.848,
    "projectile_reflect": 2.105,
    "susanoo_kagutsuchi": 2.101,
    "ore_vein_mining": 28.624,
}


def mastery_time_divisor(name, mastery):
    """Divider on elapsed time/strain at this mastery (Java: masteryTimeDivisor)."""
    m = max(0.0, min(1.0, mastery))
    return 1.0 + m * (RAMP_MASTERY_DIVISORS.get(name, 2.0) - 1.0)


# Rows whose ability stops charging upkeep entirely at or above a mastery.
FREE_AT_MASTERY = {
    "juken_stance": 0.5,
}

# Rows whose paying tick re-arms the post-spend regeneration pause for the whole hold,
# mirroring ModeResourceCurve.Curve.pinsRegen. While one of these is up, passive
# regeneration is pinned down, so a hold is priced with regen 0 (except juken_stance at
# half mastery and above, which is held for free and does not pin).
PINS_REGEN = {
    "water_walk",
    "silence",
    "chakra_adhesion",
    "body_adaptation",
    "clone_sacrifice",
    "chakra_fist",
    "juken_stance",
    "chakra_regeneration",
    "item_attraction",
    "beast_carry",
    "elemental_edge",
    "ore_vein_mining",
    "chakra_transfer",
    "kamui",
    "blade_rain",
    "chibaku_tensei",
    "outer_chains",
    "rasenshuriken",
    "golden_wheel",
    "rasengan",
    "fire_breath",
    "water_breath",
    "wind_breath",
    "wood_breath",
    "earth_wall",
    "rotation",
    "zero_gravity",
    "yin_yang_heal",
    "chakra_grip",
    "gravity_drill",
    "space_drill",
    "katsuyu_network",
    "chakra_sensing",
    "telekinesis_loot",
    "chakra_thread",
    "sixty_four_palms",
    "momoshiki_absorption",
    "size_shift",
    "byakugan_farsight",
    "genjutsu",
    "orb_shot",
    "tailed_ball",
    "universal_force",
    "shadow_grab",
    "amaterasu",
    "gudodama_launch",
}


def regen_pinned(name, mastery):
    """Whether the row pins passive regeneration at this mastery (Java: pinsRegen)."""
    if name == "juken_stance" and mastery >= 0.5:
        return False
    return name in PINS_REGEN


# Absolute chakra per second for rows that are still fixed-point prices. Priced in points,
# not percentages of the pool, so they stay the same at 25 or 1000 max chakra. The converted
# toggles (chakra_fist, senrigan_*, item_attraction, beast_carry, clone_sparring,
# elemental_edge, size_expansion, gudodama_guard, outer_armor, projectile_reflect,
# susanoo_kagutsuchi, ore_vein_mining, juken_stance) are percentage CURVES in MODES above and
# must not be listed here.
#
# Special forecast rules mirrored from ModeResourceCurve / the abilities:
#   * lightning_mode: the whole curve is paid at 3x outside a thunderstorm (the HUD
#     forecast applies the same weather multiplier);
#   * juken_stance: free to hold at mastery >= 0.5 (no drain, no regen pin);
#   * chakra_regeneration: periodic payment per healInterval (this flat row), not the
#     row's curve numbers;
#   * chakra_sensing/body_adaptation/item_attraction: priced by the ability's own
#     masteryCost path (extra sense discount, lava price, per-item surcharge).
FLAT_RATES = {
    # Water walk is priced live by NinjaData#updateModeForecast from the fuel actually being
    # spent: 1.0/tick (20/s) on a fast push-up, 0.12/tick (2.4/s) on a steady surface and
    # nothing on dry ground. This row models the steady walk.
    "water_walk": 0.12 * 20.0,
    # Constant-drain techniques: the per-tick price in the ability * 20 ticks, matching
    # ModeResourceCurve. Reactive/one-off costs (hits, blocks, STEP_COST, stamina) are not rows.
    # Toggles that still pay fixed points rather than a percentage curve.
    "silence": 0.2 * 20.0,
    # Periodic heal: 6 chakra per heal, one heal per 10 ticks at no mastery (~12/s baseline).
    "chakra_regeneration": 6.0 * 20.0 / 10.0,
    "clone_sacrifice": 0.2 * 20.0,
    "chakra_adhesion": 0.15 * 20.0,
    "body_adaptation": 0.2 * 20.0,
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
    # Normal-size base; drop mode costs 1.2/tick (24/s) and is not a separate row.
    "space_drill": 0.5 * 20.0,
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
        # The Sage keeps a steep beginner burn, but mastery buys most of its relief in the
        # first half of the bar: 120x at zero mastery, 1x at full (fifth-power falloff).
        m = max(0.0, min(1.0, mastery))
        beginner = 1.0 + 119.0 * (1.0 - m) ** 5
        return base_pct * factor * beginner, ramp_pct * factor, tau, resource
    base_scale = 1.0 + (BASE_MASTERY_FLOORS.get(name, 1.0) - 1.0) * max(
        0.0, min(1.0, mastery)
    )
    return base_pct * factor * base_scale, ramp_pct * factor, tau, resource


def is_free_upkeep(name, mastery):
    """Rows held for free at this mastery (Juken stance frees itself at 50%)."""
    threshold = FREE_AT_MASTERY.get(name)
    return threshold is not None and mastery >= threshold


def _mastery_of(mastery, name):
    if isinstance(mastery, dict):
        return mastery.get(name, 1.0)
    return mastery


def _sage_chakra_per_second(sage_mastery):
    """SageModeAbility adds lerp(sageMastery, 0.15, 0.5) chakra per tick = 3..10/s."""
    m = max(0.0, min(1.0, sage_mastery))
    return (0.15 + (0.5 - 0.15) * m) * 20.0


def forecast(
    names,
    max_pool,
    current,
    regen,
    mastery,
    strains,
    hard_cap=None,
    sage_active=False,
    sage_mastery=1.0,
):
    """Return (seconds, drain_now, drain_end, strain_end) for a combo.

    Any pinned row disables passive regeneration for the whole combo while it is
    up, matching the server's post-spend pause. Curved rows also receive the
    Sage upkeep discount (x0.8) and Sage's direct chakra top-up when requested.
    """
    if isinstance(names, str):
        names = [names]
    active = [
        (name, _mastery_of(mastery, name), strains[i] if i < len(strains) else 0.0)
        for i, name in enumerate(names)
    ]
    active = [(name, m, s0) for name, m, s0 in active if not is_free_upkeep(name, m)]
    pinned = any(regen_pinned(name, m) for name, m, _ in active)
    effective_regen = 0.0 if pinned else regen
    if sage_active and not any(MODES[name][3] == "senin" for name, _, _ in active):
        effective_regen += _sage_chakra_per_second(sage_mastery)
    sage_mult = 0.8 if sage_active else 1.0

    b_total = 0.0
    a_total = 0.0
    drains_now = []
    for name, m, s0 in active:
        b_abs, k_raw, _tau, resource = mode_abs_values(name, max_pool, m)
        if resource != "senin":
            b_abs *= sage_mult
            k_raw *= sage_mult
        drain_now = b_abs + k_raw * s0
        b_total += drain_now
        a_total += 0.5 * k_raw / mastery_time_divisor(name, m)
        drains_now.append(drain_now)

    b_net = b_total - effective_regen
    if a_total <= 1e-12:
        # A flat drain empties the pool only while it outpaces regeneration; if
        # regeneration keeps up, the timer reports infinity, not zero. This now
        # matches ModeResourceCurve.forecastRemainingSeconds on the Java side.
        seconds = current / b_net if b_net > 0 else float("inf")
    elif b_net < 0.0 and current >= max_pool - 1e-6 and current > 0.0:
        # Full pool with inflow above the starting drain: the excess is lost at the
        # ceiling (addChakra clamps), so the hold starts falling only when the ramp
        # catches the inflow. Mirrors forecastRemainingSeconds(a, net, current, true).
        wait = (-b_net) / (2.0 * a_total)
        seconds = wait + math.sqrt(current / a_total)
    else:
        disc = b_net * b_net + 4.0 * a_total * current
        seconds = (-b_net + math.sqrt(disc)) / (2.0 * a_total)
    if hard_cap is not None:
        seconds = min(seconds, hard_cap)
    drain_now_total = sum(drains_now)
    # Drain at the end of the forecast window.
    drain_end = 0.0
    strains_end = []
    for name, m, s0 in active:
        b_abs, k_raw, _tau, resource = mode_abs_values(name, max_pool, m)
        if resource != "senin":
            b_abs *= sage_mult
            k_raw *= sage_mult
        s_end = s0 + seconds / mastery_time_divisor(name, m)
        strains_end.append(s_end)
        drain_end += b_abs + k_raw * s_end
    return seconds, drain_now_total, drain_end, strains_end


def decayed_strain(s_before, rest_s, tau):
    return s_before * math.exp(-rest_s / tau) if tau > 0 else 0.0


# ---------------------------------------------------------------------------
# Exact hold simulation
# ---------------------------------------------------------------------------
# forecast() above uses the closed form, which assumes a constant ramp slope. The live
# charge also multiplies that slope by the growing shared-fatigue factor
# (NinjaData.accumulateCommonStrain). The hold-time report and the 60-minute ceiling gate
# therefore walk the real per-tick balance instead of trusting the quadratic root.
TICK_SECONDS = 0.05
COMMON_ACCUM_PER_SECOND = 0.05  # NinjaData.COMMON_ACCUM_PER_SECOND
COMMON_RAMP_COEF = 0.005  # ModeResourceCurve.COMMON_DRAIN_COEF
COMMON_RAMP_CAP = 200.0  # ModeResourceCurve.COMMON_CAP_SECONDS
COMMON_TAU_SECONDS = 300.0 * 10.0  # NinjaData.COMMON_TAU_SECONDS * REST_STRETCH

# The strongest passive regeneration build the ceiling is measured against: armour
# 13.2/s (chakra_regen III x4 + Mist headband + Akatsuki cloak) + passive 1.0/s +
# full tree 6.35/s + stat scrolls 3.0/s. 19 fully mastered clones add +10.14% ramp.
CEILING_SECONDS = 3600.0
CEILING_POOL = 1200.0
CEILING_REGEN = 23.6
CEILING_CLONE_LOAD = 0.1014
# Owner decision (01.12, extended when the ceiling moved to 60 minutes): the utility
# fallback and the Divided Cloak stay outside the ceiling; the Divided Cloak is also
# bounded in play by the Eight Trigrams Seal (25-37.5 min).
EXEMPT_FROM_CEILING = {"utility", "divided_cloak"}

# The older audit build kept in the report for comparison: armour + passive only.
AUDIT_POOL = 1200.0
AUDIT_REGEN = 14.2


def hold_seconds(
    name,
    mastery,
    pool=CEILING_POOL,
    regen=CEILING_REGEN,
    clone_load=CEILING_CLONE_LOAD,
    horizon=7200.0,
    tick=TICK_SECONDS,
    strains0=None,
    strain_mult=1.0,
    sage_active=False,
    sage_mastery=1.0,
    hard_cap=None,
):
    """Seconds until the pool empties, walking the live drain tick by tick.

    Accepts one mode name or a list of names held together (parent eye + stance chains).
    Mirrors ModeResourceCurve.currentDrainPerSecond plus NinjaData.tickModeStrain,
    accumulateCommonStrain and decayCommonStrain: the per-mode strain grows by
    t / (1 + mastery), the shared fatigue adds 0.05/s and cools by exp(-tick / 3000) every
    tick, its ramp factor caps at 200 seconds, and the ramp is multiplied by
    (1 + 0.005 * common). A row with pinsRegen disables passive regeneration for the whole
    hold, exactly as the server's post-spend pause does while its upkeep tick keeps paying.
    A free row (Juken stance at mastery >= 50%) contributes no drain and does not pin.
    """
    names = [name] if isinstance(name, str) else list(name)
    mdict = {n: max(0.0, min(1.0, _mastery_of(mastery, n))) for n in names}
    strains0 = list(strains0) if strains0 is not None else [0.0] * len(names)

    active = []
    for i, n in enumerate(names):
        m = mdict[n]
        if is_free_upkeep(n, m):
            continue
        if n in FLAT_RATES:
            active.append((n, FLAT_RATES[n], 0.0, m, strains0[i]))
            continue
        b_abs, k_raw, _tau, resource = mode_abs_values(n, pool, m)
        if sage_active and resource != "senin":
            b_abs *= 0.8
            k_raw *= 0.8
        active.append((n, b_abs, k_raw, m, strains0[i]))
    if not active:
        return float("inf")

    pinned = any(regen_pinned(n, mdict[n]) for n, *_ in active)
    effective_regen = 0.0 if pinned else regen
    if sage_active and not any(MODES[n][3] == "senin" for n in names):
        effective_regen += _sage_chakra_per_second(sage_mastery)

    energy = pool
    t = 0.0
    common = 0.0
    elapsed = {n: 0.0 for n, *_ in active}
    decay = math.exp(-tick / COMMON_TAU_SECONDS)
    gain = tick * COMMON_ACCUM_PER_SECOND * strain_mult
    limit = horizon if hard_cap is None else min(horizon, hard_cap)
    while energy > 0.0 and t < limit:
        common_factor = 1.0 + min(common, COMMON_RAMP_CAP) * COMMON_RAMP_COEF
        drain = 0.0
        for n, base, k_raw, m, s0 in active:
            active_seconds = s0 + elapsed[n] / mastery_time_divisor(n, m)
            drain += base + k_raw * active_seconds * common_factor * (
                1.0 + max(0.0, clone_load)
            )
        energy += (effective_regen - drain) * tick
        if energy > pool:
            energy = pool
        common = (common + gain) * decay
        for n, *_ in active:
            elapsed[n] += tick
        t += tick
    if energy <= 0.0:
        return t
    if hard_cap is not None and hard_cap <= horizon:
        return hard_cap
    return float("inf")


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
    ok = True
    # Closed-form rows: still priced by forecast() exactly as the HUD does it.
    controls = [
        ("sharingan", 500.0, 5.0, "chakra", 2676.5),
        ("sage", 100.0, 0.0, "senin", 1500.0),
    ]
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
    # The two late modes are calibrated on the ceiling build and verified by the tick walk.
    owner_targets = [
        ("six_paths", 0.0, 367.0),
        ("six_paths", 1.0, 734.0),
        ("perfect_cloak", 0.0, 281.0),
        ("perfect_cloak", 1.0, 683.0),
    ]
    for name, mastery, expected in owner_targets:
        seconds = hold_seconds(name, mastery)
        tolerance = 15.0
        passed = abs(seconds - expected) <= tolerance
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} {name:14s} m={mastery:.0%} "
            f"ceiling build: {seconds:.0f}s ({fmt_mmss(seconds)}) expected "
            f"{expected:.0f}s +/- {tolerance:.0f}s"
        )
    # Converted percentage toggles: the fast sub-stances allow regeneration now, while
    # pinned rows (item_attraction here) must stay independent of the regen value.
    conversion_controls = [
        (["senrigan", "senrigan_flight"], 1.0, 1000.0, 19.8, 804.0, 5.0),
        (["senrigan", "senrigan_flight"], 1.0, 1000.0, 23.6, 920.6, 5.0),
        (["sharingan", "susanoo", "susanoo_kagutsuchi"], 1.0, 1000.0, 19.8, 462.6, 5.0),
        (["sharingan", "susanoo", "susanoo_kagutsuchi"], 0.0, 1000.0, 19.8, 229.9, 5.0),
        (["item_attraction"], 1.0, 1000.0, 19.8, 994.5, 3.0),
        (["item_attraction"], 1.0, 1000.0, 1000.0, 994.5, 3.0),
    ]
    for combo, mastery, pool, regen, expected, tolerance in conversion_controls:
        seconds = hold_seconds(combo, mastery, pool=pool, regen=regen, clone_load=0.0)
        passed = abs(seconds - expected) <= tolerance
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} {'+'.join(combo):44s} m={mastery:.0%} "
            f"pool {pool:.0f} regen {regen:.1f}: {seconds:.1f}s "
            f"({fmt_mmss(seconds)}) expected {expected:.1f}s +/- {tolerance:.0f}s"
        )
    if not ok:
        raise SystemExit(
            "control windows moved: check B/K values against chakra-economy.md"
        )
    return ok


def run_check_flat():
    """Genuinely fixed-price rows: pool size must not change the rate, and pins hold."""
    # (mode, pool, regen, expected seconds). Every remaining constant-drain row pins
    # regeneration down while held, so it is priced with regen 0 regardless of inflow.
    # Water walk is priced live in Java and this row models the steady-surface case.
    cases = [
        ("water_walk", 71.0, 0.0, 29.6),  # 71 / 2.4 (steady surface)
        ("space_drill", 71.0, 0.0, 7.1),  # 71 / 10 (normal-size base)
        ("silence", 71.0, 0.0, 17.8),  # 71 / 4
        ("genjutsu", 71.0, 0.0, 4.4),  # 71 / 16
        ("universal_force", 71.0, 0.0, 1.8),  # 71 / 40
        ("amaterasu", 71.0, 0.0, 1.8),  # 71 / 40 (tap 150 and cooldown excluded)
        ("gudodama_launch", 71.0, 0.0, 0.9),  # 71 / 80 (while orbs remain)
    ]
    ok = True
    for name, pool, regen, expected in cases:
        seconds, drain_now, _, _ = forecast([name], pool, pool, regen, 1.0, [0.0])
        # The row also has to stay pinned even if a strong regeneration is supplied.
        pinned_seconds, _, _, _ = forecast([name], pool, pool, 1000.0, 1.0, [0.0])
        passed = abs(seconds - expected) <= 0.5 and abs(pinned_seconds - seconds) <= 0.1
        ok &= passed
        print(
            f"{'OK  ' if passed else 'FAIL'} {name:14s} flat {drain_now:.3f}/s "
            f"pool {pool:.0f} regen {regen:.2f}: {seconds:.1f}s expected {expected:.1f}s +/- 0.5s"
            f" (pinned with regen 1000: {pinned_seconds:.1f}s)"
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
        sage_active=args.sage_active,
        sage_mastery=args.sage_mastery,
    )
    print(
        f"modes: {', '.join(names)}  resource={args.resource}  mastery={args.mastery}"
    )
    print(
        f"pool: {args.current:.0f}/{args.max:.0f}  regen={args.regen:.2f}/s  strain0={strains}"
        + (
            f"  sage_active=1 (mastery {args.sage_mastery:.2f})"
            if args.sage_active
            else ""
        )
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
                sage_active=args.sage_active,
                sage_mastery=args.sage_mastery,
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
                sage_active=args.sage_active,
                sage_mastery=args.sage_mastery,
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
                sage_active=args.sage_active,
                sage_mastery=args.sage_mastery,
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
        "--sage-active",
        action="store_true",
        help="hold Sage Mode too: x0.8 upkeep on chakra curves and +3..10 chakra/s",
    )
    parser.add_argument(
        "--sage-mastery", type=float, default=1.0, help="Sage Mode mastery 0..1"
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
        help="verify the fixed-price water_walk/silence/channel rows and their regen pin",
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
