package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.sounds.NarutoSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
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

    /** How long a freshly planted log shrugs off even its owner's blows, in ticks. */
    private static final int PLANT_GRACE_TICKS = 40;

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
     * used to be impossible to remove by any means at all. Removing it takes the saved spot down with
     * it, so the way home is not left pointing at an empty field.</p>
     *
     * <p>Only a deliberate, direct blow from the owner takes the log down. Damage the owner merely
     * causes - a cloak's tail, an aura's tick, a giant form's splash - carries the owner as its
     * source too, and a log planted under the caster's feet used to be erased by that in the same
     * instant, taking the saved way home with it. Such indirect damage is ignored here. A freshly
     * planted log is also invulnerable to its owner for {@link #PLANT_GRACE_TICKS} ticks, so a swing
     * or sweep already in progress cannot wipe it before it is even seen; after that the owner must
     * actually be looking at the log ({@code PLAYER_ATTACK} with the log as the direct target) for
     * the blow to count. Note: {@code Entity#pick(...)} only traces blocks in 1.20.1 and never
     * returns an {@link net.minecraft.world.phys.EntityHitResult}, so the "looking at" test uses
     * {@link net.minecraft.world.entity.projectile.ProjectileUtil#getEntityHitResult} instead (the
     * same approach as {@code util/Targeting#lookedAtEntity}); a {@code player.pick(4.0d, 1.0f, false)}
     * call alone could never prove the owner is aiming at this entity.</p>
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!(source.getEntity() instanceof Player player) || !this.isOwnedBy(player)) {
            return false;
        }
        // Only a deliberate, aimed blow takes the log down. Any damage the owner merely causes - a
        // cloak's tail, an aura's tick, a giant form's splash - carries the owner as its source too,
        // and a log planted under the caster's feet used to be erased by that in the same instant,
        // taking the saved way home with it.
        if (source.getDirectEntity() != player || !source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)) {
            return false;
        }
        // A log is born inside the caster. Give it a moment before the owner's own blows count, so a
        // sweep or a swing already in progress cannot wipe it before it is even seen.
        if (this.tickCount < PLANT_GRACE_TICKS) {
            return false;
        }
        // ...then it really is a blow against the log: the owner must be looking at it.
        // Entity#pick only traces blocks in 1.20.1, so cast the entity ray ourselves (see util/Targeting).
        net.minecraft.world.phys.Vec3 eye = player.getEyePosition(1.0F);
        net.minecraft.world.phys.Vec3 look = player.getViewVector(1.0F);
        net.minecraft.world.phys.Vec3 reach = eye.add(look.scale(4.0D));
        net.minecraft.world.phys.AABB searchBox = player.getBoundingBox().expandTowards(look.scale(4.0D)).inflate(1.0D);
        net.minecraft.world.phys.EntityHitResult aimed = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
                player, eye, reach, searchBox, entity -> entity == this, 16.0D);
        if (aimed == null || aimed.getEntity() != this) {
            return false;
        }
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

    /**
     * Pops the log when it leaves the world on purpose.
     *
     * <p>Every way a log goes away - the owner's own blow, a new log planted over it, the orphan
     * sweep, {@code /kill}, the deathmark swap - ends in {@code discard()} or {@code remove(...)},
     * so this is the one place the vanishing can be dressed up. Without it the log blinked out of
     * existence with no puff, which read as a bug rather than the technique letting go of its chakra.</p>
     *
     * <p>Only reasons that actually destroy the entity puff: a chunk unloading or a dimension change
     * must keep the log intact for when it comes back. The effect is server-side; the client gets the
     * removal packet and must not run its own particles.</p>
     */
    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!this.level().isClientSide && reason.shouldDestroy()
                && this.level() instanceof ServerLevel serverLevel) {
            double midY = this.getY() + this.getBbHeight() / 2.0d;
            // The same smoke a popping shadow clone leaves: a real cloud, plus a few loose puffs so
            // the burst does not look like one solid ball.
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
