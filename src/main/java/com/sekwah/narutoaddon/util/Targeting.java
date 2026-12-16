package com.sekwah.narutoaddon.util;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * Working out what a player is looking at, which vanilla does not hand you on a plate.
 *
 * <p>{@code Entity#pick} only ever traces <b>blocks</b>; it returns a block hit or a miss and never an
 * entity, which is why {@code player.pick(...)} cannot be used to find a target. The client builds
 * its own entity ray for the crosshair, but that lives in the renderer and is not available on the
 * server, so the mod casts the ray itself here.</p>
 */
public final class Targeting {

    /** Half-angle of the forgiving aim cone, in degrees: a target within six degrees of the crosshair. */
    public static final double SOFT_AIM_DEGREES = 6.0D;

    private Targeting() {
    }

    /**
     * The entity a player is looking at within {@code range}, or null if they are looking at a wall
     * or at nothing.
     *
     * <p>The ray stops at the first block in the way, so a technique cannot reach a target through a
     * wall, and it is the entity's own hitbox that is tested - the same shape a hit would use.</p>
     */
    @Nullable
    public static Entity lookedAtEntity(Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 reach = eye.add(look.scale(range));

        BlockHitResult blockHit = player.level().clip(new ClipContext(eye, reach,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double limit = blockHit.getType() == HitResult.Type.MISS
                ? range
                : blockHit.getLocation().distanceTo(eye);
        Vec3 end = eye.add(look.scale(limit));

        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(limit)).inflate(1.0D);
        EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
                player, eye, end, searchBox,
                entity -> !entity.isSpectator() && entity.isPickable(), limit * limit);
        return hit != null ? hit.getEntity() : null;
    }

    /**
     * The entity a player is aiming at, with a little forgiveness: a validated {@link TargetingLock}
     * target wins first, then the exact crosshair target, then the closest body inside a narrow cone
     * around it.
     *
     * <p>Never through walls. A target hiding behind a block is not picked even when it sits inside
     * the cone. Senrigan Guidance deliberately bypasses this and must not use it.</p>
     */
    @Nullable
    public static Entity softTarget(Player player, double range, Predicate<Entity> filter) {
        return softTarget(player, range, SOFT_AIM_DEGREES, filter);
    }

    /**
     * Same as {@link #softTarget(Player, double, Predicate)} but with an explicit cone half-angle.
     *
     * <p>The exact look is taken first, so a well-aimed cast keeps its precision. Otherwise every
     * living body that passes {@code filter} within {@code range} and inside {@code maxAngleDegrees}
     * of the view vector is considered, and the one with the smallest angle wins (ties broken by the
     * shorter distance). Line of sight is traced with a block clip, so a wall between the player and
     * a candidate disqualifies it: never through walls. Senrigan Guidance deliberately bypasses this
     * and must not use it.</p>
     */
    @Nullable
    public static Entity softTarget(Player player, double range, double maxAngleDegrees, Predicate<Entity> filter) {
        Entity locked = TargetingLock.resolveValidated(player, range, filter);
        if (locked != null) {
            return locked;
        }

        Entity exact = lookedAtEntity(player, range);
        if (exact != null && filter.test(exact)) {
            return exact;
        }

        Vec3 eye = player.getEyePosition();
        Vec3 view = player.getViewVector(1.0F).normalize();
        AABB box = player.getBoundingBox().inflate(range);
        double cosLimit = Math.cos(Math.toRadians(maxAngleDegrees));

        Entity best = null;
        double bestDot = -1.0D;
        double bestDist = Double.MAX_VALUE;
        for (Entity candidate : player.level().getEntities(player, box,
                e -> e != player && e.isAlive() && !e.isSpectator() && filter.test(e))) {
            Vec3 center = candidate.getBoundingBox().getCenter();
            double dist = center.distanceTo(eye);
            if (dist > range) {
                continue;
            }
            Vec3 to = center.subtract(eye);
            if (to.lengthSqr() < 1.0E-12D) {
                continue;
            }
            double dot = to.normalize().dot(view);
            if (dot < cosLimit) {
                continue;
            }
            BlockHitResult hit = player.level().clip(new ClipContext(eye, center,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS
                    && hit.getLocation().distanceToSqr(eye) < dist * dist - 0.01D) {
                continue;
            }
            if (dot > bestDot || (dot == bestDot && dist < bestDist)) {
                bestDot = dot;
                best = candidate;
                bestDist = dist;
            }
        }
        return best;
    }

    /**
     * The block a player is looking at within {@code range}, or null if they are looking at nothing.
     *
     * <p>The ray stops at the first block that has a collision shape, so a technique cannot reach a
     * block through a wall. Fluids are look-through: water is not a wall as far as a technique aimed
     * at the block behind it is concerned.</p>
     */
    @Nullable
    public static BlockHitResult lookedAtBlock(Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 reach = eye.add(player.getViewVector(1.0F).scale(range));
        BlockHitResult hit = player.level().clip(new ClipContext(eye, reach,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }
}
