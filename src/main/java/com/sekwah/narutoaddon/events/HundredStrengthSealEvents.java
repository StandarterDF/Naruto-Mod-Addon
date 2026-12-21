package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps the Hundred Strength Seal's free-chakra window honest across ticks and relogs and reports
 * when the minute runs out. The actual chakra suppression happens at the payment choke points
 * ({@code AddonNinjaData#useChakra} and the base-data mixin), reading the refreshed flag.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class HundredStrengthSealEvents {

    private HundredStrengthSealEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
        if (player.level().isClientSide) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            long now = player.level().getGameTime();
            boolean shouldBeFree = data.getHundredSealFreeUntil() > now;
            boolean wasFree = data.isHundredSealFreeChakra();
            if (shouldBeFree != wasFree) {
                data.setHundredSealFreeChakra(shouldBeFree);
                if (wasFree && !shouldBeFree && player instanceof ServerPlayer serverPlayer) {
                    serverPlayer.displayClientMessage(Component.translatable(
                                    "jutsu.hundred_strength_seal.ended")
                            .withStyle(ChatFormatting.GRAY), true);
                }
            }
        });
    }

    /** @return whether the free-chakra window is running for this data right now. */
    public static boolean isFreeChakra(INinjaData data) {
        return data != null && data.isHundredSealFreeChakra();
    }
}
