package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.abilities.jutsus.BeastCarryAbility;
import com.sekwah.narutoaddon.network.s2c.ClientboundBeastCarryPacket;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tells clients which bodies are carrying a beast on their shoulders, and what that beast looks like.
 *
 * <p>The body is not in the world while it is held - it lives as NBT in the carrier's persistent data
 * (see {@link BeastCarryAbility}) - so a client cannot see it through ordinary entity tracking. The
 * server sends the stored NBT to everybody who can see the carrier, and the client rebuilds a
 * stand-in entity from it for the renderer. This is the same division Carry On uses.</p>
 *
 * <p>The packet is only sent when the state changes, when a viewer starts tracking the carrier, and
 * when the carrier joins, respawns or changes dimension; a packet with no NBT clears the copy.</p>
 */
public final class BeastCarryBroadcast {

    private BeastCarryBroadcast() {
    }

    /** Sends the carrier's current load to everyone who can see them, the carrier included. */
    public static void broadcast(ServerPlayer carrier) {
        PacketHandler.sentToTrackingAndSelf(
                new ClientboundBeastCarryPacket(carrier.getId(), BeastCarryAbility.storedTag(carrier)), carrier);
    }

    /** Hands one carrier's current load to one viewer, for a login or a start of tracking. */
    public static void send(ServerPlayer viewer, ServerPlayer carrier) {
        PacketHandler.sendToPlayer(
                new ClientboundBeastCarryPacket(carrier.getId(), BeastCarryAbility.storedTag(carrier)), viewer);
    }
}
