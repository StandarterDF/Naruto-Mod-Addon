package com.sekwah.narutoaddon.util;

import net.minecraft.world.entity.Mob;

/**
 * Read access to the members a target goal inherits from {@code TargetGoal}.
 *
 * <p>Mixin refuses {@code @Shadow} on members that are not declared in the annotated target class
 * itself ({@code "@Shadow method getFollowDistance ... was not located in the target class"} on
 * apply), so {@code NearestAttackableTargetGoalMixin} cannot reach the owning mob or the follow
 * distance directly. This accessor is mixed into {@code TargetGoal}, where both members are
 * declared, and {@code TargetGoalAccessMixin} implements it.</p>
 *
 * <p>Deliberately outside the {@code com.sekwah.narutoaddon.mixin} package: Mixin owns that package
 * and refuses to let a transformed class reference anything in it directly
 * ({@code IllegalClassLoadError: ... is in a defined mixin package ... and cannot be referenced
 * directly}).</p>
 */
public interface TargetGoalAccess {

    /** @return the mob this target goal belongs to. */
    Mob narutoaddon$goalMob();

    /** @return the follow distance of the owning mob, the same number the goal searches within. */
    double narutoaddon$goalFollowDistance();
}
