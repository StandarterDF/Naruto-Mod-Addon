package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.capabilities.INinjaData;

/**
 * How much a ninja's chakra capacity feeds their blows.
 *
 * <p>On the vanilla bar a technique's price and its damage are the whole story. In a pack where
 * armour, eyes, meditation clones and the skill tree push the maximum into the four digits, a
 * caster with a huge pool should feel that pool in every hit, and should pay a little more for
 * every technique because there is more chakra behind it.</p>
 *
 * <p>The factor is deliberately a single multiplier applied to everything a ninja deals, so it
 * never changes the relative balance between two techniques - it only moves the whole body up
 * the curve. Below {@link #START_CHAKRA} nothing changes; at {@link #FULL_CHAKRA} a technique hits
 * 35% harder and costs 15% more, so a larger pool is worth roughly a fifth more efficient casts
 * rather than a free win.</p>
 */
public final class ChakraScaling {

    /** Pool size at which the bonus starts; ordinary early-game bars are at or below it. */
    public static final float START_CHAKRA = 300.0f;

    /** Pool size at which the bonus is at its full value. */
    public static final float FULL_CHAKRA = 1200.0f;

    /** Extra outgoing damage at a full pool, as a fraction (0.35 = +35%). */
    public static final float DAMAGE_BONUS = 0.35f;

    /** Extra technique cost at a full pool, as a fraction (0.15 = +15%). */
    public static final float COST_BONUS = 0.15f;

    private ChakraScaling() {
    }

    /** @return 0 at {@link #START_CHAKRA} or below, 1 at {@link #FULL_CHAKRA} or above. */
    public static float ratio(INinjaData ninjaData) {
        if (ninjaData == null) {
            return 0.0f;
        }
        float ratio = (ninjaData.getMaxChakra() - START_CHAKRA) / (FULL_CHAKRA - START_CHAKRA);
        return Math.max(0.0f, Math.min(1.0f, ratio));
    }

    /** @return the outgoing damage multiplier from the caster's chakra capacity, 1.0 .. 1.35. */
    public static float damageFactor(INinjaData ninjaData) {
        return 1.0f + DAMAGE_BONUS * ratio(ninjaData);
    }

    /** @return the technique cost multiplier from the caster's chakra capacity, 1.0 .. 1.15. */
    public static float costFactor(INinjaData ninjaData) {
        return 1.0f + COST_BONUS * ratio(ninjaData);
    }
}
