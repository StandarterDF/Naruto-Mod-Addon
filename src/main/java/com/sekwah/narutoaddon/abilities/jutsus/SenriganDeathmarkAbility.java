package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Senrigan Deathmark: while this mode is on and the Senrigan is open, the caster's death leaves a
 * marker behind at the spot they fell, so fate can be walked back once with {@link SenriganDeathstepAbility}.
 */
public class SenriganDeathmarkAbility extends Ability implements Ability.Toggled, Ability.HandleEnded, Ability.Cooldown {

    /** The mark is a mode, not a button: re-arming it in a loop is not practice. */
    private static final int COOLDOWN = 20 * 10;

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "senrigan_deathmark");

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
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
        return true;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        String key = this.getTranslationKey(ninjaData);
        if (this.checkCooldown(player, ninjaData, key)) {
            return false;
        }
        this.registerCooldown(player, ninjaData, key);
        // Marking a target costs no chakra (handleCost is free), so the eye gets the small share.
        // The mark has no row of its own, so the share goes to the Senrigan once, not twice.
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "senrigan"), 0.5f);
        return true;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        player.getPersistentData().putBoolean("narutomod:senriganDeathmark", true);
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ToggleState.clear(ninjaData, ID);
        player.getPersistentData().putBoolean("narutomod:senriganDeathmark", false);
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
    }

    public static boolean isActive(INinjaData ninjaData) {
        return ninjaData != null && ToggleState.isActive(ninjaData, ID);
    }
}