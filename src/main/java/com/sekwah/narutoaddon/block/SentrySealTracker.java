package com.sekwah.narutoaddon.block;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the standing sentry seals are, per dimension.
 *
 * <p>A spawn check is asked about a position, not about a block entity, so it needs a cheap way to
 * ask "is a ward near here" without scanning chunk sections. Loaded seals register themselves here
 * and drop out when their block entity is removed or their chunk unloads, so the set always mirrors
 * the seals that could actually do anything.</p>
 *
 * <p>Kept deliberately free of block entity references: only positions, so an unloaded chunk cannot
 * be pinned in memory.</p>
 */
public final class SentrySealTracker {

    private static final Map<ResourceKey<Level>, Set<BlockPos>> SEALS = new ConcurrentHashMap<>();

    private SentrySealTracker() {
    }

    public static void register(ServerLevel level, BlockPos pos) {
        SEALS.computeIfAbsent(level.dimension(), key -> ConcurrentHashMap.newKeySet()).add(pos.immutable());
    }

    public static void unregister(ServerLevel level, BlockPos pos) {
        Set<BlockPos> seals = SEALS.get(level.dimension());
        if (seals != null) {
            seals.remove(pos);
        }
    }

    /** @return whether any loaded seal of this dimension stands within {@code radius} of a point. */
    public static boolean anyWithin(ServerLevel level, double x, double y, double z, double radius) {
        Set<BlockPos> seals = SEALS.get(level.dimension());
        if (seals == null || seals.isEmpty()) {
            return false;
        }
        double radiusSqr = radius * radius;
        for (BlockPos pos : seals) {
            if (pos.distToCenterSqr(x, y, z) <= radiusSqr) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return the loaded seal closest to a point, or {@code null} when none is within {@code radius}.
     *
     * <p>An explosion is absorbed by exactly one seal. Picking the nearest keeps the choice
     * predictable when a base has several wards in range, and the caller removes only that one.</p>
     */
    @Nullable
    public static BlockPos nearest(ServerLevel level, Vec3 point, double radius) {
        Set<BlockPos> seals = SEALS.get(level.dimension());
        if (seals == null || seals.isEmpty()) {
            return null;
        }
        double radiusSqr = radius * radius;
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : seals) {
            double distance = pos.distToCenterSqr(point);
            if (distance <= radiusSqr && distance < bestDistance) {
                best = pos;
                bestDistance = distance;
            }
        }
        return best;
    }
}
