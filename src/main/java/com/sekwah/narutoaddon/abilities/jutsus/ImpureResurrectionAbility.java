package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Impure Resurrection: the caster stands perfectly still in Sage Mode for ten seconds while
 * channelling, paying three hundred chakra on completion to open a capture window (10-30 seconds by
 * mastery). Any eligible mob killed by the caster's side during that window leaves a captured-mob
 * scroll instead of ordinary loot. The ten-minute cooldown is raw and never shortened by mastery.
 *
 * <p>Shift + the technique's combo force-recalls every active summon of the caster back into its
 * scroll without paying chakra, starting a cooldown or disturbing the capture window.</p>
 */
public class ImpureResurrectionAbility extends Ability
        implements Ability.Channeled, Ability.Cooldown, Ability.ShiftCast {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "impure_resurrection");

    /** Ticks the caster must hold the channel without moving or losing Sage Mode. */
    public static final int REQUIRED_TICKS = 200;

    /** Chakra paid when the channel completes. */
    public static final float COMPLETION_COST = 300.0f;

    /** Capture window duration range by mastery: 10 s at zero, 30 s at full mastery. */
    public static final int WINDOW_MIN_TICKS = 200;
    public static final int WINDOW_MAX_TICKS = 600;

    /** Raw ten-minute cooldown started on completion; mastery never shortens it. */
    public static final int COOLDOWN_TICKS = 12000;

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean canActivateBelowMinCharge() {
        // A tap of this technique is only the Shift recall arm, handled through the activate packet.
        return false;
    }

    @Override
    public boolean logInChat() {
        return false;
    }

    @Override
    public boolean canStartChannel(Player player, INinjaData ninjaData) {
        if (!ninjaData.isSageMode()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.impure_resurrection.sage",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return super.canStartChannel(player, ninjaData);
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (chargeAmount < 0) {
            return false;
        }
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        if (chargeAmount == 0) {
            if (!ninjaData.isSageMode()) {
                player.displayClientMessage(Component.translatable("jutsu.fail.impure_resurrection.sage",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                ImpureResurrectionEvents.markChannelCancelled(player);
                return false;
            }
            ImpureResurrectionEvents.beginChannel(player);
            return true;
        }
        if (ImpureResurrectionEvents.isChannelCancelled(player)) {
            return false;
        }
        if (!ninjaData.isSageMode()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.impure_resurrection.sage",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            ImpureResurrectionEvents.markChannelCancelled(player);
            return false;
        }
        if (ImpureResurrectionEvents.hasChannelMoved(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.impure_resurrection.moved",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            ImpureResurrectionEvents.markChannelCancelled(player);
            return false;
        }
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (ticksChanneled % 5 == 0) {
            level.sendParticles(ParticleTypes.SOUL, player.getX(),
                    player.getY() + player.getBbHeight() * 0.4d, player.getZ(),
                    3, 0.5d, 0.6d, 0.5d, 0.02d);
            level.sendParticles(ParticleTypes.ENCHANT, player.getX(),
                    player.getY() + player.getBbHeight() * 0.7d, player.getZ(),
                    2, 0.3d, 0.5d, 0.3d, 0.05d);
        }
        if (ticksChanneled + 1 < REQUIRED_TICKS) {
            return;
        }
        // The hold has reached its full ten seconds: finish the rite now.
        float cost = this.masteryCost(ninjaData, COMPLETION_COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            ImpureResurrectionEvents.clearChannelTags(player);
            ChannelEnd.end(player, ninjaData);
            return;
        }
        ninjaData.useChakra(cost, 20);
        float mastery = this.masteryLevel(ninjaData);
        float masteryNorm = Math.max(0.0f, Math.min(1.0f, mastery / Mastery.FULL_LEVEL));
        int windowTicks = Math.round(WINDOW_MIN_TICKS
                + (WINDOW_MAX_TICKS - WINDOW_MIN_TICKS) * masteryNorm);
        ImpureResurrectionEvents.openCaptureWindow(player, level.getGameTime() + windowTicks);
        ninjaData.getCooldownEvents().put(this.getTranslationKey(ninjaData),
                new CooldownTickEvent(COOLDOWN_TICKS));
        ImpureResurrectionEvents.clearChannelTags(player);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(),
                player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                32, 0.6d, 0.8d, 0.6d, 0.04d);
        level.playSound(null, player, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.0f, 0.7f);
        player.displayClientMessage(Component.translatable("jutsu.impure_resurrection.window",
                Math.round(windowTicks / 20.0f)).withStyle(ChatFormatting.DARK_PURPLE), true);
        this.recordMastery(player, ninjaData);
        ChannelEnd.end(player, ninjaData);
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Early release or a cancelled hold: nothing was completed and nothing is charged, and
        // the aborted press must not count as a mastered cast either.
        ImpureResurrectionEvents.clearChannelTags(player);
        com.sekwah.narutoaddon.bridge.CastResult.failed(player, this);
    }

    @Override
    public void castWithShift(Player player, boolean shift) {
        if (!shift || player.level().isClientSide) {
            return;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            int recalled = ImpureResurrectionEvents.dismissAll(serverPlayer, true);
            if (recalled > 0) {
                serverPlayer.displayClientMessage(Component.translatable(
                        "jutsu.impure_resurrection.recalled", recalled).withStyle(ChatFormatting.AQUA), true);
            } else {
                serverPlayer.displayClientMessage(Component.translatable(
                        "jutsu.impure_resurrection.nothing").withStyle(ChatFormatting.GRAY), true);
            }
        }
    }

    @Override
    public int getCooldown() {
        return COOLDOWN_TICKS;
    }

    /** Raw ten minutes, with no mastery or Six Paths discount. */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(COOLDOWN_TICKS));
    }
}
