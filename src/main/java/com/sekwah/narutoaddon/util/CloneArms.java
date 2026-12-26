package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/**
 * The arms the cloaks give the caster, lent to the copies.
 *
 * <p>On the caster these are a per-tick effect: the shell reaches for whatever is hunting them and
 * throws it. The copies used to wear nothing but the look of the stance and a pool of guard, so a
 * caster wrapped in a tailed cloak stood behind a clone that could not swing a tail at all. This
 * class gives a copy the same arm, on the same beat and against the same targets
 * ({@link Friends#isAggressor}), paid for out of the copy's own chakra.
 *
 * <p>Which arm a copy gets follows the cloak it is wearing: the thin cloak has one tail, the tailed
 * cloak sweeps everything that is coming for the caster, and the settled cloak strikes with two of
 * its four arms. Divided cloak has no arm of its own and is left alone.</p>
 */
public final class CloneArms {

    /** How often the cloak's arm reaches out. Matches the caster's own arm. */
    private static final int ARM_INTERVAL = 20;

    /** Chakra one swing of each arm costs the copy, before the arm lands. */
    private static final float CHAKRA_TAIL = 1.0f;
    private static final float CHAKRA_SWEEP = 2.0f;
    private static final float CHAKRA_PERFECT_ARM = 3.0f;

    /** How many of the settled cloak's four arms a copy carries. Two, as a thinner echo. */
    private static final int CLONE_PERFECT_ARMS = 2;

    private CloneArms() {
    }

    /**
     * Server side only. Runs on the copy's own tick beat and decides which arm, if any, the copy
     * wears right now.
     */
    public static void tick(ShadowCloneEntity clone) {
        if (clone.level().isClientSide || clone.isWorker() || clone.isMeditating()) {
            return;
        }
        if (clone.tickCount % ARM_INTERVAL != 0) {
            return;
        }
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        Player caster = clone.getOwner();
        if (caster == null || !caster.isAlive()) {
            return;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null) {
            return;
        }
        if (PerfectCloakAbility.isActive(caster) || ToggleState.isActive(data, PerfectCloakAbility.ID)) {
            perfectArms(level, clone, caster, data);
        } else if (TailedCloakAbility.isActive(caster) || ToggleState.isActive(data, TailedCloakAbility.ID)) {
            tailedSweep(level, clone, caster, data);
        } else if (ChakraCloakAbility.isActive(caster) || ToggleState.isActive(data, ChakraCloakAbility.ID)) {
            chakraTail(level, clone, caster, data);
        }
    }

    /** The thin cloak's single tail: one answer to the nearest body coming for the caster. */
    private static void chakraTail(ServerLevel level, ShadowCloneEntity clone, Player caster, INinjaData data) {
        float mastery = Mastery.level(data, NarutoAbilities.CHAKRA_CLOAK.get());
        double radius = 2.5d + 1.5d * mastery;
        LivingEntity target = nearestAggressor(level, clone, caster, radius);
        if (target == null || !clone.useCloneChakra(CHAKRA_TAIL)) {
            return;
        }
        KillCredit.creditHelper(clone, target);
        // Anonymous chakra, exactly like the caster's own tail: the arm is chakra shaped into a
        // blow, not a hand, so it must not re-enter the hit hooks that would multiply it again.
        target.hurt(clone.damageSources().magic(),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(data, 3.0f + 3.0f * mastery));
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                1, 0.0d, 0.0d, 0.0d, 0.0d);
    }

    /** The tailed cloak: every body hunting the caster is swept and thrown back. */
    private static void tailedSweep(ServerLevel level, ShadowCloneEntity clone, Player caster, INinjaData data) {
        float mastery = Mastery.level(data, NarutoAbilities.TAILED_CLOAK.get());
        double radius = TailedCloakAbility.sweepRadius(mastery);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(radius),
                target -> isArmTarget(clone, caster, target));
        if (targets.isEmpty() || !clone.useCloneChakra(CHAKRA_SWEEP)) {
            return;
        }
        float damage = TailedCloakAbility.sweepDamage(mastery);
        targets.sort(Comparator.comparingDouble(clone::distanceToSqr));
        boolean struck = false;
        for (int i = 0; i < targets.size(); i++) {
            LivingEntity target = targets.get(i);
            KillCredit.creditHelper(clone, target);
            target.hurt(clone.damageSources().magic(),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(data, damage));
            if (target.isAlive()) {
                if (i == 0) {
                    // The tail grabs the nearest body and drags it toward the copy, holding it still.
                    Vec3 toward = clone.position().subtract(target.position());
                    toward = new Vec3(toward.x, 0.0d, toward.z);
                    if (toward.lengthSqr() > 1.0E-4d) {
                        toward = toward.normalize().scale(0.55d);
                        target.push(toward.x, 0.05d, toward.z);
                        target.hurtMarked = true;
                    }
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                            30, 1, false, true));
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                            target.getX(), target.getY() + target.getBbHeight() * 0.5d,
                            target.getZ(), 8, 0.25d, 0.3d, 0.25d, 0.02d);
                } else {
                    target.knockback(0.4d, target.getX() - clone.getX(), target.getZ() - clone.getZ());
                }
            }
            struck = true;
        }
        if (struck) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, clone.getX(),
                    clone.getY() + 1.0d, clone.getZ(), 1, 0.0d, 0.0d, 0.0d, 0.0d);
            WorkerTrace.event(clone, "CLOAK_TAIL_GRAB", "targets=" + targets.size());
        }
    }

    /** The settled cloak: two of its four arms strike the nearest bodies hunting the caster. */
    private static void perfectArms(ServerLevel level, ShadowCloneEntity clone, Player caster, INinjaData data) {
        float mastery = Mastery.level(data, NarutoAbilities.PERFECT_CLOAK.get());
        double radius = PerfectCloakAbility.armRadius(mastery);
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(radius),
                target -> isArmTarget(clone, caster, target));
        if (near.isEmpty() || !clone.useCloneChakra(CHAKRA_PERFECT_ARM)) {
            return;
        }
        near.sort(Comparator.comparingDouble(clone::distanceToSqr));
        int strikes = Math.min(CLONE_PERFECT_ARMS, near.size());
        for (int i = 0; i < strikes; i++) {
            LivingEntity target = near.get(i);
            KillCredit.creditHelper(clone, target);
            target.hurt(clone.damageSources().magic(),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(data,
                            PerfectCloakAbility.armDamage(target, mastery)));
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.sendParticles(ParticleTypes.SOUL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    10, 0.3d, 0.4d, 0.3d, 0.02d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 0.9f);
        }
        if (strikes > 0) {
            LivingEntity heldTarget = near.get(0);
            if (heldTarget.isAlive()) {
                Vec3 toward = clone.position().subtract(heldTarget.position());
                toward = new Vec3(toward.x, 0.0d, toward.z);
                if (toward.lengthSqr() > 1.0E-4d) {
                    toward = toward.normalize().scale(0.25d);
                    heldTarget.push(toward.x, 0.05d, toward.z);
                    heldTarget.hurtMarked = true;
                }
                heldTarget.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                        20, 2, false, true));
                level.sendParticles(ParticleTypes.END_ROD,
                        heldTarget.getX(), heldTarget.getY() + heldTarget.getBbHeight() * 0.6d,
                        heldTarget.getZ(), 6, 0.2d, 0.25d, 0.2d, 0.02d);
            }
        }
    }

    /** The closest body that is actually coming for the caster, or null when the field is quiet. */
    private static LivingEntity nearestAggressor(ServerLevel level, ShadowCloneEntity clone, Player caster,
                                                 double radius) {
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(radius),
                target -> isArmTarget(clone, caster, target));
        if (near.isEmpty()) {
            return null;
        }
        near.sort(Comparator.comparingDouble(clone::distanceToSqr));
        return near.get(0);
    }

    /**
     * What the copy's arm may answer: whoever is hunting the caster, and whoever the copy itself is
     * fighting. A bystander, a friend, another copy on the caster's side or the caster themselves is
     * never a target.
     */
    private static boolean isArmTarget(ShadowCloneEntity clone, Player caster, LivingEntity target) {
        if (target == clone || target == caster || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (Friends.isOwnSide(caster, target)) {
            return false;
        }
        return target == clone.getTarget() || Friends.isAggressor(caster, target);
    }
}
