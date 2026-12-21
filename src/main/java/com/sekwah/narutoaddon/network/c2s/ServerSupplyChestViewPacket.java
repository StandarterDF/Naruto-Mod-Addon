package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.menu.SupplyChestMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Hands the caster's current supply chest view settings to the server: search query, sort mode,
 * direction and how many rows they want to see. The server owns the real chest contents, so it
 * computes the matching/sorted view order and, when the row count changes, reopens the window with
 * the new slot layout. All fields are clamped on the server, so a stale or hand-made packet cannot
 * enlarge the window past the six-row ceiling.
 */
public class ServerSupplyChestViewPacket {

    private final int containerId;
    private final String query;
    private final int sortMode;
    private final boolean descending;
    private final int visibleRows;

    public ServerSupplyChestViewPacket(int containerId, String query, int sortMode,
                                       boolean descending, int visibleRows) {
        this.containerId = containerId;
        this.query = query == null ? "" : query;
        this.sortMode = sortMode;
        this.descending = descending;
        this.visibleRows = visibleRows;
    }

    public static void encode(ServerSupplyChestViewPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.containerId);
        buffer.writeUtf(msg.query, 100);
        buffer.writeVarInt(msg.sortMode);
        buffer.writeBoolean(msg.descending);
        buffer.writeVarInt(msg.visibleRows);
    }

    public static ServerSupplyChestViewPacket decode(FriendlyByteBuf buffer) {
        int containerId = buffer.readVarInt();
        String query = buffer.readUtf(100);
        int sortMode = buffer.readVarInt();
        boolean descending = buffer.readBoolean();
        int visibleRows = buffer.readVarInt();
        return new ServerSupplyChestViewPacket(containerId, query, sortMode, descending, visibleRows);
    }

    public static class Handler {
        public static void handle(ServerSupplyChestViewPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.containerMenu instanceof SupplyChestMenu menu
                        && menu.containerId == msg.containerId) {
                    menu.applyClientView(msg.query, msg.sortMode, msg.descending, msg.visibleRows);
                }
            });
            context.setPacketHandled(true);
        }
    }
}
