package com.sekwah.narutoaddon.entity.projectile;

import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Shibuki's blast shell: a charge that flies out of the scroll and keeps bursting on its way.
 *
 * <p>It leaves the blade at six blocks a second and travels in a straight line for ten seconds,
 * or until a wall stops it. Every half second it detonates in a small radius, so a body that stays
 * near the shell is hit over and over while a body that steps aside is left alone. Each burst is
 * flat damage plus one percent of the victim's maximum health, bounded by the shared percentage
 * ceiling ({@link ScalingDamage#PERCENT_CAP}).</p>
 *
 * <p>The shell passes through bodies rather than stopping on them: it is an area denial tool, not a
 * projectile that is spent on the first mob it grazes. It has no item model - the fire charge it
 * used to wear read as a fireball - so it is followed by a thin smoke trail and announces itself
 * with the bursts. It is immune to being hit or picked up.</p>
 */
public class ShibukiBulletEntity extends Projectile {

    /** Six blocks a second: fast enough to chase, slow enough to read and sidestep. */
    public static final double SPEED_PER_TICK = 6.0d / 20.0d;

    /** How long the shell keeps flying before it goes off for the last time: ten seconds. */
    public static final int LIFETIME = 20 * 10;

    /** Ticks between bursts: twice a second. */
    public static final int BURST_INTERVAL = 10;

    /** Radius of one burst. */
    public static final double BURST_RADIUS = 2.0d;

    /** Flat part of one burst; the percentage part is added on top. */
    public static final float BURST_DAMAGE = 15.0f;

    /** Share of the victim's maximum health one burst adds. */
    public static final float BURST_HEALTH_SHARE = 0.01f;

    /** Direction of travel, kept on the server so the shell cannot be slowed or turned. */
    private Vec3 direction = Vec3.ZERO;

    public ShibukiBulletEntity(EntityType<? extends ShibukiBulletEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public ShibukiBulletEntity(ServerLevel level, Player caster) {
        this(NarutoEntities.SHIBUKI_BULLET.get(), level);
        this.setOwner(caster);
        Vec3 look = caster.getViewVector(1.0f).normalize();
        this.direction = look;
        this.setPos(caster.getEyePosition().add(look.scale(0.5d)));
        this.setDeltaMovement(look.scale(SPEED_PER_TICK));
        this.setYRot(caster.getYRot());
        this.setXRot(caster.getXRot());
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        if (this.direction.lengthSqr() < 1.0e-6d) {
            this.discard();
            return;
        }
        if (this.tickCount >= LIFETIME) {
            this.burst();
            this.discard();
            return;
        }

        Vec3 from = this.position();
        Vec3 step = this.direction.scale(SPEED_PER_TICK);
        Vec3 to = from.add(step);
        BlockHitResult wall = this.level().clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() != HitResult.Type.MISS) {
            // A wall ends the flight: the shell goes off against it instead of passing through.
            this.setPos(wall.getLocation().x, wall.getLocation().y, wall.getLocation().z);
            this.burst();
            this.discard();
            return;
        }
        this.setPos(to.x, to.y, to.z);
        this.setDeltaMovement(step);
        // The shell has no item model, so a thin smoke trail keeps it readable between bursts.
        if (this.level() instanceof ServerLevel trailLevel && this.tickCount % 2 == 0) {
            trailLevel.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY(), this.getZ(),
                    1, 0.06d, 0.06d, 0.06d, 0.005d);
        }
        if (this.tickCount % BURST_INTERVAL == 0) {
            this.burst();
        }
    }

    /** One small detonation around the shell: every enemy in reach, flat damage plus one percent. */
    private void burst() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        Player caster = this.getOwner() instanceof Player player ? player : null;
        DamageSource source = caster != null
                ? caster.damageSources().playerAttack(caster)
                : level.damageSources().magic();
        AABB reach = new AABB(this.getX() - BURST_RADIUS, this.getY() - BURST_RADIUS,
                this.getZ() - BURST_RADIUS, this.getX() + BURST_RADIUS,
                this.getY() + BURST_RADIUS, this.getZ() + BURST_RADIUS);
        List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, reach,
                entity -> canHit(caster, entity));
        for (LivingEntity victim : victims) {
            if (victim.position().add(0.0d, victim.getBbHeight() * 0.5d, 0.0d)
                    .distanceToSqr(this.position()) > BURST_RADIUS * BURST_RADIUS) {
                continue;
            }
            // The shell bursts on a fixed cadence; vanilla's own hurt cooldown would otherwise eat
            // every second burst and halve the damage the art is written to deal.
            victim.invulnerableTime = 0;
            victim.hurt(source, ScalingDamage.percentPlusFlat(victim, BURST_DAMAGE,
                    BURST_HEALTH_SHARE));
        }

        level.sendParticles(ParticleTypes.EXPLOSION, this.getX(), this.getY() + 0.2d, this.getZ(),
                2, 0.25d, 0.2d, 0.25d, 0.0d);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.2d, this.getZ(),
                8, 0.35d, 0.25d, 0.35d, 0.01d);
        level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 0.45f, 1.4f);
    }

    /** Anything alive except the caster, their allies, friends and untouchable bodies. */
    private static boolean canHit(@Nullable Player caster, LivingEntity target) {
        if (!target.isAlive() || target.isRemoved() || target.isSpectator()) {
            return false;
        }
        if (caster == null) {
            return true;
        }
        if (target == caster) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !target.isAlliedTo(caster) && !Friends.areFriends(caster, target);
    }

    /** The shell keeps no model of its own: the smoke trail and bursts are its picture. */
    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("direction", this.newDoubleList(this.direction.x, this.direction.y, this.direction.z));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("direction", 9)) {
            ListTag list = tag.getList("direction", 6);
            if (list.size() == 3) {
                this.direction = new Vec3(list.getDouble(0), list.getDouble(1), list.getDouble(2));
            }
        }
        if (this.direction.lengthSqr() < 1.0e-6d) {
            this.direction = this.getDeltaMovement().normalize();
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0d * 128.0d;
    }
}
