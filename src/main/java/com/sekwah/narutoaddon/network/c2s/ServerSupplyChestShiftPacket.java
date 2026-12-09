package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.menu.SupplyChestMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Tells the server whether the caster is holding Shift inside the supply chest window.
 *
 * <p>While the key is held the chest is <em>frozen</em>: a take that empties a slot leaves the slot in
 * place (showing zero) instead of compacting and re-sorting the whole grid under the cursor, so the
 * same slot can be shift-clicked until it is empty. Releasing Shift - or closing the window - thaws
 * it and the usual sort runs. The server cannot read the caster's modifier keys on its own while a
 * container screen is open, so the state is sent from the client, and only while the value changes.</p>
 */
public class ServerSupplyChestShiftPacket {

    private final int containerId;
    private final boolean held;

    public ServerSupplyChestShiftPacket(int containerId, boolean held) {
        this.containerId = containerId;
        this.held = held;
    }

    public static void encode(ServerSupplyChestShiftPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.containerId);
        buffer.writeBoolean(msg.held);
    }

    public static ServerSupplyChestShiftPacket decode(FriendlyByteBuf buffer) {
        return new ServerSupplyChestShiftPacket(buffer.readVarInt(), buffer.readBoolean());
    }

    public static class Handler {
        public static void handle(ServerSupplyChestShiftPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                // The id check keeps a stale packet from a closed window from touching another menu.
                if (player != null && player.containerMenu instanceof SupplyChestMenu menu
                        && menu.containerId == msg.containerId) {
                    menu.setShiftHeld(msg.held);
                }
            });
            context.setPacketHandled(true);
        }
    }
}
