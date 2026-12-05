package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.util.TargetingLock;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server note of what the player was aiming at when a combo was started.
 *
 * <p>Purely a hint: the server stores it as a short-lived lock ({@link TargetingLock}) and only
 * ever uses it after re-checking that the entity is alive, in the same dimension, within range and
 * behind no wall. A cleared lock (no target under the crosshair) is sent the same way, with a null
 * UUID, so a fresh combo never inherits a stale target.</p>
 *
 * <p>Wire format: a {@code boolean hasTarget}, then the target UUID only when there is one.</p>
 */
public class ServerboundTargetLockPacket {

    private final boolean hasTarget;
    private final UUID target;

    public ServerboundTargetLockPacket(UUID target) {
        this.target = target;
        this.hasTarget = target != null;
    }

    public ServerboundTargetLockPacket(FriendlyByteBuf buffer) {
        this.hasTarget = buffer.readBoolean();
        this.target = this.hasTarget ? buffer.readUUID() : null;
    }

    public void toBytes(FriendlyByteBuf buffer) {
        buffer.writeBoolean(this.hasTarget);
        if (this.hasTarget) {
            buffer.writeUUID(this.target);
        }
    }

    public static void encode(ServerboundTargetLockPacket msg, FriendlyByteBuf buffer) {
        msg.toBytes(buffer);
    }

    public static ServerboundTargetLockPacket decode(FriendlyByteBuf buffer) {
        return new ServerboundTargetLockPacket(buffer);
    }

    public static class Handler {
        public static void handle(ServerboundTargetLockPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player != null) {
                    TargetingLock.lock(player, msg.hasTarget ? msg.target : null);
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
