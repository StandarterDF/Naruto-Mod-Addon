package com.sekwah.narutoaddon.entity.ai;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

import java.util.EnumSet;

/** Makes an impure summon jump in when someone hits its owner, like {@code CloneOwnerHurtByTargetGoal}. */
public class ImpureSummonOwnerHurtByTargetGoal extends Goal {

    private final Mob summon;
    private LivingEntity ownerHurtBy;
    private int lastHurtTimestamp;

    public ImpureSummonOwnerHurtByTargetGoal(Mob summon) {
        this.summon = summon;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        ServerPlayer owner = ImpureSummonAI.owner(this.summon);
        if (!ImpureSummonAI.isUsableOwner(owner, this.summon)) {
            return false;
        }
        this.ownerHurtBy = owner.getLastHurtByMob();
        int timestamp = owner.getLastHurtByMobTimestamp();
        return timestamp != this.lastHurtTimestamp
                && this.ownerHurtBy != null
                && this.ownerHurtBy.isAlive()
                && ImpureSummonAI.isThreat(this.summon, this.ownerHurtBy)
                && this.summon.canAttack(this.ownerHurtBy)
                && TargetingConditions.DEFAULT.test(this.summon, this.ownerHurtBy);
    }

    @Override
    public void start() {
        this.summon.setTarget(this.ownerHurtBy);
        ServerPlayer owner = ImpureSummonAI.owner(this.summon);
        if (owner != null) {
            this.lastHurtTimestamp = owner.getLastHurtByMobTimestamp();
        }
        super.start();
    }
}
