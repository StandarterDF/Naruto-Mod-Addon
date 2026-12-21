package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.gui.KamuiFriendsScreen;
import com.sekwah.narutoaddon.client.gui.KamuiMarkerManagerScreen;
import com.sekwah.narutoaddon.client.gui.KamuiMarkerRenameScreen;
import com.sekwah.narutoaddon.client.gui.WorldDominionScreen;
import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiFriendsPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiTravelMarkersPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.UUID;

/**
 * Client-side bodies of S2C packet handlers that need vanilla client classes.
 *
 * <p>A dedicated server registers the packet classes themselves (and their nested {@code Handler}
 * classes) through method references in {@code PacketHandler#init}. If a lambda body inside
 * {@code Handler} directly names {@code Minecraft} or a subclass of {@code Screen}, the JVM verifies
 * that lambda when it loads {@code Handler}, which loads the client class on the server and crashes
 * with {@code Attempted to load class ... for invalid dist DEDICATED_SERVER}. Keeping the client
 * calls behind a common-typed static helper means the handler class only references this helper by
 * name; the helper itself is loaded lazily on the client when the lambda actually runs.</p>
 */
public final class ClientPacketActions {

    private ClientPacketActions() {
    }

    public static void applyAddonData(CompoundTag data) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData ->
                ninjaData.deserializeSyncNBT(data));
    }

    public static void applyGreatRegen(float buffer, boolean active) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            ninjaData.setGreatRegenBuffer(buffer);
            ninjaData.setGreatRegenActive(active);
        });
    }

    public static void applySize(int entityId, float scale) {
        ClientSizeData.set(entityId, scale);
        // Every body computes its own hitbox from this cache, so the box of the local player
        // and of every player in sight has to be rebuilt the moment the number lands.
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            Entity entity = minecraft.level.getEntity(entityId);
            if (entity != null) {
                entity.refreshDimensions();
            }
        }
    }

    public static void openWorldDominion() {
        Minecraft.getInstance().setScreen(new WorldDominionScreen());
    }

    public static void openKamuiFriends(List<ClientboundKamuiFriendsPacket.Entry> friends) {
        Minecraft.getInstance().setScreen(new KamuiFriendsScreen(friends));
    }

    /**
     * Applies the server's marker sync for the travel dimension. A sync with {@code openMenu} opens
     * the marker manager; any other sync refreshes an already-open manager in place. A fresh marker
     * placement carries its id and opens the naming prompt right away.
     */
    public static void applyKamuiTravelMarkers(String originDimension,
                                               List<ClientboundKamuiTravelMarkersPacket.Entry> markers,
                                               boolean openMenu, UUID renameMarkerId) {
        ClientKamuiTravelMarkers.apply(originDimension, markers);
        Minecraft minecraft = Minecraft.getInstance();
        if (renameMarkerId != null) {
            String initial = "";
            for (ClientboundKamuiTravelMarkersPacket.Entry entry : markers) {
                if (entry.id().equals(renameMarkerId)) {
                    initial = entry.name();
                    break;
                }
            }
            Screen current = minecraft.screen;
            Screen parent = current instanceof KamuiMarkerManagerScreen ? current : null;
            minecraft.setScreen(new KamuiMarkerRenameScreen(parent, renameMarkerId, initial));
            return;
        }
        if (openMenu) {
            minecraft.setScreen(new KamuiMarkerManagerScreen());
        } else if (minecraft.screen instanceof KamuiMarkerManagerScreen screen) {
            screen.onMarkersUpdated();
        }
    }
}
