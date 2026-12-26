package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.bounty.BountyData;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.AddonDataSync;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server request from the tablet screen: dismiss a completed or failed contract. The
 * server refuses to remove an active hunt and only touches the sender's own journal.
 */
public class ServerBountyRemovePacket {

    private final UUID contractId;

    public ServerBountyRemovePacket(UUID contractId) {
        this.contractId = contractId;
    }

    public UUID contractId() {
        return this.contractId;
    }

    public static void encode(ServerBountyRemovePacket msg, FriendlyByteBuf buffer) {
        buffer.writeUUID(msg.contractId);
    }

    public static ServerBountyRemovePacket decode(FriendlyByteBuf buffer) {
        return new ServerBountyRemovePacket(buffer.readUUID());
    }

    public static class Handler {
        public static void handle(ServerBountyRemovePacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) {
                    return;
                }
                INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
                if (data == null) {
                    return;
                }
                BountyData bounties = data.getBountyData();
                if (bounties.removeFinished(msg.contractId)) {
                    AddonDataSync.send(player);
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
