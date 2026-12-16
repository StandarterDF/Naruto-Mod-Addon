package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.util.TechniqueDamage;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.UUID;

/**
 * The eight inner gates, opened one at a time and sealed again with the same bind.
 *
 * <p>Every tap opens the next gate, adding speed, damage reduction and a melee damage multiplier that scales
 * with mastery and the number of open gates: a fraction of the caster's current attack damage, not a flat
 * number, so a stronger body gains proportionally more (the eighth gate on full mastery gives +180%, the
 * fourth +55%). Keeping the last key of the combo held instead seals every gate the
 * caster still can, which is why the two halves share one technique rather than two combos to remember:
 * the bind only ever does the thing the caster means by how long they press it.</p>
 *
 * <p>The catch is that the body is not built for it: the gates drain health from the very first
 * tick, but so slowly at first that the bar does not move. The rate rises exponentially with the
 * time spent inside, until even a strong regeneration loses: on full mastery the eighth gate
 * reaches the 1 HP safety floor in about three minutes (see the ramp/growth table in
 * gates-rework.md §3.2). Mastery is not one flat multiplier: every tier has its own curve, the
 * first gate burns for ten minutes at zero mastery, and once the technique is fully mastered
 * ({@link Mastery#FULL_LEVEL}) gates 1-3 cost no health at all while 4-8 still do. Healing is never forbidden
 * by the gates - the rising curve, not a heal ban, is what eventually wins. The eighth gate is
 * slightly weaker overall than Six Paths Mode (no flight, no regen, no spheres) but carries a very
 * high melee damage multiplier and a self-drain that clamps the caster at 1 HP and closes the gates
 * automatically (P0 safety).</p>
 *
 * <p><b>The eighth gate cannot be sealed by hand.</b> Up to the seventh the caster can still close them with
 * a hold, but once the last gate is open no hold shuts it; instead the gates' own drain clamps
 * the caster at 1 HP and closes them automatically, and death also clears them. The gates are meant
 * to be spent, not used indefinitely. A blow the caster can no longer pay for in stamina drops only
 * that burst - the gates stay open and the upkeep keeps running.</p>
 *
 * <p>The effects are kept alive from {@code PlayerEvents}, not here, since they have to be refreshed
 * every tick while the gates are open.</p>
 */
public class EightGatesAbility extends Ability implements Ability.Channeled {
    /**
     * How far a cast of this technique carries as a game event. A blast, heard a long way off.
     */
    @Override
    public int noiseRadius() {
        return 48;
    }


    public static final int MAX_GATES = 8;

    /** Health floor the gates never drain below: self-damage clamps here and closes the gates. */
    public static final float GATE_SAFETY_HP = 1.0f;

    /** Chakra and stamina each gate costs to force open. Sealing is free. */
    private static final float CHAKRA_PER_GATE = 25.0f;
    private static final float STAMINA_PER_GATE = 15.0f;

    /** Stamina every landed blow costs on top of the opening price, growing with the open gates. */
    private static final float STAMINA_PER_HIT_BASE = 1.0f;
    private static final float STAMINA_PER_HIT_PER_GATE = 0.5f;

    /** How often, in ticks, the open gates give a visible flinch even before a whole HP is owed. */
    private static final int GATE_FEEDBACK_INTERVAL = 20;

    /** Per-caster clocks so the health drain and the hit burst are not shown more than once a second. */
    private static final String GATE_HURT_FEEDBACK_TAG = "narutomod:gate_hurt_feedback";
    private static final String GATE_HIT_FEEDBACK_TAG = "narutomod:gate_hit_feedback";

    /**
     * Whole points of backlash the gates owe but have not paid yet. The drain is measured every
     * tick, yet it is paid on the once-a-second beat so the client's hurt animation (and the camera
     * shake that comes with it) runs at a readable pace instead of several times a second.
     */
    private static final String GATE_BACKLASH_BANK_TAG = "narutomod:gate_backlash_bank";

    /** Sound the caster's heartbeat is played with on the high gates. */
    private static final net.minecraft.sounds.SoundEvent HEARTBEAT_SOUND =
            SoundEvents.WARDEN_HEARTBEAT;

    /** How long one application of the gate buffs lasts, and how stale it may get before renewal. */
    private static final int GATE_EFFECT_DURATION = 200;
    private static final int GATE_EFFECT_STALE = 20;

    /**
     * How long the last key has to stay down, counted from the moment the channel starts, before the
     * hold is read as "seal" rather than "open". The client only starts the channel after its own
     * hold threshold, so this is the extra bit that separates a quick tap from a deliberate hold.
     */
    private static final int RELEASE_HOLD_TICKS = 10;

    /** Fixed UUID/name of the transient attack-damage modifier the open gates apply. */
    public static final UUID GATE_ATTACK_DAMAGE_MODIFIER_UUID =
            UUID.fromString("3a7c1e2f-9b4d-4c5a-8f1e-2b3c4d5e6f7a");
    public static final String GATE_ATTACK_DAMAGE_MODIFIER_NAME = "narutomod:eight_gates";

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }


    /**
     * The opening and sealing messages are written by hand; the generic channel chatter ("channel
     * started", "channel stopped") would only repeat them, so it is turned off.
     */
    @Override
    public boolean logInChat() {
        return false;
    }

    @Override
    public boolean hideChannelMessages() {
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // A tap is unambiguously an attempt to open the next gate, so it is checked and priced up
        // front. A held key may still turn into a seal, which costs nothing, so the channel itself
        // is allowed through and performServer decides what the hold meant.
        if (chargeAmount == -1) {
            if (ninjaData.getGateCount() >= maxGates(ninjaData)) {
                if (ninjaData.getGateCount() >= MAX_GATES) {
                    fail(player, "jutsu.fail.gates_open");
                } else {
                    fail(player, "jutsu.fail.gates_locked");
                }
                return false;
            }
            return canPay(player, ninjaData);
        }
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (ticksChanneled < RELEASE_HOLD_TICKS) {
            return;
        }
        // Held long enough: seal whatever is open. The channel is ended here rather than waited out
        // so the effects drop the moment the hold is recognised, not when the key finally comes up.
        seal(player, ninjaData);
        ChannelEnd.end(player, ninjaData);
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        // A channel that got at least as far as the release threshold is a seal. Anything shorter -
        // including the -1 a tap arrives with - opens the next gate.
        if (ticksActive >= RELEASE_HOLD_TICKS) {
            seal(player, ninjaData);
            return;
        }

        if (ninjaData.getGateCount() >= maxGates(ninjaData)) {
            if (ninjaData.getGateCount() >= MAX_GATES) {
                fail(player, "jutsu.fail.gates_open");
            } else {
                fail(player, "jutsu.fail.gates_locked");
            }
            return;
        }
        if (!canPay(player, ninjaData)) {
            return;
        }

        float chakraCost = this.masteryCost(ninjaData, CHAKRA_PER_GATE);
        ninjaData.useChakra(chakraCost, 20 * 3);
        ninjaData.useStamina(STAMINA_PER_GATE, 20 * 3);

        int gates = ninjaData.getGateCount() + 1;
        ninjaData.setGateCount(gates);
        if (player instanceof ServerPlayer serverPlayer) {
            NarutoAdvancements.onModeActivated(serverPlayer, "eight_gates");
        }

        // The gates own the whole body while they burn: opening one tears off every stance they
        // cannot share with - body modes, eyes, auxiliary constructs and rival whole-body forms.
        // Sage Mode is a non-body state and is deliberately kept alongside the gates. The gate count
        // is a counter rather than a toggle, so the regular one-body rule never saw it; doing this
        // only on the first gate (eyes) and the eighth (cloaks) let a caster open a gate first and
        // then lay the rest of the modes on top of it.
        ModeSynergyRules.closeAllForGates(player, ninjaData);

        // Gate of Healing: the body re-energises, so a quarter of the maximum stamina comes back.
        if (gates == 2) {
            ninjaData.addStamina(ninjaData.getMaxStamina() * 0.25f);
        }
        // Gate of Pain: muscle tissue tears on opening - but the one-shot damage on opening is
        // dropped; the ongoing drain carries the price instead.

        // A burst coloured by how far the caster has pushed it.
        level.sendParticles(ParticleTypes.FLAME, player.getX(),
                player.getY() + player.getBbHeight() / 2.0d, player.getZ(),
                10 + gates * 6, 0.4d, 0.6d, 0.4d, 0.02d);
        level.playSound(null, player, SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS,
                0.7f, 0.6f + gates * 0.05f);
        player.displayClientMessage(Component.translatable("jutsu.eight_gates.open",
                gateName(gates), Component.literal(String.valueOf(gates)).withStyle(ChatFormatting.GOLD))
                .withStyle(ChatFormatting.RED), false);
    }

    /**
     * The gates are lived in rather than cast, so the credit is paid per tick inside them (see
     * {@link #maintain}) and the tap that opens one is not worth a cast of its own. Without this,
     * the only way to learn the technique was to open and seal it over and over: time spent under
     * the gates, which is what the technique actually costs the body, taught nothing at all.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /**
     * Whether the caster is actually working inside the gates. Standing still earns nothing - the
     * gates are paid for in torn muscle, so they are trained by being used, not by being worn while
     * the player is away from the keyboard. Walking, jumping, swimming and swinging all count.
     */
    private static boolean inUse(Player player) {
        if (player.getDeltaMovement().horizontalDistanceSqr() > 1.0e-4d
                || !player.onGround() || player.isSwimming()) {
            return true;
        }
        return player.swinging || player.getAttackStrengthScale(0.0f) < 0.95f;
    }

    private static void seal(Player player, INinjaData ninjaData) {
        int gates = ninjaData.getGateCount();
        if (gates <= 0) {
            fail(player, "jutsu.fail.gates_none");
            return;
        }
        if (gates >= MAX_GATES) {
            fail(player, "jutsu.fail.gates_open");
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        close(player, ninjaData);

        level.sendParticles(ParticleTypes.CLOUD, player.getX(),
                player.getY() + player.getBbHeight() / 2.0d, player.getZ(),
                20 + gates * 4, 0.4d, 0.6d, 0.4d, 0.02d);
        level.playSound(null, player, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8f, 0.7f);
        player.displayClientMessage(Component.translatable("jutsu.eight_gates.close",
                Component.literal(String.valueOf(gates)).withStyle(ChatFormatting.GOLD))
                .withStyle(ChatFormatting.GRAY), true);
    }

    private boolean canPay(Player player, INinjaData ninjaData) {
        float chakraCost = this.masteryCost(ninjaData, CHAKRA_PER_GATE);
        if (ninjaData.getChakra() < chakraCost || ninjaData.getStamina() < STAMINA_PER_GATE) {
            fail(player, "jutsu.fail.notenoughchakra");
            return false;
        }
        return true;
    }

    private static void fail(Player player, String key) {
        player.displayClientMessage(Component.translatable(key,
                Component.translatable("narutoaddon:eight_gates").withStyle(ChatFormatting.YELLOW)), true);
    }

    /**
     * How many gates the caster may have open at once. The mastery ladder is rounded rather than
     * truncated because the curve only approaches one; the result is then capped by the purchased
     * taijutsu nodes, boss milestones and legacy/configuration rules in {@link ProgressionRules}.
     */
    public static int maxGates(INinjaData ninjaData) {
        return ProgressionRules.maxGates(ninjaData);
    }

    /**
     * The lore name of a gate, for the chat line and the HUD: 1 Opening, 2 Healing, 3 Life,
     * 4 Pain, 5 Limit, 6 View, 7 Wonder, 8 Death.
     */
    public static Component gateName(int gate) {
        int clamped = Math.min(MAX_GATES, Math.max(1, gate));
        return Component.translatable("narutoaddon:gate." + clamped);
    }

    /**
     * Fraction of the caster's own melee attack damage the open gates add, for use as a
     * {@link AttributeModifier.Operation#MULTIPLY_TOTAL} modifier (0.55 = +55%). Values by gate:
     * 15%, 25%, 40%, 55%, 75%, 100%, 140%, 180%, scaled by mastery (55% of the fraction at zero
     * mastery, the full fraction at full mastery).
     */
    public static float meleeDamageFraction(INinjaData ninjaData) {
        int gates = ninjaData.getGateCount();
        if (gates <= 0) {
            return 0.0f;
        }
        float base;
        switch (gates) {
            case 1: base = 0.15f; break;
            case 2: base = 0.25f; break;
            case 3: base = 0.40f; break;
            case 4: base = 0.55f; break;
            case 5: base = 0.75f; break;
            case 6: base = 1.00f; break;
            case 7: base = 1.40f; break;
            default: base = 1.80f; break;
        }
        float mastery = Mastery.level(ninjaData, NarutoAbilities.EIGHT_GATES.getId());
        return base * (0.55f + 0.45f * mastery);
    }

    /** Damage multiplier for the gates' finishing techniques. */
    public static float techniqueScale(INinjaData ninjaData) {
        int gates = ninjaData.getGateCount();
        if (gates < 1) {
            gates = 1;
        }
        float mastery = Mastery.level(ninjaData, NarutoAbilities.EIGHT_GATES.getId());
        return (0.65f + 0.35f * mastery) * (1.0f + 0.10f * (gates - 1));
    }

    /**
     * Steepness and strength of the rising curve, indexed by gate number minus one. The ladder is
     * the owner's staged system (gates-rework.md §3.2): at zero mastery the first gate closes on
     * the 1 HP floor after ten minutes and every deeper gate is shorter, down to forty-five
     * seconds at the eighth. Growth is not free — it is {@code 19 / (ramp * (e^18 - 1 - 18))},
     * which keeps the published "19 HP at x = 18" calibration — so ramp alone sets a tier's window.
     */
    private static final double[] GATE_RAMP_SECONDS = {
            33.333333d, 23.023599d, 15.902583d, 10.984041d,
            7.586765d, 5.240239d, 3.619475d, 2.500000d
    };
    private static final double[] GATE_GROWTH = {
            8.681091e-9d, 1.256840e-8d, 1.819640e-8d, 2.634456e-8d,
            3.814138e-8d, 5.522071e-8d, 7.994798e-8d, 1.157479e-7d
    };

    /**
     * Overflow guard for the exponent. exp(100) is about 2.7e43, far beyond any real fight (normal
     * play tops out near x = 18), yet the resulting damage per second still fits in a float. This
     * only keeps the code from producing infinities after an absurdly long, unattended session: it
     * never touches the numbers a player can actually reach.
     */
    private static final double MAX_CURVE_EXPONENT = 100.0d;

    /**
     * How many of the lowest gates stop costing health once the technique is fully mastered. These
     * are the gates a ninja lives in: at {@link Mastery#FULL_LEVEL} they can be worn all day, while
     * the fourth and deeper still burn.
     */
    private static final int FREE_GATES = 3;

    /**
     * The gates that cost nothing at this mastery. Deliberately a threshold rather than a very long
     * curve: "worn all day" has to be an actual zero, not a timer nobody ever reaches.
     */
    public static int freeGatesFor(float mastery) {
        return mastery >= Mastery.FULL_LEVEL - 1.0e-4f ? FREE_GATES : 0;
    }

    /** Mastery measured against the "fully mastered" threshold, in 0..1. */
    private static double masteryShare(float mastery) {
        return Math.max(0.0d, Math.min(1.0d, mastery / Mastery.FULL_LEVEL));
    }

    /**
     * How much longer a tier holds at this mastery; a tier's window is {@code base * divisor}.
     *
     * <p>The first three tiers run away to infinity at full mastery ({@code 1 / (1 - u)}), which is
     * what makes them free. The fourth through seventh stop at six times their base — the old flat
     * four, times the owner's 1.5 — and the eighth at four, so its ceiling stays three minutes. The
     * growth is quadratic in mastery: early practice buys little, the last stretch buys the most.</p>
     */
    private static double masteryDivisor(int tier, float mastery) {
        double u = masteryShare(mastery);
        if (tier < FREE_GATES) {
            return u >= 1.0d ? Double.POSITIVE_INFINITY : 1.0d / (1.0d - u);
        }
        double cap = tier < MAX_GATES - 1 ? 6.0d : 4.0d;
        return 1.0d + (cap - 1.0d) * u * u;
    }

    /** The exponent x = effectiveElapsed / (masteryDivisor * rampSeconds). */
    private static double curveExponent(int gates, float mastery, float effectiveElapsed) {
        int tier = Math.min(MAX_GATES, Math.max(1, gates)) - 1;
        double divisor = masteryDivisor(tier, mastery);
        if (Double.isInfinite(divisor)) {
            // A mastered low gate: no burn at all, so the curve never leaves zero.
            return 0.0d;
        }
        double x = Math.max(0.0d, effectiveElapsed) / (divisor * GATE_RAMP_SECONDS[tier]);
        return Math.min(MAX_CURVE_EXPONENT, x);
    }

    /**
     * Health damage per second at the current effective elapsed time:
     * {@code DPS = growth * expm1(x) / masteryDivisor}. expm1 is used instead of exp(x) - 1 so the
     * tiny early values keep their precision. A mastered gate 1-3 returns exactly zero.
     */
    public static float currentDamagePerSecond(int gates, float mastery, float effectiveElapsed) {
        int tier = Math.min(MAX_GATES, Math.max(1, gates)) - 1;
        double divisor = masteryDivisor(tier, mastery);
        if (Double.isInfinite(divisor)) {
            return 0.0f;
        }
        double dps = GATE_GROWTH[tier]
                * Math.expm1(curveExponent(gates, mastery, effectiveElapsed))
                / divisor;
        return (float) Math.min(dps, Float.MAX_VALUE);
    }

    /**
     * Integral of {@link #currentDamagePerSecond}, used by the forecast and by debug tooling:
     * {@code total = growth * ramp * (expm1(x) - x)}. Exposed so the numeric gate check and the game
     * cannot drift apart. A mastered gate 1-3 never deals any damage.
     */
    public static double totalDamage(int gates, float mastery, float effectiveElapsed) {
        int tier = Math.min(MAX_GATES, Math.max(1, gates)) - 1;
        if (Double.isInfinite(masteryDivisor(tier, mastery))) {
            return 0.0d;
        }
        double x = curveExponent(gates, mastery, effectiveElapsed);
        return GATE_GROWTH[tier] * GATE_RAMP_SECONDS[tier] * (Math.expm1(x) - x);
    }

    /**
     * Extra damage multiplier applied to incoming damage while the gates are open, on top of the
     * vanilla {@code DAMAGE_RESISTANCE} effect. Gates 1-5 rely on the effect alone (20/40/60/80%
     * reduction); on gates 6-8 the effect is already capped at 80%, so the remainder is cut further
     * here, for a combined reduction of 90% / 92% / 95% respectively.
     *
     * @param gates number of open gates (0 or less yields no reduction)
     * @return factor to multiply incoming damage by
     */
    public static float extraDamageFactor(int gates) {
        if (gates <= 5) return 1.0f;
        if (gates == 6) return 0.5f;
        if (gates == 7) return 0.4f;
        return 0.25f;
    }

    /** How hard the shockwave throws the struck body, per open gate (push grows with the gate). */
    public static double knockbackFor(int gates) {
        if (gates <= 1) return 1.0d;
        if (gates == 2) return 1.2d;
        if (gates == 3) return 1.4d;
        if (gates == 4) return 1.65d;
        if (gates == 5) return 1.9d;
        if (gates == 6) return 2.2d;
        if (gates == 7) return 2.5d;
        return 2.9d;
    }

    /** Vertical lift of the shockwave, per open gate. */
    public static double liftFor(int gates) {
        if (gates <= 1) return 0.35d;
        if (gates == 2) return 0.40d;
        if (gates == 3) return 0.45d;
        if (gates == 4) return 0.50d;
        if (gates == 5) return 0.55d;
        if (gates == 6) return 0.60d;
        if (gates == 7) return 0.65d;
        return 0.75d;
    }

    /** Particle count of the burst, per open gate. */
    public static int burstParticlesFor(int gates) {
        if (gates <= 1) return 8;
        if (gates == 2) return 10;
        if (gates == 3) return 12;
        if (gates == 4) return 15;
        if (gates == 5) return 18;
        if (gates == 6) return 22;
        if (gates == 7) return 26;
        return 32;
    }

    /** Wall check distance, per open gate. */
    public static double wallCheckFor(int gates) {
        return 1.0d + 0.05d * (gates - 1);
    }

    /** Wall bonus damage (flat), per open gate, capped at a fraction of max health. */
    public static float wallBonusFor(int gates) {
        if (gates <= 1) return 2.0f;
        if (gates == 2) return 3.0f;
        if (gates == 3) return 4.0f;
        if (gates == 4) return 5.0f;
        if (gates == 5) return 6.0f;
        if (gates == 6) return 8.0f;
        if (gates == 7) return 10.0f;
        return 14.0f;
    }

    /** Cap on wall bonus as fraction of max health, per open gate. */
    public static float wallCapFor(int gates) {
        return 0.20f + 0.01875f * (gates - 1);
    }

    /** Every hand blow the eighth-gate caster lands comes with a burst; the body is thrown hard
     *  enough to leave a crater. The strength scales with the open gate. */
    public static void onHit(Player player, LivingEntity target) {
        onHit(player, player, target);
    }

    /**
     * The same for a blow landed by a copy. The gates are the caster's, so the strength is read from
     * their data; the stamina comes out of the body that actually threw the punch, and a copy that
     * runs dry simply cannot land the burst (its gates are not its to seal).
     *
     * <p>The source is handed in on purpose: only a direct hand blow gets the burst and the strong
     * throw. Thorns, fire aspect, an arrow, an aura or a reflected hit also credit the caster, and
     * treating those as punches threw every mob that touched the caster away.</p>
     */
    public static void onHit(LivingEntity striker, Player caster, LivingEntity target) {
        DamageSource source = striker instanceof Player player
                ? player.damageSources().playerAttack(player)
                : striker.damageSources().mobAttack(striker);
        onHit(striker, caster, target, source);
    }

    public static void onHit(LivingEntity striker, Player caster, LivingEntity target, DamageSource source) {
        if (!isHandBlow(striker, source)) {
            return;
        }
        if (!(striker.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData ninjaData = caster.getCapability(com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        int gates = Math.max(1, ninjaData.getGateCount());

        // Every blow is paid for in stamina. Running dry drops only this burst; the gates stay open
        // and the upkeep keeps running, so the caster is not punished beyond losing the blow.
        float cost = STAMINA_PER_HIT_BASE + STAMINA_PER_HIT_PER_GATE * gates;
        if (striker == caster) {
            if (ninjaData.getStamina() < cost) {
                // Not enough stamina: drop only this burst, keep the gates open and the upkeep running.
                return;
            }
            ninjaData.useStamina(cost, 20);
        } else if (striker instanceof com.sekwah.narutoaddon.entity.ShadowCloneEntity clone) {
            if (!clone.useCloneStamina(cost)) {
                return;
            }
        } else {
            return;
        }

        double push = knockbackFor(gates);
        double lift = liftFor(gates);
        int particles = burstParticlesFor(gates);

        // A combo flurries faster than the burst can be read: one flash and one thud a second is
        // already loud, and every extra copy just rattles the screen.
        CompoundTag data = caster.getPersistentData();
        long now = level.getGameTime();
        boolean show = data.getLong(GATE_HIT_FEEDBACK_TAG) + GATE_FEEDBACK_INTERVAL <= now;
        if (show) {
            data.putLong(GATE_HIT_FEEDBACK_TAG, now);
            level.sendParticles(ParticleTypes.CRIT, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    particles, 0.3d, 0.4d, 0.3d, 0.05d);
            level.sendParticles(ParticleTypes.FLAME, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    particles / 2, 0.2d, 0.3d, 0.2d, 0.02d);
            float volume = 0.5f + 0.05f * gates;
            float pitch = 0.9f + 0.05f * gates;
            SoundEvent sound = gates >= 4 ? SoundEvents.GENERIC_EXPLODE : SoundEvents.PLAYER_ATTACK_SWEEP;
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    sound, SoundSource.PLAYERS, volume, pitch);
            if (gates >= 8) {
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.6f, 1.0f);
            }
        }

        Vec3 swing = target.position().subtract(striker.position());
        if (swing.lengthSqr() < 0.0001d) {
            swing = new Vec3(0.0d, 0.0d, 1.0d);
        }
        Vec3 pushVec = swing.normalize().scale(push);
        target.push(pushVec.x, lift, pushVec.z);
        target.hurtMarked = true;
        extraDamageOnWall(level, caster, target, pushVec, gates);
    }

    /**
     * @return whether the blow was a body striking another body - the caster's own hand or a copy's
     *         fist - rather than thorns, a projectile, an aura or anything else that only borrows
     *         the caster as its credit.
     */
    public static boolean isHandBlow(LivingEntity striker, DamageSource source) {
        if (source == null) {
            return false;
        }
        // Direct entity is the body that made contact; the causing entity is who gets credit. They
        // differ for thorns (owner as credit, victim as the one that touched) and for everything
        // fired or reflected on the caster's behalf.
        if (source.getDirectEntity() != striker || source.getEntity() != striker) {
            return false;
        }
        // A technique that merely credits the caster's body is not a punch. The rasengan's hold
        // pulse is chakra grinding the victim, and treating it as a blow spent the gates' stamina
        // eight times a second and threw the body out of the very grip that was holding it.
        if (TechniqueDamage.pathForDamageSource(source) != null) {
            return false;
        }
        return source.is(DamageTypes.PLAYER_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO);
    }

    /** The rest of the blow, delivered if the thrown body meets a wall on the way out. */
    private static void extraDamageOnWall(ServerLevel level, Player caster, LivingEntity target, Vec3 push, int gates) {
        double check = wallCheckFor(gates);
        double dx = push.x * check;
        double dz = push.z * check;
        if (level.noCollision(target, target.getBoundingBox().move(dx, 0.0d, dz))) {
            return;
        }
        float cap = wallCapFor(gates) * target.getMaxHealth();
        // The capacity multiplier lands on the flat wall bonus only; the cap is a share of the
        // target's maximum health and stays unscaled.
        float flat = com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(caster, wallBonusFor(gates));
        float damage = Math.min(flat, cap);
        if (damage < 1.0f) {
            damage = 1.0f;
        }
        // Anonymous magic, so the wall hit cannot re-enter the gate hook that threw the body; the
        // caster is still credited so the finishing blow is theirs.
        com.sekwah.narutoaddon.util.KillCredit.credit(caster, target);
        target.hurt(target.damageSources().magic(), damage);
        level.sendParticles(ParticleTypes.CLOUD, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.3d, 0.3d, 0.3d, 0.05d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 0.7f);
    }

    /**
     * Keeps the effects of however many gates are open running, and takes the health they cost.
     * Called every tick from {@code PlayerEvents} for every player, so it has to be cheap when there
     * is nothing to do.
     */
    public static void maintain(Player player, INinjaData ninjaData) {
        int gates = ninjaData.getGateCount();
        if (gates <= 0) {
            return;
        }
        // Safety floor: the gates' own upkeep must never kill the caster. External damage is
        // untouched (PlayerEvents/onGatesHurt handle that); only the self-drain clamps here.
        if (player.getHealth() <= GATE_SAFETY_HP) {
            close(player, ninjaData);
            return;
        }

        int shortDuration = GATE_EFFECT_DURATION;

        // Living in the gates is what teaches them: fifteen seconds of actually working in them is
        // worth one cast, the same rate every other stance in the mod pays. A caster who opens a
        // gate and then walks away from the keyboard learns nothing, which is why the credit only
        // runs while the body is moving or swinging.
        if (inUse(player)) {
            NarutoAbilities.EIGHT_GATES.get().recordMasteryCredit(player, ninjaData,
                    MASTERY_CREDIT_PER_TICK);
        }
        // Speed rises with every gate; strength is carried by a transient attribute modifier
        // (ATTACK_DAMAGE) applied below as a percentage of the current attack damage, so technique
        // damage is not doubled by it. Damage from
        // outside is soaked through vanilla DAMAGE_RESISTANCE, growing with the open gates:
        // 1 gate = I (20%), 2 = II (40%), 3 = III (60%), 4-5 = IV (80%). On gates 6-8 the effect
        // is already capped at 80%, so an extra multiplier (see extraDamageFactor) cuts the
        // remainder further: 6 = 0.5 (90% total), 7 = 0.4 (92% total), 8 = 0.25 (95% total).
        //
        // The effects are re-applied about once a second with a long, visible duration rather than
        // every tick with a two-second ambient one: the old way showed a HUD timer that never moved
        // and re-sent every effect packet twenty times a second. A level change (a gate opening or
        // closing) is applied at once, because the refresh check also compares the amplifier.
        keepEffect(player, MobEffects.MOVEMENT_SPEED, gates - 1, shortDuration);
        keepEffect(player, MobEffects.JUMP, Math.min(gates - 1, 3), shortDuration);
        keepEffect(player, MobEffects.DAMAGE_RESISTANCE, Math.min(3, gates - 1), shortDuration);

        // Constant melee multiplier for as long as the gates are open: a fraction of the current
        // attack damage (MULTIPLY_TOTAL), so it goes only onto melee attacks and never onto technique
        // damage, and it grows with the body instead of adding a fixed number. The modifier that is
        // actually on the attribute is compared, not a remembered number: a transient modifier is not
        // part of the saved player attributes, so a
        // relog rebuilds the body without it, while a remembered value in the player's persistent
        // data would survive. Trusting that memory made the gates silently stop adding their damage
        // bonus for the rest of the session.
        if (player.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            AttributeInstance attr = player.getAttribute(Attributes.ATTACK_DAMAGE);
            float fraction = meleeDamageFraction(ninjaData);
            AttributeModifier existing = attr.getModifier(GATE_ATTACK_DAMAGE_MODIFIER_UUID);
            if (existing == null || Math.abs(existing.getAmount() - fraction) > 0.01d) {
                if (existing != null) {
                    attr.removeModifier(GATE_ATTACK_DAMAGE_MODIFIER_UUID);
                }
                if (fraction > 0.0f) {
                    attr.addTransientModifier(new AttributeModifier(
                            GATE_ATTACK_DAMAGE_MODIFIER_UUID, GATE_ATTACK_DAMAGE_MODIFIER_NAME,
                            fraction, AttributeModifier.Operation.MULTIPLY_TOTAL));
                }
            }
        }

        // Visual progression: a small dust burst every 40 ticks once the skin starts to redden, coloured
        // by the gate tier. Gates 1-2 are invisible by canon - only the user notices.
        if (gates >= 3 && player.tickCount % 40 == 0 && player.level() instanceof ServerLevel level) {
            double r, g, b;
            net.minecraft.core.particles.ParticleOptions chosen;
            if (gates <= 5) {
                if (gates <= 3) { r = 0.85; g = 0.15; b = 0.1; }
                else { r = 0.6; g = 0.05; b = 0.02; }
                chosen = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f((float) r, (float) g, (float) b), 1.0f);
            } else if (gates == 6) {
                chosen = ParticleTypes.HAPPY_VILLAGER;
            } else if (gates == 7) {
                chosen = ParticleTypes.BUBBLE;
            } else {
                chosen = ParticleTypes.FLAME;
            }
            level.sendParticles(chosen, player.getX(), player.getY() + 0.1d, player.getZ(),
                    4 + gates, 0.6d, 0.2d, 0.6d, 0.02d);
            if (gates >= 8) {
                level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(),
                        player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                        6, 0.4d, 0.6d, 0.4d, 0.02d);
            }
        }

        // Heartbeat on gate 7+: a quiet drum to the caster only. The old UI click was the wrong
        // sound entirely - it landed as a switch being thrown once a second, which is exactly what
        // the seventh gate should not sound like.
        if (gates >= 7 && player.tickCount % 20 == 0 && player instanceof ServerPlayer sp) {
            sp.playNotifySound(HEARTBEAT_SOUND, SoundSource.PLAYERS, 0.25f, 0.85f);
        }

        // Fast stamina regeneration while the gates are open.
        if (player.tickCount % 20 == 0) {
            ninjaData.addStamina(2.0f);
        }
        // The clock and the entry strain are advanced by NinjaData#tickGateStrain, and only while a
        // paying tier is open: the first three gates stop costing anything at full mastery, so
        // wearing them never starts a burn and the fourth gate begins its own countdown.
        float mastery = Mastery.level(ninjaData, NarutoAbilities.EIGHT_GATES.getId());
        float effectiveElapsed = ninjaData.getGateEntryStrainSeconds()
                + ninjaData.getGateElapsedSeconds();
        float dps = currentDamagePerSecond(gates, mastery, effectiveElapsed);
        ninjaData.setGateDPS(dps);

        // The curve charges every tick, but the health bar is drawn in half hearts: fractions are
        // carried until a whole point is owed. The long-run cost is the integral of the DPS, so
        // deferring whole points changes only when the bar moves, not how much it loses.
        float owed = ninjaData.getGateBacklashCarry() + dps / 20.0f;
        int points = (int) owed;
        ninjaData.setGateBacklashCarry(owed - points);

        // The drain itself is what makes the screen shake: the client's LocalPlayer#hurtTo turns
        // every drop of health into a hurt animation, whatever caused it. Paying one point at a
        // time therefore rattled the camera several times a second on the high gates no matter how
        // the feedback was throttled. Whole points are banked and paid on one beat a second
        // instead: the bar still loses exactly the same health, it just moves in one step.
        CompoundTag gateData = player.getPersistentData();
        int banked = gateData.getInt(GATE_BACKLASH_BANK_TAG) + points;
        boolean beat = player.tickCount % GATE_FEEDBACK_INTERVAL == 0;
        if (!beat) {
            gateData.putInt(GATE_BACKLASH_BANK_TAG, banked);
            return;
        }
        gateData.putInt(GATE_BACKLASH_BANK_TAG, 0);
        if (banked > 0) {
            backlash(player, ninjaData, banked);
        } else if (dps > 0.0f) {
            // Feedback is not gated on a whole point: a caster who has lost 0.000001 HP still sees
            // and hears the body straining, long before the bar itself starts to move.
            gateFeedback(player, dps);
        }
    }

    /**
     * Plays the flinch of a gate's backlash while the damage is still too small to move the bar.
     * Volume and particle count grow with the current DPS, so the "this is getting dangerous" signal
     * arrives before the health bar does.
     */
    private static void gateFeedback(Player player, float dps) {
        showHurtFeedback(player, Math.min(1.0f, dps / 4.0f));
    }

    /**
     * Replays the vanilla grunt and damage particles for the gates' own drain.
     *
     * <p>The camera shake itself is not caused here: it comes from the health drop, because the
     * client's {@code LocalPlayer#hurtTo} starts a hurt animation on every loss of health. The drain
     * therefore pays in one whole step a second (see {@code maintain}) so the client animates once,
     * and this handler only adds the sound and the particles on that same beat.</p>
     */
    private static void showHurtFeedback(Player player, float strength) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        long now = level.getGameTime();
        long last = data.getLong(GATE_HURT_FEEDBACK_TAG);
        if (last > 0L && last + GATE_FEEDBACK_INTERVAL > now) {
            return;
        }
        data.putLong(GATE_HURT_FEEDBACK_TAG, now);
        level.broadcastEntityEvent(player, (byte) 2);
        level.playSound(null, player, SoundEvents.PLAYER_HURT, SoundSource.PLAYERS,
                0.15f + 0.45f * strength, 1.0f);
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, player.getX(),
                player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                2 + (int) (strength * 6.0f), 0.3d, 0.3d, 0.3d, 0.0d);
    }

    /**
     * Takes the health the open gates are owed, in whole points.
     *
     * <p>This is deliberately not damage in the usual sense: it goes straight onto the health bar
     * instead of through the damage pipeline, because the backlash is the caster's own body giving
     * out and nothing may soak it up. Armour, resistance, absorption, a chakra shield, the gates'
     * own damage reduction and even creative mode all leave it alone, which is the whole point of an
     * irreversible technique. The feedback vanilla would have given is replayed by hand. The drain
     * never kills: it clamps the caster at 1 HP and closes the gates instead.</p>
     */
    private static void backlash(Player player, INinjaData ninjaData, float points) {
        // A float comparison before the cast keeps an astronomical exponent (the overflow guard)
        // from turning into a negative int: anything that would cross the floor takes the clamp.
        float remaining = player.getHealth() - points;
        if (remaining <= GATE_SAFETY_HP) {
            // Self-damage from the gates must never kill the owner: clamp to the safety floor,
            // close the gates and stop. External damage is handled elsewhere and is not clamped.
            player.setHealth(GATE_SAFETY_HP);
            close(player, ninjaData);
            return;
        }

        player.setHealth(remaining);
        // The red flash and the grunt a normal hit would have caused, since this is not one. The
        // health bar still moves every point; only the animation is capped at one a second.
        showHurtFeedback(player, Math.min(1.0f, points));
    }

    /**
     * Keeps one gate buff up: applies it when it is missing, when its level changed, or when it is
     * within {@link #GATE_EFFECT_STALE} ticks of running out. Cheap enough to ask every tick.
     */
    private static void keepEffect(Player player, net.minecraft.world.effect.MobEffect effect,
                                   int amplifier, int duration) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && current.getAmplifier() == amplifier
                && current.getDuration() > duration - GATE_EFFECT_STALE) {
            return;
        }
        player.addEffect(new MobEffectInstance(effect, duration, amplifier, false, false, true));
    }

    /**
     * Shuts every gate: no effects, no drain. Called by the hold, and by death.
     */
    public static void close(Player player, INinjaData ninjaData) {
        ninjaData.setGateCount(0);
        ninjaData.setGateBacklashCarry(0.0f);
        // Any backlash still banked for the next beat is dropped with the stance: the gates are shut,
        // so there is nothing left owing.
        player.getPersistentData().remove(GATE_BACKLASH_BANK_TAG);
        // The clock ends here, but the strain earned by the hold stays and cools in NinjaData:
        // sealing the gates is not a free reset against the next entry (gates-rework.md §3.5).
        ninjaData.resetGateSession();
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        player.removeEffect(MobEffects.DAMAGE_BOOST);
        player.removeEffect(MobEffects.JUMP);
        player.removeEffect(MobEffects.DAMAGE_RESISTANCE);
        if (player.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            player.getAttribute(Attributes.ATTACK_DAMAGE).removeModifier(GATE_ATTACK_DAMAGE_MODIFIER_UUID);
        }
        // Legacy key from builds that remembered the applied bonus there; it is not read any more.
        player.getPersistentData().remove("narutomod:eight_gates_attack_bonus");
    }

    /**
     * Clears what a hold leaves on the body when the session does not end it cleanly.
     *
     * <p>The gate counter is session state and is not saved, so a relog starts with every gate shut.
     * The buffs, however, are ordinary mob effects and <em>are</em> saved: whatever was left of their
     * last ten seconds came back with the player, with no gate open to explain it. The attack bonus
     * is a transient modifier and is gone by then, but its stale remembered value must go too, and so
     * must any backlash still banked for the next beat - the debt is owed to open gates, and with no
     * gate open after the relog there is nothing to owe it to. This removes only the gate's own
     * buffs - they are applied invisible, while a potion keeps its swirl - so nothing the player
     * drank is touched.</p>
     */
    public static void clearLeftovers(Player player) {
        if (player.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            player.getAttribute(Attributes.ATTACK_DAMAGE).removeModifier(GATE_ATTACK_DAMAGE_MODIFIER_UUID);
        }
        player.getPersistentData().remove("narutomod:eight_gates_attack_bonus");
        player.getPersistentData().remove(GATE_BACKLASH_BANK_TAG);
        clearInvisible(player, MobEffects.MOVEMENT_SPEED);
        clearInvisible(player, MobEffects.JUMP);
        clearInvisible(player, MobEffects.DAMAGE_RESISTANCE);
    }

    /** Removes one effect only if it is the gates' own: invisible, and no longer than one refresh. */
    private static void clearInvisible(Player player, MobEffect effect) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && !current.isVisible() && current.getDuration() <= GATE_EFFECT_DURATION) {
            player.removeEffect(effect);
        }
    }

    /** The ground takes the landing: a ring of force that throws everything nearby and hurts it. */
    public static void landingShockwave(Player player, int gates) {
        if (gates < 5 || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        double radius = 1.5d + 0.5d * (gates - 4);       // 5 gates -> 2.0, 8 gates -> 3.5
        float damage = 3.0f + 2.0f * (gates - 4);        // 5 gates -> 5, 8 gates -> 11
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius))) {
            if (e == player || !e.isAlive() || e.isSpectator() || com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, e)) {
                continue;
            }
            e.hurt(player.damageSources().playerAttack(player),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player, damage));
            Vec3 away = e.position().subtract(player.position());
            if (away.lengthSqr() < 1.0e-4d) {
                away = new Vec3(0.0d, 0.0d, 1.0d);
            }
            away = away.normalize().scale(0.6d * (gates - 3));
            e.push(away.x, 0.45d, away.z);
            e.hurtMarked = true;
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, player.getX(), player.getY() + 0.1d, player.getZ(), 1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f + 0.05f * gates, 1.0f);
    }
}
