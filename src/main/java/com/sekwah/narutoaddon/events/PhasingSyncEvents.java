package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.network.PhasingBroadcast;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Makes sure everybody knows which bodies are out of phase.
 *
 * <p>{@code PhasingBroadcast} only talks when the stance changes, which is not enough for a client
 * that just appeared on the scene: it missed everything that happened before it started looking.
 * These hooks send the current state when a viewer starts tracking a body, when a player joins, when
 * they change dimension, and forget it when they leave.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class PhasingSyncEvents {

    private PhasingSyncEvents() {
    }

    /** A viewer began tracking a body: hand it that body's current phasing state. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer subject
                && event.getEntity() instanceof ServerPlayer viewer) {
            PhasingBroadcast.send(viewer, subject);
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
            PhasingBroadcast.send(newcomer, other);
            PhasingBroadcast.send(other, newcomer);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer leaving) {
            PhasingBroadcast.forget(leaving);
        }
    }

    /** A new client body needs its own state again; viewers get it from StartTracking. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PhasingBroadcast.forget(player);
            PhasingBroadcast.send(player, player);
        }
    }
}
