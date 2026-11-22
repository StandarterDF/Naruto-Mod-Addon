package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.util.TargetGoalAccess;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes the owning mob and the follow distance of a target goal to other mixins.
 *
 * <p>Both members are declared here, in {@code TargetGoal}, which is why the accessor lives on this
 * class instead of the goal that needs it - Mixin will not shadow members inherited from a
 * superclass. See {@link TargetGoalAccess} and {@link NearestAttackableTargetGoalMixin}.</p>
 */
@Mixin(TargetGoal.class)
public abstract class TargetGoalAccessMixin implements TargetGoalAccess {

    @Shadow
    @Final
    protected Mob mob;

    @Shadow
    protected abstract double getFollowDistance();

    @Override
    public Mob narutoaddon$goalMob() {
        return this.mob;
    }

    @Override
    public double narutoaddon$goalFollowDistance() {
        return this.getFollowDistance();
    }
}
