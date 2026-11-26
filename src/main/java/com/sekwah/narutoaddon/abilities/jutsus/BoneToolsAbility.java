package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.item.weapons.BoneMultitoolItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Grows a bone multitool from the caster's own skeleton: one implement that digs, fights, tills,
 * strips and flattens, with a short life of its own.
 */
public class BoneToolsAbility extends Ability implements Ability.Cooldown {

    /** A handful of bone tools is heard across a courtyard. */
    @Override
    public int noiseRadius() {
        return 8;
    }

    /** B C B - a short seal, then the two keys of the growth. */
    public static final long COMBO = 312L;

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "bone_tools");

    private static final float COST = 25.0f;
    private static final int COOLDOWN = 600;
    private static final int CHAKRA_REGEN_DELAY = 20;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    /**
     * Bone tools are a technique that teaches by the work it does, and a tool used constantly is
     * meant to be trained by using it - but the first pass was far too quick: ten minutes of mining
     * grew a netherite-grade tool. Every cast is worth a tenth of an ordinary one here, on top of
     * the work credit in {@link BoneMultitoolItem} being cut to a tenth as well, so the whole
     * technique now takes ten times the effort it did.
     */
    @Override
    public float masteryGain() {
        return 0.1f * super.masteryGain();
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // A practised hand grows a better tool: wood-like at first, a netherite sword's equal at 90%+.
        float mastery = Mastery.level(ninjaData, this);
        int tier = mastery >= 0.9f ? 4 : Math.min(3, (int) (mastery * 5.0f));
        ItemStack tool = BoneMultitoolItem.create(tier, BoneMultitoolItem.luckFor(mastery));
        if (!player.getInventory().add(tool)) {
            player.drop(tool, false);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BONE_BLOCK_PLACE, SoundSource.PLAYERS, 0.8f, 1.2f);
    }
}