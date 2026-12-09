package com.sekwah.narutoaddon.util;

import net.minecraft.world.entity.LivingEntity;

/**
 * Damage that keeps up with health bars the technique never chose.
 *
 * <p>On a vanilla-ish world a flat hit of twenty is a finisher; in a modpack that raises mob
 * health into the thousands it is a scratch. A late technique therefore deals the larger of two
 * numbers: its own flat hit, so normal mobs still die at the same pace, and a share of the
 * target's maximum health, so the same technique stays relevant against a body with a five-digit
 * health bar.</p>
 *
 * <p>The share is paid in full: there is no absolute ceiling. A ceiling turned every late art into
 * a fixed number again as soon as a target was big enough, which is the exact problem the share
 * exists to solve. Balance is carried by the share itself and by how rarely the art can land, not by
 * a hidden cap.</p>
 */
public final class ScalingDamage {

    private ScalingDamage() {
    }

    /**
     * @param target the body being hit
     * @param flat   the technique's own damage, used when it is the larger number
     * @param share  fraction of the target's maximum health this hit takes
     * @return the damage to hand to {@code LivingEntity#hurt}
     */
    public static float percentOrFlat(LivingEntity target, float flat, float share) {
        if (target == null || share <= 0.0f) {
            return flat;
        }
        return Math.max(flat, target.getMaxHealth() * share);
    }

    /**
     * The same idea for an art that lands many times in one burst. Here the flat hit is <em>added</em>
     * to the share instead of competing with it: a storm of small cuts against a modpack body has to
     * pay both, or a big health bar turns every cut back into the same few points and the whole art
     * into a scratch. The share of a single cut is small for exactly this reason - the total is what
     * the storm is worth.
     *
     * @param target the body being hit
     * @param flat   the technique's own damage for this hit
     * @param share  fraction of the target's maximum health this hit takes
     * @return {@code flat + maximum health * share}
     */
    public static float percentPlusFlat(LivingEntity target, float flat, float share) {
        if (target == null || share <= 0.0f) {
            return flat;
        }
        return flat + target.getMaxHealth() * share;
    }
}
