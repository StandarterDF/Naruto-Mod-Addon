package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Senrigan Guidance: while the Senrigan is open, every attack the caster makes is redirected onto
 * the living creature closest to their crosshair, even through walls (intended). A toggle that drains
 * chakra every tick; mastery lowers the drain.
 */
public class SenriganGuidanceAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "senrigan_guidance");

    private static final int CHAKRA_REGEN_DELAY = 10;

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Switching guidance on feeds the stance and the eye that wears it once. The stance drains
        // per tick, so the opening is read as mid class.
        ninjaData.addModeStrainSeconds(ID, 2.0f);
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "senrigan"), 1.0f);
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.senriganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SenriganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The guidance drains on the shared curve (mastery is already inside it).
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!SenriganAbility.isActive(ninjaData)) {
            ninjaData.getToggleAbilityData().removeAbilityEnded(player, ninjaData, this);
            return;
        }
        // The upkeep is charged once, in handleCost, exactly like every other toggle. This method used
        // to charge PASSIVE_DRAIN a second time, so holding the guidance cost twice what the ability
        // says; a refused handleCost already closes the stance, so there is nothing to pay here.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
    }

    /**
     * The stance is trained by holding it (the tick credit above), not by switching it on.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
    }

    public static boolean isActive(INinjaData ninjaData) {
        return ninjaData != null && ToggleState.isActive(ninjaData, ID);
    }
}