package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Tenseigan branch: a stance that reflects incoming projectiles.
 */
public class ProjectileReflectAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "projectile_reflect");

    /** Ticks before the caster's own regeneration resumes after paying for the stance. */
    private static final int CHAKRA_REGEN_DELAY = 10;

    /** Base reflection reach and outgoing speed, before mastery is applied. */
    private static final float REFLECT_RADIUS = 3.0f;
    private static final float REFLECT_SPEED = 1.5f;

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
        if (!TenseiganAbility.requireOpen(player, ninjaData, this)) {
            return false;
        }
        // The stance drains on the shared curve (mastery is already inside it).
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(net.minecraft.ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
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

    /** The reach checked by the impact event, growing from the base radius with mastery. */
    public float reflectionRadius(INinjaData ninjaData) {
        return Mastery.scaledBonus(ninjaData, this, REFLECT_RADIUS);
    }

    /** The speed given to a reflected projectile, growing from the base multiplier with mastery. */
    public float reflectionSpeed(INinjaData ninjaData) {
        return Mastery.scaledBonus(ninjaData, this, REFLECT_SPEED);
    }
}
