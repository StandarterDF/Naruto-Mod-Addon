package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Raises the shield a clone copied from its caster while it is fighting.
 *
 * <p>Mobs never block in vanilla, so this simply holds the offhand shield up. That is enough for the
 * vanilla damage code to do the rest: a blocked hit costs the shield some durability and deals no
 * damage, which is what keeps a one health clone alive.</p>
 *
 * <p>The goal deliberately has no {@link Goal.Flag}s, so it can run next to the melee and ranged
 * goals without stealing their movement or look control.</p>
 */
public class CloneUseShieldGoal extends Goal {

    private final ShadowCloneEntity clone;

    public CloneUseShieldGoal(ShadowCloneEntity clone) {
        this.clone = clone;
    }

    @Override
    public boolean canUse() {
        return this.wantsShieldUp();
    }

    @Override
    public boolean canContinueToUse() {
        return this.wantsShieldUp();
    }

    /**
     * A clone blocks whenever its tactical brain says the shield is worth it: close to a target,
     * recently hit, and not committed to a ranged-weapon draw. A thrown kunai does not use the
     * offhand, so a skirmisher may keep its shield up while throwing.
     */
    private boolean wantsShieldUp() {
        return CloneCombatAI.wantsShieldUp(this.clone);
    }

    @Override
    public void start() {
        LivingEntity target = this.clone.getTarget();
        WorkerTrace.state(this.clone, "SHIELD_UP",
                "target=" + (target == null ? "?" : target.getName().getString()));
    }

    @Override
    public void tick() {
        LivingEntity target = this.clone.getTarget();
        if (target != null) {
            // A shield only blocks hits from the front.
            this.clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        }
        // Raise it again if the ranged goal put it down on its way out. Never replace an active
        // ranged-weapon use with the shield: the combat brain already turns this goal off while a
        // bow or trident is being charged.
        if (!this.clone.isUsingShield()
                && !(this.clone.isUsingItem() && this.clone.isUsingRangedWeapon())) {
            this.clone.startUsingItem(InteractionHand.OFF_HAND);
        }
    }

    @Override
    public void stop() {
        if (this.clone.isUsingShield()) {
            this.clone.stopUsingItem();
        }
        super.stop();
    }
}
