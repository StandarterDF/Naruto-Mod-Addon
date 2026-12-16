package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.world.entity.player.Player;

/**
 * How much a ninja's chakra capacity feeds their blows and what they pay for them.
 *
 * <p>On the vanilla bar a technique's price and its damage are the whole story. In a pack where
 * armour, eyes, meditation clones and the skill tree push the maximum into the four digits, a
 * caster with a huge pool should feel that pool in every hit, and should pay a little more for
 * every technique because there is more chakra behind it.</p>
 *
 * <p>There is a single multiplier {@code k} for both: it is applied to the <em>flat</em> part of a
 * technique's damage (never to a share of the target's maximum health, never to healing) and to the
 * technique's price. Below {@link #START_CHAKRA} nothing changes; at {@link #FULL_CHAKRA} the flat
 * blow and the price are both three times what they were, so a larger pool is worth roughly twice
 * the output per cast rather than a free win. The factor is deliberately one number applied once at
 * each flat damage site, so it never changes the relative balance between two techniques.</p>
 */
public final class ChakraScaling {

    /** Pool size at which the bonus starts; ordinary early-game bars are at or below it. */
    public static final float START_CHAKRA = 300.0f;

    /** Pool size at which the bonus is at its full value. */
    public static final float FULL_CHAKRA = 1500.0f;

    /** Extra outgoing flat damage and extra cost at a full pool, as a multiple (2.0 = tripled). */
    public static final float BONUS = 2.0f;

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

    /**
     * The single capacity multiplier {@code k = 1 + BONUS * ratio}, 1.0 at {@link #START_CHAKRA} and
     * 3.0 at {@link #FULL_CHAKRA} or above. Applied once to flat damage and once to cost.
     */
    public static float factor(INinjaData ninjaData) {
        return 1.0f + BONUS * ratio(ninjaData);
    }

    /** @return the technique cost multiplier from the caster's chakra capacity: the same {@code k}. */
    public static float costFactor(INinjaData ninjaData) {
        return factor(ninjaData);
    }

    /** @return {@code flat * k} for the caster's capacity; the flat part of a technique's damage. */
    public static float scaleFlat(INinjaData ninjaData, float flat) {
        return flat * factor(ninjaData);
    }

    /**
     * @return {@code flat * k} for a player's capacity, resolving the capability; 1x when the player
     * has no ninja data (a vanilla body pays the written flat number).
     */
    public static float scaleFlat(Player player, float flat) {
        if (player == null) {
            return flat;
        }
        INinjaData data = player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        return scaleFlat(data, flat);
    }
}