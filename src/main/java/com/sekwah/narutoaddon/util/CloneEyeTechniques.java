package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.jutsus.ArmorCollapseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.BlackRodThrowAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.FleshRuptureAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GoldenWheelAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GravityPressAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GravityWellAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaLaunchAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OrbShotAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChakraOrbEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Active eye and mode techniques used by fighting shadow copies: the Tenseigan arts, the Dharma
 * actions and the Six Paths orb throw. Every price is paid from the copy's own chakra through
 * {@link CloneCooldowns}, and every action carries both a per-copy and a squad cooldown.
 */
public final class CloneEyeTechniques {

    // ---- Tenseigan ----
    private static final float FLESH_COST = 25.0f;
    private static final int FLESH_CD = 240;
    private static final int FLESH_SQUAD_CD = 120;
    private static final double FLESH_RANGE = 15.0d;
    private static final float FLESH_EXPLOSION_FLAT = 12.0f;
    private static final float FLESH_EXPLOSION_SHARE = 0.04f;

    private static final float WELL_COST = 30.0f;
    private static final int WELL_CD = 300;
    private static final int WELL_SQUAD_CD = 160;
    private static final double WELL_RANGE = 24.0d;

    private static final float ORB_SHOT_COST = 20.0f;
    private static final int ORB_SHOT_CD = 120;
    private static final int ORB_SHOT_SQUAD_CD = 60;
    private static final double ORB_SHOT_RANGE = 32.0d;

    private static final float PRESS_COST = 25.0f;
    private static final int PRESS_CD = 160;
    private static final int PRESS_SQUAD_CD = 80;
    private static final float PRESS_BASE_RANGE = 8.0f;
    private static final float PRESS_BASE_DAMAGE = 14.0f;
    private static final float PRESS_BASE_SHARE = 0.025f;
    private static final float PRESS_MAX_SHARE = 0.04f;
    private static final int PRESS_BASE_SLOWDOWN = 300;

    private static final float GOLDEN_COST = 25.0f;
    private static final int GOLDEN_CD = 300;
    private static final int GOLDEN_SQUAD_CD = 120;
    private static final int GOLDEN_DURATION = 6;
    private static final float GOLDEN_BASE_RANGE = 24.0f;
    private static final float GOLDEN_BASE_RADIUS = 1.5f;
    private static final float GOLDEN_BASE_DAMAGE = 6.0f;
    private static final float GOLDEN_BASE_SHARE = 0.0025f;
    private static final float GOLDEN_MAX_SHARE = 0.004f;
    private static final int GOLDEN_BLOCKS_PER_TICK = 1;
    private static final String TAG_GOLDEN_UNTIL = "narutoaddon:clone_golden_until";
    private static final String TAG_GOLDEN_TARGET = "narutoaddon:clone_golden_target";

    // ---- Dharma ----
    private static final float ARMOR_COST = 25.0f;
    private static final int ARMOR_CD = 300;
    private static final int ARMOR_SQUAD_CD = 120;
    private static final double ARMOR_RANGE = 4.5d;
    private static final float ARMOR_BASE_DAMAGE = 18.0f;
    private static final float ARMOR_BASE_SHARE = 0.04f;
    private static final float ARMOR_MAX_SHARE = 0.06f;

    private static final float ROD_COST = 20.0f;
    private static final int ROD_CD = 400;
    private static final int ROD_SQUAD_CD = 160;
    private static final double ROD_RANGE = 16.0d;
    private static final double ROD_MIN_RANGE = 3.0d;
    private static final float ROD_BASE_DAMAGE = 8.0f;
    private static final int ROD_BASE_PIN = 140;
    private static final float ROD_CONTROL_HP_CAP = 250.0f;

    // ---- Six Paths ----
    private static final float LAUNCH_COST = 20.0f;
    private static final int LAUNCH_CD = 200;
    private static final int LAUNCH_SQUAD_CD = 80;
    private static final double LAUNCH_RANGE = 28.0d;
    private static final double LAUNCH_MIN_RANGE = 4.0d;
    private static final double LAUNCH_CLONE_DAMAGE_FACTOR = 0.7d;

    // Each copy carries its own Truth-Seeking Orb reserve, never the caster's halo. It starts empty
    // and regrows one orb every fifteen seconds while the Tenseigan or Six Paths mode is up, up to
    // six. The reserve is server-only persistent data and is deliberately not rendered as a halo.
    private static final int MAX_ORBS = 6;
    private static final int ORB_REGEN_TICKS = 20 * 15;
    private static final String TAG_ORBS = "narutoaddon:clone_orbs";
    private static final String TAG_NEXT_ORB = "narutoaddon:clone_next_orb";

    private CloneEyeTechniques() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    /** @return the copy's own orb reserve, clamped to the six it may hold. */
    public static int orbs(ShadowCloneEntity clone) {
        if (clone == null) {
            return 0;
        }
        return Math.max(0, Math.min(MAX_ORBS, clone.getPersistentData().getInt(TAG_ORBS)));
    }

    /** Spends one orb from the copy's own reserve. @return whether it had one to spend. */
    public static boolean spendOrb(ShadowCloneEntity clone) {
        int left = orbs(clone);
        if (left <= 0) {
            return false;
        }
        clone.getPersistentData().putInt(TAG_ORBS, left - 1);
        return true;
    }

    /**
     * Regrows the copy's own orb reserve: one orb every fifteen seconds while the Tenseigan or the
     * Six Paths mode is active on its caster, up to six. A full reserve or a closed eye/mode drops
     * the pending timer so an idle copy does not bank a free orb.
     */
    public static void tickOrbs(ShadowCloneEntity clone, Player owner, INinjaData data, long now) {
        if (clone == null || clone.level().isClientSide) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        int count = orbs(clone);
        boolean supplied = TenseiganAbility.isActive(data) || SixPathsModeAbility.isActive(owner);
        if (!supplied || count >= MAX_ORBS) {
            if (tag.contains(TAG_NEXT_ORB)) {
                tag.remove(TAG_NEXT_ORB);
            }
            return;
        }
        long next = tag.getLong(TAG_NEXT_ORB);
        if (next <= 0L) {
            tag.putLong(TAG_NEXT_ORB, now + ORB_REGEN_TICKS);
            return;
        }
        if (now >= next) {
            tag.putInt(TAG_ORBS, count + 1);
            tag.putLong(TAG_NEXT_ORB, now + ORB_REGEN_TICKS);
        }
    }

    /** @return whether a golden-wheel beam is still running, so other actions wait. */
    public static boolean isChanneling(ShadowCloneEntity clone, long now) {
        return clone.getPersistentData().getLong(TAG_GOLDEN_UNTIL) > now;
    }

    /**
     * Continues an already opened golden-wheel slash. Runs every tick from {@link CloneAdaptiveArts}
     * so the beam keeps cutting for its short duration even when the target changes.
     */
    public static void tickOngoing(ShadowCloneEntity clone, Player owner, INinjaData data,
                                   ServerLevel level, long now) {
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(TAG_GOLDEN_UNTIL)) {
            return;
        }
        long until = tag.getLong(TAG_GOLDEN_UNTIL);
        if (now >= until || !TenseiganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, GoldenWheelAbility.ID)) {
            tag.remove(TAG_GOLDEN_UNTIL);
            tag.remove(TAG_GOLDEN_TARGET);
            return;
        }
        LivingEntity target = CloneAdaptiveArts.entityByTag(level, tag, TAG_GOLDEN_TARGET);
        Vec3 start = clone.getEyePosition();
        Vec3 dir = clone.getLookAngle();
        if (target != null && target.isAlive() && CloneExtendedArts.isEnemy(clone, owner, target)) {
            Vec3 toTarget = target.getBoundingBox().getCenter().subtract(start);
            if (toTarget.lengthSqr() > 1.0E-4d) {
                dir = toTarget.normalize();
            }
            clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        }
        double range = Mastery.scaledBonus(data, GoldenWheelAbility.ID, GOLDEN_BASE_RANGE);
        double lineRadius = Mastery.scaledBonus(data, GoldenWheelAbility.ID, GOLDEN_BASE_RADIUS);
        Vec3 end = start.add(dir.scale(range));
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, clone));
        if (hit.getType() == HitResult.Type.BLOCK) {
            end = hit.getLocation();
        }
        double dist = start.distanceTo(end);
        if (dist < 0.01d) {
            return;
        }
        Vec3 cutDir = end.subtract(start).normalize();
        float damage = Mastery.scaledBonus(data, GoldenWheelAbility.ID, GOLDEN_BASE_DAMAGE);
        float share = Mastery.scaled(data, GoldenWheelAbility.ID, GOLDEN_BASE_SHARE, GOLDEN_MAX_SHARE);
        AABB box = new AABB(start, end).inflate(lineRadius);
        Set<LivingEntity> toHurt = new HashSet<>();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> CloneExtendedArts.isEnemy(clone, owner, e))) {
            Vec3 center = entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
            double proj = Math.max(0.0d, Math.min(dist, center.subtract(start).dot(cutDir)));
            Vec3 closest = start.add(cutDir.scale(proj));
            if (center.distanceTo(closest) <= lineRadius) {
                toHurt.add(entity);
            }
        }
        for (LivingEntity entity : toHurt) {
            float amount = ScalingDamage.percentOrFlat(entity,
                    ChakraScaling.scaleFlat(data, damage), share);
            KillCredit.creditHelper(clone, entity);
            entity.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.GOLDEN_WHEEL,
                    clone, owner), amount);
        }
        int removed = 0;
        Set<BlockPos> seen = new HashSet<>();
        double step = 0.5d;
        for (double t = 0.0d; t <= dist && removed < GOLDEN_BLOCKS_PER_TICK; t += step) {
            Vec3 p = start.add(cutDir.scale(t));
            BlockPos pos = new BlockPos((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
            if (!seen.add(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || state.is(Blocks.BEDROCK)) {
                continue;
            }
            float destroySpeed = state.getDestroySpeed(level, pos);
            if (destroySpeed < 0.0f || destroySpeed > 3.0f) {
                continue;
            }
            level.removeBlock(pos, false);
            removed++;
        }
        for (double t = 0.0d; t <= dist; t += 1.5d) {
            Vec3 p = start.add(cutDir.scale(t));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z,
                    1, 0.02d, 0.02d, 0.02d, 0.0d);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z,
                    1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
        if (now + 1 >= until) {
            tag.remove(TAG_GOLDEN_UNTIL);
            tag.remove(TAG_GOLDEN_TARGET);
        }
    }

    /**
     * Tries the active eye/mode arts against the current target. Returns true when one was started,
     * so the caller stops looking for another action this tick.
     */
    public static boolean tryActives(ShadowCloneEntity clone, Player owner, INinjaData data,
                                     ServerLevel level, LivingEntity target, long now) {
        if (target == null || !target.isAlive() || !CloneExtendedArts.isEnemy(clone, owner, target)) {
            return false;
        }
        if (tryGudodamaLaunch(clone, owner, data, level, target, now)) {
            return true;
        }
        if (tryFleshRupture(clone, owner, data, level, target, now)) {
            return true;
        }
        if (tryGravityPress(clone, owner, data, level, target, now)) {
            return true;
        }
        if (tryOrbShot(clone, owner, data, level, target, now)) {
            return true;
        }
        if (tryGravityWell(clone, owner, data, level, target, now)) {
            return true;
        }
        if (tryGoldenWheel(clone, owner, data, level, target, now)) {
            return true;
        }
        if (tryArmorCollapse(clone, owner, data, level, target, now)) {
            return true;
        }
        return tryBlackRodThrow(clone, owner, data, level, target, now);
    }

    // ---------------------------------------------------------------------------------------------
    // Tenseigan arts
    // ---------------------------------------------------------------------------------------------

    private static boolean tryFleshRupture(ShadowCloneEntity clone, Player owner, INinjaData data,
                                           ServerLevel level, LivingEntity target, long now) {
        if (!TenseiganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, FleshRuptureAbility.ID)) {
            return false;
        }
        if (clone.distanceToSqr(target) > FLESH_RANGE * FLESH_RANGE
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "flesh_rupture")
                || !CloneCooldowns.squadReady(clone, owner, "flesh_rupture")) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, FLESH_COST)) {
            return false;
        }
        CloneCooldowns.set(clone, "flesh_rupture", FLESH_CD);
        CloneCooldowns.setSquad(clone, owner, "flesh_rupture", FLESH_SQUAD_CD);
        boolean execute = target.getHealth() < target.getMaxHealth() * FleshRuptureAbility.EXECUTE_THRESHOLD;
        if (execute) {
            KillCredit.creditHelper(clone, target);
            Vec3 center = target.getBoundingBox().getCenter();
            float blast = Mastery.scaled(data, FleshRuptureAbility.ID, 8.0f, 12.0f);
            target.kill();
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                    target.getBoundingBox().inflate(blast),
                    e -> CloneExtendedArts.isEnemy(clone, owner, e))) {
                if (other.distanceToSqr(center) > blast * blast) {
                    continue;
                }
                float amount = ScalingDamage.percentOrFlat(other,
                        ChakraScaling.scaleFlat(data, FLESH_EXPLOSION_FLAT), FLESH_EXPLOSION_SHARE);
                KillCredit.creditHelper(clone, other);
                other.hurt(clone.damageSources().indirectMagic(clone, owner), amount);
            }
            level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z,
                    3, 0.5d, 0.5d, 0.5d, 0.0d);
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.2f);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=flesh_rupture mode=execute target="
                    + target.getName().getString());
        } else {
            float share = Mastery.scaled(data, FleshRuptureAbility.ID, FleshRuptureAbility.SHARE, 0.20f);
            float amount = ScalingDamage.percentOrFlat(target,
                    ChakraScaling.scaleFlat(data, FleshRuptureAbility.FLAT_FLOOR), share);
            KillCredit.creditHelper(clone, target);
            target.invulnerableTime = 0;
            target.hurt(clone.damageSources().indirectMagic(clone, owner), amount);
            Vec3 center = target.getBoundingBox().getCenter();
            Vec3 toward = clone.position().subtract(target.position());
            if (toward.lengthSqr() > 1.0E-6d && target.isAlive()) {
                target.setDeltaMovement(toward.normalize().scale(0.8d));
                target.hurtMarked = true;
            }
            level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z,
                    12, 0.3d, 0.3d, 0.3d, 0.1d);
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z,
                    8, 0.2d, 0.2d, 0.2d, 0.1d);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=flesh_rupture target="
                    + target.getName().getString() + " damage="
                    + String.format(Locale.ROOT, "%.1f", amount));
        }
        return true;
    }

    private static boolean tryGravityWell(ShadowCloneEntity clone, Player owner, INinjaData data,
                                          ServerLevel level, LivingEntity target, long now) {
        if (!TenseiganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, GravityWellAbility.ID)) {
            return false;
        }
        if (clone.distanceToSqr(target) > WELL_RANGE * WELL_RANGE
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "gravity_well")
                || !CloneCooldowns.squadReady(clone, owner, "gravity_well")) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, WELL_COST)) {
            return false;
        }
        CloneCooldowns.set(clone, "gravity_well", WELL_CD);
        CloneCooldowns.setSquad(clone, owner, "gravity_well", WELL_SQUAD_CD);
        GravityWellAbility.spawnCloneWell(level, clone, owner, data, target.getBoundingBox().getCenter());
        level.sendParticles(ParticleTypes.PORTAL, target.getX(), target.getY() + target.getBbHeight() * 0.5d,
                target.getZ(), 16, 0.5d, 0.5d, 0.5d, 0.05d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.5f, 0.6f);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=gravity_well target="
                + target.getName().getString() + " cost=" + WELL_COST);
        return true;
    }

    private static boolean tryOrbShot(ShadowCloneEntity clone, Player owner, INinjaData data,
                                      ServerLevel level, LivingEntity target, long now) {
        if (!TenseiganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, OrbShotAbility.ID)) {
            return false;
        }
        double distSqr = clone.distanceToSqr(target);
        if (distSqr > ORB_SHOT_RANGE * ORB_SHOT_RANGE || distSqr < 9.0d
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "orb_shot")
                || !CloneCooldowns.squadReady(clone, owner, "orb_shot")
                || orbs(clone) <= 0) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, ORB_SHOT_COST)) {
            return false;
        }
        spendOrb(clone);
        CloneCooldowns.set(clone, "orb_shot", ORB_SHOT_CD);
        CloneCooldowns.setSquad(clone, owner, "orb_shot", ORB_SHOT_SQUAD_CD);
        float mastery = Mastery.level(data, OrbShotAbility.ID);
        float damage = 15.0f + 20.0f * mastery;
        float blastRadius = 3.5f + 2.5f * mastery;
        float renderRadius = net.minecraft.util.Mth.lerp(mastery, 0.30f, 0.55f);
        Vec3 dir = target.getBoundingBox().getCenter().subtract(clone.getEyePosition());
        dir = dir.lengthSqr() > 1.0E-4d ? dir.normalize() : clone.getLookAngle();
        ChakraOrbEntity orb = ChakraOrbEntity.launch(clone, 1.6d, renderRadius, (byte) 1,
                damage, blastRadius, 1, false, mastery, dir);
        level.addFreshEntity(orb);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, 0.7f);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=orb_shot target="
                + target.getName().getString() + " orbs=" + orbs(clone));
        return true;
    }

    private static boolean tryGravityPress(ShadowCloneEntity clone, Player owner, INinjaData data,
                                           ServerLevel level, LivingEntity target, long now) {
        if (!TenseiganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, GravityPressAbility.ID)) {
            return false;
        }
        double range = Mastery.scaledBonus(data, GravityPressAbility.ID, PRESS_BASE_RANGE);
        if (clone.distanceToSqr(target) > range * range
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "gravity_press")
                || !CloneCooldowns.squadReady(clone, owner, "gravity_press")) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, PRESS_COST)) {
            return false;
        }
        CloneCooldowns.set(clone, "gravity_press", PRESS_CD);
        CloneCooldowns.setSquad(clone, owner, "gravity_press", PRESS_SQUAD_CD);
        float damage = Mastery.scaledBonus(data, GravityPressAbility.ID, PRESS_BASE_DAMAGE);
        float share = Mastery.scaled(data, GravityPressAbility.ID, PRESS_BASE_SHARE, PRESS_MAX_SHARE);
        int slowdown = Mastery.scaledTicks(data, GravityPressAbility.ID, PRESS_BASE_SLOWDOWN);
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(range),
                e -> CloneExtendedArts.isEnemy(clone, owner, e)
                        && e.distanceToSqr(clone) <= range * range);
        for (LivingEntity enemy : enemies) {
            float amount = ScalingDamage.percentOrFlat(enemy,
                    ChakraScaling.scaleFlat(data, damage), share);
            KillCredit.creditHelper(clone, enemy);
            enemy.hurt(clone.damageSources().indirectMagic(clone, owner), amount);
            enemy.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowdown, 4));
            enemy.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, slowdown, 0));
            enemy.setDeltaMovement(0.0d, -0.5d, 0.0d);
            enemy.hurtMarked = true;
            level.sendParticles(ParticleTypes.POOF, enemy.getX(),
                    enemy.getY() + enemy.getBbHeight() * 0.5d, enemy.getZ(),
                    8, 0.3d, 0.3d, 0.3d, 0.02d);
        }
        level.sendParticles(ParticleTypes.POOF, clone.getX(),
                clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                20, range * 0.25d, 0.5d, range * 0.25d, 0.02d);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=gravity_press targets="
                + enemies.size() + " cost=" + PRESS_COST);
        return true;
    }

    private static boolean tryGoldenWheel(ShadowCloneEntity clone, Player owner, INinjaData data,
                                          ServerLevel level, LivingEntity target, long now) {
        if (!TenseiganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, GoldenWheelAbility.ID)) {
            return false;
        }
        double range = Mastery.scaledBonus(data, GoldenWheelAbility.ID, GOLDEN_BASE_RANGE);
        if (clone.distanceToSqr(target) > range * range
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "golden_wheel")
                || !CloneCooldowns.squadReady(clone, owner, "golden_wheel")) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, GOLDEN_COST)) {
            return false;
        }
        CompoundTag tag = clone.getPersistentData();
        tag.putLong(TAG_GOLDEN_UNTIL, now + GOLDEN_DURATION);
        tag.putString(TAG_GOLDEN_TARGET, target.getStringUUID());
        CloneCooldowns.set(clone, "golden_wheel", GOLDEN_CD);
        CloneCooldowns.setSquad(clone, owner, "golden_wheel", GOLDEN_SQUAD_CD);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.PLAYERS, 0.7f, 0.8f);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=golden_wheel target="
                + target.getName().getString() + " cost=" + GOLDEN_COST);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Dharma actions
    // ---------------------------------------------------------------------------------------------

    private static boolean tryArmorCollapse(ShadowCloneEntity clone, Player owner, INinjaData data,
                                            ServerLevel level, LivingEntity target, long now) {
        if (!DharmaEyeAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, ArmorCollapseAbility.ID)) {
            return false;
        }
        if (clone.distanceToSqr(target) > ARMOR_RANGE * ARMOR_RANGE
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "armor_collapse")
                || !CloneCooldowns.squadReady(clone, owner, "armor_collapse")) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, ARMOR_COST)) {
            return false;
        }
        CloneCooldowns.set(clone, "armor_collapse", ARMOR_CD);
        CloneCooldowns.setSquad(clone, owner, "armor_collapse", ARMOR_SQUAD_CD);
        boolean stripped = false;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = target.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                target.spawnAtLocation(stack.copy());
                target.setItemSlot(slot, ItemStack.EMPTY);
                stripped = true;
            }
        }
        float damage = Mastery.scaledBonus(data, ArmorCollapseAbility.ID, ARMOR_BASE_DAMAGE);
        float share = Mastery.scaled(data, ArmorCollapseAbility.ID, ARMOR_BASE_SHARE, ARMOR_MAX_SHARE);
        float amount = ScalingDamage.percentOrFlat(target,
                ChakraScaling.scaleFlat(data, damage), share);
        KillCredit.creditHelper(clone, target);
        target.hurt(clone.damageSources().indirectMagic(clone, owner), amount);
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300, 1));
        Vec3 center = target.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z,
                16, 0.3d, 0.3d, 0.3d, 0.1d);
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, center.x, center.y, center.z,
                16, 0.3d, 0.3d, 0.3d, 0.1d);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=armor_collapse target="
                + target.getName().getString() + (stripped ? " armor=stripped" : " armor=none")
                + " damage=" + String.format(Locale.ROOT, "%.1f", amount));
        return true;
    }

    private static boolean tryBlackRodThrow(ShadowCloneEntity clone, Player owner, INinjaData data,
                                            ServerLevel level, LivingEntity target, long now) {
        if (!DharmaEyeAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, BlackRodThrowAbility.ID)) {
            return false;
        }
        if (!(target instanceof Mob) || target instanceof Player
                || target.getMaxHealth() >= ROD_CONTROL_HP_CAP
                || now < target.getPersistentData().getLong(CloneAdaptiveArts.TAG_CONTROL_IMMUNE_UNTIL)) {
            return false;
        }
        double distSqr = clone.distanceToSqr(target);
        if (distSqr < ROD_MIN_RANGE * ROD_MIN_RANGE || distSqr > ROD_RANGE * ROD_RANGE
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "black_rod_throw")
                || !CloneCooldowns.squadReady(clone, owner, "black_rod_throw")) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, ROD_COST)) {
            return false;
        }
        CloneCooldowns.set(clone, "black_rod_throw", ROD_CD);
        CloneCooldowns.setSquad(clone, owner, "black_rod_throw", ROD_SQUAD_CD);
        float damage = Mastery.scaledBonus(data, BlackRodThrowAbility.ID, ROD_BASE_DAMAGE);
        int pinTicks = Mastery.scaledTicks(data, BlackRodThrowAbility.ID, ROD_BASE_PIN);
        KillCredit.creditHelper(clone, target);
        target.hurt(clone.damageSources().indirectMagic(clone, owner),
                ChakraScaling.scaleFlat(data, damage));
        if (EnemyChakra.canReach(data)) {
            EnemyChakra.drain(target, 20.0f);
            EnemyChakra.silence(target, 100);
        }
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, pinTicks, 5));
        CompoundTag pin = target.getPersistentData();
        pin.putLong(BlackRodThrowAbility.PIN_UNTIL_KEY, now + pinTicks);
        pin.putUUID(BlackRodThrowAbility.PIN_OWNER_KEY, owner.getUUID());
        pin.putDouble(BlackRodThrowAbility.PIN_X_KEY, target.getX());
        pin.putDouble(BlackRodThrowAbility.PIN_Y_KEY, groundY(level, target));
        pin.putDouble(BlackRodThrowAbility.PIN_Z_KEY, target.getZ());
        pin.putString(BlackRodThrowAbility.PIN_DIMENSION_KEY, level.dimension().location().toString());
        pin.putLong(CloneAdaptiveArts.TAG_CONTROL_IMMUNE_UNTIL, now + pinTicks + 100L);
        target.setNoGravity(false);
        target.setDeltaMovement(0.0d, -0.4d, 0.0d);
        target.hurtMarked = true;
        Vec3 center = target.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z,
                8, 0.2d, 0.2d, 0.2d, 0.1d);
        level.sendParticles(ParticleTypes.SMOKE, center.x, center.y, center.z,
                8, 0.2d, 0.2d, 0.2d, 0.05d);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=black_rod_throw target="
                + target.getName().getString() + " pin=" + pinTicks + " cost=" + ROD_COST);
        return true;
    }

    private static double groundY(ServerLevel level, LivingEntity target) {
        Vec3 start = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
        Vec3 end = new Vec3(target.getX(), level.getMinBuildHeight() - 1.0d, target.getZ());
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, target));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().y + 0.01d : target.getY();
    }

    // ---------------------------------------------------------------------------------------------
    // Six Paths orb throw
    // ---------------------------------------------------------------------------------------------

    private static boolean tryGudodamaLaunch(ShadowCloneEntity clone, Player owner, INinjaData data,
                                             ServerLevel level, LivingEntity target, long now) {
        if (!SixPathsModeAbility.isActive(owner)
                || !AbilityUnlocks.isUnlocked(data, GudodamaLaunchAbility.ID)) {
            return false;
        }
        double distSqr = clone.distanceToSqr(target);
        if (distSqr < LAUNCH_MIN_RANGE * LAUNCH_MIN_RANGE || distSqr > LAUNCH_RANGE * LAUNCH_RANGE
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "gudodama_launch")
                || !CloneCooldowns.squadReady(clone, owner, "gudodama_launch")
                || orbs(clone) <= 0) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, LAUNCH_COST)) {
            return false;
        }
        spendOrb(clone);
        CloneCooldowns.set(clone, "gudodama_launch", LAUNCH_CD);
        CloneCooldowns.setSquad(clone, owner, "gudodama_launch", LAUNCH_SQUAD_CD);
        float mastery = Mastery.level(data, GudodamaLaunchAbility.ID);
        float damage = (float) ((50.0d + 200.0d * mastery * mastery) * LAUNCH_CLONE_DAMAGE_FACTOR);
        Vec3 dir = target.getBoundingBox().getCenter().subtract(clone.getEyePosition());
        dir = dir.lengthSqr() > 1.0E-4d ? dir.normalize() : clone.getLookAngle();
        ChakraOrbEntity orb = ChakraOrbEntity.launch(clone, 1.8d, 0.45f, (byte) 0,
                damage, 3.5f, 1, true, mastery, dir);
        level.addFreshEntity(orb);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.6f, 0.75f);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=gudodama_launch target="
                + target.getName().getString() + " orbs=" + orbs(clone)
                + " cost=" + LAUNCH_COST);
        return true;
    }
}
