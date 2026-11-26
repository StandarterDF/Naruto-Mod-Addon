package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.gui.KamuiFriendsScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client signal that opens the Kamui travel menu, carrying the caster's friends so the
 * screen does not have to trust a possibly stale client-side copy.
 *
 * <p>Offline friends are still listed (with their last known name) but cannot be picked: the
 * server has nowhere to send the caster. The selection itself is only a request - see
 * {@code ServerKamuiTravelPacket} - and the server re-checks the friendship, the eye, the chakra
 * and that the menu was actually opened by a held Kamui cast.</p>
 */
public class ClientboundKamuiFriendsPacket {

    private static final int MAX_DIMENSION_LENGTH = 128;

    private final List<Entry> friends;

    public ClientboundKamuiFriendsPacket(List<Entry> friends) {
        this.friends = friends;
    }

    public List<Entry> friends() {
        return this.friends;
    }

    public static void encode(ClientboundKamuiFriendsPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.friends.size());
        for (Entry entry : msg.friends) {
            buffer.writeUUID(entry.id());
            buffer.writeUtf(entry.name());
            buffer.writeBoolean(entry.online());
            buffer.writeUtf(entry.dimension() == null ? "" : entry.dimension(), MAX_DIMENSION_LENGTH);
            buffer.writeVarInt(entry.distance());
        }
    }

    public static ClientboundKamuiFriendsPacket decode(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<Entry> friends = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            UUID id = buffer.readUUID();
            String name = buffer.readUtf();
            boolean online = buffer.readBoolean();
            String dimension = buffer.readUtf(MAX_DIMENSION_LENGTH);
            int distance = buffer.readVarInt();
            friends.add(new Entry(id, name, online, dimension.isEmpty() ? null : dimension, distance));
        }
        return new ClientboundKamuiFriendsPacket(friends);
    }

    public static class Handler {
        public static void handle(ClientboundKamuiFriendsPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> net.minecraft.client.Minecraft.getInstance()
                            .setScreen(new KamuiFriendsScreen(msg.friends))));
            context.setPacketHandled(true);
        }
    }

    /**
     * One card of the Kamui menu: the friend, the last name the server knows, whether they are on,
     * the dimension they are currently in, and how many blocks away they are when that dimension is
     * the same as the caster's ({@code -1} means "not measurable, show the dimension instead").
     */
    public record Entry(UUID id, String name, boolean online, String dimension, int distance) {
    }
}
