package com.sekwah.narutoaddon.entity.ai;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

import java.util.EnumSet;

/** Makes an impure summon pile onto whatever its owner just attacked, like {@code CloneOwnerHurtTargetGoal}. */
public class ImpureSummonOwnerHurtTargetGoal extends Goal {

    private final Mob summon;
    private LivingEntity ownerHurt;
    private int lastHurtTimestamp;

    public ImpureSummonOwnerHurtTargetGoal(Mob summon) {
        this.summon = summon;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        ServerPlayer owner = ImpureSummonAI.owner(this.summon);
        if (!ImpureSummonAI.isUsableOwner(owner, this.summon)) {
            return false;
        }
        this.ownerHurt = owner.getLastHurtMob();
        int timestamp = owner.getLastHurtMobTimestamp();
        return timestamp != this.lastHurtTimestamp
                && this.ownerHurt != null
                && this.ownerHurt.isAlive()
                && ImpureSummonAI.isThreat(this.summon, this.ownerHurt)
                && this.summon.canAttack(this.ownerHurt)
                && TargetingConditions.DEFAULT.test(this.summon, this.ownerHurt);
    }

    @Override
    public void start() {
        this.summon.setTarget(this.ownerHurt);
        ServerPlayer owner = ImpureSummonAI.owner(this.summon);
        if (owner != null) {
            this.lastHurtTimestamp = owner.getLastHurtMobTimestamp();
        }
        super.start();
    }
}
