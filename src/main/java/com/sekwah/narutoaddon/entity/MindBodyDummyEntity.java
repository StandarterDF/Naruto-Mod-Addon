package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

/**
 * The empty body left behind by a mind transfer.
 *
 * <p>It is the caster's body on the outside: the client renderer draws the caster's skin and name in
 * a slumped pose, and every blow that lands on it is passed straight to the real player. The entity
 * itself therefore never loses health - its only job is to be a body-shaped thing that can be hit,
 * so that a fight around the fallen caster still has something to hit and the caster pays for it.</p>
 */
public class MindBodyDummyEntity extends Mob {

    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(MindBodyDummyEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    /** Game time at which the shell must dissolve, whether or not its session survived. */
    private long expiresAt;

    public MindBodyDummyEntity(EntityType<? extends MindBodyDummyEntity> type, Level level) {
        super(type, level);
        this.setNoAi(true);
        this.setPersistenceRequired();
    }

    /** Ties the shell's life to the hold: once the mind must be gone, so is the body. */
    public void setExpiresAt(long gameTime) {
        this.expiresAt = gameTime;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                // One point of health: the empty body is a lifeline, not a second life. A single
                // blow on it sends the mind home (see the manager), so it reads as fragile.
                .add(Attributes.MAX_HEALTH, 1.0d)
                .add(Attributes.MOVEMENT_SPEED, 0.0d);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_OWNER, Optional.empty());
    }

    public void setOwner(UUID owner) {
        this.entityData.set(DATA_OWNER, Optional.of(owner));
    }

    public Optional<UUID> getOwnerUUID() {
        return this.entityData.get(DATA_OWNER);
    }

    /** Every blow on the mannequin is a blow on the real body; the mannequin itself is never slain. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return MindTransferManager.damageDummy(this, source, amount);
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide) {
            // A shell must never outlive its hold: if the session is gone (or the server came back
            // without one) it dissolves on its own, and the timer is the hard backstop.
            if (this.tickCount > 2 && !MindTransferManager.isDummyBound(this)) {
                this.discard();
                return;
            }
            if (this.expiresAt > 0L && this.level().getGameTime() > this.expiresAt) {
                this.discard();
                return;
            }
        }
        super.tick();
        if (!this.level().isClientSide) {
            this.setDeltaMovement(Vec3.ZERO);
            this.fallDistance = 0.0f;
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        this.getOwnerUUID().ifPresent(id -> tag.putUUID("owner", id));
        tag.putLong("ExpiresAt", this.expiresAt);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("owner")) {
            this.setOwner(tag.getUUID("owner"));
        }
        this.expiresAt = tag.getLong("ExpiresAt");
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    /**
     * Blasts do not throw the mind home: the mannequin is a projection of the body, not the body
     * itself, and a creeper's own suicide blast is aimed at the wearer, not at this shell. Melee
     * still works, which is the intended way to bring the caster back.
     */
    @Override
    public boolean ignoreExplosion() {
        return true;
    }
}
