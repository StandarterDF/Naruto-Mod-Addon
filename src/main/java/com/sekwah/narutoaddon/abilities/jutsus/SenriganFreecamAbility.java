package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeBus;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Senrigan Freecam: sends the caster's viewpoint out of the body. While the stance is on, the camera
 * may fly freely through blocks up to fifty blocks away from the body, which stays put. Recasting the
 * stance brings the camera back. The body is no longer warded while the eye is away, so opening the
 * freecam also closes the body modes: a cloak or the six paths may not be left running behind it.
 */
public class SenriganFreecamAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "senrigan_freecam");

    /** Chakra burnt for every tick the eye is out of the body. */
    private static final float PASSIVE_DRAIN = 2.0f;

    /** Chakra burnt for every tick at full mastery. */
    private static final float PASSIVE_DRAIN_MAX = 1.4f;

    private static final int CHAKRA_REGEN_DELAY = 20;

    private float drain(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, this, PASSIVE_DRAIN, PASSIVE_DRAIN_MAX);
    }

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
        float cost = drain(ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        if (!isActive(ninjaData)) {
            // The eye leaves the body behind as a sitting target: no full transformation may stay up
            // underneath it. Every refusal check has passed by now, so a rejected cast cannot strip
            // a mode.
            ModeBus.closeAll(player, ninjaData);
        }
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
        float cost = drain(ninjaData);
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
        // The passive drain is taken in handleCost, which the toggle loop calls on every tick before
        // this - charging it again here made the stance cost twice its listed price.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ToggleState.clear(ninjaData, ID);
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
    }

    public static boolean isActive(INinjaData ninjaData) {
        return ninjaData != null && ToggleState.isActive(ninjaData, ID);
    }
}