package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.abilities.jutsus.KamuiTravelAbility;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server request from the Kamui marker manager: toggle a marker's visibility (the eye
 * button) or delete it. The server only accepts it from a body standing in the travel dimension and
 * only touches that player's own markers for their current origin dimension pair.
 */
public class ServerKamuiMarkerPacket {

    public static final int ACTION_TOGGLE_VISIBLE = 0;
    public static final int ACTION_DELETE = 1;
    public static final int ACTION_RENAME = 2;

    private static final int MAX_NAME_LENGTH = 64;

    private final int action;
    private final UUID markerId;
    private final String name;

    public ServerKamuiMarkerPacket(int action, UUID markerId) {
        this(action, markerId, "");
    }

    public ServerKamuiMarkerPacket(int action, UUID markerId, String name) {
        this.action = action;
        this.markerId = markerId;
        this.name = name == null ? "" : name;
    }

    public int action() {
        return this.action;
    }

    public UUID markerId() {
        return this.markerId;
    }

    public String name() {
        return this.name;
    }

    public static void encode(ServerKamuiMarkerPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.action);
        buffer.writeUUID(msg.markerId);
        buffer.writeUtf(msg.name, MAX_NAME_LENGTH);
    }

    public static ServerKamuiMarkerPacket decode(FriendlyByteBuf buffer) {
        int action = buffer.readVarInt();
        UUID markerId = buffer.readUUID();
        String name = buffer.readUtf(MAX_NAME_LENGTH);
        return new ServerKamuiMarkerPacket(action, markerId, name);
    }

    public static class Handler {
        public static void handle(ServerKamuiMarkerPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) {
                    return;
                }
                KamuiTravelAbility.handleMarkerAction(player, msg.action(), msg.markerId(), msg.name());
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
