package com.sekwah.narutoaddon.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client cache of the Rasengan spheres currently being held by visible bodies.
 *
 * <p>The base capability syncs the channel only to the caster's own client, so viewers (and clones)
 * need the server to stamp the visual state explicitly; {@code network/RasenganBroadcast} does that
 * and this cache holds the latest packet. The renderer reads it back every frame.</p>
 *
 * <p>Entity ids are only unique inside one level, so every entry is dropped on logout or level
 * unload. Entries also carry the client game time they arrived at; the renderer treats an old entry
 * as gone, which cleans up a clone that was removed while it was holding its sphere.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientRasenganStates {

    private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

    private ClientRasenganStates() {
    }

    /** One body holding a sphere: its charge ticks and the coating tint bits the caster wears. */
    public record State(int chargeTicks, int coatingFlags, long stampGameTime) {
    }

    public static void set(int entityId, boolean active, int chargeTicks, int coatingFlags) {
        if (!active) {
            STATES.remove(entityId);
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
        STATES.put(entityId, new State(Math.max(0, chargeTicks), coatingFlags, now));
    }

    public static State get(int entityId) {
        return STATES.get(entityId);
    }

    public static boolean isEmpty() {
        return STATES.isEmpty();
    }

    /** @return whether that body is still actively holding a sphere (fresh server stamp). */
    public static boolean isActive(int entityId) {
        State state = STATES.get(entityId);
        if (state == null) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
        return now - state.stampGameTime() <= 30L;
    }

    public static Map<Integer, State> snapshot() {
        return new HashMap<>(STATES);
    }

    public static void remove(int entityId, State expected) {
        STATES.remove(entityId, expected);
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
}
