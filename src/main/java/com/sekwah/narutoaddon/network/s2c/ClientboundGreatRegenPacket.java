package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientPacketActions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Fast owner-side update of Great Regeneration's reserve and running flag.
 *
 * <p>The periodic addon snapshot goes out every ten ticks, which made the jutsu menu's stored-chakra
 * line drop in ten-tick chunks (a hundred points at a time during the healing phase). The server
 * sends this tiny packet on every tick the value actually changes so the readout follows the real
 * per-tick drain smoothly. The regular snapshot still carries the same fields when the technique is
 * idle.</p>
 */
public class ClientboundGreatRegenPacket {

    private final float buffer;
    private final boolean active;

    public ClientboundGreatRegenPacket(float buffer, boolean active) {
        this.buffer = buffer;
        this.active = active;
    }

    public static void encode(ClientboundGreatRegenPacket msg, FriendlyByteBuf buffer) {
        buffer.writeFloat(msg.buffer);
        buffer.writeBoolean(msg.active);
    }

    public static ClientboundGreatRegenPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundGreatRegenPacket(buffer.readFloat(), buffer.readBoolean());
    }

    public static class Handler {
        public static void handle(ClientboundGreatRegenPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientPacketActions.applyGreatRegen(msg.buffer, msg.active)));
            context.setPacketHandled(true);
        }
    }
}
