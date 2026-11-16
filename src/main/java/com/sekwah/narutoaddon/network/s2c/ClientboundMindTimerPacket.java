package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientMorphData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * How long the caster can still stay inside the body, sent only to that caster.
 *
 * <p>The server is the only clock that matters: the hold can end early (the mannequin was struck,
 * the caster died) and the deadline is server game time. The client is told the remaining ticks a
 * couple of times a second so its own countdown can only drift by a fraction of that between
 * packets.</p>
 */
public class ClientboundMindTimerPacket {

    private final int remainingTicks;
    private final int totalTicks;

    public ClientboundMindTimerPacket(int remainingTicks, int totalTicks) {
        this.remainingTicks = remainingTicks;
        this.totalTicks = totalTicks;
    }

    public int remainingTicks() {
        return this.remainingTicks;
    }

    public int totalTicks() {
        return this.totalTicks;
    }

    public static void encode(ClientboundMindTimerPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(Math.max(0, msg.remainingTicks));
        buffer.writeVarInt(Math.max(1, msg.totalTicks));
    }

    public static ClientboundMindTimerPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundMindTimerPacket(buffer.readVarInt(), buffer.readVarInt());
    }

    public static class Handler {
        public static void handle(ClientboundMindTimerPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientMorphData.setTimer(msg.remainingTicks, msg.totalTicks)));
            context.setPacketHandled(true);
        }
    }
}
