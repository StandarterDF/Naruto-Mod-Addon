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
 * <p>The share is paid as it is written (no percentage is scaled down for a bigger bar), but one
 * hit never pays more than {@link #PERCENT_CAP} points of percentage damage. The ceiling was added
 * at the owner's order on 09.12.2026, after the rasenshuriken was switched to
 * flat + share and a full-charge throw turned out to delete bosses with any health bar at all: with
 * no ceiling a late art is not "still relevant against a big body", it is an execution on every
 * body. The cap bounds the percentage part only; the flat part of a technique is never cut, and
 * {@link #percentOrFlat} still takes the larger of the two, so the ceiling can never make a
 * technique hit softer than its own written number.</p>
 */
public final class ScalingDamage {

    /**
     * No single hit pays more than this many points of percentage damage, however large the bar.
     * A 400-health mobpack witch (16 % = 64) is nowhere near it; a 5000-health boss stops here.
     */
    public static final float PERCENT_CAP = 250.0f;

    private ScalingDamage() {
    }

    /**
     * The percentage part of one hit: the share of the target's maximum health, bounded by
     * {@link #PERCENT_CAP}. Every place that turns a maximum health bar into damage goes through
     * here, so the ceiling is one number instead of one per technique.
     *
     * @param target the body being hit
     * @param share  fraction of the target's maximum health the hit would take
     * @return {@code min(PERCENT_CAP, maximum health * share)}, or 0 when there is no share
     */
    public static float shareDamage(LivingEntity target, float share) {
        if (target == null || share <= 0.0f) {
            return 0.0f;
        }
        return Math.min(PERCENT_CAP, target.getMaxHealth() * share);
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
        return Math.max(flat, shareDamage(target, share));
    }

    /**
     * The same idea for an art that lands many times in one burst. Here the flat hit is <em>added</em>
     * to the share instead of competing with it: a storm of small cuts against a modpack body has to
     * pay both, or a big health bar turns every cut back into the same few points and the whole art
     * into a scratch. The share of a single cut is small for exactly this reason - the total is what
     * the storm is worth. The share itself is still bounded by {@link #PERCENT_CAP}.
     *
     * @param target the body being hit
     * @param flat   the technique's own damage for this hit
     * @param share  fraction of the target's maximum health this hit takes
     * @return {@code flat + min(PERCENT_CAP, maximum health * share)}
     */
    public static float percentPlusFlat(LivingEntity target, float flat, float share) {
        if (target == null || share <= 0.0f) {
            return flat;
        }
        return flat + shareDamage(target, share);
    }
}
