package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Tells the client whether it is currently wearing a Senrigan-possessed clone body and whether that
 * body is locking the first hotbar slot.
 *
 * <p>The client needs this to refuse inventory clicks, number-key swaps and drops of the first
 * hotbar slot locally, matching the server's lock, instead of predicting a move that the server
 * rejects and desyncing the inventory screen. The possession bit is also what lets the supply chest
 * accept deposits only while the caster is in a clone.</p>
 */
public class ClientboundSenriganPossessionPacket {

    private final boolean possessing;
    private final boolean mainSlotLocked;

    public ClientboundSenriganPossessionPacket(boolean possessing, boolean mainSlotLocked) {
        this.possessing = possessing;
        this.mainSlotLocked = mainSlotLocked;
    }

    public boolean possessing() {
        return this.possessing;
    }

    public boolean mainSlotLocked() {
        return this.mainSlotLocked;
    }

    public static void encode(ClientboundSenriganPossessionPacket msg, FriendlyByteBuf buffer) {
        buffer.writeBoolean(msg.possessing);
        buffer.writeBoolean(msg.mainSlotLocked);
    }

    public static ClientboundSenriganPossessionPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundSenriganPossessionPacket(buffer.readBoolean(), buffer.readBoolean());
    }

    public static class Handler {
        public static void handle(ClientboundSenriganPossessionPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> SenriganPossessionLock.setClientState(msg.possessing, msg.mainSlotLocked));
            context.setPacketHandled(true);
        }
    }
}
