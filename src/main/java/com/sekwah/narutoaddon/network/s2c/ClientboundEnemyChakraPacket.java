package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientEnemyChakra;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Tells clients how much of a living body's hidden chakra reserve is left, as {@code pool / max}.
 * The server keeps that pool in the entity's persistent data, which vanilla never sends to clients,
 * so the Byakugan's brightness and through-wall visibility cannot be derived locally.
 */
public class ClientboundEnemyChakraPacket {

    private final int entityId;
    private final float ratio;

    public ClientboundEnemyChakraPacket(int entityId, float ratio) {
        this.entityId = entityId;
        this.ratio = ratio;
    }

    public static void encode(ClientboundEnemyChakraPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeFloat(msg.ratio);
    }

    public static ClientboundEnemyChakraPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundEnemyChakraPacket(buffer.readVarInt(), buffer.readFloat());
    }

    public static class Handler {
        public static void handle(ClientboundEnemyChakraPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientEnemyChakra.apply(msg.entityId, msg.ratio)));
            context.setPacketHandled(true);
        }
    }
}
