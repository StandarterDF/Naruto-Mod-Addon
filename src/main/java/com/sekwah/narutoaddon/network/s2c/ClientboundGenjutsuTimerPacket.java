package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientGenjutsu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * How long one mob still has under the illusion, for the caster who laid it.
 *
 * <p>Genjutsu state lives in the victim's persistent data on the server and is never synced, so a
 * client cannot read it. Only the caster needs to see the countdown, and the server therefore sends
 * this packet to that one player when the illusion is applied, when it is lifted, and again when the
 * caster starts tracking the victim (login, dimension change, coming back into range). A duration of
 * zero clears the timer.</p>
 */
public class ClientboundGenjutsuTimerPacket {

    private final int entityId;
    private final int ticks;

    public ClientboundGenjutsuTimerPacket(int entityId, int ticks) {
        this.entityId = entityId;
        this.ticks = Math.max(0, ticks);
    }

    public static void encode(ClientboundGenjutsuTimerPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeVarInt(msg.ticks);
    }

    public static ClientboundGenjutsuTimerPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundGenjutsuTimerPacket(buffer.readVarInt(), buffer.readVarInt());
    }

    public static class Handler {
        public static void handle(ClientboundGenjutsuTimerPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int entityId = msg.entityId;
            int ticks = msg.ticks;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientGenjutsu.set(entityId, ticks)));
            context.setPacketHandled(true);
        }
    }
}
