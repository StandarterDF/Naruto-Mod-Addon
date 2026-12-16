package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * A two-by-two-by-two black cube that falls from the sky and crushes everything it lands on.
 */
public class DharmaCubeEntity extends Entity {

    private static final String DAMAGE_TAG = "Damage";
    private static final String SHARE_TAG = "Share";
    private static final float DEFAULT_DAMAGE = 18.0f;

    @Nullable
    private UUID owner;

    private float damage = DEFAULT_DAMAGE;
    /** Fraction of the target's max health this cube takes; zero keeps the old flat hit. */
    private float share;

    public DharmaCubeEntity(EntityType<? extends DharmaCubeEntity> entityType, Level level) {
        super(entityType, level);
    }

    public DharmaCubeEntity(Player caster, Level level, double x, double y, double z, float damage) {
        this(caster, level, x, y, z, damage, 0.0f);
    }

    public DharmaCubeEntity(Player caster, Level level, double x, double y, double z, float damage,
                            float share) {
        this(NarutoEntities.DHARMA_CUBE.get(), level);
        this.owner = caster.getUUID();
        this.damage = damage;
        this.share = share;
        this.setPos(x, y, z);
        this.setDeltaMovement(0.0d, -0.6d, 0.0d);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) {
            this.owner = tag.getUUID("Owner");
        }
        this.damage = tag.contains(DAMAGE_TAG) ? tag.getFloat(DAMAGE_TAG) : DEFAULT_DAMAGE;
        this.share = tag.contains(SHARE_TAG) ? tag.getFloat(SHARE_TAG) : 0.0f;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.owner != null) {
            tag.putUUID("Owner", this.owner);
        }
        tag.putFloat(DAMAGE_TAG, this.damage);
        tag.putFloat(SHARE_TAG, this.share);
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(0.0d, -0.6d, 0.0d);
        this.move(net.minecraft.world.entity.MoverType.SELF, this.getDeltaMovement());

        if (this.level().isClientSide) {
            return;
        }
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }

        boolean hit = this.onGround() || this.verticalCollision || this.horizontalCollision;
        if (!hit) {
            AABB box = this.getBoundingBox().inflate(0.1d);
            List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, box);
            for (LivingEntity e : nearby) {
                if (this.owner != null && e.getUUID().equals(this.owner)) {
                    continue;
                }
                hit = true;
                break;
            }
        }
        if (hit) {
            this.impact(level);
        }
    }

    /** The player behind the cube, or null after they log out. Used by the Kagutsuchi coating. */
    @Nullable
    public Player caster() {
        return this.owner == null ? null : this.level().getPlayerByUUID(this.owner);
    }

    private void impact(ServerLevel level) {
        Player caster = this.owner == null ? null : level.getPlayerByUUID(this.owner);
        DamageSource source = caster != null
                ? caster.damageSources().playerAttack(caster)
                : level.damageSources().magic();
        AABB area = this.getBoundingBox().inflate(3.0d);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (this.owner != null && target.getUUID().equals(this.owner)) {
                continue;
            }
            // Allies of the caster are not crushed by the cube, same rule as the other Dharma hits.
            if (caster != null && com.sekwah.narutoaddon.friends.Friends.isOwnSide(caster, target)) {
                continue;
            }
            target.hurt(source, ScalingDamage.percentOrFlat(target,
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(caster, this.damage), this.share));
        }
        level.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 1.0d, this.getZ(),
                30, 1.5d, 1.5d, 1.5d, 0.1d);
        this.discard();
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}