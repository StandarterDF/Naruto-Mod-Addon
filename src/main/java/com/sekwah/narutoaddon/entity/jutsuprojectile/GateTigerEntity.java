package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.entity.projectile.AbstractNonGlowingHurtingProjectile;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.KillCredit;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The Daytime Tiger in flight: a compressed-air projectile that flies straight along the caster's
 * look until it meets the first body or solid block and bursts there.
 *
 * <p>The entity carries the damage the ability already scaled (flat hit and share of max health)
 * and the blast radius. The primary body takes the full hit; every other body in the blast takes
 * half. The projectile breaks no blocks.</p>
 */
public class GateTigerEntity extends AbstractNonGlowingHurtingProjectile {

    /** Flight speed in blocks per tick. */
    private static final double SPEED = 1.6d;
    /** How far the tiger can fly before bursting in mid-air. */
    private static final double RANGE = 36.0d;

    private static final double KNOCKBACK = 2.8d;
    private static final double LIFT = 0.45d;
    private static final float SPLASH_FRACTION = 0.5f;

    private float flatDamage = 0.0f;
    private float share = 0.0f;
    private float blastRadius = 4.5f;
    private int life = 24;

    public GateTigerEntity(EntityType<GateTigerEntity> type, Level level) {
        super(type, level);
    }

    /** Builds a tiger leaving the caster's eyes along their look. */
    public static GateTigerEntity launch(Player caster, float flatDamage, float share, float blastRadius) {
        GateTigerEntity tiger = new GateTigerEntity(NarutoEntities.GATE_TIGER.get(), caster.level());
        Vec3 look = caster.getLookAngle().normalize();
        Vec3 spawn = caster.getEyePosition().subtract(0.0d, 0.15d, 0.0d).add(look.scale(0.8d));
        tiger.moveTo(spawn.x, spawn.y, spawn.z, caster.getYRot(), caster.getXRot());
        tiger.setOwner(caster);
        tiger.setDeltaMovement(look.scale(SPEED));
        tiger.flatDamage = flatDamage;
        tiger.share = share;
        tiger.blastRadius = blastRadius;
        tiger.life = (int) Math.ceil(RANGE / SPEED);
        return tiger;
    }

    @Override
    public float getInertia() {
        return 1.0f;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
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
    protected ParticleOptions getTrailParticle() {
        return ParticleTypes.CLOUD;
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target)) {
            return false;
        }
        Entity owner = this.getOwner();
        if (owner == null) {
            return true;
        }
        if (target == owner) {
            return false;
        }
        if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(owner, target);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
            return;
        }
        if (--this.life <= 0) {
            explode(level, null);
            return;
        }
        level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY(), this.getZ(),
                2, 0.18d, 0.18d, 0.18d, 0.02d);
        if (this.tickCount % 2 == 0) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, this.getX(), this.getY(), this.getZ(),
                    1, 0.1d, 0.1d, 0.1d, 0.0d);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult hitResult) {
        super.onHitEntity(hitResult);
        if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
            return;
        }
        Entity target = hitResult.getEntity();
        if (!(target instanceof LivingEntity living)) {
            return;
        }
        if (!canStrike(living)) {
            return;
        }
        Player caster = caster();
        KillCredit.credit(caster, living);
        living.invulnerableTime = 0;
        living.hurt(damageSource(level, caster),
                ScalingDamage.percentOrFlat(living, this.flatDamage, this.share));
        shove(living, this.getX(), this.getZ());
        explode(level, living);
    }

    @Override
    protected void onHit(HitResult hitResult) {
        super.onHit(hitResult);
        if (hitResult.getType() == HitResult.Type.BLOCK && this.level() instanceof ServerLevel level) {
            explode(level, null);
        }
    }

    /** Bursts at the current position, hurting the primary target already struck and its neighbours. */
    private void explode(ServerLevel level, @Nullable LivingEntity primary) {
        if (this.isRemoved()) {
            return;
        }
        double x = this.getX();
        double y = this.getY();
        double z = this.getZ();
        Player caster = caster();

        float splashFlat = this.flatDamage * SPLASH_FRACTION;
        float splashShare = this.share * SPLASH_FRACTION;
        double reach = this.blastRadius;
        AABB box = new AABB(x - reach, y - reach, z - reach, x + reach, y + reach, z + reach);
        List<LivingEntity> caught = level.getEntitiesOfClass(LivingEntity.class, box,
                this::canStrike);
        for (LivingEntity target : caught) {
            if (target == primary) {
                continue;
            }
            if (target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d)
                    .distanceToSqr(x, y, z) > reach * reach) {
                continue;
            }
            KillCredit.credit(caster, target);
            target.invulnerableTime = 0;
            target.hurt(damageSource(level, caster),
                    ScalingDamage.percentOrFlat(target, splashFlat, splashShare));
            shove(target, x, z);
        }

        for (int point = 0; point < 36; point++) {
            double angle = Math.PI * 2.0d * point / 36.0d;
            level.sendParticles(ParticleTypes.CLOUD,
                    x + Math.cos(angle) * reach, y, z + Math.sin(angle) * reach,
                    1, 0.1d, 0.1d, 0.1d, 0.02d);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.sendParticles(ParticleTypes.CLOUD, x, y, z, 40, reach * 0.5d, reach * 0.4d, reach * 0.5d, 0.08d);
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.0f, 0.9f);
        this.discard();
    }

    @Nullable
    private Player caster() {
        return this.getOwner() instanceof Player player ? player : null;
    }

    private boolean canStrike(LivingEntity target) {
        Entity owner = this.getOwner();
        if (target == owner || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return owner == null || !Friends.isOwnSide(owner, target);
    }

    private static DamageSource damageSource(ServerLevel level, @Nullable Player caster) {
        if (caster != null) {
            return caster.damageSources().playerAttack(caster);
        }
        return level.damageSources().magic();
    }

    private static void shove(LivingEntity target, double fromX, double fromZ) {
        double dx = target.getX() - fromX;
        double dz = target.getZ() - fromZ;
        if (dx * dx + dz * dz < 0.0001d) {
            Vec3 look = target.getLookAngle();
            dx = look.x;
            dz = look.z;
        }
        target.knockback(KNOCKBACK, dx, dz);
        Vec3 momentum = target.getDeltaMovement();
        target.setDeltaMovement(momentum.x, Math.max(momentum.y, LIFT), momentum.z);
        target.hurtMarked = true;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        Entity owner = this.getOwner();
        int id = owner == null ? 0 : owner.getId();
        Vec3 velocity = this.getDeltaMovement();
        return new ClientboundAddEntityPacket(this.getId(), this.getUUID(), this.getX(), this.getY(),
                this.getZ(), this.getXRot(), this.getYRot(), this.getType(), id, velocity, 0.0d);
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        this.xPower = 0.0d;
        this.yPower = 0.0d;
        this.zPower = 0.0d;
        this.setDeltaMovement(packet.getXa(), packet.getYa(), packet.getZa());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("flatDamage", this.flatDamage);
        tag.putFloat("share", this.share);
        tag.putFloat("blastRadius", this.blastRadius);
        tag.putInt("life", this.life);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("flatDamage")) {
            this.flatDamage = tag.getFloat("flatDamage");
        }
        if (tag.contains("share")) {
            this.share = tag.getFloat("share");
        }
        if (tag.contains("blastRadius")) {
            this.blastRadius = tag.getFloat("blastRadius");
        }
        if (tag.contains("life")) {
            this.life = tag.getInt("life");
        }
        this.xPower = 0.0d;
        this.yPower = 0.0d;
        this.zPower = 0.0d;
    }
}
