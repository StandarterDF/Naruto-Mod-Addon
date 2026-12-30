package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.BodyAdaptationAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraTransferAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KaiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ImpurePlayerEntity;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.events.SixPathsEsotericEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.skills.SkillTree;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * The self-arts a fighting copy performs on its own chakra: it adapts its body to where it stands
 * and kai's off a genjutsu or a harmful effect, and while its caster wears one of the great modes it
 * also passes chakra back, mends the caster's wounds and lends a sage's healing to the allies around
 * it.
 *
 * <p>Every art is paid from the copy's <em>own</em> pool ({@link ShadowCloneEntity#getCloneChakra()}
 * and {@link ShadowCloneEntity#useCloneChakra(float)}), never from the caster's. The copy keeps a
 * reserve of a fifth of its maximum so these tricks never spend it dry mid-fight. The mode gates are
 * read from the caster's ninja data through {@link CloneModes#dataOf}.</p>
 *
 * <p>Server-side only: the caller runs this on the server and the effects reach the client through
 * the usual effect sync. Both fighting copies and working clones run these self-arts; a meditating
 * copy is sitting still and is skipped.</p>
 */
public final class CloneSelfArts {

    private CloneSelfArts() {
    }

    /** How often the caller ticks the self-arts, in ticks. */
    public static final int INTERVAL = 10;

    /** Share of the copy's maximum chakra that is never spent by a self-art. */
    private static final float CHAKRA_RESERVE_SHARE = 0.20f;

    // Body adaptation, mirroring BodyAdaptationAbility: short, refreshed durations so a dropped
    // stance ends on its own within a couple of seconds.
    private static final int EFFECT_DURATION = 100;
    private static final float WATER_COST = 2.0f;
    private static final float LAVA_COST = 5.0f;
    private static final float POWDER_COST = 2.0f;

    // Kai: the price of tearing off an illusion or a harmful effect, and how long the copy is left
    // unable to do it again.
    private static final float KAI_COST = 25.0f;
    private static final String KAI_UNTIL_TAG = "narutoaddon:clone_kai_until";
    private static final int KAI_COOLDOWN = 160;

    // Chakra transfer: a Rinnegan caster's copy pours its own chakra back into the caster when the
    // caster drops below a quarter of their pool; in addition, a copy that has learned Chakra
    // Transfer through its caster can donate to a low-chakra caster on its own whenever the copy has
    // a clear surplus, even with the eye off. Both routes only ever feed the caster, and both are
    // paced by a per-copy cooldown plus a short squad cooldown so a squad does not dump its pools at
    // once the moment the caster is merely a little below full.
    private static final float TRANSFER_AMOUNT = 8.0f;
    private static final double TRANSFER_RADIUS = 12.0d;
    private static final int TRANSFER_INTERVAL = 20;
    private static final float TRANSFER_OWNER_LOW_SHARE = 0.25f;
    private static final float TRANSFER_CLONE_SURPLUS_SHARE = 0.50f;
    private static final int CHAKRA_TRANSFER_CD = 100;
    private static final int CHAKRA_TRANSFER_SQUAD_CD = 40;

    // Yin-Yang, gated by the caster's Six Paths mode.
    private static final float YINYANG_OWNER_COST = 5.0f;
    private static final float YINYANG_SELF_COST = 2.0f;
    private static final float YINYANG_HEAL_SHARE = 0.08f;
    private static final float YINYANG_HEAL_FLAT = 5.0f;
    private static final double YINYANG_RADIUS = 8.0d;
    private static final float YINYANG_ABSORPTION_CAP = 4.0f;

    // Katsuyu, gated by the caster's Sage Mode.
    private static final float KATSUYU_COST = 8.0f;
    private static final float KATSUYU_HEAL_SHARE = 0.08f;
    private static final float KATSUYU_HEAL_FLAT = 2.5f;
    private static final double KATSUYU_RADIUS = 8.0d;
    private static final int KATSUYU_INTERVAL = 20;

    // Medic, gated by the caster's "mechanic:clone_medic" skill-tree unlock. A free copy feeds the
    // caster a small share of their maximum health, paid from nothing but its own downtime.
    private static final int MEDIC_INTERVAL = 40;
    private static final double MEDIC_RADIUS = 8.0d;
    private static final float MEDIC_HEAL_SHARE = 0.01f;
    private static final float MEDIC_HEAL_MIN = 1.0f;
    private static final String MEDIC_UNLOCK = "mechanic:clone_medic";

    // Emergency first aid: every nearby copy (workers included) can pour its own chakra into its
    // caster while the caster is badly hurt. Deliberately weaker than the mode-locked Yin-Yang and
    // Katsuyu heals, but available without requiring a mode. It steps aside when those stronger
    // heals are already running so they do not stack into a burst that trivialises a fight.
    private static final float EMERGENCY_HEALTH_SHARE = 0.35f;
    private static final float EMERGENCY_HEAL_SHARE = 0.03f;
    private static final float EMERGENCY_HEAL_MIN = 1.0f;
    private static final float EMERGENCY_COST = 5.0f;
    private static final double EMERGENCY_RADIUS = 12.0d;

    // Tenseigan gravity pulse: once every three seconds a copy pushes nearby enemies away when
    // they are in arm's reach, or drags them in when the field is quiet, paying from its own pool.
    private static final float GRAVITY_PULSE_COST = 4.0f;
    private static final int GRAVITY_PULSE_INTERVAL = 60;
    private static final double GRAVITY_PULSE_RADIUS = 8.0d;
    private static final double GRAVITY_NEAR_RADIUS = 3.5d;
    private static final float GRAVITY_REPEL_MIN = 0.55f;
    private static final float GRAVITY_REPEL_MAX = 0.90f;
    private static final float GRAVITY_PULL_MIN = 0.45f;
    private static final float GRAVITY_PULL_MAX = 0.75f;

    // Six Paths cleanse: a copy near a Six Paths caster peels poison, wither, blindness, slowness
    // and weakness off the owner once every twenty seconds, with a shorter squad-wide cooldown so
    // several copies do not all cast it on the same beat.
    private static final float SIX_PATHS_CLEANSE_COST = 15.0f;
    private static final int SIX_PATHS_CLEANSE_CD = 400;
    private static final int SIX_PATHS_CLEANSE_SQUAD_CD = 200;
    private static final double SIX_PATHS_CLEANSE_RADIUS = 12.0d;
    private static final String SIX_PATHS_CLEANSE_UNTIL_TAG =
            "narutoaddon:clone_six_paths_cleanse_until";

    // Divided cloak: a copy with a surplus passes a small sip of its own chakra to the neediest
    // nearby copy or back to its caster once a second.
    private static final float CLOAK_SHARE_COST = 2.0f;
    private static final float CLOAK_SHARE_AMOUNT = 2.0f;
    private static final int CLOAK_SHARE_INTERVAL = 20;
    private static final double CLOAK_SHARE_RADIUS = 10.0d;

    /**
     * Runs one beat of the copy's self-arts. Called from {@link ShadowCloneEntity#tick()} on the
     * server, once every {@link #INTERVAL} ticks, only for a fighting copy.
     */
    public static void tick(ShadowCloneEntity clone) {
        if (clone.level().isClientSide() || clone.isMeditating()) {
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        int tick = clone.tickCount;

        bodyAdaptation(clone, data);
        kai(clone, data);
        // A copy that believes another player is its caster no longer tends its real owner:
        // healing, chakra transfer and the owner-side modes would fight the illusion's own blow.
        if (owner != null && data != null && !GenjutsuEvents.isEnthralledClone(clone)) {
            emergencyHeal(clone, owner, data);
            if (TenseiganAbility.isActive(data) && tick % GRAVITY_PULSE_INTERVAL == 0) {
                gravityPulse(clone, owner, data);
            }
            boolean endless = clone instanceof ImpurePlayerEntity;
            if (!endless && (DividedCloakAbility.isActive(owner)
                    || ToggleState.isActive(data, DividedCloakAbility.ID))
                    && tick % CLOAK_SHARE_INTERVAL == 0) {
                dividedShare(clone, owner, data);
            }
            if (!endless && tick % TRANSFER_INTERVAL == 0) {
                chakraTransfer(clone, owner, data);
            }
            if (SixPathsEsotericEvents.isSixPathsActive(owner)
                    || ToggleState.isActive(data, SixPathsModeAbility.ID)) {
                yinYang(clone, owner, data);
                sixPathsCleanse(clone, owner, data);
            }
            if (tick % KATSUYU_INTERVAL == 0 && data.isSageMode()) {
                katsuyu(clone, owner, data);
            }
            if (tick % MEDIC_INTERVAL == 0) {
                medic(clone, owner, data);
            }
        }
    }

    /** @return whether the caster has learned the technique before a copy may use it. */
    private static boolean ownerKnows(INinjaData data, ResourceLocation abilityId) {
        return data != null && AbilityUnlocks.isUnlocked(data, abilityId);
    }

    /** @return whether the copy can pay this price without dropping below its reserve. */
    public static boolean canSpend(ShadowCloneEntity clone, float cost) {
        float reserve = clone.getMaxCloneChakra() * CHAKRA_RESERVE_SHARE;
        return clone.getCloneChakra() - cost >= reserve;
    }

    // ---------------------------------------------------------------------------------------------
    // 1. Body adaptation: the copy rewrites its body to fit wherever it is standing.
    // ---------------------------------------------------------------------------------------------
    private static void bodyAdaptation(ShadowCloneEntity clone, INinjaData data) {
        if (!NarutoConfig.adaptationEnabled
                || !ownerKnows(data, BodyAdaptationAbility.ID)) {
            return;
        }
        if (clone.isInWater()) {
            // Only breathe water once its own air is nearly gone: the copy spends its supply first,
            // and a WATER_BREATHING stance then stops it drowning instead of refreshing it forever.
            boolean lowAir = clone.getAirSupply() <= clone.getMaxAirSupply() * 0.2;
            if (lowAir && clone.getCloneChakra() >= WATER_COST && clone.useCloneChakra(WATER_COST)) {
                clone.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING,
                        EFFECT_DURATION, 0, false, false, true));
            }
        }
        if (clone.isInLava() || clone.isOnFire() || clone.getRemainingFireTicks() > 0) {
            // Survival comes before the self-arts' reserve: a copy that is burning clears the fire
            // whenever it has the five chakra, even if that dips into the reserve.
            if (clone.getCloneChakra() >= LAVA_COST && clone.useCloneChakra(LAVA_COST)) {
                clone.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,
                        EFFECT_DURATION, 0, false, false, true));
                clone.clearFire();
            }
        }
        if (clone.isInPowderSnow) {
            if (clone.getCloneChakra() >= POWDER_COST && clone.useCloneChakra(POWDER_COST)) {
                clone.setTicksFrozen(0);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Kai: break an illusion or a harmful effect off the copy.
    // ---------------------------------------------------------------------------------------------
    private static void kai(ShadowCloneEntity clone, INinjaData data) {
        if (!ownerKnows(data, KaiAbility.ID)) {
            return;
        }
        if (!hasHarmfulEffect(clone) && !GenjutsuEvents.isUnderGenjutsu(clone)) {
            return;
        }
        long now = clone.level().getGameTime();
        if (clone.getPersistentData().getLong(KAI_UNTIL_TAG) > now) {
            return;
        }
        if (!canSpend(clone, KAI_COST)) {
            return;
        }
        for (MobEffectInstance effect : new ArrayList<>(clone.getActiveEffects())) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                clone.removeEffect(effect.getEffect());
            }
        }
        GenjutsuEvents.clear(clone);
        clone.useCloneChakra(KAI_COST);
        clone.getPersistentData().putLong(KAI_UNTIL_TAG, now + KAI_COOLDOWN);
    }

    private static boolean hasHarmfulEffect(ShadowCloneEntity clone) {
        for (MobEffectInstance effect : clone.getActiveEffects()) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------
    // 3. Chakra transfer: a copy pours its own surplus chakra back into its caster.
    // ---------------------------------------------------------------------------------------------
    private static void chakraTransfer(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (owner.distanceToSqr(clone) > TRANSFER_RADIUS * TRANSFER_RADIUS) {
            return;
        }
        float room = data.getMaxChakra() - data.getChakra();
        if (room <= 0.0f) {
            return;
        }
        boolean ownerLow = data.getChakra() < data.getMaxChakra() * TRANSFER_OWNER_LOW_SHARE;
        if (!ownerLow) {
            return;
        }
        boolean legacyEye = RinneganAbility.isActive(data)
                && ownerKnows(data, RinneganAbility.ID);
        boolean knowsTransfer = ownerKnows(data, ChakraTransferAbility.ID);
        float cloneMax = Math.max(1.0f, clone.getMaxCloneChakra());
        boolean cloneHasSurplus = clone.getCloneChakra() >= cloneMax * TRANSFER_CLONE_SURPLUS_SHARE;
        if (!legacyEye && !(knowsTransfer && cloneHasSurplus)) {
            return;
        }
        if (!CloneCooldowns.ready(clone, "chakra_transfer")
                || !CloneCooldowns.squadReady(clone, owner, "chakra_transfer")) {
            return;
        }
        float moved = Math.min(TRANSFER_AMOUNT, room);
        if (moved <= 0.0f || !canSpend(clone, moved)) {
            return;
        }
        clone.useCloneChakra(moved);
        data.addChakra(moved);
        CloneCooldowns.set(clone, "chakra_transfer", CHAKRA_TRANSFER_CD);
        CloneCooldowns.setSquad(clone, owner, "chakra_transfer", CHAKRA_TRANSFER_SQUAD_CD);
        WorkerTrace.event(clone, "CHAKRA_TRANSFER",
                "amount=" + String.format(Locale.ROOT, "%.1f", moved)
                        + " owner=" + String.format(Locale.ROOT, "%.1f", data.getChakra())
                        + "/" + String.format(Locale.ROOT, "%.1f", data.getMaxChakra()));
    }

    /**
     * A Tenseigan copy bends gravity around itself: enemies inside arm's reach are flung away, and
     * when the near field is clear the ones farther out are dragged toward the copy. Paid from the
     * copy's own chakra once every three seconds; the caster, allies and other copies are ignored.
     */
    private static void gravityPulse(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!ownerKnows(data, TenseiganAbility.ID)) {
            return;
        }
        if (!canSpend(clone, GRAVITY_PULSE_COST)) {
            return;
        }
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(GRAVITY_PULSE_RADIUS),
                target -> target != clone && target != owner && target.isAlive()
                        && !target.isSpectator()
                        && !(target instanceof Player player
                        && (player.isCreative() || player.isSpectator()))
                        && !(target instanceof ShadowCloneEntity other
                        && other.isOwnedBy(owner))
                        && !Friends.isOwnSide(owner, target));
        if (nearby.isEmpty()) {
            return;
        }
        boolean repel = nearby.stream()
                .anyMatch(target -> target.distanceToSqr(clone) <= GRAVITY_NEAR_RADIUS * GRAVITY_NEAR_RADIUS);
        float strength = repel
                ? Mastery.scaled(data, TenseiganAbility.ID, GRAVITY_REPEL_MIN, GRAVITY_REPEL_MAX)
                : Mastery.scaled(data, TenseiganAbility.ID, GRAVITY_PULL_MIN, GRAVITY_PULL_MAX);
        clone.useCloneChakra(GRAVITY_PULSE_COST);
        for (LivingEntity target : nearby) {
            double dx = target.getX() - clone.getX();
            double dz = target.getZ() - clone.getZ();
            if (!repel) {
                dx = -dx;
                dz = -dz;
            }
            double length = Math.sqrt(dx * dx + dz * dz);
            if (length < 1.0e-4d) {
                double angle = clone.getRandom().nextDouble() * Math.PI * 2.0d;
                dx = Math.cos(angle);
                dz = Math.sin(angle);
            } else {
                dx /= length;
                dz /= length;
            }
            target.push(dx * strength, repel ? 0.25d : 0.05d, dz * strength);
            target.hurtMarked = true;
        }
        double y = clone.getY() + clone.getBbHeight() * 0.5d;
        level.sendParticles(ParticleTypes.END_ROD, clone.getX(), y, clone.getZ(),
                12, 0.5d, 0.5d, 0.5d, 0.02d);
        level.sendParticles(ParticleTypes.CLOUD, clone.getX(), y, clone.getZ(),
                8, 0.6d, 0.3d, 0.6d, repel ? 0.04d : 0.01d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 0.45f, repel ? 1.5f : 0.8f);
        WorkerTrace.event(clone, "GRAVITY_PULSE",
                "mode=" + (repel ? "repel" : "attract")
                        + " targets=" + nearby.size()
                        + " cost=" + String.format(Locale.ROOT, "%.1f", GRAVITY_PULSE_COST));
    }

    /**
     * A copy under the divided cloak shares a sip of its own surplus with the neediest nearby
     * copy, or back to the caster when the line of copies is full. Costs the giver two chakra to
     * pass two on, and never dips into its self-arts reserve.
     */
    private static void dividedShare(ShadowCloneEntity clone, Player owner, INinjaData ownerData) {
        if (!ownerKnows(ownerData, DividedCloakAbility.ID)) {
            return;
        }
        if (!(clone.level() instanceof ServerLevel level) || !canSpend(clone, CLOAK_SHARE_COST)) {
            return;
        }
        ShadowCloneEntity needy = null;
        double bestRatio = 0.85d;
        for (ShadowCloneEntity other : level.getEntitiesOfClass(ShadowCloneEntity.class,
                clone.getBoundingBox().inflate(CLOAK_SHARE_RADIUS),
                other -> other != clone && other.isAlive() && !other.isMeditating()
                        && other.isOwnedBy(owner) && other.getMaxCloneChakra() > 1.0f)) {
            double ratio = other.getCloneChakra() / other.getMaxCloneChakra();
            if (ratio < bestRatio) {
                bestRatio = ratio;
                needy = other;
            }
        }
        if (needy != null) {
            float room = needy.getMaxCloneChakra() - needy.getCloneChakra();
            if (room <= 0.1f || !clone.useCloneChakra(CLOAK_SHARE_COST)) {
                return;
            }
            float given = needy.addCloneChakra(Math.min(CLOAK_SHARE_AMOUNT, room));
            drawShareThread(level, clone, needy);
            WorkerTrace.event(clone, "CLOAK_SHARE",
                    "target=clone given=" + String.format(Locale.ROOT, "%.1f", given)
                            + " cost=" + CLOAK_SHARE_COST);
            return;
        }
        if (owner.level() == clone.level()
                && clone.distanceToSqr(owner) <= CLOAK_SHARE_RADIUS * CLOAK_SHARE_RADIUS) {
            float room = ownerData.getMaxChakra() - ownerData.getChakra();
            if (room <= 0.1f || !clone.useCloneChakra(CLOAK_SHARE_COST)) {
                return;
            }
            float moved = Math.min(CLOAK_SHARE_AMOUNT, room);
            ownerData.addChakra(moved);
            drawShareThread(level, clone, owner);
            WorkerTrace.event(clone, "CLOAK_SHARE",
                    "target=owner given=" + String.format(Locale.ROOT, "%.1f", moved)
                            + " cost=" + CLOAK_SHARE_COST);
        }
    }

    private static void drawShareThread(ServerLevel level, ShadowCloneEntity clone, LivingEntity target) {
        var from = clone.position().add(0.0d, clone.getBbHeight() * 0.6d, 0.0d);
        var to = target.position().add(0.0d, target.getBbHeight() * 0.6d, 0.0d);
        var span = to.subtract(from);
        for (int i = 1; i <= 4; i++) {
            var at = from.add(span.scale(i / 5.0d));
            level.sendParticles(ParticleTypes.SOUL, at.x, at.y, at.z,
                    2, 0.05d, 0.05d, 0.05d, 0.0d);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Yin-Yang: a Six Paths caster's copy mends the caster's wounds and shores up its own body.
    // ---------------------------------------------------------------------------------------------
    private static void yinYang(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!ownerKnows(data, SixPathsModeAbility.ID)) {
            return;
        }
        boolean impure = clone instanceof ImpurePlayerEntity;
        if (impure && !CloneCooldowns.ready(clone, "self_yin_yang")) {
            return;
        }
        boolean changed = false;
        if (owner.getHealth() < owner.getMaxHealth()
                && owner.distanceToSqr(clone) <= YINYANG_RADIUS * YINYANG_RADIUS
                && canSpend(clone, YINYANG_OWNER_COST)) {
            float missing = owner.getMaxHealth() - owner.getHealth();
            float heal = Math.min(owner.getMaxHealth() * YINYANG_HEAL_SHARE + YINYANG_HEAL_FLAT, missing);
            if (heal > 0.0f) {
                owner.heal(heal);
                clone.useCloneChakra(YINYANG_OWNER_COST);
                changed = true;
            }
        }
        if (clone.getAbsorptionAmount() < YINYANG_ABSORPTION_CAP && canSpend(clone, YINYANG_SELF_COST)) {
            float target = Math.min(YINYANG_ABSORPTION_CAP, clone.getAbsorptionAmount() + YINYANG_SELF_COST);
            clone.setAbsorptionAmount(target);
            clone.useCloneChakra(YINYANG_SELF_COST);
            changed = true;
        }
        if (changed && impure) {
            CloneCooldowns.set(clone, "self_yin_yang", 60);
        }
    }

    /**
     * A Six Paths copy near its caster strips the ailments the caster's Yin-Yang would peel away.
     * Runs at most once per twenty seconds per copy and once per ten seconds for the whole squad;
     * the fifteen chakra comes from the copy's own pool and is only paid when something is removed.
     */
    private static void sixPathsCleanse(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!ownerKnows(data, SixPathsModeAbility.ID)) {
            return;
        }
        if (!owner.isAlive() || owner.isSpectator() || owner.isCreative()
                || owner.level() != clone.level()
                || clone.distanceToSqr(owner) > SIX_PATHS_CLEANSE_RADIUS * SIX_PATHS_CLEANSE_RADIUS) {
            return;
        }
        boolean afflicted = owner.hasEffect(MobEffects.POISON) || owner.hasEffect(MobEffects.WITHER)
                || owner.hasEffect(MobEffects.BLINDNESS) || owner.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                || owner.hasEffect(MobEffects.WEAKNESS);
        if (!afflicted) {
            return;
        }
        long now = clone.level().getGameTime();
        CompoundTag tag = clone.getPersistentData();
        if (tag.getLong(SIX_PATHS_CLEANSE_UNTIL_TAG) > now
                || !CloneCooldowns.squadReady(clone, owner, "six_paths_cleanse")
                || !canSpend(clone, SIX_PATHS_CLEANSE_COST)) {
            return;
        }
        if (!clone.useCloneChakra(SIX_PATHS_CLEANSE_COST)) {
            return;
        }
        boolean removed = false;
        removed |= owner.removeEffect(MobEffects.POISON);
        removed |= owner.removeEffect(MobEffects.WITHER);
        removed |= owner.removeEffect(MobEffects.BLINDNESS);
        removed |= owner.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        removed |= owner.removeEffect(MobEffects.WEAKNESS);
        if (!removed) {
            clone.addCloneChakra(SIX_PATHS_CLEANSE_COST);
            return;
        }
        tag.putLong(SIX_PATHS_CLEANSE_UNTIL_TAG, now + SIX_PATHS_CLEANSE_CD);
        CloneCooldowns.setSquad(clone, owner, "six_paths_cleanse", SIX_PATHS_CLEANSE_SQUAD_CD);
        if (clone.level() instanceof ServerLevel level) {
            double y = owner.getY() + owner.getBbHeight() * 0.6d;
            level.sendParticles(ParticleTypes.END_ROD, owner.getX(), y, owner.getZ(),
                    12, 0.35d, 0.45d, 0.35d, 0.02d);
            level.sendParticles(ParticleTypes.ENCHANT, owner.getX(), y, owner.getZ(),
                    8, 0.3d, 0.4d, 0.3d, 0.03d);
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.35f, 1.6f);
        }
        WorkerTrace.event(clone, "SIX_PATHS_CLEANSE",
                "owner=" + owner.getName().getString() + " cost=" + SIX_PATHS_CLEANSE_COST);
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Katsuyu: a sage's copy lends the slug's mending to the caster and every ally nearby.
    // ---------------------------------------------------------------------------------------------
    private static void katsuyu(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!ownerKnows(data, SageModeAbility.ID)) {
            return;
        }
        boolean impure = clone instanceof ImpurePlayerEntity;
        if (impure && !CloneCooldowns.ready(clone, "self_katsuyu")) {
            return;
        }
        if (!canSpend(clone, KATSUYU_COST)) {
            return;
        }
        boolean healed = false;
        // The caster is mended only when the copy is actually beside them: the ally scan below is
        // already bounded by the radius, but the owner is not part of it and would otherwise be
        // healed across the map, or across dimensions, every beat.
        if (owner.level() == clone.level()
                && clone.distanceToSqr(owner) <= KATSUYU_RADIUS * KATSUYU_RADIUS
                && healAlly(owner)) {
            healed = true;
        }
        AABB area = clone.getBoundingBox().inflate(KATSUYU_RADIUS);
        List<LivingEntity> nearby = clone.level().getEntitiesOfClass(LivingEntity.class, area);
        for (LivingEntity entity : nearby) {
            if (entity == owner || entity == clone) {
                continue;
            }
            if (entity instanceof Player player && Friends.areFriends(owner, player)) {
                healed |= healAlly(player);
            } else if (entity instanceof ShadowCloneEntity other && other.isOwnedBy(owner)) {
                healed |= healAlly(other);
            }
        }
        if (healed) {
            clone.useCloneChakra(KATSUYU_COST);
            if (impure) {
                CloneCooldowns.set(clone, "self_katsuyu", 80);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 6. Medic: a free copy tops the caster up a little, gated by the "mechanic:clone_medic" node.
    // ---------------------------------------------------------------------------------------------
    private static void medic(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (clone.getTarget() != null) {
            return;
        }
        if (owner.isSpectator() || owner.isCreative()) {
            return;
        }
        if (!owner.isAlive() || owner.isDeadOrDying()) {
            return;
        }
        if (owner.level() != clone.level()) {
            return;
        }
        if (clone.distanceToSqr(owner) > MEDIC_RADIUS * MEDIC_RADIUS) {
            return;
        }
        if (owner.getHealth() >= owner.getMaxHealth()) {
            return;
        }
        if (!SkillTree.hasUnlock(data.getSkillData().getUnlocked(), MEDIC_UNLOCK)) {
            return;
        }
        boolean impure = clone instanceof ImpurePlayerEntity;
        if (impure && !CloneCooldowns.ready(clone, "self_medic")) {
            return;
        }
        float missing = owner.getMaxHealth() - owner.getHealth();
        float heal = Math.min(Math.max(MEDIC_HEAL_MIN, owner.getMaxHealth() * MEDIC_HEAL_SHARE), missing);
        if (heal > 0.0f) {
            owner.heal(heal);
            if (impure) {
                CloneCooldowns.set(clone, "self_medic", 80);
            }
        }
    }

    /**
     * Emergency first aid for a caster in trouble: while the caster is at or below
     * {@link #EMERGENCY_HEALTH_SHARE} of their maximum health, each nearby copy spends a little of
     * its own pool to knit back {@link #EMERGENCY_HEAL_SHARE} of the caster's maximum health. Skipped
     * while Six Paths or Sage Mode is already healing through Yin-Yang / Katsuyu.
     */
    private static void emergencyHeal(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (owner.isSpectator() || owner.isCreative()) {
            return;
        }
        if (!owner.isAlive() || owner.isDeadOrDying()) {
            return;
        }
        if (owner.level() != clone.level()) {
            return;
        }
        if (owner.getHealth() > owner.getMaxHealth() * EMERGENCY_HEALTH_SHARE) {
            return;
        }
        if (clone.distanceToSqr(owner) > EMERGENCY_RADIUS * EMERGENCY_RADIUS) {
            return;
        }
        if (SixPathsEsotericEvents.isSixPathsActive(owner)
                || ToggleState.isActive(data, SixPathsModeAbility.ID) || data.isSageMode()) {
            return;
        }
        if (clone.getCloneChakra() < EMERGENCY_COST) {
            return;
        }
        boolean impure = clone instanceof ImpurePlayerEntity;
        if (impure && !CloneCooldowns.ready(clone, "self_emergency")) {
            return;
        }
        float missing = owner.getMaxHealth() - owner.getHealth();
        float heal = Math.min(Math.max(EMERGENCY_HEAL_MIN, owner.getMaxHealth() * EMERGENCY_HEAL_SHARE),
                missing);
        if (heal <= 0.0f) {
            return;
        }
        owner.heal(heal);
        clone.useCloneChakra(EMERGENCY_COST);
        if (impure) {
            CloneCooldowns.set(clone, "self_emergency", 80);
        }
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    owner.getX(), owner.getY() + owner.getBbHeight() * 0.6d, owner.getZ(),
                    6, 0.3d, 0.3d, 0.3d, 0.01d);
        }
        WorkerTrace.event(clone, "EMERGENCY_HEAL",
                "owner=" + String.format(Locale.ROOT, "%.1f", heal)
                        + " cost=" + String.format(Locale.ROOT, "%.1f", EMERGENCY_COST));
    }

    /** Mends one ally: restores health and burns off poison or wither, if it has either. */
    private static boolean healAlly(LivingEntity ally) {
        boolean changed = false;
        if (ally.getHealth() < ally.getMaxHealth()) {
            float missing = ally.getMaxHealth() - ally.getHealth();
            float heal = Math.min(ally.getMaxHealth() * KATSUYU_HEAL_SHARE + KATSUYU_HEAL_FLAT, missing);
            if (heal > 0.0f) {
                ally.heal(heal);
                changed = true;
            }
        }
        if (ally.removeEffect(MobEffects.POISON)) {
            changed = true;
        }
        if (ally.removeEffect(MobEffects.WITHER)) {
            changed = true;
        }
        return changed;
    }
}
