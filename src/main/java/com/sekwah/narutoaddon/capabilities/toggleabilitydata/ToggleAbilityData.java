package com.sekwah.narutoaddon.capabilities.toggleabilitydata;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Objects;

/**
 * Tracks which toggle abilities are currently active, server side only.
 *
 * Holds just a set of ability registry names ({@link #abilities}); no tick counters are kept here.
 * The add/remove helpers also print the enable/disable chat line and run the ability's
 * {@code handleAbilityEnded} hook, so keep as much behavior on the server side as you can.
 */
public class ToggleAbilityData {

    private final HashSet<ResourceLocation> abilities;

    public ToggleAbilityData(int size) {
        this.abilities = new HashSet<>(size);
    }

    public ToggleAbilityData() {
        this.abilities = new HashSet<>();
    }

    public boolean addAbility(ResourceLocation ability) {
        return this.abilities.add(ability);
    }

    public boolean addAbilityStarted(Player player, INinjaData ninjaData, Ability ability) {
        if (ability.activationType() == Ability.ActivationType.TOGGLE && ability.logInChat()) {
            player.displayClientMessage(Component.translatable("jutsu.toggle.enabled", Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GREEN), true);
        }
        var registryName = NarutoRegistries.ABILITIES.getResourceKey(ability).orElse(null);
        if (registryName != null) {
            return this.addAbility(registryName.location());
        }
        return false;
    }

    public boolean removeAbilityEnded(Player player, INinjaData ninjaData, Ability ability) {
        if(ability instanceof Ability.HandleEnded endedAbility) endedAbility.handleAbilityEnded(player, ninjaData, 0);
        if (ability.activationType() == Ability.ActivationType.TOGGLE && ability.logInChat()) {
            player.displayClientMessage(Component.translatable("jutsu.toggle.disabled", Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
        }
        var registryName = NarutoRegistries.ABILITIES.getResourceKey(ability).orElse(null);
        if (registryName != null) {
            return this.removeAbility(registryName.location());
        }
        return false;
    }

    /**
     * Drops a stance that can no longer pay its upkeep, without the generic "deactivated" line. The
     * upkeep check ({@code handleCost}) has already told the player the actual reason - no chakra,
     * a lost prerequisite, a spent vessel - on the same action bar, and the generic line would
     * overwrite it in the same tick, leaving only "deactivated" with no reason.
     */
    public boolean removeAbilityEndedSilently(Player player, INinjaData ninjaData, Ability ability) {
        if(ability instanceof Ability.HandleEnded endedAbility) endedAbility.handleAbilityEnded(player, ninjaData, 0);
        var registryName = NarutoRegistries.ABILITIES.getResourceKey(ability).orElse(null);
        if (registryName != null) {
            return this.removeAbility(registryName.location());
        }
        return false;
    }

    public boolean removeAbility(ResourceLocation ability) {
        return this.abilities.remove(ability);
    }

    public HashSet<ResourceLocation> getAbilitiesHashSet() {
        return abilities;
    }

    @Override
    public int hashCode() {
        return Objects.hash(abilities);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ToggleAbilityData that)) return false;
        return abilities.equals(that.abilities);
    }
}
