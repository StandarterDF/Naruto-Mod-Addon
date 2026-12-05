package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.events.SixPathsEsotericEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.skills.SkillTree;
import java.util.ArrayList;
import java.util.List;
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
 * the usual effect sync. Workers and meditating copies do not fight, so they never reach this class.</p>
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

    // Chakra transfer, gated by the caster's Rinnegan.
    private static final float TRANSFER_AMOUNT = 8.0f;
    private static final double TRANSFER_RADIUS = 12.0d;
    private static final int TRANSFER_INTERVAL = 20;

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

    /**
     * Runs one beat of the copy's self-arts. Called from {@link ShadowCloneEntity#tick()} on the
     * server, once every {@link #INTERVAL} ticks, only for a fighting copy.
     */
    public static void tick(ShadowCloneEntity clone) {
        if (clone.level().isClientSide() || clone.isWorker() || clone.isMeditating()) {
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        int tick = clone.tickCount;

        bodyAdaptation(clone);
        kai(clone);
        if (owner != null && data != null) {
            if (tick % TRANSFER_INTERVAL == 0) {
                chakraTransfer(clone, owner, data);
            }
            if (SixPathsEsotericEvents.isSixPathsActive(owner)) {
                yinYang(clone, owner);
            }
            if (tick % KATSUYU_INTERVAL == 0 && data.isSageMode()) {
                katsuyu(clone, owner);
            }
            if (tick % MEDIC_INTERVAL == 0) {
                medic(clone, owner, data);
            }
        }
    }

    /** @return whether the copy can pay this price without dropping below its reserve. */
    private static boolean canSpend(ShadowCloneEntity clone, float cost) {
        float reserve = clone.getMaxCloneChakra() * CHAKRA_RESERVE_SHARE;
        return clone.getCloneChakra() - cost >= reserve;
    }

    // ---------------------------------------------------------------------------------------------
    // 1. Body adaptation: the copy rewrites its body to fit wherever it is standing.
    // ---------------------------------------------------------------------------------------------
    private static void bodyAdaptation(ShadowCloneEntity clone) {
        if (clone.isInWater()) {
            // Only breathe water once its own air is nearly gone: the copy spends its supply first,
            // and a WATER_BREATHING stance then stops it drowning instead of refreshing it forever.
            boolean lowAir = clone.getAirSupply() <= clone.getMaxAirSupply() * 0.2;
            if (lowAir && canSpend(clone, WATER_COST)) {
                clone.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING,
                        EFFECT_DURATION, 0, false, false, true));
                clone.useCloneChakra(WATER_COST);
            }
        }
        if (clone.isInLava() || clone.isOnFire()) {
            if (canSpend(clone, LAVA_COST)) {
                clone.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,
                        EFFECT_DURATION, 0, false, false, true));
                clone.clearFire();
                clone.useCloneChakra(LAVA_COST);
            }
        }
        if (clone.isInPowderSnow) {
            if (canSpend(clone, POWDER_COST)) {
                clone.setTicksFrozen(0);
                clone.useCloneChakra(POWDER_COST);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Kai: break an illusion or a harmful effect off the copy.
    // ---------------------------------------------------------------------------------------------
    private static void kai(ShadowCloneEntity clone) {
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
    // 3. Chakra transfer: a Rinnegan caster's copy pours its own chakra back into the caster.
    // ---------------------------------------------------------------------------------------------
    private static void chakraTransfer(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!RinneganAbility.isActive(data)) {
            return;
        }
        if (owner.distanceToSqr(clone) > TRANSFER_RADIUS * TRANSFER_RADIUS) {
            return;
        }
        if (data.getChakra() >= data.getMaxChakra()) {
            return;
        }
        if (!canSpend(clone, TRANSFER_AMOUNT)) {
            return;
        }
        clone.useCloneChakra(TRANSFER_AMOUNT);
        data.addChakra(TRANSFER_AMOUNT);
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Yin-Yang: a Six Paths caster's copy mends the caster's wounds and shores up its own body.
    // ---------------------------------------------------------------------------------------------
    private static void yinYang(ShadowCloneEntity clone, Player owner) {
        if (owner.getHealth() < owner.getMaxHealth()
                && owner.distanceToSqr(clone) <= YINYANG_RADIUS * YINYANG_RADIUS
                && canSpend(clone, YINYANG_OWNER_COST)) {
            float missing = owner.getMaxHealth() - owner.getHealth();
            float heal = Math.min(owner.getMaxHealth() * YINYANG_HEAL_SHARE + YINYANG_HEAL_FLAT, missing);
            if (heal > 0.0f) {
                owner.heal(heal);
                clone.useCloneChakra(YINYANG_OWNER_COST);
            }
        }
        if (clone.getAbsorptionAmount() < YINYANG_ABSORPTION_CAP && canSpend(clone, YINYANG_SELF_COST)) {
            float target = Math.min(YINYANG_ABSORPTION_CAP, clone.getAbsorptionAmount() + YINYANG_SELF_COST);
            clone.setAbsorptionAmount(target);
            clone.useCloneChakra(YINYANG_SELF_COST);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Katsuyu: a sage's copy lends the slug's mending to the caster and every ally nearby.
    // ---------------------------------------------------------------------------------------------
    private static void katsuyu(ShadowCloneEntity clone, Player owner) {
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
        float missing = owner.getMaxHealth() - owner.getHealth();
        float heal = Math.min(Math.max(MEDIC_HEAL_MIN, owner.getMaxHealth() * MEDIC_HEAL_SHARE), missing);
        if (heal > 0.0f) {
            owner.heal(heal);
        }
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
