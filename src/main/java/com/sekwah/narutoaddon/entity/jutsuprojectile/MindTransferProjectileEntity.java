package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.entity.projectile.AbstractNonGlowingHurtingProjectile;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The thrown mind of the Yamanaka transfer: a straight, dodging-speed pulse of chakra that carries
 * nothing but the intent to enter a body.
 *
 * <p>It never deals damage. A valid living body turns it into a possession; anything else - a wall,
 * an ally, a body already worn - costs the caster the shot, see
 * {@link MindTransferManager#miss(Player)}. The entity exists only between the hand and the target,
 * so it is deliberately short-lived and barely visible.</p>
 */
public class MindTransferProjectileEntity extends AbstractNonGlowingHurtingProjectile {

    /** Blocks of travel before the mind gives up and snaps back. */
    private static final double RANGE = 24.0d;

    /** Flight speed in blocks per tick: fast enough to be a threat, slow enough to sidestep. */
    public static final double SPEED = 0.85d;

    private int life = (int) Math.ceil(RANGE / SPEED);

    public MindTransferProjectileEntity(EntityType<? extends MindTransferProjectileEntity> type, Level level) {
        super(type, level);
    }

    /** Sends the pulse out of the caster's eyes along their look, at a constant speed. */
    public static MindTransferProjectileEntity launch(Player caster, double speed) {
        MindTransferProjectileEntity projectile =
                new MindTransferProjectileEntity(NarutoEntities.MIND_TRANSFER_PROJECTILE.get(), caster.level());
        Vec3 spawn = caster.getEyePosition().subtract(0.0d, 0.2d, 0.0d);
        projectile.moveTo(spawn.x, spawn.y, spawn.z, caster.getYRot(), caster.getXRot());
        projectile.setOwner(caster);
        projectile.setRot(caster.getYRot(), caster.getXRot());
        projectile.setDeltaMovement(caster.getLookAngle().scale(speed));
        return projectile;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.isRemoved() || !(this.level() instanceof ServerLevel level)) {
            return;
        }
        // A thin trace of violet and pale light, never a beam: the pulse is meant to be easy to miss.
        level.sendParticles(ParticleTypes.PORTAL, this.getX(), this.getY(), this.getZ(),
                1, 0.03d, 0.03d, 0.03d, 0.01d);
        if (this.tickCount % 3 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, this.getX(), this.getY(), this.getZ(),
                    1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
        if (--this.life <= 0) {
            if (this.getOwner() instanceof Player caster) {
                MindTransferManager.miss(caster);
            }
            this.discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity) && entity instanceof LivingEntity;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (this.level() instanceof ServerLevel && this.getOwner() instanceof Player caster
                && result.getEntity() instanceof LivingEntity target) {
            MindTransferManager.hit(caster, target);
        }
        this.discard();
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (result.getType() == HitResult.Type.BLOCK) {
            if (this.level() instanceof ServerLevel && this.getOwner() instanceof Player caster) {
                MindTransferManager.miss(caster);
            }
            this.discard();
        }
    }

    @Override
    protected ParticleOptions getTrailParticle() {
        return ParticleTypes.PORTAL;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    protected float getInertia() {
        return 1.0f;
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }
}
