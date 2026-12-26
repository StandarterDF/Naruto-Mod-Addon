package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientRasenganStates;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Visual state of a Rasengan being held by one body, for everybody who can see it.
 *
 * <p>The channel lives in the caster's base capability, which is synced only to their own client.
 * Without this packet other players would see the sphere only as loose particles, and nobody would
 * see a clone's sphere at all. The server sends it on the transitions and every few ticks while the
 * sphere grows; the client keeps it in {@code ClientRasenganStates} and the renderer draws from there.</p>
 */
public class ClientboundRasenganPacket {

    private final int entityId;
    private final boolean active;
    private final int chargeTicks;
    private final int coatingFlags;

    public ClientboundRasenganPacket(int entityId, boolean active, int chargeTicks, int coatingFlags) {
        this.entityId = entityId;
        this.active = active;
        this.chargeTicks = Math.max(0, chargeTicks);
        this.coatingFlags = coatingFlags;
    }

    public static void encode(ClientboundRasenganPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeBoolean(msg.active);
        buffer.writeVarInt(msg.chargeTicks);
        buffer.writeByte(msg.coatingFlags);
    }

    public static ClientboundRasenganPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundRasenganPacket(
                buffer.readVarInt(), buffer.readBoolean(),
                buffer.readVarInt(), buffer.readByte() & 0xFF);
    }

    public static class Handler {
        public static void handle(ClientboundRasenganPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int entityId = msg.entityId;
            boolean active = msg.active;
            int chargeTicks = msg.chargeTicks;
            int coatingFlags = msg.coatingFlags;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientRasenganStates.set(entityId, active, chargeTicks, coatingFlags)));
            context.setPacketHandled(true);
        }
    }
}
