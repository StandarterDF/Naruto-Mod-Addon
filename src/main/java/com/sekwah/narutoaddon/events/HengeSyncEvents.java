package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.network.HengeBroadcast;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundHengePacket;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Makes sure everybody knows the henge (and the failed sage's frog form) of everybody they can see.
 *
 * <p>{@code HengeBroadcast} only talks when the state changes, which is not enough for a client
 * that just appeared on the scene: it missed everything that happened before it started looking.
 * These hooks send the current state when a viewer starts tracking a body, when a player joins and
 * forget it when they leave.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class HengeSyncEvents {

    private HengeSyncEvents() {
    }

    /** A viewer began tracking a body: hand it that body's current henge. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) {
            return;
        }
        if (event.getTarget() instanceof ServerPlayer subject) {
            HengeBroadcast.send(viewer, subject);
        } else {
            Entity target = event.getTarget();
            if (!MobArts.isHengeDisguise(target)) {
                return;
            }
            String uuid = target.getPersistentData().getString(MobArts.TAG_HENGE_PLAYER_UUID);
            String name = target.getPersistentData().getString(MobArts.TAG_HENGE_PLAYER_NAME);
            String originalType = target.getPersistentData().getString(MobArts.TAG_HENGE_TYPE);
            String originalName = target.getPersistentData().getString(MobArts.TAG_HENGE_NAME);
            PacketHandler.sendToPlayer(new ClientboundHengePacket(target.getId(), uuid, "", name,
                    originalType, originalName), viewer);
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer newcomer) || newcomer.server == null) {
            return;
        }
        // Both directions: what the newcomer sees of everyone, and what everyone sees of the
        // newcomer. The newcomer's own state already came in its addon snapshot.
        for (ServerPlayer other : newcomer.server.getPlayerList().getPlayers()) {
            if (other == newcomer) {
                continue;
            }
            HengeBroadcast.send(newcomer, other);
            HengeBroadcast.send(other, newcomer);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer leaving) {
            HengeBroadcast.forget(leaving);
        }
    }

    /** A new client body needs the current state again; viewers get it from StartTracking. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            HengeBroadcast.forget(player);
            HengeBroadcast.send(player, player);
        }
    }
}
