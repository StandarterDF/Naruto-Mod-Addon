package com.sekwah.narutoaddon.capabilities.toggleabilitydata;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.registries.NarutoRegistries;

import java.util.Objects;

/**
 * Currently unused: no code references this class, and {@link #activeTime} is never incremented.
 * Kept for reference only.
 */
public class AbilityInfo {

    public Ability ability;

    public int activeTime;

    /**
     * This stops two abilities with the same name being able to be toggled on.
     * @return
     */
    @Override
    public int hashCode() {
        var resourceKey = NarutoRegistries.ABILITIES.getResourceKey(ability);
        return resourceKey.map(abilityResourceKey -> Objects.hash(abilityResourceKey.location())).orElseGet(Objects::hash);
    }
}
