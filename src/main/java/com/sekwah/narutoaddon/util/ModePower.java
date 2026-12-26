package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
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
 * technique into a one-shot. Every value is a percentage configured in {@code mode-damage} in
 * {@code narutoaddon-common.toml}; the defaults live there and can be tuned without a rebuild. The
 * Eight Gates are not here - they already scale their own blows as a melee multiplier.</p>
 */
public final class ModePower {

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
        if (data.isSageMode()) {
            bonus += NarutoConfig.modeDamageSage;
        }
        // Six Paths is the top sustainable mode: it adds its own damage bonus (eighty percent by
        // default) while also scaling techniques.
        if (ToggleState.isActive(data, SixPathsModeAbility.ID)
                || SixPathsModeAbility.isActive(caster)) {
            bonus += NarutoConfig.modeDamageSixPaths;
        }
        if (OtsutsukiWillAbility.isActive(data)) {
            bonus += NarutoConfig.modeDamageOtsutsukiWill;
        }
        if (ToggleState.isActive(data, PerfectCloakAbility.ID)
                || PerfectCloakAbility.isActive(caster)) {
            bonus += NarutoConfig.modeDamagePerfectCloak;
        }
        if (ToggleState.isActive(data, TailedCloakAbility.ID)
                || TailedCloakAbility.isActive(caster)) {
            bonus += NarutoConfig.modeDamageTailedCloak;
        }
        if (ToggleState.isActive(data, DividedCloakAbility.ID)
                || DividedCloakAbility.isActive(caster)) {
            bonus += NarutoConfig.modeDamageDividedCloak;
        }
        if (ToggleState.isActive(data, ChakraCloakAbility.ID)
                || ChakraCloakAbility.isActive(caster)) {
            bonus += NarutoConfig.modeDamageChakraCloak;
        }
        if (ToggleState.isActive(data, LightningModeAbility.ID)
                || LightningModeAbility.isActive(caster)) {
            bonus += NarutoConfig.modeDamageLightning;
        }
        if (SusanooKagutsuchiAbility.isActive(data)) {
            bonus += NarutoConfig.modeDamageKagutsuchi;
        }
        if (TenseiganAbility.isActive(data)) {
            bonus += NarutoConfig.modeDamageTenseigan;
        }
        if (DharmaEyeAbility.isActive(data)) {
            bonus += NarutoConfig.modeDamageDharma;
        }
        if (GudodamaFormAbility.isActive(data)) {
            bonus += NarutoConfig.modeDamageGudodama;
        }
        // The second stage deepens the first, so only the deeper one counts while both are worn.
        if (ToggleState.isActive(data, CurseSealTwoAbility.ID)) {
            bonus += NarutoConfig.modeDamageCurseSealTwo;
        } else if (ToggleState.isActive(data, CurseSealOneAbility.ID)) {
            bonus += NarutoConfig.modeDamageCurseSealOne;
        }
        return Math.min(bonus, NarutoConfig.modeDamageCap);
    }

    /** The same bonus as a multiplier (1.0 = unchanged). */
    public static float multiplier(Player caster, INinjaData data) {
        return 1.0f + bonus(caster, data);
    }
}
