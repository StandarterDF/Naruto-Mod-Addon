package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientPhasing;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Whether one body is currently in the Kamui phasing stance, for everybody who can see that body.
 *
 * <p>The toggle lives in the addon snapshot, which is pushed only to its owner
 * ({@code AddonDataSync}); without this packet every other client draws a phasing ninja as a solid
 * body walking through stone. Sent by {@code network/PhasingBroadcast} when the stance changes,
 * when somebody starts tracking the body and on login ({@code events/PhasingSyncEvents}).</p>
 *
 * <p>The local player gets it too, even though the stance is already in their own snapshot: the
 * client reads the same cache for the caster and for everyone else, so the ghost body and the
 * spectator-like view do not need two code paths.</p>
 */
public class ClientboundPhasingPacket {

    private final int entityId;
    private final boolean phasing;

    public ClientboundPhasingPacket(int entityId, boolean phasing) {
        this.entityId = entityId;
        this.phasing = phasing;
    }

    public static void encode(ClientboundPhasingPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeBoolean(msg.phasing);
    }

    public static ClientboundPhasingPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundPhasingPacket(buffer.readVarInt(), buffer.readBoolean());
    }

    public static class Handler {
        public static void handle(ClientboundPhasingPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int entityId = msg.entityId;
            boolean phasing = msg.phasing;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientPhasing.set(entityId, phasing)));
            context.setPacketHandled(true);
        }
    }
}
