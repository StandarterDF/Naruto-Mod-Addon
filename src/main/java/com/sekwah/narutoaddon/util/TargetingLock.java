package com.sekwah.narutoaddon.util;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Short-lived per-player memory of what the player was aiming at when a combo began.
 *
 * <p>The client cannot tell the server "hit that one" without the server trusting it, so this is
 * not a target pick: it is a hint that expires. Every use goes through {@link #resolveValidated},
 * which re-checks the entity on the server (dimension, alive, line of sight, range, filter) and
 * drops the lock on any failure. A dishonest client can therefore at most ask the server to
 * re-examine a mob it could already have aimed at, which is exactly what the soft-aim cone does.</p>
 *
 * <p>The lock survives a combo being typed but not a logout or a dimension change, so it can never
 * carry across worlds or sessions.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TargetingLock {

    /** How many server ticks a lock stays worth anything after the combo starts. */
    private static final int TTL_TICKS = 40;

    private record Lock(UUID target, ResourceKey<Level> dimension, long expiresAt) {
    }

    private static final Map<UUID, Lock> LOCKS = new HashMap<>();

    private TargetingLock() {
    }

    /** Store (or clear, when {@code target} is null) the sender's lock. */
    public static void lock(ServerPlayer player, @Nullable UUID target) {
        if (target == null) {
            LOCKS.remove(player.getUUID());
            return;
        }
        LOCKS.put(player.getUUID(), new Lock(target, player.level().dimension(),
                player.level().getGameTime() + TTL_TICKS));
    }

    /**
     * The locked entity, if it still passes every server-side check, otherwise null.
     *
     * <p>Any failed check removes the lock: one bad frame must not keep poisoning later casts, and
     * the caller then falls back to the ordinary exact/cone search.</p>
     */
    @Nullable
    public static Entity resolveValidated(Player player, double range, Predicate<Entity> filter) {
        if (!(player.level() instanceof ServerLevel level)) {
            return null;
        }
        UUID playerId = player.getUUID();
        Lock lock = LOCKS.get(playerId);
        if (lock == null) {
            return null;
        }
        if (level.getGameTime() > lock.expiresAt() || !level.dimension().equals(lock.dimension())) {
            LOCKS.remove(playerId);
            return null;
        }
        Entity entity = level.getEntity(lock.target());
        if (entity == null
                || !entity.isAlive()
                || entity.isSpectator()
                || entity == player
                || !filter.test(entity)
                || entity.distanceToSqr(player) > range * range
                || !player.hasLineOfSight(entity)) {
            LOCKS.remove(playerId);
            return null;
        }
        return entity;
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LOCKS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (event.getServer().getTickCount() % 20 != 0) {
            return;
        }
        long now = event.getServer().overworld().getGameTime();
        Iterator<Map.Entry<UUID, Lock>> it = LOCKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Lock> entry = it.next();
            if (now > entry.getValue().expiresAt()) {
                it.remove();
            }
        }
    }
}
