package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.jutsus.AmaterasuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * The black-flame form of the ordinary fire techniques.
 *
 * <p>An open Sharingan that already commands both Amaterasu and Kagutsuchi can shape the fire it
 * throws as black flame. Amaterasu lights the flame and Kagutsuchi gives it a form, so the fireball,
 * the flame wave and the flame fist keep their ordinary direct damage but leave a short black burn
 * instead of vanilla fire. The burn is intentionally much shorter than a direct Amaterasu: these
 * techniques are cheap and repeat quickly, while the eye's own technique remains the long one.</p>
 */
public final class BlackFlameArts {

    /** Surcharge for shaping ordinary fire into black flame; applied to the final price. */
    public static final float COST_MULTIPLIER = 1.25f;

    /** Extra cooldown for the instant fire techniques, in ticks. A stance has no cooldown to extend. */
    public static final int EXTRA_COOLDOWN_TICKS = 20;

    /** Short black burn at zero and full mastery of Amaterasu: four to eight seconds. */
    private static final int MIN_BURN_TICKS = 4 * 20;
    private static final int MAX_BURN_TICKS = 8 * 20;

    private BlackFlameArts() {
    }

    /**
     * @return whether the caster's fire techniques take the black-flame form right now: the eye is
     *         open and both halves of the black flame, Amaterasu and Kagutsuchi, are learned.
     */
    public static boolean isActive(INinjaData ninjaData) {
        return ninjaData != null
                && NarutoConfig.sharinganEnabled
                && SharinganAbility.isActive(ninjaData)
                && AbilityUnlocks.isUnlocked(ninjaData, AmaterasuAbility.ID)
                && AbilityUnlocks.isUnlocked(ninjaData, KagutsuchiAbility.ID);
    }

    /** How long a fire technique leaves the short black flame on a target, scaled by Amaterasu mastery. */
    public static int burnTicks(INinjaData ninjaData) {
        float mastery = ninjaData == null ? 0.0f
                : Mth.clamp(Mastery.level(ninjaData, NarutoAbilities.AMATERASU.get()), 0.0f, 1.0f);
        return Math.round(Mth.lerp(mastery, MIN_BURN_TICKS, MAX_BURN_TICKS));
    }

    /** The final price of a fire technique in its black form: the ordinary price plus the surcharge. */
    public static float cost(float ordinaryCost, INinjaData ninjaData) {
        return isActive(ninjaData) ? ordinaryCost * COST_MULTIPLIER : ordinaryCost;
    }

    /**
     * Registers the ordinary cooldown, extended by one second while the caster's fire is black.
     * Mirrors {@link Ability.Cooldown#registerCooldown} so mastery and Six Paths reductions still
     * apply to the extended value.
     */
    public static void registerCooldown(Ability.Cooldown ability, Player player,
                                        INinjaData ninjaData, String translationKey) {
        registerCooldown(ability, player, ninjaData, translationKey, isActive(ninjaData));
    }

    /**
     * Registers the cooldown for a caller that has already decided whether its own technique took
     * the black form. Shared by the elemental wave family, where only the flame wave qualifies.
     */
    public static void registerCooldown(Ability.Cooldown ability, Player player,
                                        INinjaData ninjaData, String translationKey,
                                        boolean blackFlame) {
        int base = ability.getCooldown() + (blackFlame ? EXTRA_COOLDOWN_TICKS : 0);
        int cooldown = Mastery.reduceCooldown(ninjaData, translationKey, base);
        if (SixPathsModeAbility.isActive(player)) {
            cooldown = Math.max(1, cooldown / 5);
        }
        if (cooldown > 0) {
            ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(cooldown));
        }
    }
}
