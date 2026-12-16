package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Senrigan Evasion: while the Senrigan is open, projectiles pass through the caster without harming
 * them, explosions are fully absorbed, and melee damage is halved. Falling and fire are not evaded at
 * all. Every hit that would have landed and every tick of the stance costs chakra; when the chakra
 * runs out the stance ends and the next hit lands in full.
 */
public class SenriganEvasionAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "senrigan_evasion");

    /** Chakra burnt for every hit that would have landed. */
    private static final float HIT_COST = 5.0f;

    /** Cost of an evaded hit at full mastery. */
    private static final float HIT_COST_MAX = 3.0f;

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
        // Switching evasion on feeds the stance and the eye that wears it once. The stance drains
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
        // The stance drains on the shared curve (mastery is already inside it); the per-hit price
        // below stays a separate reactive cost.
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!SenriganAbility.isActive(ninjaData)) {
            ninjaData.getToggleAbilityData().removeAbilityEndedSilently(player, ninjaData, this);
            return;
        }
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        // The passive price is taken in handleCost, which the toggle loop calls before this on the
        // same tick. Charging it again here made the stance cost twice what it says it costs.
    }

    /**
     * The stance is trained by holding it (the tick credit in {@code performServer}), not by
     * switching it on.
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

    public static float hitCost(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, HIT_COST, HIT_COST_MAX);
    }

    public static float meleeDamageMultiplier(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, 0.5f, 0.4f);
    }
}