package com.sekwah.narutoaddon.entity.ai;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.List;

/**
 * Answers a mob that has picked this impure summon as its target, and any living attacker that
 * just struck it. The clone counterpart is {@code CloneDefendSelfGoal} plus vanilla
 * {@code HurtByTargetGoal}, which are both replaced on a bound mob.
 */
public class ImpureSummonDefendSelfGoal extends Goal {

    private static final int SEARCH_RANGE = 24;
    private static final int SCAN_INTERVAL = 10;
    private static final double RETALIATE_RANGE = 48.0d;

    private final Mob summon;
    private LivingEntity threat;
    private int cooldown;
    private int lastHurtTimestamp;

    public ImpureSummonDefendSelfGoal(Mob summon) {
        this.summon = summon;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        LivingEntity current = this.summon.getTarget();
        if (current != null && ImpureSummonAI.isThreat(this.summon, current)) {
            return false;
        }
        LivingEntity attacker = this.summon.getLastHurtByMob();
        int timestamp = this.summon.getLastHurtByMobTimestamp();
        if (timestamp != this.lastHurtTimestamp && attacker != null
                && ImpureSummonAI.isThreat(this.summon, attacker)
                && this.summon.canAttack(attacker)
                && this.summon.distanceToSqr(attacker) <= RETALIATE_RANGE * RETALIATE_RANGE) {
            this.lastHurtTimestamp = timestamp;
            this.threat = attacker;
            return true;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        this.cooldown = SCAN_INTERVAL + this.summon.getRandom().nextInt(SCAN_INTERVAL);
        this.threat = this.findAggressor();
        return this.threat != null;
    }

    @Override
    public void start() {
        this.summon.setTarget(this.threat);
        super.start();
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    private LivingEntity findAggressor() {
        List<Mob> hunting = this.summon.level().getEntitiesOfClass(
                Mob.class, this.summon.getBoundingBox().inflate(SEARCH_RANGE), this::isHuntingSummon);
        Mob nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Mob mob : hunting) {
            double distance = mob.distanceToSqr(this.summon);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = mob;
            }
        }
        return nearest;
    }

    private boolean isHuntingSummon(Mob candidate) {
        return candidate != this.summon
                && candidate.isAlive()
                && ImpureSummonAI.isThreat(this.summon, candidate)
                && candidate.getTarget() == this.summon
                && this.summon.hasLineOfSight(candidate);
    }
}
