package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.List;

/**
 * Makes a posted worker guard look for hostile mobs around its post on its own.
 *
 * <p>Unlike other workers, which only ever hit back after being struck, a guard is expected to
 * protect the place it was posted at. It scans around the summoning post for {@link Enemy} bodies
 * and hands one to the normal combat goals. When the target dies, runs away past the post's leash or
 * stops being hostile, the guard target is cleared and {@link WorkerGuardGoal} walks it home.</p>
 */
public class CloneGuardHostileGoal extends Goal {

    private static final int SEARCH_RANGE = 16;
    private static final double HOME_LEASH_SQR = 28.0d * 28.0d;
    private static final int SCAN_INTERVAL = 10;

    private final ShadowCloneEntity guard;
    private LivingEntity prey;
    private int cooldown;

    public CloneGuardHostileGoal(ShadowCloneEntity guard) {
        this.guard = guard;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    private boolean isGuard() {
        return this.guard.isWorker() && this.guard.getWorkerJob() == WorkerJob.GUARD
                && !this.guard.level().isClientSide;
    }

    @Override
    public boolean canUse() {
        if (!this.isGuard()) {
            return false;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        this.cooldown = SCAN_INTERVAL;
        LivingEntity current = this.guard.getTarget();
        if (current != null) {
            if (this.isStillGoodPrey(current)) {
                return false;
            }
            this.guard.setGuardTarget(null);
        }
        this.prey = this.findPrey();
        return this.prey != null;
    }

    @Override
    public void start() {
        this.guard.setGuardTarget(this.prey);
        WorkerTrace.state(this.guard, "GUARD_ENGAGE",
                "prey=" + (this.prey == null ? "?" : this.prey.getName().getString()));
        super.start();
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    private boolean isStillGoodPrey(LivingEntity candidate) {
        if (candidate == null || candidate == this.guard || !candidate.isAlive()
                || candidate.level() != this.guard.level() || !(candidate instanceof Enemy)) {
            return false;
        }
        if (this.guard.isAlliedTo(candidate)
                || Friends.areFriends(this.guard.getOwner(), candidate)) {
            return false;
        }
        BlockPos home = this.guard.getWorkerHome();
        if (home != null && candidate.blockPosition().distSqr(home) > HOME_LEASH_SQR) {
            return false;
        }
        return this.guard.distanceToSqr(candidate) <= 48.0d * 48.0d;
    }

    private LivingEntity findPrey() {
        BlockPos home = this.guard.getWorkerHome();
        BlockPos center = home != null ? home : this.guard.blockPosition();
        AABB box = new AABB(center).inflate(SEARCH_RANGE);
        Player owner = this.guard.getOwner();
        List<Mob> found = this.guard.level().getEntitiesOfClass(Mob.class, box,
                candidate -> candidate instanceof Enemy && candidate.isAlive()
                        && candidate != this.guard
                        && !this.guard.isAlliedTo(candidate)
                        && !Friends.areFriends(owner, candidate)
                        && this.guard.hasLineOfSight(candidate));
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Mob candidate : found) {
            double score = candidate.blockPosition().distSqr(center);
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }
}
