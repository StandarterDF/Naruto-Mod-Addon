package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientHengeSync;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * One body's henge, as the strings the client needs, for everybody who can see that body.
 *
 * <p>The henge fields live in the nested {@code NinjaData} and are pushed to their owner by
 * {@code AddonDataSync}; that snapshot never reaches another player's client. Sent by
 * {@code network/HengeBroadcast} when the state changes, when somebody starts tracking the body and
 * on login ({@code events/HengeSyncEvents}). The receiving client writes the strings into the
 * <em>target</em> player's capability, so {@code HengeRenderEvents}, the player-dimension mixin and
 * {@code FrogState.wearsFrogForm} all see the disguise without a second code path.</p>
 *
 * <p>A mob wearing a henge also carries the original mob's type id and custom name (empty when it
 * has none), so eyes that pierce illusions can show and render the true body instead of the mask.</p>
 */
public class ClientboundHengePacket {

    private final int entityId;
    private final String target;
    private final String entityType;
    private final String name;
    private final String originalType;
    private final String originalName;

    public ClientboundHengePacket(int entityId, String target, String entityType, String name) {
        this(entityId, target, entityType, name, "", "");
    }

    public ClientboundHengePacket(int entityId, String target, String entityType, String name,
                                  String originalType, String originalName) {
        this.entityId = entityId;
        this.target = target == null ? "" : target;
        this.entityType = entityType == null ? "" : entityType;
        this.name = name == null ? "" : name;
        this.originalType = originalType == null ? "" : originalType;
        this.originalName = originalName == null ? "" : originalName;
    }

    public static void encode(ClientboundHengePacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeUtf(msg.target);
        buffer.writeUtf(msg.entityType);
        buffer.writeUtf(msg.name);
        buffer.writeUtf(msg.originalType);
        buffer.writeUtf(msg.originalName);
    }

    public static ClientboundHengePacket decode(FriendlyByteBuf buffer) {
        return new ClientboundHengePacket(buffer.readVarInt(), buffer.readUtf(), buffer.readUtf(),
                buffer.readUtf(), buffer.readUtf(), buffer.readUtf());
    }

    public static class Handler {
        public static void handle(ClientboundHengePacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int entityId = msg.entityId;
            String target = msg.target;
            String entityType = msg.entityType;
            String name = msg.name;
            String originalType = msg.originalType;
            String originalName = msg.originalName;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientHengeSync.apply(entityId, target, entityType, name,
                            originalType, originalName)));
            context.setPacketHandled(true);
        }
    }
}
