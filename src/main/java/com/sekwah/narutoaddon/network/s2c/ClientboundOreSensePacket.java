package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientOreSenseData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Hands the caster of an ore sense pulse the blocks the server found, and what each one is.
 *
 * <p>The client cannot scan for this itself - the blocks may be in chunks it has not loaded - so the
 * search happens on the server and only the result crosses over. Each marker carries an index into
 * the palette sent with it; the palette entry says which item the block drops and which colour the
 * outline should use. Every distinct block gets its own entry, so a modded tin vein is told apart
 * from an iron one without the client knowing either mod.</p>
 *
 * <p>The client owns how long the picture lasts and how it fades. An empty list is never sent by a
 * successful cast, but decoding one is harmless.</p>
 */
public class ClientboundOreSensePacket {

    /** Caps on decode: a bad packet must never be able to grow the client's memory. */
    private static final int MAX_MARKERS = 8192;
    private static final int MAX_KINDS = 128;

    private final List<Marker> markers;
    private final List<Kind> kinds;
    /** How long the client should keep drawing this pulse, in ticks. Chosen by the caster's mastery. */
    private final int duration;

    public ClientboundOreSensePacket(List<Marker> markers, List<Kind> kinds) {
        this(markers, kinds, 20 * 5);
    }

    public ClientboundOreSensePacket(List<Marker> markers, List<Kind> kinds, int duration) {
        this.markers = markers;
        this.kinds = kinds;
        this.duration = Math.max(1, duration);
    }

    public List<Marker> markers() {
        return this.markers;
    }

    /** One representative item and outline colour per distinct block the pulse found. */
    public List<Kind> kinds() {
        return this.kinds;
    }

    public int duration() {
        return this.duration;
    }

    public static void encode(ClientboundOreSensePacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.kinds.size());
        for (Kind kind : msg.kinds) {
            buffer.writeItem(kind.icon());
            buffer.writeInt(kind.colour());
        }
        buffer.writeVarInt(msg.markers.size());
        for (Marker marker : msg.markers) {
            buffer.writeBlockPos(marker.pos());
            buffer.writeVarInt(marker.kind());
        }
        buffer.writeVarInt(msg.duration);
    }

    public static ClientboundOreSensePacket decode(FriendlyByteBuf buffer) {
        // Every announced entry is read even when it is dropped over the cap, otherwise the rest of
        // the buffer would be parsed at the wrong offset and the whole packet would desync.
        int kindCount = Math.max(0, buffer.readVarInt());
        int storedKinds = Math.min(kindCount, MAX_KINDS);
        List<Kind> kinds = new ArrayList<>(storedKinds);
        for (int i = 0; i < kindCount; i++) {
            ItemStack icon = buffer.readItem();
            int colour = buffer.readInt();
            if (i < storedKinds) {
                kinds.add(new Kind(icon, colour));
            }
        }
        int markerCount = Math.max(0, buffer.readVarInt());
        int storedMarkers = Math.min(markerCount, MAX_MARKERS);
        List<Marker> markers = new ArrayList<>(storedMarkers);
        for (int i = 0; i < markerCount; i++) {
            BlockPos pos = buffer.readBlockPos();
            int kind = buffer.readVarInt();
            if (i < storedMarkers) {
                markers.add(new Marker(pos, kind));
            }
        }
        return new ClientboundOreSensePacket(markers, kinds, buffer.readVarInt());
    }

    public static class Handler {
        public static void handle(ClientboundOreSensePacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientOreSenseData.apply(msg.markers, msg.kinds, msg.duration)));
            context.setPacketHandled(true);
        }
    }

    /** One block the pulse found, and which palette entry it belongs to. */
    public record Marker(BlockPos pos, int kind) {
    }

    /** The representative item of a marker kind and the colour its outline is drawn in. */
    public record Kind(ItemStack icon, int colour) {
    }
}
