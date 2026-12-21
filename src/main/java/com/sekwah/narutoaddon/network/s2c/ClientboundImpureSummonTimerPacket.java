package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientImpureSummons;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Marks one mob as an Impure Resurrection summon of the receiving player (or clears the mark).
 *
 * <p>The summon's ownership is stored in its persistent data on the server, which the client never
 * sees. Only the owner's client needs the endless timer above the name tag, so the packet is sent to
 * the owner on spawn, on resync when the owner starts tracking the entity again, and on death or
 * recall.</p>
 */
public class ClientboundImpureSummonTimerPacket {

    private final int entityId;
    private final boolean active;

    public ClientboundImpureSummonTimerPacket(int entityId, boolean active) {
        this.entityId = entityId;
        this.active = active;
    }

    public static void encode(ClientboundImpureSummonTimerPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeBoolean(msg.active);
    }

    public static ClientboundImpureSummonTimerPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundImpureSummonTimerPacket(buffer.readVarInt(), buffer.readBoolean());
    }

    public static class Handler {
        public static void handle(ClientboundImpureSummonTimerPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int entityId = msg.entityId;
            boolean active = msg.active;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientImpureSummons.set(entityId, active)));
            context.setPacketHandled(true);
        }
    }
}
