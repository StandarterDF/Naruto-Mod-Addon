package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientMorphData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Tells clients that a player is now wearing a mob's body, or that the body was given back.
 *
 * <p>Sent to everyone tracking the player, not only to the player themselves: the whole point of
 * "becoming the mob" is that the rest of the server sees a mob. An empty type clears the form.</p>
 */
public class ClientboundMorphPacket {

    private final int entityId;
    private final String type;
    private final String name;
    private final float maxHealth;

    public ClientboundMorphPacket(int entityId, String type, String name, float maxHealth) {
        this.entityId = entityId;
        this.type = type == null ? "" : type;
        this.name = name == null ? "" : name;
        this.maxHealth = maxHealth;
    }

    public int entityId() {
        return this.entityId;
    }

    public String type() {
        return this.type;
    }

    public String name() {
        return this.name;
    }

    public float maxHealth() {
        return this.maxHealth;
    }

    public static void encode(ClientboundMorphPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeUtf(msg.type, 128);
        buffer.writeUtf(msg.name, 128);
        buffer.writeFloat(msg.maxHealth);
    }

    public static ClientboundMorphPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundMorphPacket(buffer.readVarInt(), buffer.readUtf(128), buffer.readUtf(128),
                buffer.readFloat());
    }

    public static class Handler {
        public static void handle(ClientboundMorphPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientMorphData.set(msg.entityId, msg.type, msg.name, msg.maxHealth)));
            context.setPacketHandled(true);
        }
    }
}
