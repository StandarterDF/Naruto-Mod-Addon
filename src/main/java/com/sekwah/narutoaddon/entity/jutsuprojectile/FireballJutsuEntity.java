package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import com.sekwah.narutoaddon.util.FireIgnition;
import com.sekwah.narutoaddon.util.FireLight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;

public class FireballJutsuEntity extends AbstractHurtingProjectile {

    public int time;
    // Total ticks before the fireball self-destructs; water or rain decrements it faster.
    public int lifeSpan = 70;
    // Unused: never read anywhere in the codebase.
    public float explosionPower = 2;

    public static final float INITIAL_SCALE = 0.1f;
    public static final float GROW_SCALE = 1 - INITIAL_SCALE;
    public static final float GROW_TIME = 2 * 20;
    public static final float ENTITY_SIZE = 1.5f;

    /** Base burn duration and damage before the caster's mastery is applied. */
    private static final float BURN_SECONDS_MIN = 4.0f;
    private static final float BURN_SECONDS_MAX = 12.0f;
    private static final float DAMAGE_MIN = 8.0f;
    private static final float DAMAGE_MAX = 60.0f;

    private static final String MASTERY_TAG = "Mastery";

    /** Mastery supplied by the ability when the fireball is created, from zero to one. */
    private float mastery;

    public FireballJutsuEntity(EntityType<FireballJutsuEntity> entityConstructor, Level level) {
        super(entityConstructor, level);
        this.time = 0;
    }

    public FireballJutsuEntity(EntityType<? extends AbstractHurtingProjectile> p_36817_, double p_36818_, double p_36819_, double p_36820_, double p_36821_, double p_36822_, double p_36823_, Level p_36824_) {
        super(p_36817_, p_36824_);
        this.moveTo(p_36818_, p_36819_, p_36820_, this.getYRot(), this.getXRot());
        this.reapplyPosition();
        double d0 = Math.sqrt(p_36821_ * p_36821_ + p_36822_ * p_36822_ + p_36823_ * p_36823_);
        if (d0 != 0.0D) {
            this.xPower = p_36821_ / d0 * 0.2D;
            this.yPower = p_36822_ / d0 * 0.2D;
            this.zPower = p_36823_ / d0 * 0.2D;
        }

    }

    public FireballJutsuEntity(LivingEntity player, double xVel, double yVel, double zVel) {
        this(NarutoEntities.FIREBALL_JUTSU.get(), player.getX(), player.getEyeY() - 0.2f, player.getZ(),  xVel, yVel, zVel, player.level());
        this.setOwner(player);
        this.setRot(player.getYRot(), player.getXRot());
    }

    /** Sets the mastery the ability calculated when the fireball was created. */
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

    public EntityDimensions getDimensions(Pose p_19721_) {
        return EntityDimensions.scalable(ENTITY_SIZE, ENTITY_SIZE)
                .scale(Math.min(INITIAL_SCALE + (GROW_SCALE - (GROW_SCALE * ((GROW_TIME - time) / GROW_TIME))), 1.0f));
    }

    @Override
    public void tick() {
        super.tick();
        ++this.time;
        this.refreshDimensions();


        if (this.isInWaterOrRain()) {
            lifeSpan--;
            if (lifeSpan % 5 == 0) {
                this.playSound(SoundEvents.FIRE_EXTINGUISH, 1F, 1.0F);
            }
        }

        if (this.isInWater() || lifeSpan-- <= 0) {

            if(this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.CLOUD,
                        this.getX(),
                        this.getY() + this.getBbHeight() + 1,
                        this.getZ(),
                        100,
                        0.5, 0.2, 0.5, 0);
            }
            this.playSound(SoundEvents.FIRE_EXTINGUISH, 1F, 1.0F);
            this.discard();
        }
    }

    @Override
    protected void onHit(HitResult hitResult) {
        super.onHit(hitResult);

        if(this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.FLAME,
                    this.getX(),
                    this.getY(),
                    this.getZ(),
                    200,
                    this.getBbWidth(), this.getBbWidth(), this.getBbHeight(), 1);
            // The flash lights the impact area for a few seconds without leaving permanent fire.
            BlockPos lightCentre = BlockPos.containing(this.getX(), this.getY(), this.getZ());
            FireLight.place(serverLevel, lightCentre, 100);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos near = lightCentre.offset(dx, 0, dz);
                    if (serverLevel.getBlockState(near).isAir()) {
                        FireLight.place(serverLevel, near, 100);
                    }
                }
            }
        }

        if (!this.level().isClientSide) {

            int flameRadius = 8;
            Entity owner = this.getOwner();
            LivingEntity livingOwner = owner instanceof LivingEntity living ? living : null;
            this.level().getEntities(this, this.getBoundingBox().inflate(flameRadius, flameRadius, flameRadius)).forEach(entity -> {
                // The fireball belongs to its caster: it must not set the thrower or their allies
                // alight. Only the other side is burned; blocks still catch fire below.
                if (com.sekwah.narutoaddon.friends.Friends.isOwnSide(owner, entity)) {
                    return;
                }
                double distance = this.position().distanceToSqr(entity.position());
                // Remember increasing the division reduces the falloff (I keep accidentally moving it the wrong way)
                float factor = livingOwner != null && entity instanceof LivingEntity livingTarget
                        ? ElementalPower.damageFactor(livingOwner, livingTarget, Nature.FIRE)
                        : 1.0f;
                float burnSeconds = Mth.lerp(this.mastery, BURN_SECONDS_MIN, BURN_SECONDS_MAX)
                        - (float) (distance / 30f);
                float fireDamage = (Mth.lerp(this.mastery, DAMAGE_MIN, DAMAGE_MAX)
                        - (float) (distance / 4f)) * factor;

                if(burnSeconds > 0 && entity.getRemainingFireTicks() < burnSeconds * 20.0f) {
                    entity.setRemainingFireTicks(Math.round(burnSeconds * 20.0f));
                }

                if(fireDamage > 0 && livingOwner != null) {
                    if (entity instanceof LivingEntity livingTarget) {
                        ElementalPower.applyStateEffects(livingTarget, Nature.FIRE);
                    }
                    entity.hurt(NarutoDamageTypes.getDamageSource(this.level(), NarutoDamageTypes.FIREBALL, this, livingOwner),
                            com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(
                                    owner instanceof net.minecraft.world.entity.player.Player p ? p : null, fireDamage));
                    this.doEnchantDamageEffects(livingOwner, entity);
                }
            });

            boolean flag = net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(this.level(), this.getOwner());

            if(flag) {
                int fireSpread = 2;
                // Fire in the blast sets off TNT, paper bombs, TNT minecarts, seal traps, lights
                // candles/campfires and can light a portal frame at mid mastery.
                if (this.level() instanceof ServerLevel serverLevel) {
                    AABB blastArea = new AABB(this.getX() - fireSpread - 0.5d, this.getY() - fireSpread - 0.5d, this.getZ() - fireSpread - 0.5d,
                            this.getX() + fireSpread + 0.5d, this.getY() + fireSpread + 0.5d, this.getZ() + fireSpread + 0.5d);
                    FireIgnition.igniteBlocksInArea(serverLevel, blastArea, livingOwner,
                            this.mastery >= FireIgnition.PORTAL_MASTERY_MIN, true);
                    FireIgnition.igniteFireSensitiveEntities(serverLevel, blastArea, entity -> true);
                }
                for (int x = (int) this.getX() - fireSpread; x < (int) this.getX() + fireSpread - 1; x++) {
                    for (int y = (int) this.getY() - fireSpread + 1; y < (int) this.getY() + fireSpread; y++) {
                        for (int z = (int) this.getZ() - fireSpread + 1; z < (int) this.getZ() + fireSpread; z++) {
                            BlockPos blockPos = new BlockPos(x, y, z);
                            if (this.random.nextInt(2) == 0 && this.level().getBlockState(blockPos).isAir()) {
                                this.level().setBlockAndUpdate(blockPos, BaseFireBlock.getState(this.level(), blockPos));
                            }
                        }
                    }
                }
            }

            this.playSound(com.sekwah.narutomod.sounds.NarutoSounds.FIREBALL_EXPLODE.get(), 4f, 1.0f);

            this.discard();
        }

    }

    @Override
    public void refreshDimensions() {
        double d0 = this.getX();
        double d1 = this.getY();
        double d2 = this.getZ();
        super.refreshDimensions();
        this.setPos(d0, d1, d2);
    }

    @Override
    public boolean hurt(DamageSource p_36910_, float p_36911_) {
        return false;
    }

    @Override
    protected ParticleOptions getTrailParticle() {
        return this.isInWaterOrRain() ? ParticleTypes.CLOUD : ParticleTypes.LARGE_SMOKE;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public float getLightLevelDependentMagicValue() {
        return 1.0F;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket p_150128_) {
        super.recreateFromPacket(p_150128_);
        double d0 = p_150128_.getXa();
        double d1 = p_150128_.getYa();
        double d2 = p_150128_.getZa();
        double d3 = Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
        if (d3 != 0.0D) {
            this.xPower = d0 / d3 * 0.2D;
            this.yPower = d1 / d3 * 0.2D;
            this.zPower = d2 / d3 * 0.2D;
        }

    }
}
