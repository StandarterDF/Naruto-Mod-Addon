package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.client.renderer.ClientRevealRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Drops every client-side Senrigan picture when the body or the world it was taken in is gone.
 *
 * <p>Entity ids, block positions, structure markers and loot cards are only meaningful inside one
 * connection and one dimension. Carrying them through a logout, a respawn or a level change would
 * draw the old world's finds over the new one, so all three caches are cleared together.</p>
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
    }
}
