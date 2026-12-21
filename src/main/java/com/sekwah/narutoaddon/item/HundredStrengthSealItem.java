package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Hundred Strength Seal: a one-use seal that suspends every chakra cost for one minute and wipes
 * all accumulated strain (mode fatigue, shared fatigue and the gates' afterglow). It cannot be
 * crafted from ordinary material: only nine fully charged chakra batteries, each bound to the
 * crafter, form one seal. A caster may open a new seal only ten minutes after the previous one.
 */
public class HundredStrengthSealItem extends Item {

    /** How long every chakra cost is suspended, in ticks (60 seconds). */
    public static final int FREE_TICKS = 1200;

    /** Personal wait between any two seal uses, in ticks (10 minutes). */
    public static final int COOLDOWN_TICKS = 12000;

    public HundredStrengthSealItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        INinjaData ninjaData = serverPlayer.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData == null) {
            return InteractionResultHolder.pass(stack);
        }
        long now = level.getGameTime();
        long cooldownUntil = ninjaData.getHundredSealCooldownUntil();
        if (cooldownUntil > now) {
            long seconds = (cooldownUntil - now + 19L) / 20L;
            serverPlayer.displayClientMessage(Component.translatable(
                    "jutsu.hundred_strength_seal.cooldown", seconds).withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.consume(stack);
        }
        ninjaData.setHundredSealFreeUntil(now + FREE_TICKS);
        ninjaData.setHundredSealCooldownUntil(now + COOLDOWN_TICKS);
        ninjaData.setHundredSealFreeChakra(true);
        // Wipe every source of strain at once: per-mode residue, shared fatigue and gate afterglow.
        ninjaData.relieveStrainFraction(1.0f);
        ninjaData.clearModeStrain();
        ninjaData.clearCommonStrain();
        ninjaData.clearGateStrain();
        serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0f, 1.1f);
        serverLevel.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                serverPlayer.getX(), serverPlayer.getY() + serverPlayer.getBbHeight() * 0.5d,
                serverPlayer.getZ(), 48, 0.5d, 0.8d, 0.5d, 0.25d);
        serverLevel.sendParticles(ParticleTypes.ENCHANT,
                serverPlayer.getX(), serverPlayer.getY() + serverPlayer.getBbHeight() * 0.6d,
                serverPlayer.getZ(), 32, 0.6d, 0.7d, 0.6d, 0.8d);
        serverPlayer.displayClientMessage(Component.translatable("jutsu.hundred_strength_seal.used")
                .withStyle(ChatFormatting.GOLD), true);
        if (!serverPlayer.getAbilities().instabuild) {
            stack.shrink(1);
        }
        com.sekwah.narutoaddon.network.AddonDataSync.send(serverPlayer);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        tooltip.add(Component.translatable("item.narutoaddon.hundred_strength_seal.desc")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.hundred_strength_seal.recipe")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.hundred_strength_seal.cooldown",
                        COOLDOWN_TICKS / 20)
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
