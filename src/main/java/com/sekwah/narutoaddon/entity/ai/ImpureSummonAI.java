package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Shared behaviour of an impure summon: its owner lookup, what it may fight, and the clone-like
 * goals installed on it.
 *
 * <p>Summons are ordinary vanilla mobs, so they arrive with their own target selectors: a zombie
 * goes after villagers and players, an untamed wolf after sheep. Those selectors are replaced as
 * soon as a mob is bound, and the mob receives the same reactive target goals a shadow clone has:
 * answer what struck it, step in front of a mob hunting the owner, answer what struck the owner and
 * pile onto what the owner struck. It also gets a follow goal, so it walks and teleports after its
 * owner instead of wandering off. The {@code LivingChangeTargetEvent} gate in
 * {@code ImpureResurrectionEvents} backs this up for brain-driven and modded mobs that set targets
 * without a goal selector.</p>
 */
public final class ImpureSummonAI {

    /** A summon only counts as fighting while its enemy is close and in sight, like a clone. */
    private static final double ENGAGED_LEASH = 32.0d;
    private static final double ENGAGED_REACH = 4.0d;

    /** Hit of a passive summon whose mob type has no attack damage attribute. */
    private static final float PASSIVE_SUMMON_DAMAGE = 2.0f;

    /** Who already received the summon goals; a reloaded entity is a new instance and gets them again. */
    private static final Set<Mob> ATTACHED = Collections.newSetFromMap(new WeakHashMap<>());

    private ImpureSummonAI() {
    }

    @Nullable
    public static ServerPlayer owner(Mob summon) {
        UUID ownerId = ImpureResurrectionEvents.summonOwner(summon);
        if (ownerId == null) {
            return null;
        }
        MinecraftServer server = summon.level().getServer();
        return server == null ? null : server.getPlayerList().getPlayer(ownerId);
    }

    public static boolean isUsableOwner(@Nullable Player owner, Mob summon) {
        return owner instanceof ServerPlayer
                && owner.isAlive()
                && !owner.isDeadOrDying()
                && !owner.isSpectator()
                && owner.level() == summon.level();
    }

    /** @return whether {@code candidate} is on the summon's own side and must never be attacked. */
    public static boolean isAlly(Mob summon, @Nullable Entity candidate) {
        return candidate == null || candidate == summon
                || ImpureResurrectionEvents.isAllyOfSummon(summon, candidate)
                || Friends.isOwnSide(summon, candidate);
    }

    /** @return whether {@code candidate} is a living enemy the summon could pick as a target. */
    public static boolean isThreat(Mob summon, @Nullable LivingEntity candidate) {
        if (candidate == null || candidate == summon || !candidate.isAlive()
                || candidate.level() != summon.level()) {
            return false;
        }
        if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return !isAlly(summon, candidate);
    }

    /** @return whether the summon is still busy with a reachable enemy, so following can wait. */
    public static boolean isEngagedInFight(Mob summon) {
        LivingEntity target = summon.getTarget();
        if (target == null || !target.isAlive() || target.level() != summon.level()) {
            return false;
        }
        double distanceSqr = summon.distanceToSqr(target);
        if (distanceSqr > ENGAGED_LEASH * ENGAGED_LEASH) {
            return false;
        }
        return distanceSqr <= ENGAGED_REACH * ENGAGED_REACH || summon.hasLineOfSight(target);
    }

    /**
     * Gate for target changes made outside the summon's own goals. A summon may only target
     * something that is actively threatening it or its owner: the mob that just struck it, a mob
     * that took the owner or the summon as its target, the owner's attacker, or whatever the owner
     * just hit.
     */
    public static boolean isAllowedTargetChange(Mob summon, @Nullable LivingEntity candidate) {
        if (candidate == null) {
            return true;
        }
        if (!isThreat(summon, candidate)) {
            return false;
        }
        if (candidate == summon.getTarget() || candidate == summon.getLastHurtByMob()) {
            return true;
        }
        ServerPlayer owner = owner(summon);
        if (owner != null && owner.level() == summon.level()) {
            if (candidate == owner.getLastHurtByMob() || candidate == owner.getLastHurtMob()) {
                return true;
            }
            if (candidate instanceof Mob mob && mob.getTarget() == owner) {
                return true;
            }
        }
        return candidate instanceof Mob mob && mob.getTarget() == summon;
    }

    /**
     * Replaces the mob's own target selectors with clone-like reactive ones and adds the follow
     * goal. Safe to call repeatedly; it only changes an entity the first time it sees it.
     */
    public static void ensureGoals(Mob summon) {
        if (summon.level().isClientSide || !ImpureResurrectionEvents.isSummon(summon)
                || summon instanceof ShadowCloneEntity) {
            return;
        }
        if (!ATTACHED.add(summon)) {
            return;
        }
        summon.targetSelector.removeAllGoals(goal -> true);
        summon.targetSelector.addGoal(1, new ImpureSummonDefendSelfGoal(summon));
        summon.targetSelector.addGoal(2, new ImpureSummonDefendOwnerGoal(summon));
        summon.targetSelector.addGoal(3, new ImpureSummonOwnerHurtByTargetGoal(summon));
        summon.targetSelector.addGoal(4, new ImpureSummonOwnerHurtTargetGoal(summon));
        // Passive walkers without a combat goal of their own (cows, pigs and the like) still need
        // something to swing with when they step in for the owner. Hostile mobs keep their own
        // special attacks (creeper swell, slime hop, evoker spells) instead of gaining a punch.
        if (summon instanceof PathfinderMob walker && !(summon instanceof Enemy)
                && !hasMeleeGoalBefore(summon, 5)) {
            summon.goalSelector.addGoal(4,
                    new SafeMeleeAttackGoal(walker, 1.15d, true, PASSIVE_SUMMON_DAMAGE));
        }
        summon.goalSelector.addGoal(5, new ImpureSummonFollowOwnerGoal(summon, 1.15d, 10.0f, 2.5f, 20.0f));
    }

    private static boolean hasMeleeGoalBefore(Mob mob, int priority) {
        for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
            if (wrapped.getPriority() < priority && wrapped.getGoal() instanceof MeleeAttackGoal) {
                return true;
            }
        }
        return false;
    }
}
