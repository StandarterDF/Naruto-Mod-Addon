package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientAuraCodes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * One body's aura, as a {@code ModeAura} code, for everybody who can see that body.
 *
 * <p>Sent by {@code network/AuraBroadcast} when the code changes, when somebody starts tracking the
 * body and on login ({@code events/AuraSyncEvents}). The local player never needs it - their own
 * stance is read from the capability - but it is cheap and keeps the cache complete.</p>
 */
public class ClientboundAuraCodePacket {

    private final int entityId;
    private final int code;

    public ClientboundAuraCodePacket(int entityId, int code) {
        this.entityId = entityId;
        this.code = code;
    }

    public static void encode(ClientboundAuraCodePacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeByte(msg.code);
    }

    public static ClientboundAuraCodePacket decode(FriendlyByteBuf buffer) {
        return new ClientboundAuraCodePacket(buffer.readVarInt(), buffer.readByte());
    }

    public static class Handler {
        public static void handle(ClientboundAuraCodePacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int entityId = msg.entityId;
            int code = msg.code;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientAuraCodes.set(entityId, code)));
            context.setPacketHandled(true);
        }
    }
}
