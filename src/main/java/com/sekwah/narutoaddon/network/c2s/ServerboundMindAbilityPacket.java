package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * "Use the body's own trick" - the right mouse button pressed while wearing a mob.
 *
 * <p>There is no payload. The server knows which body the sender is wearing and what that body can
 * do; the client is only allowed to ask. Everything the ability needs is decided server side.</p>
 */
public class ServerboundMindAbilityPacket {

    public ServerboundMindAbilityPacket() {
    }

    public static void encode(ServerboundMindAbilityPacket msg, FriendlyByteBuf buffer) {
    }

    public static ServerboundMindAbilityPacket decode(FriendlyByteBuf buffer) {
        return new ServerboundMindAbilityPacket();
    }

    public static class Handler {
        public static void handle(ServerboundMindAbilityPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null) {
                    MindTransferManager.useBodyAbility(player);
                }
            });
            context.setPacketHandled(true);
        }
    }
}
