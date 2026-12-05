package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.KamuiVortexS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * Server-side helper that drives the Kamui swirl post-effect.
 *
 * <p>Two shapes of the effect are used:</p>
 * <ul>
 *   <li><b>Once</b> - an absorb (tightening) or an emerge (unwinding) swirl with a fixed lifetime.
 *   Used for a step through and for the arrival on the other side.</li>
 *   <li><b>Held</b> - a swirl kept open at full strength while the caster keeps the technique up,
 *   refreshed by a keepalive packet every {@link #HOLD_KEEPALIVE_TICKS} ticks. When the keepalives
 *   stop it fades out on its own, so a cancelled cast unwinds without the server having to say so.</li>
 * </ul>
 *
 * <p>Every public entry point runs on the server thread and schedules its delayed work through
 * {@link MinecraftServer#tell}; no client code is referenced here.</p>
 */
public final class KamuiSwirlTeleport {

    /** Ticks the caster's own screen swirls before the body actually moves. */
    public static final int SELF_ABSORB_TICKS = 25;
    /** A step to a friend is already paid for by the hold, so it only needs a short swirl. */
    public static final int FRIEND_STEP_ABSORB_TICKS = 14;
    /** Ticks after arrival before the unfolding swirl is broadcast (the client needs the new level first). */
    public static final int EMERGE_DELAY_TICKS = 8;
    /**
     * The same for a body that arrives in a world its viewers are already standing in: no level is
     * loading on their side, so a long delay would only make the body pop in before its swirl does.
     */
    public static final int MOB_EMERGE_DELAY_TICKS = 2;
    public static final int SELF_EMERGE_TICKS = 16;
    /** Ticks a released body (and a cancelled hold) takes to unwind. */
    public static final int RELEASE_TICKS = 12;
    public static final int MOB_EMERGE_TICKS = 14;
    /** Lifetime of one held-swirl packet, in ticks; keepalives arrive well inside that window. */
    public static final int HOLD_TICKS = 20;
    /** How often the held swirl is refreshed while the technique stays up. Must be < HOLD_TICKS. */
    public static final int HOLD_KEEPALIVE_TICKS = 10;
    /** Screen/world widths and twist amounts sent to the client (the client scales by depth). */
    public static final float SELF_RADIUS_UV = 0.95f;
    public static final float SELF_STRENGTH = 3.2f;
    public static final float ANCHOR_RADIUS = 1.6f;
    public static final float ANCHOR_STRENGTH = 3.0f;
    /** Everyone within this many blocks sees a world-anchored swirl. */
    public static final double BROADCAST_RADIUS = 48.0d;
    /** Set on an entity while its swallow is already scheduled, so a second cast cannot queue another. */
    private static final String PENDING = "narutoaddon:kamuiSwirlPending";

    private KamuiSwirlTeleport() {
    }

    /** @return true while this entity's swirl-driven teleport is already scheduled. */
    public static boolean isPending(Entity entity) {
        return entity != null && entity.getPersistentData().getBoolean(PENDING);
    }

    private static void setPending(Entity entity, boolean value) {
        if (value) {
            entity.getPersistentData().putBoolean(PENDING, true);
        } else {
            entity.getPersistentData().remove(PENDING);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Held swirls (while the caster keeps the technique up)
    // ---------------------------------------------------------------------------------------------

    /** Keeps a full-strength swirl on a body the caster is holding under their gaze. */
    public static void holdOnEntity(LivingEntity entity) {
        anchorOn(entity, KamuiVortexS2CPacket.PHASE_HOLD, HOLD_TICKS);
    }

    /** Keeps the caster's own screen (and body, in third person) swirling while the cast charges. */
    public static void holdOnSelf(ServerPlayer player) {
        swallowScreen(player, KamuiVortexS2CPacket.PHASE_HOLD, HOLD_TICKS);
        anchorOn(player, KamuiVortexS2CPacket.PHASE_HOLD, HOLD_TICKS);
    }

    /** Unwinds a held body without moving it: the caster let go before the swirl had hold. */
    public static void releaseEntity(LivingEntity entity) {
        anchorOn(entity, KamuiVortexS2CPacket.PHASE_EMERGE, RELEASE_TICKS);
    }

    /** Unwinds the caster's own swirls after a cancelled charge. */
    public static void releaseSelf(ServerPlayer player) {
        swallowScreen(player, KamuiVortexS2CPacket.PHASE_EMERGE, RELEASE_TICKS);
        anchorOn(player, KamuiVortexS2CPacket.PHASE_EMERGE, RELEASE_TICKS);
    }

    // ---------------------------------------------------------------------------------------------
    // Whole casts
    // ---------------------------------------------------------------------------------------------

    /**
     * Schedules a caster teleport: swirl on the caster's own screen now, the real transfer after
     * {@link #SELF_ABSORB_TICKS} ticks, then the unfolding swirl at the landing spot.
     * Returns false when a teleport is already scheduled for this player.
     * {@code onTeleport} runs on the server thread right before the transfer (write banishes, clear
     * the return point, play the arrival particles) - it may be null.
     */
    public static boolean selfTeleport(ServerPlayer player, ServerLevel destination, Vec3 position, @Nullable Runnable onTeleport) {
        return selfTeleport(player, destination, position, SELF_ABSORB_TICKS, onTeleport);
    }

    /** Same, with an explicit absorb length (a step to a friend is already charged by the hold). */
    public static boolean selfTeleport(ServerPlayer player, ServerLevel destination, Vec3 position,
                                       int absorbTicks, @Nullable Runnable onTeleport) {
        if (isPending(player)) {
            return false;
        }
        setPending(player, true);
        swallowScreen(player, KamuiVortexS2CPacket.PHASE_ABSORB, absorbTicks);
        anchorOn(player, KamuiVortexS2CPacket.PHASE_ABSORB, absorbTicks);
        ServerLevel origin = player.serverLevel();
        schedule(origin, absorbTicks, () -> {
            setPending(player, false);
            if (player.isRemoved() || !player.isAlive() || player.hasDisconnected()) {
                return;
            }
            if (onTeleport != null) {
                onTeleport.run();
            }
            KamuiJutsuAbility.transfer(player, destination, position);
            schedule(destination, EMERGE_DELAY_TICKS, () -> {
                if (player.isRemoved() || !player.isAlive() || player.hasDisconnected()) {
                    return;
                }
                // The way back out of the swirl, on both sides: fullscreen on the caster's own
                // screen and the unfolding swirl around the body for anyone watching.
                swallowScreen(player, KamuiVortexS2CPacket.PHASE_EMERGE, SELF_EMERGE_TICKS);
                anchorOn(player, KamuiVortexS2CPacket.PHASE_EMERGE, SELF_EMERGE_TICKS);
            });
        });
        return true;
    }

    /** Immediate variant for victims that must not be frozen in place (a player pulled into the void). */
    public static void instantPull(LivingEntity victim, ServerLevel destination, Vec3 position, @Nullable Runnable onTeleport) {
        Vec3 centre = victim.position().add(0.0d, victim.getBbHeight() * 0.5d, 0.0d);
        ServerLevel origin = (ServerLevel) victim.level();
        collapseAt(origin, centre, 14);
        if (onTeleport != null) {
            onTeleport.run();
        }
        KamuiJutsuAbility.transfer(victim, destination, position);
        schedule(destination, MOB_EMERGE_DELAY_TICKS, () -> {
            emergeAt(destination, position.add(0.0d, 1.0d, 0.0d), ANCHOR_RADIUS, MOB_EMERGE_TICKS);
        });
    }

    /**
     * Releases a body held under the swirl: the reverse swirl starts on the same anchor (so it takes
     * over from the held one at full strength instead of restarting from nothing), the body leaves
     * the world at once, and the unwinding swirl keeps playing where it stood.
     */
    public static void releaseHeldMob(LivingEntity mob, ServerLevel destination, Vec3 position,
                                      @Nullable Runnable onTeleport) {
        // No pending mark: the body leaves in this very tick, so there is no window in which a
        // second cast could queue another swallow.
        anchorOn(mob, KamuiVortexS2CPacket.PHASE_EMERGE, RELEASE_TICKS);
        if (onTeleport != null) {
            onTeleport.run();
        }
        KamuiJutsuAbility.transfer(mob, destination, position);
        schedule(destination, MOB_EMERGE_DELAY_TICKS, () -> {
            // No liveness check on the reference: a body that changes dimension comes back from
            // changeDimension as a fresh entity and the original is removed, so asking the old one
            // meant the unfold was never drawn for anything pulled into the pocket. The swirl is
            // anchored to the arrival point, not to the entity, so it plays either way.
            emergeAt(destination, position.add(0.0d, 1.0d, 0.0d), ANCHOR_RADIUS, MOB_EMERGE_TICKS);
        });
    }

    /** Broadcasts a WORLD_POS swirl (absorb) at a fixed point to everyone within {@link #BROADCAST_RADIUS}. */
    public static void collapseAt(ServerLevel level, Vec3 pos, int ticks) {
        broadcast(level, pos, KamuiVortexS2CPacket.PHASE_ABSORB, ANCHOR_RADIUS, ticks);
    }

    /** Broadcasts a WORLD_POS swirl (emerge) at a fixed point. */
    public static void emergeAt(ServerLevel level, Vec3 pos, float worldRadius, int ticks) {
        broadcast(level, pos, KamuiVortexS2CPacket.PHASE_EMERGE, worldRadius, ticks);
    }

    private static void broadcast(ServerLevel level, Vec3 pos, int phase, float worldRadius, int ticks) {
        PacketHandler.NARUTO_CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                pos.x, pos.y, pos.z, BROADCAST_RADIUS * BROADCAST_RADIUS, level.dimension())),
                new KamuiVortexS2CPacket(KamuiVortexS2CPacket.TYPE_WORLD_POS, 0, pos.x, pos.y, pos.z,
                        0.0f, worldRadius, ANCHOR_STRENGTH, ticks, phase));
    }

    /** Sends a fullscreen swirl (any phase) to one player's own screen only. */
    public static void swallowScreen(ServerPlayer player, int phase, int ticks) {
        PacketHandler.sendToPlayer(new KamuiVortexS2CPacket(KamuiVortexS2CPacket.TYPE_SELF_FULLSCREEN,
                0, 0.0d, 0.0d, 0.0d, 0.0f, SELF_RADIUS_UV, SELF_STRENGTH, ticks, phase), player);
    }

    /**
     * Sends an entity-anchored swirl (any phase) to everyone who can see the body. A player target
     * also gets it for themselves, so their own body swirls in third person.
     */
    public static void anchorOn(LivingEntity entity, int phase, int ticks) {
        KamuiVortexS2CPacket packet = new KamuiVortexS2CPacket(KamuiVortexS2CPacket.TYPE_ENTITY_ANCHORED,
                entity.getId(), entity.getX(), entity.getY(), entity.getZ(),
                entity.getBbHeight() * 0.5f, ANCHOR_RADIUS, ANCHOR_STRENGTH, ticks, phase);
        if (entity instanceof ServerPlayer player) {
            PacketHandler.sentToTrackingAndSelf(packet, player);
        } else {
            PacketHandler.sentToTracking(packet, entity);
        }
    }

    /** Applies the crawl that keeps a held body in place under the swirl, refreshed every tick. */
    public static void holdStill(LivingEntity entity) {
        entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 6, false, false, false));
    }

    /** Ticking helper: schedules {@code task} on the server thread after {@code ticks} ticks. */
    private static void schedule(ServerLevel level, int ticks, Runnable task) {
        MinecraftServer server = level.getServer();
        if (server == null) {
            return;
        }
        try {
            server.tell(new TickTask(server.getTickCount() + Math.max(1, ticks), task));
        } catch (RuntimeException ignored) {
            // Never let a shutdown throw.
        }
    }
}
