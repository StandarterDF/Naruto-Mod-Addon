package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.client.renderer.ClientRevealRenderer;
import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Drops every client-side Senrigan picture when the body or the world it was taken in is gone.
 *
 * <p>Threat drops, the threat focus, reveal markers, structure markers, the reveal renderer's state
 * and the possession lock are only meaningful inside one connection and one dimension. Carrying them
 * through a logout, a respawn or a level change would draw the old world's finds over the new one,
 * so {@code clearAll()} drops every one of them together.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientSenriganState {

    private ClientSenriganState() {
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clearAll();
        }
    }

    private static void clearAll() {
        ClientThreatDrops.clear();
        SenriganThreatOverlay.clearFocus();
        ClientRevealData.clear();
        ClientSenriganStructures.clear();
        ClientRevealRenderer.reset();
        // The server re-sends the real flag after a relog or dimension hop; dropping it here makes
        // sure a stale lock never blocks the next world's first hotbar slot.
        SenriganPossessionLock.setClientState(false, false, false);
    }
}
