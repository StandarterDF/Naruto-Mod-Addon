package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.menu.SupplyChestMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Returns the caster's localized display names and tooltip text for the supply chest templates
 * named in {@code ClientboundSupplyChestContentsPacket}. The server stores them per template entry
 * so search and name sorting run in the client's language even on a dedicated server.
 */
public class ServerSupplyChestTextsPacket {

    public static final int MAX_NAME = 256;
    public static final int MAX_DESCRIPTION = 2048;

    private final int containerId;
    private final int[] entryIds;
    private final String[] names;
    private final String[] descriptions;

    public ServerSupplyChestTextsPacket(int containerId, int[] entryIds, String[] names, String[] descriptions) {
        this.containerId = containerId;
        this.entryIds = entryIds;
        this.names = names;
        this.descriptions = descriptions;
    }

    public static void encode(ServerSupplyChestTextsPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.containerId);
        int count = msg.entryIds.length;
        buffer.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buffer.writeVarInt(msg.entryIds[i]);
            buffer.writeUtf(clip(msg.names, i, MAX_NAME), MAX_NAME);
            buffer.writeUtf(clip(msg.descriptions, i, MAX_DESCRIPTION), MAX_DESCRIPTION);
        }
    }

    private static String clip(String[] values, int index, int max) {
        if (values == null || index >= values.length || values[index] == null) {
            return "";
        }
        String value = values[index];
        return value.length() > max ? value.substring(0, max) : value;
    }

    public static ServerSupplyChestTextsPacket decode(FriendlyByteBuf buffer) {
        int containerId = buffer.readVarInt();
        int count = buffer.readVarInt();
        if (count < 0 || count > 65536) {
            count = 0;
        }
        int[] entryIds = new int[count];
        String[] names = new String[count];
        String[] descriptions = new String[count];
        for (int i = 0; i < count; i++) {
            entryIds[i] = buffer.readVarInt();
            names[i] = buffer.readUtf(MAX_NAME);
            descriptions[i] = buffer.readUtf(MAX_DESCRIPTION);
        }
        return new ServerSupplyChestTextsPacket(containerId, entryIds, names, descriptions);
    }

    public static class Handler {
        public static void handle(ServerSupplyChestTextsPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null && player.containerMenu instanceof SupplyChestMenu menu
                        && menu.containerId == msg.containerId) {
                    menu.applyClientTexts(msg.entryIds, msg.names, msg.descriptions);
                }
            });
            context.setPacketHandled(true);
        }
    }
}
