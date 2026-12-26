package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.List;

/**
 * Makes an impure summon cut off a mob that has already taken its owner as its target, before the
 * mob lands the first hit. This mirrors {@code CloneDefendOwnerGoal}: only a mob whose current
 * target is the owner counts, and only when it is visible, so the summon does not stand at a wall
 * swinging at something sealed in a cave.
 */
public class ImpureSummonDefendOwnerGoal extends Goal {

    private static final int SEARCH_RANGE = 16;
    private static final int SCAN_INTERVAL = 10;

    private final Mob summon;
    private Mob aggressor;
    private int cooldown;

    public ImpureSummonDefendOwnerGoal(Mob summon) {
        this.summon = summon;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        ServerPlayer owner = ImpureSummonAI.owner(this.summon);
        if (!ImpureSummonAI.isUsableOwner(owner, this.summon)) {
            return false;
        }
        this.cooldown = SCAN_INTERVAL + this.summon.getRandom().nextInt(SCAN_INTERVAL);
        if (this.summon.getTarget() instanceof Mob current && current.isAlive()
                && this.isHuntingOwner(current, owner)) {
            return false;
        }
        this.aggressor = this.findAggressor(owner);
        return this.aggressor != null;
    }

    @Override
    public void start() {
        this.summon.setTarget(this.aggressor);
        super.start();
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    private Mob findAggressor(ServerPlayer owner) {
        List<Mob> hunting = this.summon.level().getEntitiesOfClass(
                Mob.class, owner.getBoundingBox().inflate(SEARCH_RANGE),
                candidate -> this.isHuntingOwner(candidate, owner));
        List<Mob> guards = this.summon.level().getEntitiesOfClass(
                Mob.class, owner.getBoundingBox().inflate(SEARCH_RANGE),
                guard -> guard != this.summon && guard.isAlive() && guard.getTarget() != null
                        && guard.getTarget().isAlive() && this.isOwnerGuard(guard, owner));
        Mob best = null;
        double bestScore = Double.MAX_VALUE;
        for (Mob candidate : hunting) {
            double score = candidate.distanceToSqr(owner);
            for (Mob guard : guards) {
                if (guard.getTarget() == candidate) {
                    score += 64.0d;
                }
            }
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private boolean isHuntingOwner(Mob candidate, ServerPlayer owner) {
        return candidate != this.summon
                && candidate.isAlive()
                && ImpureSummonAI.isThreat(this.summon, candidate)
                && candidate.getTarget() == owner
                && this.summon.hasLineOfSight(candidate);
    }

    private boolean isOwnerGuard(Mob guard, ServerPlayer owner) {
        if (guard instanceof ShadowCloneEntity clone) {
            return clone.isOwnedBy(owner);
        }
        return ImpureResurrectionEvents.isSummon(guard)
                && owner.getUUID().equals(ImpureResurrectionEvents.summonOwner(guard));
    }
}
