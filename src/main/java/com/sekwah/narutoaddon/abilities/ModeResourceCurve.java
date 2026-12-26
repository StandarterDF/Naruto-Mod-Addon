package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * The rising drain shared by every lasting mode, server side.
 *
 * <p>A stance no longer has a flat price plus an artificial regeneration pause. It starts cheap,
 * regeneration keeps running underneath it, and the price grows without any cap until it passes
 * any finite regeneration and empties the pool:</p>
 *
 * <pre>
 * drain(t) = B + K * (strain + t / D(m)) * (1 + cloneLoad)
 * </pre>
 *
 * <p>{@code B} and {@code K} are percentages of the pool the mode draws on, exactly as calibrated in
 * {@code tools/mode_forecast.py}; chakra modes scale with {@link INinjaData#getMaxChakra()}, sage
 * mode with {@link INinjaData#getMaxSeninMana()}. Mastery slows how fast the drain climbs by
 * {@code D(m) = 1 + m * (rampMasteryDivisor - 1)} and, for curve modes, reduces the starting price
 * by {@link NarutoConfig#modeMasteryDrainFloor} and the row's {@code baseMasteryFloor} at full
 * mastery - it never stops the climb. The rows are calibrated on the reference build (1200 chakra,
 * 23.6/s regeneration, 19 clones) so a mastered basic mode holds 5x as long, a mid eye 3x and a
 * strong late form 2x (Perfect Cloak keeps its existing 2.43x window). The residual {@code strain}
 * passed in by the caller is what a
 * previous hold left behind, in equivalent active seconds; {@code NinjaData} keeps it per mode
 * outside the save file and cools it with {@code exp(-rest / tau)} while the mode is off, using
 * {@link #restTauSeconds(ResourceLocation)}. The {@code tau} row drives that cooling.</p>
 *
 * <p>There is deliberately no through-the-pool clamp. Capping the drain at
 * {@code pool / seconds} used to flatten the ramp, and any regeneration above that cap (armour
 * alone is 13.2/s) then held a cheap mode forever - the Sharingan at full mastery could be worn
 * indefinitely. The ceiling is coded into the ramp values instead: with the strongest passive
 * regeneration build (1200 chakra, ~23.6/s, 19 mastered clones) every curve row except the utility
 * fallback empties the pool in under 60 minutes at full mastery, and the check in
 * {@code tools/check_mode_ceiling.py} fails the build if a row breaks that. Because {@code drain(t)}
 * grows linearly with time it passes any finite inflow, so a finite hold is a mathematical property
 * of every curve row rather than a special case.</p>
 *
 * <p>Constant-drain techniques are the exception: water walk, silence, chakra adhesion, body
 * adaptation and the listed flat-rate channels pay a fixed number of chakra points, so their rows
 * carry an absolute per-second rate instead of a percentage. They have no ramp and are priced the
 * same at every pool size, and their payment holds the post-spend regeneration pause down while
 * they are up. The toggles converted from flat rates to curves below keep their old point price as
 * the base percentage of a 500-point pool.</p>
 */
public final class ModeResourceCurve {

    private static final class Curve {
        final float basePercent;
        final float rampPercent;
        final float tauSeconds;
        final boolean senin;
        /** Above zero for a fixed point cost, in resource per second, with no ramp at all. */
        final float flatPerSecond;
        /** The fixed upkeep re-arms the post-spend pause, so the timer prices it without regen. */
        final boolean pinsRegen;
        /**
         * Share of the starting price still paid at full mastery, 1.0 for every row that keeps its
         * base. Only the base is scaled, so a value below one widens the mastery window while the
         * rising ramp still ends the hold. It stacks with
         * {@link NarutoConfig#modeMasteryDrainFloor}, which is the global version of the same knob.
         */
        final float baseMasteryFloor;
        /**
         * Divider applied to the ramp at full mastery: the effective active time uses
         * {@code 1 + m * (rampMasteryDivisor - 1)} instead of the old {@code 1 + mastery}, so
         * 2.0 preserves the old behaviour and larger values buy a longer mastered hold. Each
         * row's value is calibrated on the reference build together with
         * {@link #baseMasteryFloor}; see {@code tools/mode_hold_report.py}.
         */
        final float rampMasteryDivisor;

        Curve(float basePercent, float rampPercent, float tauSeconds, boolean senin) {
            this(basePercent, rampPercent, tauSeconds, senin, 0.0f, false, 1.0f, 2.0f);
        }

        Curve(float basePercent, float rampPercent, float tauSeconds, boolean senin,
              float flatPerSecond) {
            this(basePercent, rampPercent, tauSeconds, senin, flatPerSecond, false, 1.0f, 2.0f);
        }

        Curve(float basePercent, float rampPercent, float tauSeconds, boolean senin,
              float flatPerSecond, boolean pinsRegen) {
            this(basePercent, rampPercent, tauSeconds, senin, flatPerSecond, pinsRegen, 1.0f, 2.0f);
        }

        Curve(float basePercent, float rampPercent, float tauSeconds, boolean senin,
              float flatPerSecond, boolean pinsRegen, float baseMasteryFloor) {
            this(basePercent, rampPercent, tauSeconds, senin, flatPerSecond, pinsRegen,
                    baseMasteryFloor, 2.0f);
        }

        Curve(float basePercent, float rampPercent, float tauSeconds, boolean senin,
              float flatPerSecond, boolean pinsRegen, float baseMasteryFloor,
              float rampMasteryDivisor) {
            this.basePercent = basePercent;
            this.rampPercent = rampPercent;
            this.tauSeconds = tauSeconds;
            this.senin = senin;
            this.flatPerSecond = flatPerSecond;
            this.pinsRegen = pinsRegen;
            this.baseMasteryFloor = baseMasteryFloor;
            this.rampMasteryDivisor = rampMasteryDivisor;
        }
    }

    private static final Curve UTILITY = new Curve(0.020f, 0.00040f, 30.0f, false);
    private static final Curve SAGE = new Curve(0.040f, 0.00007111f, 120.0f, true);

    /** Starting-price floors of the three mastery tiers (5x, 3x, 2x target hold). */
    private static final float FLOOR_5X = 0.2f;
    private static final float FLOOR_3X = 1.0f / 3.0f;
    private static final float FLOOR_2X = 0.5f;

    /**
     * The Sage's beginner burn: the base row above is multiplied by this at zero mastery and
     * eases to 1 at full mastery.
     *
     * <p>Mastery has to buy most of its relief early, not in the last few percent. The old linear
     * 12 -> 1 row left 40% still burning 7.6x the mastered value, so the hold grew from about
     * twenty seconds to forty while every other mode already lasted minutes. The fifth-power
     * falloff keeps the beginner window at ~21 s, gives ~4 minutes around 40% and ~25 minutes at
     * full on a full 100-point pool.</p>
     */
    private static final float SAGE_BEGINNER_MULT = 120.0f;
    private static final float SAGE_MASTERY_EXPONENT = 5.0f;

    /** Shared fatigue adds only 0.5% to the ramp per accumulated second. */
    private static final float COMMON_DRAIN_COEF = 0.005f;

    /** At 200 shared-fatigue seconds the ramp is doubled; longer chronic use adds no more. */
    public static final float COMMON_CAP_SECONDS = 200.0f;

    /**
     * Flat, absolute rates for the few stances still priced in chakra points rather than as a share
     * of the pool: water walk (priced live by {@code NinjaData#updateModeForecast}), silence,
     * chakra adhesion (also priced live), body adaptation and the clone sacrifice channel. A
     * percentage row would make a big bar pay proportionally more for the exact same service; these
     * rows always cost the same number of points per second. The toggles that were converted to
     * curved rows keep their old point price as the base percentage of a 500-point pool.
     */
    private static final float WATER_WALK_FLAT_PER_SECOND = 0.12f * 20.0f;

    /*
     * Constant-drain techniques, in chakra points per second: the per-tick price in the ability
     * multiplied by 20 ticks. Every row acknowledges that holding the technique keeps the
     * post-spend regeneration pause raised, so the forecast must not credit regeneration while it
     * is up. None of the abilities themselves is changed here; these numbers only describe the
     * prices the server already charges. Reactive and one-off costs (hits, blocks, STEP_COST,
     * stamina) are deliberately absent.
     */
    // Toggles, reported by ToggleState in either namespace.
    private static final float SILENCE_FLAT = 0.2f * 20.0f;
    private static final float CLONE_SACRIFICE_FLAT = 0.2f * 20.0f;
    // Grip base; the forecast reads the live price from ChakraAdhesionAbility and pays nothing
    // while the toggle is up but the caster is not pressed into a surface.
    private static final float CHAKRA_ADHESION_FLAT = 0.15f * 20.0f;
    // Normal-terrain base; standing in lava costs 0.5/tick instead.
    private static final float BODY_ADAPTATION_FLAT = 0.2f * 20.0f;

    // Channeled techniques: they never appear in activeToggles, the forecast reads them from
    // getCurrentlyChanneledAbility. Kamui here is the channel, not the kamui_phasing body mode.
    private static final float CHAKRA_TRANSFER_FLAT = 8.0f * 20.0f;
    private static final float KAMUI_FLAT = 4.0f * 20.0f;
    private static final float BLADE_RAIN_FLAT = 2.0f * 20.0f;
    private static final float CHIBAKU_TENSEI_FLAT = 2.0f * 20.0f;
    private static final float OUTER_CHAINS_FLAT = 1.5f * 20.0f;
    // Base channel only; mode factors and the optional sage surcharge are not part of this row.
    private static final float RASENSHURIKEN_FLAT = 1.0f * 20.0f;
    private static final float GOLDEN_WHEEL_FLAT = 0.8f * 20.0f;
    private static final float RASENGAN_FLAT = 0.6f * 20.0f;
    private static final float FIRE_BREATH_FLAT = 0.5f * 20.0f;
    private static final float WATER_BREATH_FLAT = 0.5f * 20.0f;
    private static final float WIND_BREATH_FLAT = 0.5f * 20.0f;
    private static final float WOOD_BREATH_FLAT = 0.5f * 20.0f;
    private static final float EARTH_WALL_FLAT = 0.5f * 20.0f;
    private static final float ROTATION_FLAT = 0.5f * 20.0f;
    private static final float ZERO_GRAVITY_FLAT = 0.5f * 20.0f;
    private static final float YIN_YANG_HEAL_FLAT = 0.5f * 20.0f;
    private static final float CHAKRA_GRIP_FLAT = 0.4f * 20.0f;
    private static final float GRAVITY_DRILL_FLAT = 0.4f * 20.0f;
    // Normal-size vanish base; drop mode costs 1.2/tick, while the forecast uses this base rate.
    private static final float SPACE_DRILL_FLAT = 0.5f * 20.0f;
    private static final float KATSUYU_NETWORK_FLAT = 0.4f * 20.0f;
    private static final float CHAKRA_SENSING_FLAT = 0.3f * 20.0f;
    private static final float TELEKINESIS_LOOT_FLAT = 0.3f * 20.0f;
    private static final float CHAKRA_THREAD_FLAT = 0.25f * 20.0f;
    private static final float SIXTY_FOUR_PALMS_FLAT = 0.25f * 20.0f;
    private static final float MOMOSHIKI_ABSORPTION_FLAT = 0.2f * 20.0f;
    private static final float SIZE_SHIFT_FLAT = 0.15f * 20.0f;
    private static final float BYAKUGAN_FARSIGHT_FLAT = 0.1f * 20.0f;

    // Channels found in the follow-up audit: the same flat treatment as the rows above.
    private static final float GENJUTSU_FLAT = 0.8f * 20.0f;
    private static final float ORB_SHOT_FLAT = 0.35f * 20.0f;
    private static final float TAILED_BALL_FLAT = 0.5f * 20.0f;
    private static final float UNIVERSAL_FORCE_FLAT = 2.0f * 20.0f;
    /**
     * Base upkeep only. ShadowGrabAbility also charges 0.25 * (target max health / caster max health)
     * per tick; that variable part is reactive and is deliberately not included in the forecast rate.
     */
    private static final float SHADOW_GRAB_FLAT = 0.2f * 20.0f;

    // Second review pass: two more channeled sources of constant upkeep.
    // Amaterasu's 150-point tap and its cooldown are one-off and stay out of this rate.
    private static final float AMATERASU_FLAT = 2.0f * 20.0f;
    /**
     * 40 chakra every 10 ticks while orbs remain, amortised to 80/s - the same periodic-payment
     * treatment as chakra_regeneration (6 per 10 ticks = 12/s). The orb stock is finite, so this
     * row describes the burn only while the volley still has orbs to spend.
     */
    private static final float GUDODAMA_LAUNCH_FLAT = 40.0f * 20.0f / 10.0f;

    /** Keys are ability paths; aliases point at the names used by {@code tools/mode_forecast.py}. */
    private static final Map<String, Curve> CURVES = Map.ofEntries(
            Map.entry("utility", UTILITY),
            // Divided Cloak is a basic cloak: 5x on the reference build. It gets its own row
            // because the utility fallback stays deliberately unmastered (and exempt from the cap).
            Map.entry("divided_cloak", new Curve(0.020f, 0.00040f, 30.0f, false,
                    0f, false, FLOOR_5X, 6.369f)),
            Map.entry("chakra_fist", new Curve(0.08f, 0.0010f, 60.0f, false, 0f, true,
                    FLOOR_5X, 29.305f)),
            Map.entry("water_walk", new Curve(0.0f, 0.0f, 30.0f, false,
                    WATER_WALK_FLAT_PER_SECOND, true)),
            Map.entry("sharingan", new Curve(0.100f, 0.00380f, 60.0f, false,
                    0f, false, FLOOR_5X, 7.881f)),
            Map.entry("byakugan", new Curve(0.080f, 0.00380f, 60.0f, false,
                    0f, false, FLOOR_5X, 7.932f)),
            Map.entry("senrigan", new Curve(0.080f, 0.00380f, 60.0f, false,
                    0f, false, FLOOR_3X, 4.103f)),
            Map.entry("rinnegan", new Curve(0.120f, 0.00400f, 90.0f, false,
                    0f, false, FLOOR_3X, 4.059f)),
            Map.entry("dharma", new Curve(0.100f, 0.00400f, 90.0f, false,
                    0f, false, FLOOR_3X, 4.081f)),
            Map.entry("dharma_eye", new Curve(0.100f, 0.00400f, 90.0f, false,
                    0f, false, FLOOR_3X, 4.081f)),
            // Curse Seal I: the owner reported ~20 min of seal at zero mastery (pool 500, ~10/s
            // regen) and wanted 5-10. The base moved 0.08 -> 0.09 and the ramp 0.003 -> 0.009;
            // mode_forecast now shows 7:52 at 500/10 and 5:17 at 836/10, still climbing with
            // mastery exactly as before.
            Map.entry("curse_one", new Curve(0.090f, 0.00900f, 60.0f, false,
                    0f, false, FLOOR_5X, 8.004f)),
            Map.entry("curse_seal_one", new Curve(0.090f, 0.00900f, 60.0f, false,
                    0f, false, FLOOR_5X, 8.004f)),
            Map.entry("curse_two", new Curve(0.100f, 0.00400f, 90.0f, false,
                    0f, false, FLOOR_3X, 4.081f)),
            Map.entry("curse_seal_two", new Curve(0.100f, 0.00400f, 90.0f, false,
                    0f, false, FLOOR_3X, 4.081f)),
            Map.entry("lightning", new Curve(0.100f, 0.00500f, 60.0f, false,
                    0f, false, FLOOR_5X, 7.909f)),
            Map.entry("lightning_mode", new Curve(0.100f, 0.00500f, 60.0f, false,
                    0f, false, FLOOR_5X, 7.909f)),
            Map.entry("chakra_cloak", new Curve(0.150f, 0.00600f, 90.0f, false,
                    0f, false, FLOOR_5X, 7.804f)),
            Map.entry("tailed_cloak", new Curve(0.200f, 0.00800f, 120.0f, false,
                    0f, false, FLOOR_3X, 4.010f)),
            // Susanoo: the owner's "5 minutes at 94% Sharingan, want 2-3x" row. The eye no longer
            // burns out on a clock - it burns out on accumulated strain (see SusanooAbility) - so
            // the ramp is the chakra-side limiter. It is calibrated together with the Sharingan
            // combo on the 23.6/s build: the combo stays at its old mastered window (10:27), while
            // Sharingan itself now runs 5x longer at full mastery.
            Map.entry("susanoo", new Curve(0.180f, 0.00320f, 120.0f, false, 0.0f, false,
                    0.5f, 1.018f)),
            // Kamui phasing: the old row (0.25% + 0.016%/s^2) was almost entirely covered by
            // ordinary regeneration, so a caster could sit in the phased body for minutes and pay
            // nothing visible. The body is intangible, which is worth a real price: 1% of the pool
            // per second at the start, ramping at 0.05%/s^2, so the drain is felt at once and the
            // hold still ends on its own. The 120 s wall-clock cap is unchanged.
            Map.entry("kamui_phase", new Curve(1.000f, 0.05000f, 120.0f, false,
                    0f, false, FLOOR_2X, 2.404f)),
            Map.entry("kamui_phasing", new Curve(1.000f, 0.05000f, 120.0f, false,
                    0f, false, FLOOR_2X, 2.404f)),
            // Six Paths: 2x at full mastery on the reference build (6:08 -> 12:15).
            Map.entry("six_paths", new Curve(1.23100f, 0.00394f, 180.0f, false,
                    0f, false, FLOOR_2X, 1.719f)),
            Map.entry("six_paths_mode", new Curve(1.23100f, 0.00394f, 180.0f, false,
                    0f, false, FLOOR_2X, 1.719f)),
            // The Tenseigan is the one late eye that still pays a steep starting price, but it no
            // longer fades with practice: the old mastery floor let a 95-100% eye sit under the
            // regeneration of a full build for over an hour. Its ramp is what ends the hold now,
            // and tools/check_mode_ceiling.py keeps it and every other row under 60 minutes.
            Map.entry("tenseigan", new Curve(0.280f, 0.00550f, 180.0f, false,
                    0f, false, FLOOR_3X, 3.894f)),
            // Perfect Cloak: kept at its existing 2.43x chakra window (4:41 -> 11:23). The Eight
            // Trigrams Seal now outlasts this window, so the curve is the real limiter again.
            Map.entry("perfect_cloak", new Curve(1.48880f, 0.00468f, 180.0f, false,
                    0.0f, false, 0.5f)),
            Map.entry("gudodama", new Curve(0.020f, 0.01000f, 180.0f, false,
                    0f, false, FLOOR_2X, 2.484f)),
            Map.entry("gudodama_form", new Curve(0.020f, 0.01000f, 180.0f, false,
                    0f, false, FLOOR_2X, 2.484f)),
            Map.entry("otsutsuki", new Curve(0.015f, 0.00800f, 180.0f, false,
                    0f, false, FLOOR_2X, 2.474f)),
            Map.entry("otsutsuki_will", new Curve(0.015f, 0.00800f, 180.0f, false,
                    0f, false, FLOOR_2X, 2.474f)),
            Map.entry("six_paths_sage_extra", new Curve(0.020f, 0.00800f, 180.0f, false,
                    0f, false, FLOOR_2X, 2.472f)),
            Map.entry("sage", SAGE),
            Map.entry("sage_mode", SAGE),

            // The toggles below are curved rows now: old flat point prices were calibrated
            // against a 500-point pool, so each keeps its base as a percentage of the pool and
            // gains a ramp and a cooling tau by weight. Their upkeep pays with zero post-spend
            // pause, so passive regeneration keeps working under them (pinsRegen = false).
            // Base percentages were held so every one still lasts at least 5 minutes at full
            // mastery with the full regen/Sage build (pool up to ~1200, Sage x0.8 + 10/s).
            // Senrigan sub-stances are calibrated together with the open eye (combo 3x).
            Map.entry("senrigan_freecam", new Curve(1.20f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_3X, 1.913f)),
            Map.entry("senrigan_guidance", new Curve(1.25f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_3X, 1.839f)),
            Map.entry("senrigan_evasion", new Curve(1.25f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_3X, 1.839f)),
            Map.entry("senrigan_flight", new Curve(1.20f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_3X, 1.913f)),
            Map.entry("silence", new Curve(0f, 0f, 30f, false, SILENCE_FLAT, true)),
            Map.entry("juken_stance", new Curve(0.12f, 0.0010f, 60.0f, false, 0f, true)),
            Map.entry("chakra_regeneration", new Curve(2.40f, 0.0050f, 120.0f, false, 0f, true)),
            Map.entry("item_attraction", new Curve(0.40f, 0.0010f, 60.0f, false, 0f, true,
                    FLOOR_5X, 27.748f)),
            Map.entry("beast_carry", new Curve(0.60f, 0.0030f, 90.0f, false, 0f, true,
                    FLOOR_5X, 26.844f)),
            Map.entry("clone_sacrifice", new Curve(0f, 0f, 30f, false, CLONE_SACRIFICE_FLAT, true)),
            Map.entry("clone_sparring", new Curve(1.60f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_5X, 3.442f)),
            Map.entry("chakra_adhesion", new Curve(0f, 0f, 30f, false, CHAKRA_ADHESION_FLAT, true)),
            Map.entry("body_adaptation", new Curve(0f, 0f, 30f, false, BODY_ADAPTATION_FLAT, true)),
            Map.entry("elemental_edge", new Curve(0.80f, 0.0030f, 90.0f, false, 0f, true,
                    FLOOR_5X, 26.619f)),
            Map.entry("size_expansion", new Curve(1.40f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_5X, 4.086f)),
            // Guard and outer armor are calibrated in their parent-mode combos (2x / 3x).
            Map.entry("gudodama_guard", new Curve(0.10f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_2X, 1.775f)),
            Map.entry("outer_armor", new Curve(1.20f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_3X, 1.848f)),
            Map.entry("projectile_reflect", new Curve(0.85f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_3X, 2.105f)),
            Map.entry("susanoo_kagutsuchi", new Curve(0.75f, 0.0030f, 90.0f, false, 0f, false,
                    FLOOR_2X, 2.101f)),
            Map.entry("ore_vein_mining", new Curve(0.20f, 0.0010f, 60.0f, false, 0f, true,
                    FLOOR_5X, 28.624f)),

            // Constant-drain channels: same row shape; the forecast reads them from the channel id.
            Map.entry("chakra_transfer", new Curve(0f, 0f, 30f, false, CHAKRA_TRANSFER_FLAT, true)),
            Map.entry("kamui", new Curve(0f, 0f, 30f, false, KAMUI_FLAT, true)),
            Map.entry("blade_rain", new Curve(0f, 0f, 30f, false, BLADE_RAIN_FLAT, true)),
            Map.entry("chibaku_tensei", new Curve(0f, 0f, 30f, false, CHIBAKU_TENSEI_FLAT, true)),
            Map.entry("outer_chains", new Curve(0f, 0f, 30f, false, OUTER_CHAINS_FLAT, true)),
            Map.entry("rasenshuriken", new Curve(0f, 0f, 30f, false, RASENSHURIKEN_FLAT, true)),
            Map.entry("golden_wheel", new Curve(0f, 0f, 30f, false, GOLDEN_WHEEL_FLAT, true)),
            Map.entry("rasengan", new Curve(0f, 0f, 30f, false, RASENGAN_FLAT, true)),
            Map.entry("fire_breath", new Curve(0f, 0f, 30f, false, FIRE_BREATH_FLAT, true)),
            Map.entry("water_breath", new Curve(0f, 0f, 30f, false, WATER_BREATH_FLAT, true)),
            Map.entry("wind_breath", new Curve(0f, 0f, 30f, false, WIND_BREATH_FLAT, true)),
            Map.entry("wood_breath", new Curve(0f, 0f, 30f, false, WOOD_BREATH_FLAT, true)),
            Map.entry("earth_wall", new Curve(0f, 0f, 30f, false, EARTH_WALL_FLAT, true)),
            Map.entry("rotation", new Curve(0f, 0f, 30f, false, ROTATION_FLAT, true)),
            Map.entry("zero_gravity", new Curve(0f, 0f, 30f, false, ZERO_GRAVITY_FLAT, true)),
            Map.entry("yin_yang_heal", new Curve(0f, 0f, 30f, false, YIN_YANG_HEAL_FLAT, true)),
            Map.entry("chakra_grip", new Curve(0f, 0f, 30f, false, CHAKRA_GRIP_FLAT, true)),
            Map.entry("gravity_drill", new Curve(0f, 0f, 30f, false, GRAVITY_DRILL_FLAT, true)),
            Map.entry("space_drill", new Curve(0f, 0f, 30f, false, SPACE_DRILL_FLAT, true)),
            Map.entry("katsuyu_network", new Curve(0f, 0f, 30f, false, KATSUYU_NETWORK_FLAT, true)),
            Map.entry("chakra_sensing", new Curve(0f, 0f, 30f, false, CHAKRA_SENSING_FLAT, true)),
            Map.entry("telekinesis_loot", new Curve(0f, 0f, 30f, false, TELEKINESIS_LOOT_FLAT, true)),
            Map.entry("chakra_thread", new Curve(0f, 0f, 30f, false, CHAKRA_THREAD_FLAT, true)),
            Map.entry("sixty_four_palms", new Curve(0f, 0f, 30f, false, SIXTY_FOUR_PALMS_FLAT, true)),
            Map.entry("momoshiki_absorption", new Curve(0f, 0f, 30f, false,
                    MOMOSHIKI_ABSORPTION_FLAT, true)),
            Map.entry("size_shift", new Curve(0f, 0f, 30f, false, SIZE_SHIFT_FLAT, true)),
            Map.entry("byakugan_farsight", new Curve(0f, 0f, 30f, false, BYAKUGAN_FARSIGHT_FLAT, true)),

            // Follow-up audit: channels with constant upkeep that had no row yet.
            Map.entry("genjutsu", new Curve(0f, 0f, 30f, false, GENJUTSU_FLAT, true)),
            Map.entry("orb_shot", new Curve(0f, 0f, 30f, false, ORB_SHOT_FLAT, true)),
            Map.entry("tailed_ball", new Curve(0f, 0f, 30f, false, TAILED_BALL_FLAT, true)),
            Map.entry("universal_force", new Curve(0f, 0f, 30f, false, UNIVERSAL_FORCE_FLAT, true)),
            // Base 4/s only: the ratio-based surcharge is reactive.
            Map.entry("shadow_grab", new Curve(0f, 0f, 30f, false, SHADOW_GRAB_FLAT, true)),

            // Second review pass: the tap cost/cooldown are one-off; only the hold is priced.
            Map.entry("amaterasu", new Curve(0f, 0f, 30f, false, AMATERASU_FLAT, true)),
            // Orbs are finite: this 80/s applies only while the volley still has orbs.
            Map.entry("gudodama_launch", new Curve(0f, 0f, 30f, false,
                    GUDODAMA_LAUNCH_FLAT, true)));

    private ModeResourceCurve() {
    }

    /** @return whether this id has an explicit upkeep row and belongs in the mode timer forecast. */
    public static boolean hasRow(ResourceLocation modeId) {
        return modeId != null && CURVES.containsKey(modeId.getPath());
    }

    /** @return whether this id has a fixed per-second upkeep rather than a rising curve. */
    public static boolean isFlat(ResourceLocation modeId) {
        return modeId != null && curve(modeId).flatPerSecond > 0.0f;
    }

    /** @return whether holding this id keeps the post-spend regeneration pause raised. */
    public static boolean pinsRegen(ResourceLocation modeId) {
        return modeId != null && curve(modeId).pinsRegen;
    }

    /** @return whether this row burns nature energy rather than chakra (Sage Mode itself). */
    public static boolean isSenin(ResourceLocation modeId) {
        return modeId != null && curve(modeId).senin;
    }

    private static Curve curve(ResourceLocation modeId) {
        if (modeId == null) {
            return UTILITY;
        }
        // An unlisted stance still pays something: defaulting to zero would make it free forever.
        return CURVES.getOrDefault(modeId.getPath(), UTILITY);
    }

    /** @return the mild ramp multiplier earned by shared fatigue, capped at a doubled ramp. */
    private static float commonDrainFactor(INinjaData ninjaData) {
        float commonStrain = ninjaData != null ? ninjaData.getCommonStrainSeconds() : 0.0f;
        return commonDrainFactorFor(commonStrain);
    }

    /** @return the shared-fatigue ramp multiplier for an explicit accumulated fatigue value. */
    public static float commonDrainFactorFor(float commonStrainSeconds) {
        return 1.0f + Math.min(Math.max(0.0f, commonStrainSeconds), COMMON_CAP_SECONDS)
                * COMMON_DRAIN_COEF;
    }

    /**
     * What the mode is burning right now, in resource points per second. Divide by 20 for the
     * per-tick cost; the caller must also decide whether the payment pauses regeneration (mode
     * upkeep must not, a one-off opening cost still does).
     */
    public static float currentDrainPerSecond(ResourceLocation modeId, float elapsedSeconds,
                                              float strainSeconds, INinjaData ninjaData) {
        if (ninjaData == null) {
            return 0.0f;
        }
        return drainPerSecondAt(modeId, elapsedSeconds, strainSeconds, ninjaData,
                ninjaData.getCommonStrainSeconds(), ninjaData.getCloneModeLoad());
    }

    /**
     * Same as {@link #currentDrainPerSecond} but with explicit shared-fatigue and clone-load values,
     * so the server's forecast can walk future seconds without mutating live state.
     */
    public static float drainPerSecondAt(ResourceLocation modeId, float elapsedSeconds,
                                         float strainSeconds, INinjaData ninjaData,
                                         float commonStrainSeconds, float cloneLoad) {
        Curve curve = curve(modeId);
        if (ninjaData == null) {
            return 0.0f;
        }
        if (curve.flatPerSecond > 0.0f) {
            // Fixed point cost: the same at any pool size, mastery or strain. The percentage
            // model below would scale a 0.4/s trickle with the bar, which is not what is paid.
            return curve.flatPerSecond;
        }
        float mastery = Mastery.level(ninjaData, modeId);
        float pool = curve.senin ? ninjaData.getMaxSeninMana() : ninjaData.getMaxChakra();
        float factor = Math.max(0.0f, pool) / 100.0f;
        float base = curve.basePercent * factor;
        float ramp = curve.rampPercent * factor;
        if (!curve.senin) {
            // The starting price fades with mastery by the global config floor and the row's own
            // floor; the ramp keeps its slope shape but is divided by the row's mastery divider,
            // which is what lengthens the hold without ever making it endless.
            float m = Math.max(0.0f, Math.min(1.0f, mastery));
            float cfgFloor = (float) NarutoConfig.modeMasteryDrainFloor;
            float cfgScale = 1.0f + (cfgFloor - 1.0f) * m;
            float rowScale = 1.0f + (curve.baseMasteryFloor - 1.0f) * m;
            base *= cfgScale * rowScale;
        }
        if (curve.senin) {
            // The sage keeps a steep beginner burn, but mastery now buys most of its relief in
            // the first half of the bar instead of the last: 120x at zero, 1x at full.
            float m = Math.max(0.0f, Math.min(1.0f, mastery));
            base *= 1.0f + (SAGE_BEGINNER_MULT - 1.0f)
                    * (float) Math.pow(1.0f - m, SAGE_MASTERY_EXPONENT);
        } else {
            // Sage shares the body with the stance: its hold is cheaper and it tires more slowly.
            // The flat rows return before this point on purpose - a utility toggle's fixed point
            // price is not a lasting mode's curve.
            float sage = ModeSynergyRules.sageUpkeepMultiplier(ninjaData);
            base *= sage;
            ramp *= sage;
        }
        float activeSeconds = Math.max(0.0f, strainSeconds)
                + Math.max(0.0f, elapsedSeconds) / masteryTimeDivisor(curve, mastery);
        ramp *= commonDrainFactorFor(commonStrainSeconds);
        // Every copy wearing the same stance makes the ramp climb a little faster; the fraction is
        // already saturated and mastery-scaled by CloneModeStrain, so twenty copies never mean twenty
        // times the fatigue. The flat base price below is deliberately left alone.
        ramp *= 1.0f + Math.max(0.0f, cloneLoad);
        // No clamp: drain grows without a ceiling and passes any finite regeneration. The 60-minute
        // ceiling is baked into the ramp table, not enforced by cutting the curve off.
        return base + ramp * activeSeconds;
    }

    /**
     * Precomputes the parts of a curved drain that stay constant while the forecast walks future
     * seconds: mastery, the pool-based base/ramp and the clone-load multiplier. Only the elapsed
     * time, the residual strain and the shared fatigue change per step, so the forecast does not
     * re-resolve mastery and the caster's max pool thousands of times per tick.
     */
    public static ForecastDrain forecastDrain(ResourceLocation modeId, INinjaData ninjaData,
                                              float cloneLoad) {
        if (ninjaData == null) {
            return ForecastDrain.ZERO;
        }
        Curve curve = curve(modeId);
        if (curve.flatPerSecond > 0.0f) {
            return new ForecastDrain(curve.flatPerSecond, 0.0f, 0.0f, 1.0f);
        }
        float mastery = Mastery.level(ninjaData, modeId);
        float pool = curve.senin ? ninjaData.getMaxSeninMana() : ninjaData.getMaxChakra();
        float factor = Math.max(0.0f, pool) / 100.0f;
        float base = curve.basePercent * factor;
        float ramp = curve.rampPercent * factor;
        if (!curve.senin) {
            // The starting price fades with mastery by the global config floor and the row's own
            // floor; the ramp division lives in the forecast's masteryTimeDivisor.
            float m = Math.max(0.0f, Math.min(1.0f, mastery));
            float cfgFloor = (float) NarutoConfig.modeMasteryDrainFloor;
            float cfgScale = 1.0f + (cfgFloor - 1.0f) * m;
            float rowScale = 1.0f + (curve.baseMasteryFloor - 1.0f) * m;
            base *= cfgScale * rowScale;
        }
        if (curve.senin) {
            // The sage keeps a steep beginner burn, but mastery now buys most of its relief in
            // the first half of the bar instead of the last: 120x at zero, 1x at full.
            float m = Math.max(0.0f, Math.min(1.0f, mastery));
            base *= 1.0f + (SAGE_BEGINNER_MULT - 1.0f)
                    * (float) Math.pow(1.0f - m, SAGE_MASTERY_EXPONENT);
        } else {
            // Sage shares the body with the stance: its hold is cheaper and it tires more slowly.
            // The flat rows return before this point on purpose - a utility toggle's fixed point
            // price is not a lasting mode's curve.
            float sage = ModeSynergyRules.sageUpkeepMultiplier(ninjaData);
            base *= sage;
            ramp *= sage;
        }
        // Every copy wearing the same stance makes the ramp climb a little faster; the fraction is
        // already saturated and mastery-scaled by CloneModeStrain, so twenty copies never mean twenty
        // times the fatigue. The flat base price below is deliberately left alone.
        ramp *= 1.0f + Math.max(0.0f, cloneLoad);
        return new ForecastDrain(0.0f, base, ramp, masteryTimeDivisor(curve, mastery));
    }

    /**
     * Divider applied to the elapsed time and strain of a mode at the caster's mastery:
     * {@code 1 + m * (rampMasteryDivisor - 1)}. Shared by the live drain, the HUD forecast and
     * {@code NinjaData#tickModeStrain} so residual fatigue is stored in the same active-second
     * units the curve reads back.
     */
    public static float masteryTimeDivisor(INinjaData ninjaData, ResourceLocation modeId) {
        float mastery = ninjaData == null ? 0.0f : Mastery.level(ninjaData, modeId);
        return masteryTimeDivisor(curve(modeId), mastery);
    }

    private static float masteryTimeDivisor(Curve curve, float mastery) {
        float m = Math.max(0.0f, Math.min(1.0f, mastery));
        return 1.0f + m * (curve.rampMasteryDivisor - 1.0f);
    }

    /** A mode's drain reduced to {@code base + ramp * activeSeconds}, safe to sample every step. */
    public static final class ForecastDrain {
        static final ForecastDrain ZERO = new ForecastDrain(0.0f, 0.0f, 0.0f, 1.0f);

        private final float flatPerSecond;
        private final float base;
        private final float ramp;
        private final float masteryTimeDivisor;

        private ForecastDrain(float flatPerSecond, float base, float ramp,
                              float masteryTimeDivisor) {
            this.flatPerSecond = flatPerSecond;
            this.base = base;
            this.ramp = ramp;
            this.masteryTimeDivisor = masteryTimeDivisor;
        }

        public float drainAt(float elapsedSeconds, float strainSeconds,
                             float commonStrainSeconds) {
            if (this.flatPerSecond > 0.0f) {
                return this.flatPerSecond;
            }
            float activeSeconds = Math.max(0.0f, strainSeconds)
                    + Math.max(0.0f, elapsedSeconds) / this.masteryTimeDivisor;
            float scaledRamp = this.ramp * commonDrainFactorFor(commonStrainSeconds);
            // No clamp: drain grows without a ceiling and passes any finite regeneration. The 60-minute
            // ceiling is baked into the ramp table, not enforced by cutting the curve off.
            return this.base + scaledRamp * activeSeconds;
        }
    }

    /**
     * The per-tick price of a mode that is currently up. This is the form the toggle upkeep paths
     * use: it advances the session clock on the server, reads the current strain and converts the
     * per-second drain into the per-tick amount the chakra bar is charged in.
     */
    public static float currentUpkeepPerTick(ResourceLocation modeId, INinjaData ninjaData) {
        if (ninjaData == null) {
            return 0.0f;
        }
        return currentDrainPerSecond(modeId, ninjaData.tickModeElapsed(modeId),
                ninjaData.getModeStrainSeconds(modeId), ninjaData) / 20.0f;
    }

    /**
     * The part of the combined forecast that belongs to one held mode: half its raw ramp, with the
     * mastery slowdown applied. Adding this over every held stance gives the {@code a} of
     * {@code drain(t) = D + 2*a*t}; it is the Java twin of the {@code a_total} line in
     * {@code tools/mode_forecast.py}, so the HUD timer and the published control windows agree.
     *
     * <p>The value is never zeroed by mastery or by a clamp: the slope is what ends the hold, so the
     * timer must keep it. It is only zero for a constant-price row, which has no ramp at all.</p>
     *
     * @return {@code 0.5 * K / masteryTimeDivisor}, in resource per second squared, never negative
     */
    public static float forecastQuadratic(ResourceLocation modeId, INinjaData ninjaData) {
        Curve curve = curve(modeId);
        if (ninjaData == null) {
            return 0.0f;
        }
        if (curve.flatPerSecond > 0.0f) {
            // A flat price never climbs, so its part of the quadratic ramp is exactly zero.
            return 0.0f;
        }
        float mastery = Math.max(0.0f, Mastery.level(ninjaData, modeId));
        float pool = curve.senin ? ninjaData.getMaxSeninMana() : ninjaData.getMaxChakra();
        float ramp = curve.rampPercent * Math.max(0.0f, pool) / 100.0f;
        // Keep the timer's rising slope on the same shared-fatigue and clone-load multipliers as the
        // live charge, or the HUD would promise a longer hold than the server allows.
        float quadratic = 0.5f * ramp * commonDrainFactor(ninjaData)
                * (1.0f + Math.max(0.0f, ninjaData.getCloneModeLoad()))
                / masteryTimeDivisor(curve, mastery);
        // The server scales the same row by the Sage synergy, so the countdown must too or it would
        // read shorter than the hold actually is. Sage's own senin row is not discounted.
        return curve.senin ? quadratic
                : quadratic * ModeSynergyRules.sageUpkeepMultiplier(ninjaData);
    }

    /**
     * Solves the time at which a pool of {@code current} points is emptied by a drain that rises
     * linearly while regeneration takes away a constant rate. With {@code a} from
     * {@link #forecastQuadratic(ResourceLocation, INinjaData)} summed over the held stances and
     * {@code net = drain now - regen}, the balance is {@code E(t) = current - net*t - a*t*t}, whose
     * positive root is the formula below. The ramp always wins in the end once {@code a > 0}, even
     * when regeneration currently outpaces the drain.
     *
     * <p>There is no division by zero and no negative answer: the quadratic branch is only used when
     * {@code a} is large enough to matter, the flat branch falls back to {@code current / net} while
     * the drain actually wins, and a pool that cannot empty reports infinity.</p>
     *
     * @param a       half the combined ramp, resource per second squared
     * @param net     current drain minus regeneration, resource per second
     * @param current resource available now, including any battery reserve
     * @return seconds left, or {@link Float#POSITIVE_INFINITY} when the pool never runs out
     */
    public static float forecastRemainingSeconds(float a, float net, float current) {
        if (Float.isNaN(a) || Float.isNaN(net) || Float.isNaN(current)) {
            return 0.0f;
        }
        if (current <= 0.0f) {
            return 0.0f;
        }
        if (a <= 1e-6f) {
            // Flat drain: only a positive net (drain above regen) can empty the pool. A zero or
            // negative net means regeneration keeps it topped up forever.
            return net > 0.0f ? current / net : Float.POSITIVE_INFINITY;
        }
        double discriminant = (double) net * net + 4.0 * a * current;
        if (discriminant <= 0.0) {
            return 0.0f;
        }
        return (float) Math.max(0.0,
                (-net + Math.sqrt(discriminant)) / (2.0 * a));
    }

    /**
     * Closed-form forecast with the pool clamped at its ceiling. While the caster is already at
     * maximum and inflow exceeds the current drain, the pool cannot grow: the excess regenerated
     * points are lost until the rising drain catches up with the inflow, and only then does the
     * pool start to fall. The plain quadratic would bank that imaginary growth and overestimate
     * the remaining time.
     *
     * @param atPoolCap whether the pool is full right now, so inflow cannot raise it further
     */
    public static float forecastRemainingSeconds(float a, float net, float current,
                                                 boolean atPoolCap) {
        if (a > 1e-6f && net < 0.0f && atPoolCap && current > 0.0f
                && !Float.isNaN(a) && !Float.isNaN(net) && !Float.isNaN(current)) {
            double wait = (-net) / (2.0 * a);
            return (float) (wait + Math.sqrt(current / a));
        }
        return forecastRemainingSeconds(a, net, current);
    }

    /** @return the cooling time constant of this mode, in seconds, before the config scale. */
    public static float restTauSeconds(ResourceLocation modeId) {
        return curve(modeId).tauSeconds;
    }
}