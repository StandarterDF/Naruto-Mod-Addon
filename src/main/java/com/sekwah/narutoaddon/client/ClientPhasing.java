package com.sekwah.narutoaddon.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which bodies this client should draw as a Kamui phasing body.
 *
 * <p>The stance is server state: the server decides who is phasing and broadcasts that to the
 * players who can see the body ({@code network/PhasingBroadcast}), the local player included. The
 * renderer and the fog/culling mixins therefore ask this cache and never the capability - on a
 * viewer's client the capability of somebody else is empty.</p>
 *
 * <p>Keyed by entity id, so the set is dropped on logout: ids are reused across levels and a stale
 * entry would turn a stranger into a ghost.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientPhasing {

    private static final Set<Integer> PHASING = ConcurrentHashMap.newKeySet();

    private ClientPhasing() {
    }

    /** @return whether that body is currently out of phase, as last stamped by the server. */
    public static boolean isPhasing(int entityId) {
        return PHASING.contains(entityId);
    }

    /** @return whether the camera's own body is out of phase - the culling and fog mixins ask this. */
    public static boolean isLocalPlayerPhasing() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && isPhasing(minecraft.player.getId());
    }

    /**
     * Applies a stamped state. The chunk visibility set is precomputed by the level renderer, so
     * entering or leaving the stance has to force a rebuild: otherwise the first moment inside a
     * wall is still drawn with the old, wall-culled set and the caster sees holes until they have
     * walked another eight blocks.
     */
    public static void set(int entityId, boolean phasing) {
        boolean changed = phasing ? PHASING.add(entityId) : PHASING.remove(entityId);
        if (!changed) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.player.getId() == entityId) {
            minecraft.levelRenderer.needsUpdate();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PHASING.clear();
    }
}
