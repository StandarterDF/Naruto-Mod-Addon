package com.sekwah.narutoaddon.util;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Damage that keeps up with health bars the technique never chose.
 *
 * <p>On a vanilla-ish world a flat hit of twenty is a finisher; in a modpack that raises mob
 * health into the thousands it is a scratch. A late technique therefore deals the larger of two
 * numbers: its own flat hit, so normal mobs still die at the same pace, and a share of the
 * target's maximum health, so the same technique stays relevant against a body with a five-digit
 * health bar.</p>
 *
 * <p>Players are capped by an absolute number rather than by the share: percentage damage between
 * players turns every duel into "who casts the proc first", and a share large enough to matter
 * against a boss would delete a player outright. Non-player bodies get a generous absolute ceiling
 * too, so a raid boss is chipped rather than executed in one cast.</p>
 */
public final class ScalingDamage {

    private ScalingDamage() {
    }

    /**
     * @param target  the body being hit
     * @param flat    the technique's own damage, used when it is the larger number
     * @param share   fraction of the target's maximum health this hit takes
     * @param pveCap  absolute ceiling against non-player bodies; 0 or less disables the ceiling
     * @param pvpCap  absolute ceiling against players; 0 or less disables the ceiling
     * @return the damage to hand to {@code LivingEntity#hurt}
     */
    public static float percentOrFlat(LivingEntity target, float flat, float share,
                                      float pveCap, float pvpCap) {
        if (target == null || share <= 0.0f) {
            return flat;
        }
        float scaled = target.getMaxHealth() * share;
        float cap = target instanceof Player ? pvpCap : pveCap;
        if (cap > 0.0f) {
            scaled = Math.min(scaled, cap);
        }
        return Math.max(flat, scaled);
    }
}
