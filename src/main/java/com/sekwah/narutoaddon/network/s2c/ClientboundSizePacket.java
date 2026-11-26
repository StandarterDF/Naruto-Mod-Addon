package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientSizeData;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Tells a client how large one player's body is: the size dial combined with a worn mob's body.
 *
 * <p>Sent to everyone tracking the player as well as to the player themselves, because the hitbox,
 * eye height and camera framing of another player are drawn from this number. The entity id says
 * whose body it is; an empty level or an entity that has not spawned yet simply leaves the value in
 * the cache for when it does.</p>
 */
public class ClientboundSizePacket {

    private final int entityId;
    private final float scale;

    public ClientboundSizePacket(int entityId, float scale) {
        this.entityId = entityId;
        this.scale = scale;
    }

    public int entityId() {
        return this.entityId;
    }

    public float scale() {
        return this.scale;
    }

    public static void encode(ClientboundSizePacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeFloat(msg.scale);
    }

    public static ClientboundSizePacket decode(FriendlyByteBuf buffer) {
        return new ClientboundSizePacket(buffer.readVarInt(), buffer.readFloat());
    }

    public static class Handler {
        public static void handle(ClientboundSizePacket msg, Supplier<NetworkEvent.Context> ctx) {
            int entityId = msg.entityId;
            float scale = msg.scale;
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                ClientSizeData.set(entityId, scale);
                // Every body computes its own hitbox from this cache, so the box of the local player
                // and of every player in sight has to be rebuilt the moment the number lands.
                Minecraft minecraft = Minecraft.getInstance();
                if (minecraft.level != null) {
                    Entity entity = minecraft.level.getEntity(entityId);
                    if (entity != null) {
                        entity.refreshDimensions();
                    }
                }
            }));
            context.setPacketHandled(true);
        }
    }
}
