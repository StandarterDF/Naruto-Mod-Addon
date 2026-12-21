package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.KamuiTravelAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps the Kamui travel dimension honest: only an open Sharingan holds the body together, the
 * eye gets a strong extra strain and the body burns extra chakra for every tick inside, and a body
 * that left by any other road has its stale origin pair cleared. There is no hard time limit: the
 * stay ends when the caster leaves or the Sharingan closes (for example after the chakra runs dry).
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class KamuiTravelEvents {

    /**
     * Every server tick a body in the travel dimension is checked for the eye and charged the
     * extra rift drain. Teleports are queued by the travel ability for the next gap between ticks;
     * this handler only decides that the stay is over when the eye can no longer stay open.
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!KamuiTravelAbility.isInTravel(player)) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        if (!SharinganAbility.isActive(ninjaData)) {
            KamuiTravelAbility.forceExitForSharingan(player);
            return;
        }
        // The rift grinds the eye down far harder than merely holding the Sharingan open.
        float extraStrain = Math.max(0.0f, NarutoConfig.kamuiTravelStrainPerSecond) / 20.0f;
        if (extraStrain > 0.0f) {
            ninjaData.addModeStrainSeconds(SharinganAbility.ID, extraStrain);
        }
        // And it drains the chakra pool much faster on top of the normal Sharingan upkeep.
        float extraChakra = Math.max(0.0f, NarutoConfig.kamuiTravelExtraChakraPerSecond) / 20.0f;
        if (extraChakra > 0.0f) {
            ninjaData.useChakra(extraChakra, 0);
        }
    }

    /** A body that logged out inside the rift is pulled back out as soon as it returns. */
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && KamuiTravelAbility.isInTravel(player)) {
            KamuiTravelAbility.forceExitForLogin(player);
        }
    }

    /** Ender pearls cannot yank a body around inside the rift either. */
    @SubscribeEvent
    public static void onEnderPearl(EntityTeleportEvent.EnderPearl event) {
        ServerPlayer player = event.getPlayer();
        if (KamuiTravelAbility.isInTravel(player)) {
            event.setCanceled(true);
            denyItemTeleport(player);
        }
    }

    /** Chorus fruit teleportation is refused inside the rift as well. */
    @SubscribeEvent
    public static void onChorusFruit(EntityTeleportEvent.ChorusFruit event) {
        if (event.getEntityLiving() instanceof ServerPlayer player && KamuiTravelAbility.isInTravel(player)) {
            event.setCanceled(true);
            denyItemTeleport(player);
        }
    }

    private static void denyItemTeleport(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("jutsu.kamui_travel.blocked_teleport")
                .withStyle(ChatFormatting.RED), true);
    }

    /** Drops the origin pair and client markers if something else carried the body out of the rift. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getFrom().equals(KamuiTravelAbility.TRAVEL_DIMENSION)
                && !event.getTo().equals(KamuiTravelAbility.TRAVEL_DIMENSION)
                && player.getPersistentData().contains(KamuiTravelAbility.ORIGIN_KEY)) {
            KamuiTravelAbility.clearTravelState(player);
        }
    }
}
