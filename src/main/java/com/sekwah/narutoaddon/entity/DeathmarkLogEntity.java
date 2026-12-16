package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.sounds.NarutoSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The log left at the place of death by the Senrigan deathmark, see
 * {@code SenriganDeathstepEvents}. It is a separate entity type from the chakra marker log, so the
 * two can stand in the world at the same time without replacing or consuming each other.
 *
 * <p>Like the chakra marker it is scenery: no gravity, cannot be pushed or hurt, and persists until
 * the deathstep technique consumes it or the caster dies somewhere else with the mark armed.</p>
 */
public class DeathmarkLogEntity extends Mob {

    private static final String OWNER_TAG = "Owner";

    /**
     * Persistent-data key on the owner holding the UUID of their current deathmark log. A log whose
     * id no longer matches is an orphan left behind when the caster died elsewhere while this chunk
     * was not loaded, and removes itself once its chunk ticks again.
     */
    public static final String ENTITY_TAG = "narutoaddon:deathmark_log_entity";

    private static final int PARTICLE_INTERVAL = 4;

    private static final int OWNER_CHECK_INTERVAL = 20;

    private static final double OWNER_REACH_SQR = 6.25d;

    @Nullable
    private UUID owner;

    public DeathmarkLogEntity(EntityType<DeathmarkLogEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        this.setInvulnerable(true);
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    public DeathmarkLogEntity(Level level, Player owner) {
        this(NarutoEntities.DEATHMARK_LOG.get(), level);
        this.owner = owner.getUUID();
        this.setYRot(owner.getYRot());
        this.yRotO = this.getYRot();
        this.setYHeadRot(this.getYRot());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1.0d)
                .add(Attributes.MOVEMENT_SPEED, 0.0d);
    }

    public boolean isOwnedBy(Player player) {
        return this.owner != null && this.owner.equals(player.getUUID());
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (this.tickCount % PARTICLE_INTERVAL == 0) {
            // A darker shimmer than the chakra marker's, so the two logs read as different marks.
            serverLevel.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY() + 0.7d,
                    this.getZ(), 2, 0.2d, 0.4d, 0.2d, 0.02d);
        }
        if (this.tickCount % OWNER_CHECK_INTERVAL == 0) {
            this.discardIfOrphaned(serverLevel);
        }
    }

    private void discardIfOrphaned(ServerLevel level) {
        if (this.owner == null) {
            this.discard();
            return;
        }
        if (level.getServer() == null) {
            return;
        }
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(this.owner);
        if (player == null) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (data.hasUUID(ENTITY_TAG) && this.getUUID().equals(data.getUUID(ENTITY_TAG))) {
            return;
        }
        var ninjaData = player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData != null && this.standsAt(level, ninjaData.getDeathmarkLoc(),
                ninjaData.getDeathmarkDimension())) {
            return;
        }
        this.discard();
    }

    private boolean standsAt(ServerLevel level, net.minecraft.world.phys.Vec3 loc,
                             net.minecraft.resources.ResourceLocation dimension) {
        return loc != null && dimension != null
                && dimension.equals(level.dimension().location())
                && this.position().distanceToSqr(loc) <= OWNER_REACH_SQR;
    }

    /** Removes any deathmark log owned by the player around the given spot. */
    public static void discardOwnedNear(ServerLevel level, net.minecraft.world.phys.Vec3 center,
                                        double radius, Player owner) {
        for (DeathmarkLogEntity log : level.getEntitiesOfClass(DeathmarkLogEntity.class,
                new AABB(center, center).inflate(radius))) {
            if (log.isOwnedBy(owner)) {
                log.discard();
            }
        }
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public void kill() {
        this.discard();
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!this.level().isClientSide && reason.shouldDestroy()
                && this.level() instanceof ServerLevel serverLevel) {
            double midY = this.getY() + this.getBbHeight() / 2.0d;
            serverLevel.sendParticles(ParticleTypes.CLOUD, this.getX(), midY, this.getZ(),
                    30, 0.4d, 0.5d, 0.4d, 0.02d);
            serverLevel.sendParticles(ParticleTypes.POOF, this.getX(), midY, this.getZ(),
                    10, 0.35d, 0.45d, 0.35d, 0.01d);
            this.playSound(NarutoSounds.SHADOW_CLONE_POOF.get(), 0.6f, 1.0f);
        }
        super.remove(reason);
    }

    @Override
    public void die(DamageSource source) {
        // Unreachable while hurt is refused: the death mark must stay until the caster uses it.
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (this.owner != null) {
            tag.putUUID(OWNER_TAG, this.owner);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID(OWNER_TAG)) {
            this.owner = tag.getUUID(OWNER_TAG);
        }
        this.setPersistenceRequired();
        this.setNoGravity(true);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
