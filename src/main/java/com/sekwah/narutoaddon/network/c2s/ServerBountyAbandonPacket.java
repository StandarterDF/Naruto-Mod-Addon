package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.events.BountyEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server request from the tablet screen: give up an active contract. The server only
 * touches the sender's own journal, removes any spawned target and marks the hunt failed.
 */
public class ServerBountyAbandonPacket {

    private final UUID contractId;

    public ServerBountyAbandonPacket(UUID contractId) {
        this.contractId = contractId;
    }

    public UUID contractId() {
        return this.contractId;
    }

    public static void encode(ServerBountyAbandonPacket msg, FriendlyByteBuf buffer) {
        buffer.writeUUID(msg.contractId);
    }

    public static ServerBountyAbandonPacket decode(FriendlyByteBuf buffer) {
        return new ServerBountyAbandonPacket(buffer.readUUID());
    }

    public static class Handler {
        public static void handle(ServerBountyAbandonPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) {
                    return;
                }
                BountyEvents.abandonFromTablet(player, msg.contractId);
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
