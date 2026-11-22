package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.List;

/**
 * Makes a shadow clone answer a mob that has already picked the clone itself as its target.
 *
 * <p>Mobs can hunt clones natively now (see {@code mixin/common/NearestAttackableTargetGoalMixin}),
 * and that is exactly why this counterpart is needed: every other way a clone enters a fight starts
 * with a blow. Without this goal a zombie walks up to a clone with its eyes on it, and the clone
 * stands there until the first hit - which, at one point of health, is the whole fight. A mob that
 * has taken the clone as its target has picked the fight itself, so the clone may answer it.</p>
 *
 * <p>Workers are not special-cased here: the target still goes through
 * {@code ShadowCloneEntity#setTarget}, whose worker guard only lets self defence through, and a
 * worker that is hunting a mob's target is exactly that. Meditating clones are left out - they are
 * not guards, they sit where they were put, and their caster pays for the sitting.</p>
 */
public class CloneDefendSelfGoal extends Goal {

    /** How far around itself a clone looks for something that has marked it. */
    private static final int SEARCH_RANGE = 24;

    /** Ticks between sweeps; a clone does not have to look every tick to be quick about it. */
    private static final int SCAN_INTERVAL = 10;

    private final ShadowCloneEntity clone;
    private Mob aggressor;
    private int cooldown;

    public CloneDefendSelfGoal(ShadowCloneEntity clone) {
        this.clone = clone;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        if (this.clone.isMeditating()) {
            return false;
        }
        this.cooldown = SCAN_INTERVAL + this.clone.getRandom().nextInt(SCAN_INTERVAL);
        this.aggressor = this.findAggressor();
        return this.aggressor != null;
    }

    /**
     * The fight itself belongs to whoever holds the movement flag - the melee goal up close, the
     * ranged goal further out - so this goal only ever opens it and hands the target over. It keeps
     * looking while it is not running, which is what lets a clone notice the next mob that comes for
     * it after the last one is down.
     */
    @Override
    public void start() {
        this.clone.setTarget(this.aggressor);
        super.start();
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    /** @return the mob hunting this clone that is closest to it, or null if there is none. */
    private Mob findAggressor() {
        List<Mob> hunting = this.clone.level().getEntitiesOfClass(
                Mob.class, this.clone.getBoundingBox().inflate(SEARCH_RANGE), this::isHuntingClone);
        Mob nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Mob mob : hunting) {
            double distance = mob.distanceToSqr(this.clone);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = mob;
            }
        }
        return nearest;
    }

    /**
     * @return whether the candidate has taken this clone as its current target.
     *
     * <p>The line of sight check is the same one {@code CloneDefendOwnerGoal} uses: a mob behind a
     * wall can hold the clone as its target for as long as it likes and never arrive, and a clone
     * that went for it would stand at the wall swinging. The clone still reacts to anything that
     * actually hits it through {@code HurtByTargetGoal}, so nothing is lost when the aggressor is
     * behind cover - the fight just starts when it comes into view.</p>
     */
    private boolean isHuntingClone(Mob candidate) {
        return candidate != this.clone
                && candidate.isAlive()
                && !this.clone.isAlliedTo(candidate)
                && candidate.getTarget() == this.clone
                && this.clone.hasLineOfSight(candidate);
    }
}
