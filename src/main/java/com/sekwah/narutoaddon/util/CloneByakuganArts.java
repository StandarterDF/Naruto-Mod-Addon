package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.AirPalmAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The Byakugan's ranged half for a shadow copy.
 *
 * <p>A copy with the eye open does not have to wait until its hand reaches the enemy: once every
 * three seconds, for six of its own chakra, it drives a narrow Air Palm down the line toward its
 * target. Everything hostile standing in that corridor - up to three bodies - is struck and shoved
 * along the palm, so a copy can break a rank instead of trading with the first mob in line. Reach,
 * damage and shove grow with the caster's practice of the Byakugan.</p>
 */
public final class CloneByakuganArts {

    private static final String READY_TAG = "narutoaddon:clone_air_palm_ready";
    private static final int COOLDOWN = 60;
    private static final float CHAKRA_COST = 6.0f;
    private static final double MIN_RANGE = 3.5d;
    private static final float RANGE_BASE = 8.0f;
    private static final float RANGE_MAX = 12.0f;
    private static final float DAMAGE_BASE = 3.0f;
    private static final float DAMAGE_MAX = 5.0f;
    private static final double PUSH_BASE = 0.8d;
    private static final double PUSH_MAX = 1.2d;
    private static final double CORRIDOR_WIDTH = 1.2d;
    private static final int MAX_TARGETS = 3;

    private CloneByakuganArts() {
    }

    /**
     * Looses one Air Palm at the target's line. Server side only.
     *
     * @return whether the palm was paid for and loosed
     */
    public static boolean tryAirPalm(ShadowCloneEntity clone, LivingEntity target) {
        if (clone == null || target == null || clone.level().isClientSide
                || !(clone.level() instanceof ServerLevel level)) {
            return false;
        }
        if (clone.isMeditating() || !clone.isAlive() || !target.isAlive()) {
            return false;
        }
        if (clone.distanceToSqr(target) < MIN_RANGE * MIN_RANGE
                || !clone.hasLineOfSight(target)) {
            return false;
        }
        Player caster = clone.getOwner();
        if (caster == null) {
            return false;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null || !ByakuganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, AirPalmAbility.ID)) {
            return false;
        }
        double range = Mastery.scaled(data, NarutoAbilities.BYAKUGAN.get(), RANGE_BASE, RANGE_MAX);
        if (clone.distanceToSqr(target) > range * range) {
            return false;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = level.getGameTime();
        if (tag.getLong(READY_TAG) > now) {
            return false;
        }
        Vec3 eye = clone.getEyePosition();
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 line = center.subtract(eye);
        if (line.lengthSqr() < 1.0E-4d) {
            return false;
        }
        Vec3 direction = line.normalize();
        List<LivingEntity> candidates = new ArrayList<>(level.getEntitiesOfClass(
                LivingEntity.class, clone.getBoundingBox().inflate(range),
                entity -> entity != clone && entity != caster && entity.isAlive()
                        && !entity.isSpectator()
                        && !(entity instanceof Player player
                        && (player.isCreative() || player.isSpectator()))
                        && !(entity instanceof ShadowCloneEntity other
                        && other.isOwnedBy(caster))
                        && !Friends.isOwnSide(caster, entity)));
        candidates.sort(Comparator.comparingDouble(clone::distanceToSqr));
        List<LivingEntity> struck = new ArrayList<>();
        for (LivingEntity entity : candidates) {
            if (struck.size() >= MAX_TARGETS) {
                break;
            }
            Vec3 to = entity.getBoundingBox().getCenter().subtract(eye);
            double along = to.dot(direction);
            if (along < 0.5d || along > range) {
                continue;
            }
            double perpendicularSqr = to.lengthSqr() - along * along;
            if (perpendicularSqr > CORRIDOR_WIDTH * CORRIDOR_WIDTH) {
                continue;
            }
            struck.add(entity);
        }
        if (struck.isEmpty()) {
            return false;
        }
        if (!CloneSelfArts.canSpend(clone, CHAKRA_COST)) {
            return false;
        }
        if (!clone.useCloneChakra(CHAKRA_COST)) {
            return false;
        }
        tag.putLong(READY_TAG, now + COOLDOWN);
        float mastery = Mastery.level(data, NarutoAbilities.BYAKUGAN.get());
        float damage = ChakraScaling.scaleFlat(data,
                DAMAGE_BASE + (DAMAGE_MAX - DAMAGE_BASE) * mastery);
        double push = PUSH_BASE + (PUSH_MAX - PUSH_BASE) * mastery;
        for (LivingEntity entity : struck) {
            KillCredit.creditHelper(clone, entity);
            boolean hit = entity.hurt(clone.damageSources().magic(), damage);
            if (hit && entity.isAlive()) {
                entity.push(direction.x * push, 0.15d, direction.z * push);
                entity.hurtMarked = true;
            }
        }
        for (double d = 1.0d; d <= range; d += 1.0d) {
            Vec3 at = eye.add(direction.scale(d));
            level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z,
                    2, 0.2d, 0.2d, 0.2d, 0.01d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z,
                    1, 0.2d, 0.2d, 0.2d, 0.0d);
        }
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5f, 1.3f);
        WorkerTrace.event(clone, "BYAKUGAN_AIR_PALM",
                "targets=" + struck.size()
                        + " cost=" + String.format(Locale.ROOT, "%.1f", CHAKRA_COST));
        return true;
    }
}
