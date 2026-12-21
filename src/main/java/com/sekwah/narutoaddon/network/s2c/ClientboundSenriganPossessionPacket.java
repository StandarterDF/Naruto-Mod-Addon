package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Tells the client whether it is currently wearing a Senrigan-possessed clone body and which of
 * the first two hotbar slots are locked (slot 0 holds the borrowed totem/weapon, slot 1 holds the
 * borrowed kunai copy or clone ammo).
 */
public class ClientboundSenriganPossessionPacket {

    private final boolean possessing;
    private final boolean mainSlotLocked;
    private final boolean ammoSlotLocked;

    public ClientboundSenriganPossessionPacket(boolean possessing, boolean mainSlotLocked) {
        this(possessing, mainSlotLocked, false);
    }

    public ClientboundSenriganPossessionPacket(boolean possessing, boolean mainSlotLocked,
                                               boolean ammoSlotLocked) {
        this.possessing = possessing;
        this.mainSlotLocked = mainSlotLocked;
        this.ammoSlotLocked = ammoSlotLocked;
    }

    public boolean possessing() {
        return this.possessing;
    }

    public boolean mainSlotLocked() {
        return this.mainSlotLocked;
    }

    public boolean ammoSlotLocked() {
        return this.ammoSlotLocked;
    }

    public static void encode(ClientboundSenriganPossessionPacket msg, FriendlyByteBuf buffer) {
        buffer.writeBoolean(msg.possessing);
        buffer.writeBoolean(msg.mainSlotLocked);
        buffer.writeBoolean(msg.ammoSlotLocked);
    }

    public static ClientboundSenriganPossessionPacket decode(FriendlyByteBuf buffer) {
        return new ClientboundSenriganPossessionPacket(buffer.readBoolean(), buffer.readBoolean(),
                buffer.readBoolean());
    }

    public static class Handler {
        public static void handle(ClientboundSenriganPossessionPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> SenriganPossessionLock.setClientState(msg.possessing,
                    msg.mainSlotLocked, msg.ammoSlotLocked));
            context.setPacketHandled(true);
        }
    }
}
