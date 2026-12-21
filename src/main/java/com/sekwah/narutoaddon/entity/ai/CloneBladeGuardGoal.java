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
    public void start() {
        LivingEntity target = this.clone.getTarget();
        WorkerTrace.state(this.clone, "BLADE_GUARD",
                "technique=blade_guard target="
                        + (target == null ? "?" : target.getName().getString()));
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
        return CloneCombatAI.wantsBladeGuard(this.clone);
    }
}
