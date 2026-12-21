package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.List;

/**
 * Makes a copy left by the shadow shuriken look for a fight of its own instead of waiting for one.
 *
 * <p>Every other clone in the mod is reactive: it answers what struck it, what struck its caster or
 * what its caster struck, and otherwise walks beside the caster. A copy thrown into a crowd has
 * none of that to work with - its caster is a field away and nothing has happened to anybody yet -
 * so without this goal it just turns round and runs back to its caster, which is the opposite of
 * what the technique is for.</p>
 *
 * <p>Only hostile bodies count: anything wearing the vanilla {@link Enemy} mark, which is every
 * zombie, skeleton, creeper, slime and the rest of the hostile roster. Animals, villagers, the
 * caster's friends and other clones are left alone, so a hunter thrown into a village does not
 * turn it into a slaughter.</p>
 */
public class CloneHuntHostileGoal extends Goal {

    /** How far around itself a hunter looks for something worth fighting. */
    private static final int SEARCH_RANGE = 24;

    /** Ticks between sweeps; a hunter does not have to look every tick to be quick about it. */
    private static final int SCAN_INTERVAL = 10;

    private final ShadowCloneEntity clone;
    private LivingEntity prey;
    private int cooldown;

    public CloneHuntHostileGoal(ShadowCloneEntity clone) {
        this.clone = clone;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (!this.clone.isHunter()) {
            return false;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        this.cooldown = SCAN_INTERVAL + this.clone.getRandom().nextInt(SCAN_INTERVAL);
        // Stick to the fight already in progress. Re-selecting the nearest hostile every scan made
        // a hunter flip targets whenever another mob drifted a block closer; only look for a new
        // prey when the current one is dead, gone or no longer reachable.
        LivingEntity current = this.clone.getTarget();
        if (this.isStillGoodPrey(current)) {
            return false;
        }
        if (current != null) {
            this.clone.setTarget(null);
        }
        this.prey = this.findPrey();
        return this.prey != null;
    }

    /** @return whether the hunter should keep the target it already has. */
    private boolean isStillGoodPrey(LivingEntity candidate) {
        if (candidate == null || candidate == this.clone || !candidate.isAlive()
                || candidate.level() != this.clone.level()) {
            return false;
        }
        if (!(candidate instanceof Enemy)) {
            return false;
        }
        Player owner = this.clone.getOwner();
        if (this.clone.isAlliedTo(candidate) || Friends.areFriends(owner, candidate)) {
            return false;
        }
        double range = SEARCH_RANGE * 1.75d;
        return this.clone.distanceToSqr(candidate) <= range * range
                && this.clone.hasLineOfSight(candidate);
    }

    /**
     * The fight itself belongs to whoever holds the movement flag - the melee goal up close, the
     * ranged goal further out - so this goal only ever opens it and hands the target over. It keeps
     * looking while it is not running, which is what lets a hunter find the next body once the last
     * one is down.
     */
    @Override
    public void start() {
        this.clone.setTarget(this.prey);
        super.start();
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    /** @return a hostile body to hunt, preferring one that no nearby clone is already fighting. */
    private LivingEntity findPrey() {
        Player owner = this.clone.getOwner();
        List<LivingEntity> found = this.clone.level().getEntitiesOfClass(
                LivingEntity.class, this.clone.getBoundingBox().inflate(SEARCH_RANGE),
                candidate -> this.isPrey(owner, candidate));
        List<ShadowCloneEntity> siblings = this.clone.level().getEntitiesOfClass(
                ShadowCloneEntity.class, this.clone.getBoundingBox().inflate(SEARCH_RANGE * 2.0d),
                sibling -> sibling != this.clone && sibling.isAlive() && sibling.isOwnedBy(owner)
                        && sibling.getTarget() != null && sibling.getTarget().isAlive());

        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity candidate : found) {
            int alreadyEngaged = 0;
            for (ShadowCloneEntity sibling : siblings) {
                if (sibling.getTarget() == candidate) {
                    alreadyEngaged++;
                }
            }
            // One extra targeter is worth about ten blocks of distance: a hunter walks a little
            // farther to hit a fresh target instead of piling onto the same zombie as four others.
            double score = candidate.distanceToSqr(this.clone) + alreadyEngaged * 100.0d;
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * @return whether the candidate is a hostile body the hunter may go for. The line of sight
     *     check keeps it from walking into a wall after something it cannot reach: a zombie in a
     *     sealed cave is a fight that never starts, and a hunter standing at the rock swinging at
     *     nothing is worse than one looking for the next body in the open.
     */
    private boolean isPrey(Player owner, LivingEntity candidate) {
        return candidate instanceof Enemy
                && candidate != this.clone
                && candidate.isAlive()
                && !this.clone.isAlliedTo(candidate)
                && !Friends.areFriends(owner, candidate)
                && this.clone.hasLineOfSight(candidate);
    }
}
