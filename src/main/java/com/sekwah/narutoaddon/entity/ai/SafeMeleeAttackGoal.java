package com.sekwah.narutoaddon.entity.ai;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/**
 * Vanilla melee behaviour for mobs that may not have an attack damage attribute.
 *
 * <p>{@link MeleeAttackGoal} inherits movement, reach and swing timing, but its hit delivery calls
 * {@code Mob#doHurtTarget}, which reads {@code generic.attack_damage} and throws when the attribute
 * is missing. Passive animals (cow, pig, sheep, chicken, villager) never register that attribute, so
 * a melee goal installed on them - a mob's henge disguise or a passive impure summon - crashes the
 * server the first time the mob reaches its target.</p>
 *
 * <p>This goal keeps the vanilla pathing and cooldown logic and replaces only the hit itself: the
 * attribute value is used when the mob has one, otherwise the caller-supplied fallback damage is
 * dealt through the ordinary {@code LivingEntity#hurt} path.</p>
 */
public class SafeMeleeAttackGoal extends MeleeAttackGoal {

    private final float fallbackDamage;

    public SafeMeleeAttackGoal(PathfinderMob mob, double speedModifier,
                               boolean followTargetEvenIfNotSeen, float fallbackDamage) {
        super(mob, speedModifier, followTargetEvenIfNotSeen);
        this.fallbackDamage = fallbackDamage;
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target, double distanceToTargetSqr) {
        double reachSqr = this.getAttackReachSqr(target);
        if (distanceToTargetSqr > reachSqr || !this.isTimeToAttack()) {
            return;
        }
        this.resetAttackCooldown();
        this.mob.swing(InteractionHand.MAIN_HAND);
        float damage = this.fallbackDamage;
        AttributeInstance attackDamage = this.mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attackDamage != null) {
            damage = (float) attackDamage.getValue();
        }
        if (damage > 0.0f) {
            target.hurt(this.mob.damageSources().mobAttack(this.mob), damage);
            this.mob.setLastHurtMob(target);
        }
    }
}
