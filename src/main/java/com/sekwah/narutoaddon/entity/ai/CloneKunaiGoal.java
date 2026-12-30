package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Throws the kunai a clone copied from its caster's pouch when the tactical brain says it is
 * worthwhile.
 *
 * <p>The goal carries no {@link Goal.Flag}s, so it never steals movement or look control from the
 * melee or ranged goal: it is a one-shot action that checks its conditions, throws once, and gets
 * out of the way. The pacing (at most one blade per squad every 1.1 seconds, at least 1.5 seconds
 * between throws by the same copy) lives in {@link CloneCombatAI}.</p>
 */
public class CloneKunaiGoal extends Goal {

    private final ShadowCloneEntity clone;

    public CloneKunaiGoal(ShadowCloneEntity clone) {
        this.clone = clone;
    }

    @Override
    public boolean canUse() {
        return CloneCombatAI.shouldThrowKunai(this.clone)
                || CloneCombatAI.canConsiderMinatoTeleport(this.clone);
    }

    @Override
    public boolean canContinueToUse() {
        // One decision is one throw; the cooldown is written in start(), so the next tick evaluates
        // the situation afresh instead of holding a stale running goal.
        return false;
    }

    @Override
    public void start() {
        // A clone carrying Minato's kunai may fly to a blade it already planted near the target.
        // The roll fails most of the time; when it does, the clone may still make its normal throw.
        if (CloneCombatAI.canConsiderMinatoTeleport(this.clone)
                && CloneCombatAI.rollMinatoTeleport(this.clone)) {
            if (this.clone.teleportToOwnMinatoKunai()) {
                CloneCombatAI.onMinatoTeleported(this.clone);
            }
            return;
        }
        if (!CloneCombatAI.shouldThrowKunai(this.clone)) {
            return;
        }
        LivingEntity target = this.clone.getTarget();
        if (target == null) {
            return;
        }
        if (!CloneCombatAI.isShotLineClear(this.clone, target)) {
            CloneCombatAI.delayKunaiAfterBlockedShot(this.clone);
            return;
        }
        this.clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        if (this.clone.isHoldingMinatoKunai()) {
            this.clone.throwMinatoKunaiAt(target);
        } else {
            this.clone.throwKunaiAt(target);
        }
        CloneCombatAI.onKunaiThrown(this.clone);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }
}
