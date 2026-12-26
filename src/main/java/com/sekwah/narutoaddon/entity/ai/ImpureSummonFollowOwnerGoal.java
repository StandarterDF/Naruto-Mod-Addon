package com.sekwah.narutoaddon.entity.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Makes an impure summon walk after its owner and teleport to them when it falls too far behind,
 * the same leash a shadow clone follows (10 blocks before it starts walking, 2.5 blocks to stop,
 * 20 blocks before recall).
 *
 * <p>It yields while the summon still has a reachable fight, so a servant does not get yanked
 * away from an enemy standing in front of it. Like the clone follow goal it re-reads the owner
 * every tick instead of trusting a cached reference across respawns or dimension changes.</p>
 */
public class ImpureSummonFollowOwnerGoal extends Goal {

    private final Mob summon;
    private final double speedModifier;
    private final float startDistance;
    private final float stopDistance;
    private final float teleportDistance;

    private Player owner;
    private int timeToRecalcPath;
    private float oldWaterCost;

    public ImpureSummonFollowOwnerGoal(Mob summon, double speedModifier, float startDistance,
                                       float stopDistance, float teleportDistance) {
        this.summon = summon;
        this.speedModifier = speedModifier;
        this.startDistance = startDistance;
        this.stopDistance = stopDistance;
        this.teleportDistance = teleportDistance;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        ServerPlayer current = ImpureSummonAI.owner(this.summon);
        if (current == null || !ImpureSummonAI.isUsableOwner(current, this.summon)) {
            return false;
        }
        if (ImpureSummonAI.isEngagedInFight(this.summon)) {
            return false;
        }
        if (this.summon.distanceToSqr(current) < (double) (this.startDistance * this.startDistance)) {
            return false;
        }
        this.owner = current;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        ServerPlayer current = ImpureSummonAI.owner(this.summon);
        if (current == null || !ImpureSummonAI.isUsableOwner(current, this.summon)) {
            return false;
        }
        this.owner = current;
        if (ImpureSummonAI.isEngagedInFight(this.summon)) {
            return false;
        }
        return this.summon.distanceToSqr(current) > (double) (this.stopDistance * this.stopDistance);
    }

    @Override
    public void start() {
        this.timeToRecalcPath = 0;
        this.oldWaterCost = this.summon.getPathfindingMalus(BlockPathTypes.WATER);
        this.summon.setPathfindingMalus(BlockPathTypes.WATER, 0.0f);
    }

    @Override
    public void stop() {
        this.owner = null;
        this.summon.getNavigation().stop();
        this.summon.setPathfindingMalus(BlockPathTypes.WATER, this.oldWaterCost);
    }

    @Override
    public void tick() {
        if (this.owner == null) {
            return;
        }
        this.summon.getLookControl().setLookAt(this.owner, 10.0f,
                (float) this.summon.getMaxHeadXRot());
        if (--this.timeToRecalcPath > 0) {
            return;
        }
        this.timeToRecalcPath = this.adjustedTickDelay(10);
        if (this.summon.isPassenger()) {
            return;
        }
        if (this.summon.distanceToSqr(this.owner)
                >= (double) (this.teleportDistance * this.teleportDistance)) {
            this.teleportToOwner();
        } else {
            this.summon.getNavigation().moveTo(this.owner, this.speedModifier);
        }
    }

    private void teleportToOwner() {
        BlockPos ownerPos = this.owner.blockPosition();
        int baseY = this.landingY(ownerPos);
        int seed = Math.floorMod(this.summon.getId() * 31 + this.summon.getUUID().hashCode(), 1009);
        for (int radius = 2; radius <= 5; radius++) {
            int points = 8 * radius;
            int offset = seed % points;
            for (int i = 0; i < points; i++) {
                double angle = (offset + i) * (Math.PI * 2.0d / points);
                int x = ownerPos.getX() + (int) Math.round(Math.cos(angle) * radius);
                int z = ownerPos.getZ() + (int) Math.round(Math.sin(angle) * radius);
                if (this.tryColumn(x, baseY, z)) {
                    return;
                }
            }
        }
        if (this.tryColumn(ownerPos.getX(), baseY, ownerPos.getZ())) {
            return;
        }
        for (int i = 0; i < 10; i++) {
            int x = ownerPos.getX() + this.summon.getRandom().nextInt(7) - 3;
            int z = ownerPos.getZ() + this.summon.getRandom().nextInt(7) - 3;
            if (this.tryColumn(x, baseY, z)) {
                return;
            }
        }
    }

    /**
     * A walking mob teleported to a flying owner should land under them rather than drop out of
     * the sky; search downward for solid ground first.
     */
    private int landingY(BlockPos ownerPos) {
        if (!(this.summon instanceof PathfinderMob)) {
            return ownerPos.getY();
        }
        Level level = this.summon.level();
        for (int drop = 0; drop <= 12; drop++) {
            BlockPos pos = ownerPos.below(drop);
            if (pos.getY() < level.getMinBuildHeight()) {
                break;
            }
            if (level.getBlockState(pos.below()).blocksMotion()) {
                return pos.getY();
            }
        }
        return ownerPos.getY();
    }

    private boolean tryColumn(int x, int baseY, int z) {
        for (int dy = 0; dy <= 2; dy++) {
            if (this.maybeTeleportTo(x + 0.5d, baseY + dy, z + 0.5d)) {
                return true;
            }
        }
        for (int dy = 1; dy <= 2; dy++) {
            if (this.maybeTeleportTo(x + 0.5d, baseY - dy, z + 0.5d)) {
                return true;
            }
        }
        return false;
    }

    private boolean maybeTeleportTo(double x, double y, double z) {
        Vec3 target = new Vec3(x, y, z);
        if (!this.summon.level().noCollision(this.summon,
                this.summon.getBoundingBox().move(target.subtract(this.summon.position())))) {
            return false;
        }
        this.summon.moveTo(x, y, z, this.summon.getYRot(), this.summon.getXRot());
        this.summon.setDeltaMovement(Vec3.ZERO);
        this.summon.getNavigation().stop();
        this.summon.fallDistance = 0.0f;
        return true;
    }
}
