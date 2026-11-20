package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.block.SentrySealBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Gives a sentry seal the name its owner typed into the naming screen.
 *
 * <p>The server owns the name: it checks that the sender is still next to the seal before writing
 * anything, and an empty string clears the name back to the default. The refreshed block entity
 * data reaches the client through the normal update packet, so the next click opens the field
 * pre-filled.</p>
 */
public class ServerSentrySealNamePacket {

    /** How far the player may stand from the seal while naming it. */
    private static final double MAX_DISTANCE_SQR = 64.0d;

    private final BlockPos pos;
    private final String name;

    public ServerSentrySealNamePacket(BlockPos pos, String name) {
        this.pos = pos;
        this.name = name;
    }

    public static void encode(ServerSentrySealNamePacket msg, FriendlyByteBuf buffer) {
        buffer.writeBlockPos(msg.pos);
        buffer.writeUtf(msg.name, 32);
    }

    public static ServerSentrySealNamePacket decode(FriendlyByteBuf buffer) {
        return new ServerSentrySealNamePacket(buffer.readBlockPos(), buffer.readUtf(32));
    }

    public static class Handler {
        public static void handle(ServerSentrySealNamePacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null || player.isSpectator()) {
                    return;
                }
                if (player.distanceToSqr(msg.pos.getX() + 0.5d, msg.pos.getY() + 0.5d,
                        msg.pos.getZ() + 0.5d) > MAX_DISTANCE_SQR) {
                    return;
                }
                if (!(player.level() instanceof ServerLevel level)) {
                    return;
                }
                BlockEntity blockEntity = level.getBlockEntity(msg.pos);
                if (!(blockEntity instanceof SentrySealBlockEntity seal)) {
                    return;
                }
                boolean cleared = msg.name == null || msg.name.isBlank();
                seal.setCustomName(cleared ? null : msg.name);
                player.sendSystemMessage(cleared
                        ? Component.translatable("block.narutoaddon.sentry_seal.cleared")
                        : Component.translatable("block.narutoaddon.sentry_seal.named", seal.displayName()));
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
