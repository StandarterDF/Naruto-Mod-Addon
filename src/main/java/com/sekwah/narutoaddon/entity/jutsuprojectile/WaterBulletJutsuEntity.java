package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.entity.projectile.AbstractNonGlowingHurtingProjectile;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import com.sekwah.narutoaddon.util.ElementalStates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class WaterBulletJutsuEntity extends AbstractNonGlowingHurtingProjectile {

    public int lifeSpan = 30;

    /** Direct-hit and splash damage before the caster's mastery is applied. */
    private static final float DIRECT_DAMAGE_MIN = 3.0f;
    private static final float DIRECT_DAMAGE_MAX = 12.0f;
    private static final float SPLASH_DAMAGE_MIN = 2.0f;
    private static final float SPLASH_DAMAGE_MAX = 8.0f;

    private static final String MASTERY_TAG = "Mastery";

    /** Mastery supplied by the ability when the projectile is created, from zero to one. */
    private float mastery;

    /**
     * This is roughly the max speed a projectile can have before going sideways or weird, if you go crazily faster it fixes again but that's too fast
     */
    private final double multiplier = 0.52D;

    public WaterBulletJutsuEntity(EntityType<WaterBulletJutsuEntity> entityConstructor, Level level) {
        super(entityConstructor, level);
    }

    public WaterBulletJutsuEntity(EntityType<? extends AbstractNonGlowingHurtingProjectile> entityType, double posX, double posY, double posZ, double velX, double velY, double velZ, Level p_36824_) {
        super(entityType, p_36824_);
        this.moveTo(posX, posY, posZ, this.getYRot(), this.getXRot());
        this.reapplyPosition();
        double d0 = Math.sqrt(velX * velX + velY * velY + velZ * velZ);
        if (d0 != 0.0D) {
            this.xPower = velX / d0 * multiplier;
            this.yPower = velY / d0 * multiplier;
            this.zPower = velZ / d0 * multiplier;
        }

    }

    public WaterBulletJutsuEntity(LivingEntity player, double xVel, double yVel, double zVel) {
        this(NarutoEntities.WATER_BULLET_JUTSU.get(), player.getX(), player.getEyeY() - 0.15f, player.getZ(),  xVel, yVel, zVel, player.level());
        this.setOwner(player);
        this.setRot(player.getYRot(), player.getXRot());
    }

    /** Sets the mastery the ability calculated when the projectile was created. */
    public void setMastery(float mastery) {
        this.mastery = Mth.clamp(mastery, 0.0f, 1.0f);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.mastery = tag.contains(MASTERY_TAG) ? tag.getFloat(MASTERY_TAG) : 0.0f;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat(MASTERY_TAG, this.mastery);
    }

    @Override
    public void tick() {
        super.tick();

        if (lifeSpan-- <= 0) {

            if(this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.SPLASH,
                        this.getX(),
                        this.getY(),
                        this.getZ(),
                        100,
                        3, 3, 3, 1);
            }
            this.playSound(com.sekwah.narutomod.sounds.NarutoSounds.WATER_BULLET_SPLASH.get(), 3f, 1.0f);
            this.discard();
        }
        if (this.isInWater()) {
            Vec3 vec3 = this.getDeltaMovement();
            // To counteract the slowdown by water in super code
            this.setDeltaMovement(vec3.add(this.xPower, this.yPower, this.zPower).scale(1f));
        }
    }

    protected void onHitEntity(EntityHitResult p_37216_) {
        super.onHitEntity(p_37216_);
        if (!this.level().isClientSide) {
            Entity entity = p_37216_.getEntity();
            Entity entity1 = this.getOwner();
            float factor = entity1 instanceof LivingEntity livingOwner && entity instanceof LivingEntity livingTarget
                    ? ElementalPower.damageFactor(livingOwner, livingTarget, Nature.WATER) : 1.0f;
            float damage = Mth.lerp(this.mastery, DIRECT_DAMAGE_MIN, DIRECT_DAMAGE_MAX) * factor;
            entity.hurt(NarutoDamageTypes.getDamageSource(this.level(), NarutoDamageTypes.WATER_BULLET, this, entity1),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(
                            entity1 instanceof net.minecraft.world.entity.player.Player p ? p : null, damage));
            if (entity instanceof LivingEntity living) {
                ElementalPower.applyStateEffects(living, Nature.WATER);
            }
            if (entity1 instanceof LivingEntity) {
                this.doEnchantDamageEffects((LivingEntity)entity1, entity);
            }

        }
    }

    @Override
    protected void onHit(HitResult hitResult) {
        super.onHit(hitResult);

        if(this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.SPLASH,
                    this.getX(),
                    this.getY(),
                    this.getZ(),
                    100,
                    this.getBbWidth(), this.getBbWidth(), this.getBbHeight(), 1);

            serverLevel.sendParticles(ParticleTypes.SPLASH,
                    this.getX(),
                    this.getY(),
                    this.getZ(),
                    100,
                    3, 3, 3, 1);
        }

        if (!this.level().isClientSide) {

            int splashRadius = 8;
            this.level().getEntities(this, this.getBoundingBox().inflate(splashRadius, splashRadius, splashRadius)).forEach(entity -> {
                if(entity instanceof LivingEntity) {
                    double distance = this.position().distanceToSqr(entity.position());
                    // Remember increasing the division reduces the falloff (I keep accidentally moving it the wrong way)
                    if(entity != this.getOwner()) {
                        Entity owner = this.getOwner();
                        float factor = owner instanceof LivingEntity livingOwner
                                && entity instanceof LivingEntity livingTarget
                                ? ElementalPower.damageFactor(livingOwner, livingTarget, Nature.WATER) : 1.0f;
                        float damage = (Mth.lerp(this.mastery, SPLASH_DAMAGE_MIN, SPLASH_DAMAGE_MAX)
                                - (float) (distance / 4f)) * factor;
                        if(damage > 0) {
                            entity.hurt(NarutoDamageTypes.getDamageSource(this.level(), NarutoDamageTypes.WATER_BULLET, this, owner),
                                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(
                                            owner instanceof net.minecraft.world.entity.player.Player p ? p : null, damage));
                            if (owner instanceof LivingEntity) {
                                this.doEnchantDamageEffects((LivingEntity)owner, entity);
                            }
                        }
                    }
                    if (entity instanceof LivingEntity living
                            && this.level() instanceof ServerLevel serverLevel) {
                        ElementalStates.refreshWet(living,
                                ElementalStates.wetTicksAt(serverLevel, living.blockPosition()));
                        ElementalPower.applyStateEffects(living, Nature.WATER);
                    }
                    entity.clearFire();
                }
            });

            boolean flag = net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(this.level(), this.getOwner());

            if(flag) {
                int extinguish = 4;
                for (int x = (int) this.getX() - extinguish; x < (int) this.getX() + extinguish - 1; x++) {
                    for (int y = (int) this.getY() - extinguish + 1; y < (int) this.getY() + extinguish; y++) {
                        for (int z = (int) this.getZ() - extinguish + 1; z < (int) this.getZ() + extinguish; z++) {
                            BlockPos blockPos = new BlockPos(x, y, z);
                            if (this.level().getBlockState(blockPos).getBlock() == Blocks.FIRE) {
                                this.level().setBlockAndUpdate(blockPos, Blocks.AIR.defaultBlockState());
                            }
                        }
                    }
                }
            }

            this.playSound(com.sekwah.narutomod.sounds.NarutoSounds.WATER_BULLET_SPLASH.get(), 3f, 1.0f);

            this.discard();
        }

    }

    @Override
    public boolean hurt(DamageSource p_36910_, float p_36911_) {
        return false;
    }

    @Override
    protected ParticleOptions getTrailParticle() {
        return ParticleTypes.SPLASH;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket p_150128_) {
        super.recreateFromPacket(p_150128_);
        // To counteract weird tracking delay
        if(this.getOwner() != null) {
            this.setYRot(this.getOwner().getYRot() - 180);
            this.yRotO = this.getYRot();
        }
        double d0 = p_150128_.getXa();
        double d1 = p_150128_.getYa();
        double d2 = p_150128_.getZa();
        double d3 = Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
        if (d3 != 0.0D) {
            this.xPower = d0 / d3 * multiplier;
            this.yPower = d1 / d3 * multiplier;
            this.zPower = d2 / d3 * multiplier;
        }
    }
}
