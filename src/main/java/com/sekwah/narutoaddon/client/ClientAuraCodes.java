package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.client.renderer.ModeAura;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The aura code of every other body this client can see, as stamped by the server.
 *
 * <p>The local player's stance is read straight from the capability - it is on this side already.
 * Anyone else's cannot be: the addon's state (gate count, open stances) is synced only to the owner's
 * own client, so a viewer would see every other player wearing nothing. The server therefore
 * broadcasts each player's {@link ModeAura#codeOf code} to those who can see them
 * ({@code network/AuraBroadcast}), and the renderer asks this cache.</p>
 *
 * <p>Keyed by entity id, which is why the map is dropped on logout and level unload: ids are reused
 * across levels and a stale code would paint a stranger.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientAuraCodes {

    private static final Map<Integer, Integer> CODES = new ConcurrentHashMap<>();

    private ClientAuraCodes() {
    }

    /** @return the aura code for that entity, {@link ModeAura#NONE} when the server says it wears none. */
    public static int get(int entityId) {
        Integer code = CODES.get(entityId);
        return code == null ? ModeAura.NONE : code;
    }

    public static void set(int entityId, int code) {
        if (code == ModeAura.NONE) {
            CODES.remove(entityId);
        } else {
            CODES.put(entityId, code);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CODES.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            CODES.clear();
        }
    }
}
