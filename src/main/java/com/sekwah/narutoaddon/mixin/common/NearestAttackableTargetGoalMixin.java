package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.TargetGoalAccess;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Lets every goal that hunts players hunt shadow clones the same way.
 *
 * <p>Mobs never picked clones as targets because a clone is not a {@link Player} - it is its own
 * {@code PathfinderMob} - and every vanilla target goal scans for exactly one class: {@code
 * getNearestPlayer} for {@code NearestAttackableTargetGoal<Player>} bodies, {@code getEntitiesOfClass}
 * for the rest. A clone only ever entered a fight by hitting something first, which made {@code
 * HurtByTargetGoal} hand it to the mob as a plain retaliation target. Walking past a mob, standing
 * between it and its goal, or luring it off a caster did nothing.</p>
 *
 * <p>This hooks the moment a player-hunting goal has looked around and found nobody: the search is
 * repeated for {@link ShadowCloneEntity} with the goal's own {@code TargetingConditions}. That is
 * deliberate - range, line of sight, invisibility, and the per-mob selector all stay exactly as they
 * are, so a zombified piglin still only goes for a clone while it is angry (its selector refuses a
 * clone otherwise), a bee only while it is angry at somebody, a polar bear only next to its cubs,
 * and a shulker keeps its flattened search box. Goals that target something broader than a player
 * ({@code LivingEntity}, {@code Villager}, {@code IronGolem}) are left alone: they have their own
 * reasons to exclude bodies and never had the caster in their sights either.</p>
 *
 * <p>A player still wins when both are in range, because the clone search only runs when the
 * original search came back empty - the caster stays the real quarry, the copies are simply valid
 * targets of their own instead of invisible to mob AI.</p>
 */
@Mixin(NearestAttackableTargetGoal.class)
public abstract class NearestAttackableTargetGoalMixin {

    @Shadow
    protected Class<?> targetType;

    @Shadow
    protected LivingEntity target;

    @Shadow
    protected TargetingConditions targetConditions;

    @Shadow
    protected abstract AABB getTargetSearchArea(double distance);

    @Inject(method = "findTarget", at = @At("RETURN"))
    private void narutoaddon$huntClonesToo(CallbackInfo ci) {
        if (this.target != null || !NarutoConfig.mobsTargetClones) {
            return;
        }
        // Only goals that are after players: everything else is a different kind of hunt.
        if (!Player.class.isAssignableFrom(this.targetType)) {
            return;
        }
        // The owning mob and its follow distance live on TargetGoal, which Mixin will not let this
        // class shadow (see TargetGoalAccessMixin).
        TargetGoalAccess goal = (TargetGoalAccess) (Object) this;
        Mob mob = goal.narutoaddon$goalMob();
        if (mob.level().isClientSide) {
            return;
        }
        AABB area = this.getTargetSearchArea(goal.narutoaddon$goalFollowDistance());
        List<ShadowCloneEntity> clones = mob.level().getEntitiesOfClass(ShadowCloneEntity.class, area);
        if (clones.isEmpty()) {
            return;
        }
        this.target = mob.level().getNearestEntity(clones, this.targetConditions, mob,
                mob.getX(), mob.getEyeY(), mob.getZ());
    }
}
