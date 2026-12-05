package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.MindTransferProjectileEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/**
 * The Yamanaka mind transfer: the caster throws their mind at a body and, if it lands, wears it.
 *
 * <p>The technique is a charge rather than a stance. The seal is held (or tapped for a snapshot),
 * and on release a pulse of chakra flies straight ahead at a constant speed - slow enough to be
 * side-stepped, so hitting with it is a read rather than a formality. A living body that is not on
 * the caster's side becomes the new body; a wall, an ally or a wasted shot snaps the mind back with
 * a few seconds of blindness and a shorter cooldown.</p>
 *
 * <p>The hold itself lives in {@link MindTransferManager}: the caster is free to move the worn body
 * (or to just stand in it until the target's will throws them out), and no channel state is involved
 * - which is what used to let another channel overwrite the transfer and strand the body.</p>
 */
public class MindTransferAbility extends Ability implements Ability.Channeled, Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "mind_transfer");

    private static final float COST = 35.0f;

    private static final int COOLDOWN = 600;

    /** Debuff left by a missed shot, shortening from fifty ticks to thirty with mastery. */
    private static final int MISS_DEBUFF_TICKS = 50;

    /** Mastery may stretch a successful control to thirty per cent longer, not the usual fifty. */
    private static final float CONTROL_MASTERY_BONUS = 0.3f;

    /** @return a body-resistant control duration stretched by this caster's mastery. */
    public static int scaledControlTicks(INinjaData ninjaData, int baseTicks) {
        return Math.round(Mastery.scaled(ninjaData, ID, baseTicks,
                baseTicks * (1.0f + CONTROL_MASTERY_BONUS)));
    }

    /** @return the blindness and slow left by a missed shot. */
    public static int missDebuffTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, MISS_DEBUFF_TICKS, 30);
    }

    /** A mind leaving its body is a quiet thing; only the body it leaves behind is worth noticing. */
    @Override
    public int noiseRadius() {
        return 8;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /** A tap throws the mind too: the hold is only there to line the shot up. */
    @Override
    public boolean canActivateBelowMinCharge() {
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // A second cast while wearing a body is the way back out.
        if (MindTransferManager.isControlling(player)) {
            if (chargeAmount <= 0) {
                MindTransferManager.end(player.getUUID());
                // The press must not leave a charge running behind it.
                ChannelEnd.end(player, ninjaData);
            }
            return false;
        }
        if (chargeAmount < 0) {
            if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
                return false;
            }
            float cost = this.masteryCost(ninjaData, COST);
            if (ninjaData.getChakra() < cost) {
                player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                return false;
            }
            return true;
        }
        if (chargeAmount == 0 && this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        // Aiming is free: the shot is what costs chakra, see performServer.
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (MindTransferManager.isControlling(player)) {
            MindTransferManager.end(player.getUUID());
            return;
        }
        if (!(player.level() instanceof ServerLevel)) {
            return;
        }
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            ChannelEnd.markSilent(player);
            return;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            ChannelEnd.markSilent(player);
            return;
        }
        ninjaData.useChakra(cost, 20);
        player.level().addFreshEntity(MindTransferProjectileEntity.launch(player, MindTransferProjectileEntity.SPEED));
        this.emitNoise(player);
    }
}
