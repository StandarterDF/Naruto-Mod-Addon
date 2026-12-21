package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Keeps a posted guard at the spot it was summoned on.
 *
 * <p>While no hostile target is present the goal holds the movement flag so the ordinary random
 * stroll cannot wander the guard away from its post. If combat dragged it off (or a blow knocked it
 * back), it walks straight back to its post and stands there. The moment a target appears the goal
 * yields the movement flag to the normal melee/ranged combat goals; once the fight ends it starts
 * again and brings the guard home.</p>
 */
public class WorkerGuardGoal extends Goal {

    private static final double POST_RETURN_SQR = 4.0d;
    private static final double POST_ARRIVED_SQR = 1.5d;
    private static final int REPATH_TICKS = 20;

    private final ShadowCloneEntity worker;
    private int repathTicks;

    public WorkerGuardGoal(ShadowCloneEntity worker) {
        this.worker = worker;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private boolean isMyJob() {
        return this.worker.isWorker() && this.worker.getWorkerJob() == WorkerJob.GUARD
                && !this.worker.level().isClientSide;
    }

    @Override
    public boolean canUse() {
        return this.isMyJob() && this.worker.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return this.isMyJob() && this.worker.getTarget() == null;
    }

    @Override
    public void start() {
        this.repathTicks = 0;
    }

    @Override
    public void stop() {
        this.worker.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        BlockPos home = this.worker.getWorkerHome();
        if (home == null) {
            this.worker.getNavigation().stop();
            WorkerTrace.state(this.worker, "GUARDING", "home=?");
            return;
        }
        Vec3 post = Vec3.atCenterOf(home);
        double distanceSqr = this.worker.distanceToSqr(post);
        if (distanceSqr <= POST_ARRIVED_SQR) {
            this.worker.getNavigation().stop();
            WorkerTrace.state(this.worker, "GUARDING", "home=" + home.toShortString());
            return;
        }
        if (distanceSqr <= POST_RETURN_SQR) {
            this.worker.getNavigation().stop();
            return;
        }
        WorkerTrace.state(this.worker, "GUARD_RETURNING", "home=" + home.toShortString());
        if (--this.repathTicks <= 0) {
            this.repathTicks = REPATH_TICKS;
            this.worker.getNavigation().moveTo(home.getX() + 0.5d, home.getY(),
                    home.getZ() + 0.5d, 1.1d);
        }
    }
}
