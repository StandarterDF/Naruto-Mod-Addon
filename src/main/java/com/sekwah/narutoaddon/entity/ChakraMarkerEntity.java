package com.sekwah.narutoaddon.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The log a ninja leaves behind for their return technique, see {@code ChakraMarkerJutsuAbility}.
 *
 * <p>It is scenery rather than a mob: it never walks, cannot be pushed or hurt, and is marked as
 * belonging to the player who left it. It does fall, though - a log left in the air drops to the
 * ground instead of hanging there, and the saved coordinate follows it down. A player only ever has
 * one of these planted at a time, planting a new one erases the old.</p>
 *
 * <p>Rendered with the substitution log's model and texture, which is the same thing the technique
 * leaves behind when it swaps places with its caster.</p>
 */
public class ChakraMarkerEntity extends Mob {

    private static final String OWNER_TAG = "Owner";

    /**
     * Persistent-data key on the owner holding the UUID of the log that is actually theirs. A log
     * whose id no longer matches is an orphan: one left behind when the owner planted elsewhere while
     * this chunk was not loaded, or the old half of a swap. Those used to stand forever, unkillable.
     */
    public static final String ENTITY_TAG = "narutoaddon:chakra_marker_entity";

    /** How often the marker gives off a wisp of chakra smoke, in ticks. */
    private static final int PARTICLE_INTERVAL = 4;

    /** How often the marker checks that it is still its owner's current log, in ticks. */
    private static final int OWNER_CHECK_INTERVAL = 20;

    /** How often the saved coordinate is moved to wherever the falling log has got to. */
    private static final int POSITION_SYNC_INTERVAL = 10;

    /** Squared reach (2.5 blocks) used when an old save has no log id to compare. */
    private static final double OWNER_REACH_SQR = 6.25d;

    @Nullable
    private UUID owner;

    public ChakraMarkerEntity(EntityType<ChakraMarkerEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        this.setInvulnerable(true);
        // Gravity stays on: a marker planted in the air drops to the ground rather than hanging.
        // Like a clone it stays until it is deliberately removed, never because nobody is watching.
        this.setPersistenceRequired();
    }

    public ChakraMarkerEntity(Level level, Player owner) {
        this(NarutoEntities.CHAKRA_MARKER.get(), level);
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
            // Enough of a shimmer to spot the log across a clearing, and to tell it apart from a
            // log somebody simply dropped.
            serverLevel.sendParticles(ParticleTypes.PORTAL, this.getX(), this.getY() + 0.7d, this.getZ(),
                    2, 0.2d, 0.4d, 0.2d, 0.02d);
        }
        if (this.tickCount % OWNER_CHECK_INTERVAL == 0) {
            this.discardIfOrphaned(serverLevel);
        }
        if (this.tickCount % POSITION_SYNC_INTERVAL == 0) {
            this.syncSavedPosition(serverLevel);
        }
    }

    /**
     * Moves the owner's saved coordinate to wherever the log has fallen to.
     *
     * <p>The log's position and the saved coordinate are two halves of the same thing: the swap
     * searches around the coordinate, a respawn lands on it and the orphan check compares against
     * it. Without this a log that dropped off the block it was planted on would leave the way home
     * pointing at empty air.</p>
     */
    private void syncSavedPosition(ServerLevel level) {
        if (this.owner == null || level.getServer() == null) {
            return;
        }
        net.minecraft.server.level.ServerPlayer player = level.getServer().getPlayerList().getPlayer(this.owner);
        if (player == null) {
            return;
        }
        var ninjaData = player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData == null) {
            return;
        }
        net.minecraft.world.phys.Vec3 here = this.position();
        net.minecraft.nbt.CompoundTag data = player.getPersistentData();
        boolean current = data.hasUUID(ENTITY_TAG) && this.getUUID().equals(data.getUUID(ENTITY_TAG));
        if (current) {
            net.minecraft.world.phys.Vec3 saved = ninjaData.getMarkerLoc();
            if (saved == null || saved.distanceToSqr(here) > 0.01d
                    || !level.dimension().location().equals(ninjaData.getMarkerDimension())) {
                ninjaData.setMarkerLoc(here, level.dimension().location());
            }
        } else if (!data.hasUUID(ENTITY_TAG)
                && this.standsAt(level, ninjaData.getMarkerLoc(), ninjaData.getMarkerDimension())) {
            // A log from before the id was recorded: it follows its own coordinate.
            ninjaData.setMarkerLoc(here, level.dimension().location());
        }
    }

    /**
     * Drops a log that is no longer its owner's current one.
     *
     * <p>A log is only erased by the ability, and the ability can only find logs in loaded chunks.
     * Planting a new one while the old chunk was unloaded (or swapping with a log whose chunk had
     * not loaded yet) left the old entity behind: persistent, invulnerable and impossible to remove.
     * Once its chunk ticks again, the log compares itself with the owner's current marker and steps
     * out of the way. The owner being offline keeps the log, since it is their way back.</p>
     */
    private void discardIfOrphaned(ServerLevel level) {
        if (this.owner == null) {
            this.discard();
            return;
        }
        if (level.getServer() == null) {
            return;
        }
        net.minecraft.server.level.ServerPlayer player = level.getServer().getPlayerList().getPlayer(this.owner);
        if (player == null) {
            return;
        }
        net.minecraft.nbt.CompoundTag data = player.getPersistentData();
        boolean tagged = data.hasUUID(ENTITY_TAG);
        if (tagged && this.getUUID().equals(data.getUUID(ENTITY_TAG))) {
            return;
        }
        var ninjaData = player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData == null) {
            return;
        }
        // A log left by the Senrigan deathmark is not the chakra marker and has no id on the player,
        // so it is recognised by the deathmark coordinate instead.
        if (this.standsAt(level, ninjaData.getDeathmarkLoc(), ninjaData.getDeathmarkDimension())) {
            return;
        }
        // A log from before the id was recorded: fall back to the saved coordinate. A tagged log
        // whose id no longer matches is an old half and is dropped even if it stands on the spot.
        if (!tagged && this.standsAt(level, ninjaData.getMarkerLoc(), ninjaData.getMarkerDimension())) {
            return;
        }
        this.discard();
    }

    /** @return whether this log stands at the given saved coordinate. */
    private boolean standsAt(ServerLevel level, net.minecraft.world.phys.Vec3 loc,
                             net.minecraft.resources.ResourceLocation dimension) {
        return loc != null && dimension != null
                && dimension.equals(level.dimension().location())
                && this.position().distanceToSqr(loc) <= OWNER_REACH_SQR;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    /**
     * Nothing else gets to hurt the marker: it is scenery, not a mob.
     *
     * <p>Its owner is the exception, because a log that got stranded (an unloaded chunk, a crash)
     * used to be impossible to remove by any means at all. Striking it now takes it down and forgets
     * the saved spot, so the way home is not left pointing at an empty field.</p>
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player && this.isOwnedBy(player)) {
            player.getCapability(com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                    .ifPresent(data -> {
                        if (this.level() instanceof ServerLevel level
                                && this.standsAt(level, data.getDeathmarkLoc(), data.getDeathmarkDimension())) {
                            data.setDeathmarkLoc(null, null);
                        } else {
                            player.getPersistentData().remove(ENTITY_TAG);
                            data.setMarkerLoc(null, null);
                        }
                    });
            this.discard();
            return true;
        }
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    /**
     * {@code /kill} erases a stranded log as well. It used to be refused outright, which left an
     * orphan no command could clean up; the caster's way home lives in their own saved data, so the
     * technique keeps working even when the entity is gone.
     */
    @Override
    public void kill() {
        this.discard();
    }

    @Override
    public void die(DamageSource source) {
        // Unreachable while hurt is refused, but the marker must not fall over for any reason: the
        // caster would lose the way back with it.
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
        // Mob#readAdditionalSaveData resets this from the tag, which would let markers despawn.
        this.setPersistenceRequired();
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
