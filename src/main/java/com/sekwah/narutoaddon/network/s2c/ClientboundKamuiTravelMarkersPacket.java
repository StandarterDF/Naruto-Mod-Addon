package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientPacketActions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client sync of the Kamui travel markers that belong to the origin dimension pair the
 * caster entered from. Also opens the marker manager when the server answered a held cast inside
 * the travel dimension.
 *
 * <p>Hidden markers are still sent so the manager can show them with the eye switched off; the
 * world renderer simply skips the hidden ones.</p>
 */
public class ClientboundKamuiTravelMarkersPacket {

    private static final int MAX_DIMENSION_LENGTH = 128;
    private static final int MAX_NAME_LENGTH = 64;
    private static final int MAX_MARKERS = 256;

    private final String originDimension;
    private final List<Entry> markers;
    private final boolean openMenu;
    /** When set, the client opens the rename prompt for this freshly placed marker. */
    private final UUID renameMarkerId;

    public ClientboundKamuiTravelMarkersPacket(String originDimension, List<Entry> markers, boolean openMenu) {
        this(originDimension, markers, openMenu, null);
    }

    public ClientboundKamuiTravelMarkersPacket(String originDimension, List<Entry> markers, boolean openMenu,
                                               UUID renameMarkerId) {
        this.originDimension = originDimension == null ? "" : originDimension;
        this.markers = markers == null ? List.of() : List.copyOf(markers);
        this.openMenu = openMenu;
        this.renameMarkerId = renameMarkerId;
    }

    public String originDimension() {
        return this.originDimension;
    }

    public List<Entry> markers() {
        return this.markers;
    }

    public boolean openMenu() {
        return this.openMenu;
    }

    /** @return the marker whose rename prompt should open, or null when none. */
    public UUID renameMarkerId() {
        return this.renameMarkerId;
    }

    public static void encode(ClientboundKamuiTravelMarkersPacket msg, FriendlyByteBuf buffer) {
        buffer.writeUtf(msg.originDimension, MAX_DIMENSION_LENGTH);
        buffer.writeBoolean(msg.openMenu);
        buffer.writeBoolean(msg.renameMarkerId != null);
        if (msg.renameMarkerId != null) {
            buffer.writeUUID(msg.renameMarkerId);
        }
        buffer.writeVarInt(msg.markers.size());
        for (Entry entry : msg.markers) {
            buffer.writeUUID(entry.id());
            buffer.writeDouble(entry.x());
            buffer.writeDouble(entry.y());
            buffer.writeDouble(entry.z());
            buffer.writeBoolean(entry.visible());
            buffer.writeUtf(entry.name() == null ? "" : entry.name(), MAX_NAME_LENGTH);
        }
    }

    public static ClientboundKamuiTravelMarkersPacket decode(FriendlyByteBuf buffer) {
        String originDimension = buffer.readUtf(MAX_DIMENSION_LENGTH);
        boolean openMenu = buffer.readBoolean();
        UUID renameMarkerId = buffer.readBoolean() ? buffer.readUUID() : null;
        int count = Math.min(buffer.readVarInt(), MAX_MARKERS);
        List<Entry> markers = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            markers.add(new Entry(buffer.readUUID(), buffer.readDouble(), buffer.readDouble(),
                    buffer.readDouble(), buffer.readBoolean(), buffer.readUtf(MAX_NAME_LENGTH)));
        }
        return new ClientboundKamuiTravelMarkersPacket(originDimension, markers, openMenu, renameMarkerId);
    }

    public static class Handler {
        public static void handle(ClientboundKamuiTravelMarkersPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientPacketActions.applyKamuiTravelMarkers(msg.originDimension(), msg.markers(),
                            msg.openMenu(), msg.renameMarkerId())));
            context.setPacketHandled(true);
        }
    }

    /** One marker: its id, travel-dimension coordinates, whether it shows and its optional name. */
    public record Entry(UUID id, double x, double y, double z, boolean visible, String name) {
    }
}
