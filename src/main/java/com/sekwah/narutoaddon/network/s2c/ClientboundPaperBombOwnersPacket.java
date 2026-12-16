package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientPaperBombOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Replaces the client's list of paper-bomb blocks it should draw opaque, because the local player
 * planted them. Every other paper bomb keeps the vanilla translucent "hidden" model.
 *
 * <p>Sent to the placer when a bomb is placed, to the previous owner when a bomb is removed or the
 * spot is taken over, and to a player on login, respawn and dimension change. The list is complete
 * for one dimension, so a stale client cache cannot survive a relog.</p>
 */
public class ClientboundPaperBombOwnersPacket {

    private final List<BlockPos> owned;

    public ClientboundPaperBombOwnersPacket(List<BlockPos> owned) {
        this.owned = List.copyOf(owned);
    }

    public static void encode(ClientboundPaperBombOwnersPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.owned.size());
        for (BlockPos pos : msg.owned) {
            buffer.writeLong(pos.asLong());
        }
    }

    public static ClientboundPaperBombOwnersPacket decode(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<BlockPos> owned = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            owned.add(BlockPos.of(buffer.readLong()));
        }
        return new ClientboundPaperBombOwnersPacket(owned);
    }

    public static class Handler {
        public static void handle(ClientboundPaperBombOwnersPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            List<BlockPos> owned = msg.owned;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientPaperBombOwners.replace(owned)));
            context.setPacketHandled(true);
        }
    }
}
