package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.util.ElementalStates;
import com.sekwah.narutoaddon.world.WorldEnvironment;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The shared economy and the shared multipliers of the combat elemental techniques.
 *
 * <p>The old problem was not that the numbers were small but that the price was flat while the pool
 * grew from twenty-five to several hundred: a thirty-chakra fireball was uncastable at the start of
 * the game and free at the end, while its damage only ever grew by half. The share below replaces
 * the flat price with a slice of the caster's own maximum - seven per cent at first, two and a half
 * when the technique is lived in - so the price is always a real decision and never a wall.</p>
 *
 * <p>The multipliers are the passive half of the same idea: what the caster is born to, what they
 * have open, where they stand and what state the target is in. They are all small and they multiply,
 * so a fire technique in the hands of an Uchiha with the eye open, in the Nether, against a chilled
 * target is visibly stronger than the same technique from a water-born ninja in the rain - without
 * any of them being a switch that doubles the damage on its own.</p>
 */
public final class ElementalPower {

    /** The slice of the maximum pool one cast costs at no mastery. */
    public static final float CAST_SHARE_MIN = 0.07f;

    /** The slice it costs once the technique is fully lived in. */
    public static final float CAST_SHARE_MAX = 0.025f;

    /** A caster born to the element hits a tenth harder with it. */
    private static final float AFFINITY_DAMAGE_BONUS = 0.10f;

    /** The Uchiha's natural leaning: an open Sharingan feeds fire. */
    private static final float SHARINGAN_FIRE_BONUS = 0.10f;

    /** Fire thrown at something already burning keeps the flame going. */
    private static final float BURNING_FIRE_BONUS = 0.10f;

    /** Water thrown at a burning body turns to steam and hits harder, then puts it out. */
    private static final float BURNING_WATER_BONUS = 0.15f;

    /** The most the skill tree alone may take off a price, mirroring {@code Mastery}'s own cap. */
    private static final float MAX_SKILL_REDUCTION = 0.9f;

    private ElementalPower() {
    }

    /** The share of the maximum pool a cast costs at this mastery: seven per cent down to 2.5. */
    public static float costShare(INinjaData ninjaData, Ability ability) {
        float mastery = ninjaData == null || ability == null
                ? 0.0f : Mth.clamp(Mastery.level(ninjaData, ability), 0.0f, 1.0f);
        return Mth.lerp(mastery, CAST_SHARE_MIN, CAST_SHARE_MAX);
    }

    /** One cast's chakra price: a slice of the pool, then affinity, sage and tree discounts. */
    public static float chakraCost(INinjaData ninjaData, Ability ability) {
        if (ninjaData == null) {
            return 0.0f;
        }
        return discounted(ninjaData, ability,
                ninjaData.getMaxChakra() * costShare(ninjaData, ability), true);
    }

    /** One cast's stamina price, for the two waves that are paid in stamina rather than chakra. */
    public static float staminaCost(INinjaData ninjaData, Ability ability) {
        if (ninjaData == null) {
            return 0.0f;
        }
        return discounted(ninjaData, ability,
                ninjaData.getMaxStamina() * costShare(ninjaData, ability), false);
    }

    /**
     * The price after everything that is not mastery: the tree's control nodes, the sage's cheaper
     * chakra and the caster's innate leaning (a tenth off their element, a tenth on the rest).
     * Mastery is deliberately absent - it is already baked into {@link #costShare}.
     *
     * @param sageDiscount whether the sage's cheaper-chakra rule applies; stamina is not chakra and
     *                     the waves do not get it
     */
    private static float discounted(INinjaData ninjaData, Ability ability, float base, boolean sageDiscount) {
        float skills = ninjaData.getSkillData().costReduction();
        float cost = base * (1.0f - Math.min(MAX_SKILL_REDUCTION, skills));
        if (ability == null) {
            return cost;
        }
        if (sageDiscount && ninjaData.isSageMode()) {
            cost *= ability.sageModeCostMultiplier();
        }
        Nature element = ability.nature();
        if (element != null) {
            String affinity = ninjaData.getNatureAffinity();
            if (affinity != null && !affinity.isEmpty()) {
                cost *= element.getSerializedName().equals(affinity) ? 0.9f : 1.1f;
            }
        }
        return cost;
    }

    /**
     * How much harder a technique of this nature lands on this target, from everything passive:
     * the caster's leaning, an open Sharingan feeding fire, the weather and biome, and the state
     * the target is already in.
     *
     * <p>The method is a pure read: it never changes the target. The state the read saw is applied
     * separately by {@link #applyStateEffects} at the moment damage actually lands, so a hit that
     * is cancelled - or a body that happens to stand in the blast without being hurt - does not
     * lose its fire or its chill for nothing.</p>
     */
    public static float damageFactor(LivingEntity caster, INinjaData ninjaData, LivingEntity target, Nature nature) {
        if (nature == null || target == null) {
            return 1.0f;
        }
        float factor = 1.0f;

        if (ninjaData != null) {
            String affinity = ninjaData.getNatureAffinity();
            if (affinity != null && nature.getSerializedName().equals(affinity)) {
                factor *= 1.0f + AFFINITY_DAMAGE_BONUS;
            }
            if (nature == Nature.FIRE && SharinganAbility.isActive(ninjaData)) {
                factor *= 1.0f + SHARINGAN_FIRE_BONUS;
            }
        }

        if (caster instanceof Player player) {
            WorldEnvironment.Element element = environmentOf(nature);
            if (element != null) {
                factor *= WorldEnvironment.damageMultiplier(player, element);
            }
        }

        if (nature == Nature.FIRE) {
            if (ElementalStates.isWet(target)) {
                factor *= ElementalStates.WET_FIRE_DAMAGE_FACTOR;
            }
            if (ElementalStates.isChilled(target)) {
                factor *= ElementalStates.CHILLED_FIRE_DAMAGE_FACTOR;
            }
            if (target.getRemainingFireTicks() > 0) {
                factor *= 1.0f + BURNING_FIRE_BONUS;
            }
        } else if (nature == Nature.WATER && target.getRemainingFireTicks() > 0) {
            factor *= 1.0f + BURNING_WATER_BONUS;
        }
        return factor;
    }

    /**
     * Applies what the element does to the state the target was in when the blow landed: flame
     * dries a soaked body and warms a chilled one, water puts out a burning one. Call this next to
     * the actual {@code hurt}, never in a read used for a hit that may not happen.
     */
    public static void applyStateEffects(LivingEntity target, Nature nature) {
        if (target == null || nature == null) {
            return;
        }
        if (nature == Nature.FIRE) {
            if (ElementalStates.isWet(target)) {
                ElementalStates.dry(target);
            }
            // Fire always thaws, not only a target that already carries our own chill state:
            // vanilla freezing from powder snow is cleared here too.
            ElementalStates.warm(target);
        } else if (nature == Nature.WATER && target.getRemainingFireTicks() > 0) {
            target.clearFire();
            target.setRemainingFireTicks(0);
        }
    }

    /** The same factor for an entity that only knows its owner, such as a projectile or a wave. */
    public static float damageFactor(LivingEntity caster, LivingEntity target, Nature nature) {
        return damageFactor(caster, dataOf(caster), target, nature);
    }

    /**
     * The multiplier for black flame shaped from an ordinary fire technique.
     *
     * <p>Black flame is not weather or a soaked body's fire: water, rain and the environment do not
     * weaken it. The caster's own leaning and an open Sharingan still feed it, so an Uchiha does
     * not lose the fire bonuses they had before the flame turned black.</p>
     */
    public static float blackFlameFactor(LivingEntity caster, INinjaData ninjaData,
                                         LivingEntity target, Nature nature) {
        if (nature == null || target == null) {
            return 1.0f;
        }
        float factor = 1.0f;
        if (ninjaData != null) {
            String affinity = ninjaData.getNatureAffinity();
            if (affinity != null && nature.getSerializedName().equals(affinity)) {
                factor *= 1.0f + AFFINITY_DAMAGE_BONUS;
            }
            if (nature == Nature.FIRE && SharinganAbility.isActive(ninjaData)) {
                factor *= 1.0f + SHARINGAN_FIRE_BONUS;
            }
        }
        return factor;
    }

    /** The black-flame multiplier for a projectile or another entity that only knows its owner. */
    public static float blackFlameFactor(LivingEntity caster, LivingEntity target, Nature nature) {
        return blackFlameFactor(caster, dataOf(caster), target, nature);
    }

    /** The ninja data behind a caster, or null when the body is not a player. */
    public static INinjaData dataOf(LivingEntity caster) {
        if (!(caster instanceof Player player)) {
            return null;
        }
        return player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
    }

    /** Which of the four environments a nature answers to; earth has no weather of its own. */
    private static WorldEnvironment.Element environmentOf(Nature nature) {
        return switch (nature) {
            case FIRE -> WorldEnvironment.Element.FIRE;
            case WATER -> WorldEnvironment.Element.WATER;
            case WIND -> WorldEnvironment.Element.WIND;
            case WOOD -> WorldEnvironment.Element.WOOD;
            case EARTH -> null;
        };
    }
}
