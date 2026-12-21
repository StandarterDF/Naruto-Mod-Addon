package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.CloneExtendedArts;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Keeps a shadow clone close to whoever created it, teleporting when it falls too far behind.
 *
 * <p>Vanilla's {@code FollowOwnerGoal} only works with {@code TamableAnimal}, and clones are not
 * tameable, so this is a trimmed down version of it.</p>
 */
public class CloneFollowOwnerGoal extends Goal {

    private final ShadowCloneEntity clone;
    private final double speedModifier;
    /** Distance at which the clone starts walking after its owner. */
    private final float startDistance;
    /** Distance at which it stops again. */
    private final float stopDistance;
    /** Distance at which it gives up walking and just teleports. */
    private final float teleportDistance;

    private Player owner;
    private int timeToRecalcPath;
    private float oldWaterCost;

    public CloneFollowOwnerGoal(ShadowCloneEntity clone, double speedModifier, float startDistance,
                                float stopDistance, float teleportDistance) {
        this.clone = clone;
        this.speedModifier = speedModifier;
        this.startDistance = startDistance;
        this.stopDistance = stopDistance;
        this.teleportDistance = teleportDistance;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Player owner = this.clone.getOwner();
        if (owner == null || owner.isSpectator() || owner.isDeadOrDying()) {
            return false;
        }
        // A meditating clone is not the caster's escort, it stays where it was summoned.
        if (this.clone.isMeditating()) {
            return false;
        }
        // Neither is a worker: it belongs to the field it was put down on.
        if (this.clone.isWorker()) {
            return false;
        }
        // Nor is a copy left behind by the shadow shuriken: it was thrown into the fight, possibly
        // a field away from its caster, and walking - let alone teleporting - back to them would
        // drag it out of the very place the technique put it. It holds its ground instead.
        if (this.clone.isHunter()) {
            return false;
        }
        // A copy that still has an enemy in front of it finishes that fight first. The melee goal
        // normally holds the movement flag, but it only re-checks its path every twenty ticks; in
        // those gaps this goal used to start and teleport the clone away from a mob that was still
        // standing there. See ShadowCloneEntity#isEngagedInFight.
        if (this.clone.distanceToSqr(owner) < (double) (this.startDistance * this.startDistance)) {
            return false;
        }
        if (this.clone.isEngagedInFight()) {
            return false;
        }
        this.owner = owner;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        // The caster can die, respawn or leave the dimension while this goal is running, and the
        // reference it started with would then point at a player who is no longer there. Reaching
        // for the current one every tick keeps the clone walking to its caster instead of to the
        // spot where the old body was left.
        Player current = this.clone.getOwner();
        if (current == null || current.isSpectator() || current.isDeadOrDying()
                || current.level() != this.clone.level()) {
            return false;
        }
        this.owner = current;
        // A fight picked up while the clone was on its way stops the recall: walk back to the
        // enemy with the melee goal instead of continuing to the caster.
        if (this.clone.isEngagedInFight()) {
            return false;
        }
        return this.clone.distanceToSqr(current) > (double) (this.stopDistance * this.stopDistance);
    }

    @Override
    public void start() {
        this.timeToRecalcPath = 0;
        this.oldWaterCost = this.clone.getPathfindingMalus(BlockPathTypes.WATER);
        this.clone.setPathfindingMalus(BlockPathTypes.WATER, 0.0f);
    }

    @Override
    public void stop() {
        this.owner = null;
        this.clone.getNavigation().stop();
        this.clone.setPathfindingMalus(BlockPathTypes.WATER, this.oldWaterCost);
    }

    @Override
    public void tick() {
        if (this.owner.getAbilities().flying || this.owner.isFallFlying()) {
            // Airborne copies look where they are gliding instead of locking eyes on the caster,
            // so a bobbing escort cloud reads as a group of individuals rather than clones on a
            // rail; a near-hover falls back to glancing at the caster.
            Vec3 motion = this.clone.getDeltaMovement();
            if (motion.lengthSqr() > 0.0004d) {
                this.clone.getLookControl().setLookAt(
                        this.clone.getX() + motion.x * 12.0d,
                        this.clone.getY() + this.clone.getBbHeight() * 0.7d + motion.y * 12.0d,
                        this.clone.getZ() + motion.z * 12.0d,
                        5.0f, (float) this.clone.getMaxHeadXRot());
            } else {
                this.clone.getLookControl().setLookAt(this.owner, 5.0f,
                        (float) this.clone.getMaxHeadXRot());
            }
        } else {
            this.clone.getLookControl().setLookAt(this.owner, 10.0f,
                    (float) this.clone.getMaxHeadXRot());
        }

        if (--this.timeToRecalcPath > 0) {
            return;
        }
        this.timeToRecalcPath = this.adjustedTickDelay(10);

        if (this.clone.isPassenger()) {
            return;
        }
        if (this.clone.distanceToSqr(this.owner) >= (double) (this.teleportDistance * this.teleportDistance)) {
            if (this.owner.getAbilities().flying || this.owner.isFallFlying()) {
                this.teleportToFlyingOwner();
            } else {
                this.teleportToOwner();
            }
        } else {
            this.clone.getNavigation().moveTo(this.owner, this.speedModifier);
        }
    }

    private void teleportToOwner() {
        // Prefer the clone's own escort slot so a squad recalled from a long run does not land in
        // one heap on the caster; the random fallback below covers walls and uneven ground.
        Vec3 slot = CloneExtendedArts.escortFormationPoint(this.clone, this.owner);
        int slotX = Mth.floor(slot.x);
        int slotZ = Mth.floor(slot.z);
        int baseY = this.owner.blockPosition().getY();
        for (int dy = 0; dy <= 2; dy++) {
            if (this.maybeTeleportTo(slotX, baseY + dy, slotZ)) {
                return;
            }
        }
        for (int dy = 1; dy <= 2; dy++) {
            if (this.maybeTeleportTo(slotX, baseY - dy, slotZ)) {
                return;
            }
        }
        BlockPos ownerPos = this.owner.blockPosition();
        for (int i = 0; i < 10; i++) {
            int x = ownerPos.getX() + this.clone.getRandom().nextInt(7) - 3;
            int y = ownerPos.getY() + this.clone.getRandom().nextInt(3) - 1;
            int z = ownerPos.getZ() + this.clone.getRandom().nextInt(7) - 3;
            if (this.maybeTeleportTo(x, y, z)) {
                return;
            }
        }
    }

    /**
     * Airborne recall: the old ground scan only accepted WALKABLE blocks, so a clone left behind by
     * a flying caster never teleported at all. Put it at its escort slot next to the caster in the
     * air (the flight traversal then takes over); fall back to nearby random air points if the slot
     * is inside terrain.
     */
    private void teleportToFlyingOwner() {
        Vec3 slot = CloneExtendedArts.escortFormationPoint(this.clone, this.owner);
        if (this.teleportToAirAndFly(slot)) {
            return;
        }
        for (double dy : new double[]{1.0d, 2.0d, -1.0d, 3.0d, 4.0d, 0.5d}) {
            if (this.teleportToAirAndFly(slot.add(0.0d, dy, 0.0d))) {
                return;
            }
        }
        for (int i = 0; i < 10; i++) {
            double angle = this.clone.getRandom().nextDouble() * Math.PI * 2.0d;
            double radius = 2.5d + this.clone.getRandom().nextDouble() * 2.0d;
            Vec3 candidate = this.owner.position().add(Math.cos(angle) * radius,
                    this.clone.getRandom().nextInt(3) - 1, Math.sin(angle) * radius);
            if (this.teleportToAirAndFly(candidate)) {
                return;
            }
        }
    }

    /** Air recall is for a caster who genuinely got away, so the copy resumes hovering there. */
    private boolean teleportToAirAndFly(Vec3 pos) {
        if (!this.maybeTeleportToAir(pos)) {
            return false;
        }
        CloneExtendedArts.beginTraversalFlight(this.clone);
        return true;
    }

    private boolean maybeTeleportToAir(Vec3 pos) {
        if (!this.clone.level().noCollision(this.clone,
                this.clone.getBoundingBox().move(pos.subtract(this.clone.position())))) {
            return false;
        }
        this.clone.moveTo(pos.x, pos.y, pos.z, this.clone.getYRot(), this.clone.getXRot());
        this.clone.setDeltaMovement(Vec3.ZERO);
        this.clone.getNavigation().stop();
        this.clone.fallDistance = 0.0f;
        return true;
    }

    private boolean maybeTeleportTo(int x, int y, int z) {
        BlockPos target = new BlockPos(x, y, z);
        if (!this.canTeleportTo(target)) {
            return false;
        }
        this.clone.moveTo((double) x + 0.5d, (double) y, (double) z + 0.5d,
                this.clone.getYRot(), this.clone.getXRot());
        this.clone.setDeltaMovement(Vec3.ZERO);
        CloneExtendedArts.stopTraversalFlight(this.clone);
        this.clone.getNavigation().stop();
        return true;
    }

    private boolean canTeleportTo(BlockPos pos) {
        if (WalkNodeEvaluator.getBlockPathTypeStatic(this.clone.level(), pos.mutable()) != BlockPathTypes.WALKABLE) {
            return false;
        }
        BlockPos offset = pos.subtract(this.clone.blockPosition());
        return this.clone.level().noCollision(this.clone, this.clone.getBoundingBox().move(offset));
    }
}
