package com.sekwah.narutoaddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side cache of the body scale of every player the server has told us about.
 *
 * <p>A body is drawn and collided with at the scale the server broadcast for it - the size dial
 * combined with a worn mob's body - so this is keyed by entity id, not by "me". A skin is not the
 * only thing another player's body needs: their hitbox, eye height and third-person framing have to
 * match what the server is using, or they are hit at the wrong place and the camera sits inside
 * their head.</p>
 *
 * <p>Entity ids belong to one level, so the cache is dropped when the player changes dimension or
 * leaves the world; otherwise an id reused by a new level would stretch a stranger.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientSizeData {

    private static final Map<Integer, Float> SCALES = new HashMap<>();

    /** The dimension the entries belong to; null until the first packet or the first login. */
    private static ResourceLocation dimension;

    private ClientSizeData() {
    }

    public static float get(int entityId) {
        Float scale = SCALES.get(entityId);
        return scale == null ? 1.0f : scale;
    }

    /** The local player's combined body scale, for the hitbox, camera and third-person distance. */
    public static float get() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? 1.0f : get(minecraft.player.getId());
    }

    public static void set(int entityId, float scale) {
        // A bad number must never reach a pose stack: NaN fails the comparison too.
        if (!(scale > 0.0f)) {
            SCALES.remove(entityId);
            return;
        }
        rememberDimension();
        SCALES.put(entityId, scale);
    }

    public static void clear() {
        SCALES.clear();
    }

    private static void rememberDimension() {
        Minecraft minecraft = Minecraft.getInstance();
        if (dimension == null && minecraft.level != null) {
            dimension = minecraft.level.dimension().location();
        }
    }

    /**
     * A respawn in the same dimension keeps every entity id (and the cache stays valid); a trip to
     * another dimension replaces them all, so the old entries must go before the new packets land.
     * The new local body also has to rebuild its box as soon as it exists.
     */
    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        LocalPlayer player = event.getNewPlayer();
        if (player == null) {
            return;
        }
        ResourceLocation next = player.level().dimension().location();
        if (dimension != null && !dimension.equals(next)) {
            clear();
        }
        dimension = next;
        player.refreshDimensions();
    }

    /** A new server or world never shares entity ids with the previous one. */
    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        clear();
        LocalPlayer player = event.getPlayer();
        dimension = player == null ? null : player.level().dimension().location();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        dimension = null;
    }
}
