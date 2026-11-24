package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientBeastCarry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * The beast one body is carrying on its shoulders, sent to everybody who can see that body.
 *
 * <p>The creature is not an entity in the world while it is held, so it has no tracking of its own:
 * the server saves it to NBT (see {@code BeastCarryAbility}), sends that NBT here, and the client
 * rebuilds a stand-in for the renderer. An empty payload means the grip has ended.</p>
 */
public class ClientboundBeastCarryPacket {

    private final int carrierId;
    @Nullable
    private final CompoundTag beast;

    public ClientboundBeastCarryPacket(int carrierId, @Nullable CompoundTag beast) {
        this.carrierId = carrierId;
        this.beast = beast;
    }

    public static void encode(ClientboundBeastCarryPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.carrierId);
        buffer.writeBoolean(msg.beast != null);
        if (msg.beast != null) {
            buffer.writeNbt(msg.beast);
        }
    }

    public static ClientboundBeastCarryPacket decode(FriendlyByteBuf buffer) {
        int carrierId = buffer.readVarInt();
        CompoundTag beast = buffer.readBoolean() ? buffer.readNbt() : null;
        return new ClientboundBeastCarryPacket(carrierId, beast);
    }

    public static class Handler {
        public static void handle(ClientboundBeastCarryPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int carrierId = msg.carrierId;
            CompoundTag beast = msg.beast;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientBeastCarry.set(carrierId, beast)));
            context.setPacketHandled(true);
        }
    }
}
