package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.world.entity.player.Player;

/**
 * What the open modes are worth to the caster's blows.
 *
 * <p>Modes used to be purely defensive or purely utility: a chakra cloak added armour, Six Paths made
 * the body tough, and a technique cast from inside one hit exactly as hard as the same technique cast
 * barefoot. That left every technique with a fixed number that aged badly - by the time the caster
 * owned a cloak and a pair of eyes, a rasengan was a rounding error next to a good sword.</p>
 *
 * <p>This is the missing link: a multiplier on everything the caster's own hand deals while a mode is
 * open. It is additive per mode and capped, so a full set of cloaks is strong without turning a
 * technique into a one-shot; the values are deliberately small next to the raw numbers of the
 * techniques themselves. Gates are not here - they already scale their own blows.</p>
 */
public final class ModePower {

    /** What each open mode is worth, added together and then capped. */
    private static final float SAGE = 0.15f;
    private static final float CHAKRA_CLOAK = 0.10f;
    private static final float TAILED_CLOAK = 0.15f;
    private static final float DIVIDED_CLOAK = 0.10f;
    private static final float PERFECT_CLOAK = 0.25f;
    private static final float SIX_PATHS = 0.35f;
    private static final float LIGHTNING_MODE = 0.10f;
    private static final float BLACK_FLAME_RIBS = 0.15f;

    /** The most the modes may add: a technique at 1.6x is still a technique, not a death sentence. */
    private static final float MAX_BONUS = 0.60f;

    private ModePower() {
    }

    /**
     * The bonus the caster's open modes add to damage they deal, as a fraction (0.25 = +25 %).
     *
     * @param caster the player whose modes are being read - for a clone's blow, the caster behind it.
     */
    public static float bonus(Player caster, INinjaData data) {
        if (caster == null || data == null) {
            return 0.0f;
        }
        float bonus = 0.0f;
        if (ToggleState.isActive(data, SageModeAbility.ID)) {
            bonus += SAGE;
        }
        if (SixPathsModeAbility.isActive(caster)) {
            bonus += SIX_PATHS;
        }
        if (PerfectCloakAbility.isActive(caster)) {
            bonus += PERFECT_CLOAK;
        }
        if (TailedCloakAbility.isActive(caster)) {
            bonus += TAILED_CLOAK;
        }
        if (DividedCloakAbility.isActive(caster)) {
            bonus += DIVIDED_CLOAK;
        }
        if (ChakraCloakAbility.isActive(caster)) {
            bonus += CHAKRA_CLOAK;
        }
        if (LightningModeAbility.isActive(caster)) {
            bonus += LIGHTNING_MODE;
        }
        if (SusanooKagutsuchiAbility.isActive(data)) {
            bonus += BLACK_FLAME_RIBS;
        }
        return Math.min(bonus, MAX_BONUS);
    }

    /** The same bonus as a multiplier (1.0 = unchanged). */
    public static float multiplier(Player caster, INinjaData data) {
        return 1.0f + bonus(caster, data);
    }
}
