package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.abilities.jutsus.ParryAbility;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * A clone raising its blade the way its caster would.
 *
 * <p>Copies fight with the caster's weapons and the caster's training, so a caster who has learned
 * the parry has taught it to their clones too. The goal holds no {@link Goal.Flag}s: the blade is
 * raised without touching movement or look control, so the melee goal keeps swinging while the guard
 * is refreshed between blows.</p>
 *
 * <p>It keeps the guard up whenever the copy is in reach of what it is fighting, or was hit recently,
 * exactly the way a player holds the right mouse button through a fight. Whether the move is actually
 * allowed - node learned on the real body, sword in the copy's hand, stamina in the copy's own small
 * pool - is decided by {@link ParryAbility#raiseCloneGuard(ShadowCloneEntity)}, which refuses
 * silently, so this goal only has to ask often enough.</p>
 */
public class CloneBladeGuardGoal extends Goal {

    /** Keep the guard up this long after being hit, even with nothing left to fight. */
    private static final int HURT_MEMORY_TICKS = 20 * 3;

    /** How close the enemy has to be for the blade to be worth raising, in blocks. */
    private static final double GUARD_RANGE = 3.5d;

    private final ShadowCloneEntity clone;

    public CloneBladeGuardGoal(ShadowCloneEntity clone) {
        this.clone = clone;
    }

    @Override
    public boolean canUse() {
        return this.wantsGuardUp();
    }

    @Override
    public boolean canContinueToUse() {
        return this.wantsGuardUp();
    }

    @Override
    public void tick() {
        LivingEntity target = this.clone.getTarget();
        if (target != null) {
            // A parry faces the blow: the copy turns to what it is fighting while the blade is up.
            this.clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        }
        ParryAbility.raiseCloneGuard(this.clone);
    }

    /**
     * The blade is worth raising when there is a sword in hand, the copy is not busy shooting or
     * sitting in meditation, and there is something close enough to hit it - or something has just
     * hit it.
     */
    private boolean wantsGuardUp() {
        if (this.clone.isMeditating() || this.clone.isUsingRangedWeapon()) {
            return false;
        }
        if (!ParryAbility.hasSword(this.clone)) {
            return false;
        }
        if (this.clone.wantsToShoot()) {
            return false;
        }
        return this.enemyInReach() || this.recentlyHurt();
    }

    private boolean enemyInReach() {
        LivingEntity target = this.clone.getTarget();
        return target != null && target.isAlive()
                && this.clone.distanceToSqr(target) <= GUARD_RANGE * GUARD_RANGE;
    }

    private boolean recentlyHurt() {
        return this.clone.getLastHurtByMob() != null
                && this.clone.tickCount - this.clone.getLastHurtByMobTimestamp() <= HURT_MEMORY_TICKS;
    }
}
