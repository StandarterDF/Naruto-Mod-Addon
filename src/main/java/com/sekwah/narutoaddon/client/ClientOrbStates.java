package com.sekwah.narutoaddon.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client cache of the orb halos worn by other players.
 *
 * <p>Entity ids are only unique inside one level, so every cache entry is dropped on logout or level
 * unload. The local player keeps reading their capability directly.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientOrbStates {

    public static final State NONE = new State(0, 0);

    private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

    private ClientOrbStates() {
    }

    public static State get(int entityId) {
        return STATES.getOrDefault(entityId, NONE);
    }

    public static void set(int entityId, int sixPathsOrbs, int tenseiganOrbs) {
        State state = new State(
                Math.max(0, sixPathsOrbs), Math.max(0, tenseiganOrbs));
        if (state.equals(NONE)) {
            STATES.remove(entityId);
        } else {
            STATES.put(entityId, state);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            STATES.clear();
        }
    }

    public record State(int sixPathsOrbs, int tenseiganOrbs) {
    }
}
