package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.network.AuraBroadcast;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Makes sure everybody knows the stance of everybody they can see.
 *
 * <p>{@code AuraBroadcast} only talks when a stance changes, which is not enough for a client that
 * just appeared on the scene: it missed everything that happened before it started looking. These
 * three hooks close that - starting to track a body, joining the server, and leaving it (so a rejoin
 * is not mistaken for "nothing changed").</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class AuraSyncEvents {

    private AuraSyncEvents() {
    }

    /** A viewer began tracking a body: hand it that body's current stance. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer subject
                && event.getEntity() instanceof ServerPlayer viewer) {
            AuraBroadcast.send(viewer, subject);
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer newcomer) || newcomer.server == null) {
            return;
        }
        // Both directions: what the newcomer sees of everyone, and what everyone sees of the
        // newcomer. The identity check keeps the newcomer from being told about itself twice.
        for (ServerPlayer other : newcomer.server.getPlayerList().getPlayers()) {
            if (other == newcomer) {
                continue;
            }
            AuraBroadcast.send(newcomer, other);
            AuraBroadcast.send(other, newcomer);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer leaving) {
            AuraBroadcast.forget(leaving);
        }
    }
}
