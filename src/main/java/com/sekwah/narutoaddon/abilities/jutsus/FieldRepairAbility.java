package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ComboGroup;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * No-eye form of the VBVV tap: a field pass that puts an edge back on the blade in hand.
 *
 * <p>The checks, stamina price and repair share belong to Chakra Whetstone; this ability only gives
 * them a separate identity so the shared combo never has to pretend to be Kamui.</p>
 */
public class FieldRepairAbility extends Ability {

    /** V B V V - shared with Sharingan Kamui and Rinnegan mass genjutsu. */
    public static final long COMBO = 2322L;

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "field_repair");

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!ComboGroup.isRunning(ComboGroup.NO_EYE, ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.field_repair.eye",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return ChakraWhetstoneAbility.pay(player, ninjaData);
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        ChakraWhetstoneAbility.mend(player, ninjaData);
    }

    /** The separate row has its own practice, while the pass also trains Chakra Whetstone. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
        super.recordMastery(player, ninjaData);
        NarutoAbilities.CHAKRA_WHETSTONE.get().recordMastery(player, ninjaData);
    }
}
