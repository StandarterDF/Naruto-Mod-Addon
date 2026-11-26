package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Rinnegan form of the VBVV tap: one seal lays an illusion on several hostile minds at once.
 *
 * <p>This is a separate technique from Kamui, not a hidden form of it. The shared combo resolves to
 * this ability only while the Rinnegan is open; Kamui itself remains a Sharingan technique. Mastery
 * grows the sweep from three minds and five blocks to ten minds and fifteen blocks, with proximity-
 * weighted selection so a nearby crowd is more likely than a distant singleton.</p>
 */
public class MassGenjutsuAbility extends Ability {

    /** V B V V - shared with the Sharingan's Kamui and the no-eye field repair. */
    public static final long COMBO = 2322L;

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "mass_genjutsu");

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    public int noiseRadius() {
        return 24;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!RinneganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float mastery = this.masteryLevel(ninjaData);
        if (GenjutsuJutsuAbility.massTargets(player, mastery).isEmpty()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, GenjutsuJutsuAbility.CHAKRA_COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        GenjutsuJutsuAbility genjutsu = NarutoAbilities.GENJUTSU.get();
        genjutsu.massIllusion(player, ninjaData, this.masteryLevel(ninjaData));
    }

    /** The separate row has its own practice, while the cast also trains its genjutsu foundation. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
        super.recordMastery(player, ninjaData);
        NarutoAbilities.GENJUTSU.get().recordMastery(player, ninjaData);
    }
}
