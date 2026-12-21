package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiTravelMarkersPacket;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.UUID;

/**
 * Client-side cache of the Kamui travel markers belonging to the origin dimension pair the local
 * player entered from. Filled by {@link ClientboundKamuiTravelMarkersPacket}; read by the world
 * renderer and by the marker manager screen.
 */
public final class ClientKamuiTravelMarkers {

    private static String originDimension = "";
    private static List<ClientboundKamuiTravelMarkersPacket.Entry> markers = List.of();

    private ClientKamuiTravelMarkers() {
    }

    public static void apply(String origin, List<ClientboundKamuiTravelMarkersPacket.Entry> entries) {
        originDimension = origin == null ? "" : origin;
        markers = entries == null ? List.of() : List.copyOf(entries);
    }

    public static void clear() {
        originDimension = "";
        markers = List.of();
    }

    /** @return the origin dimension id the current marker list belongs to (empty when none). */
    public static String originDimension() {
        return originDimension;
    }

    public static List<ClientboundKamuiTravelMarkersPacket.Entry> markers() {
        return markers;
    }

    /**
     * Stable per-marker colour derived from its id (0xRRGGBB): every marker gets its own hue so
     * they can be told apart both in the world and in the manager card icon.
     */
    public static int markerColor(UUID id) {
        int hash = id == null ? 0 : id.hashCode();
        float hue = ((hash % 360) + 360) % 360 / 360.0f;
        float saturation = 0.62f + (((hash >>> 9) & 0x3F) / 63.0f) * 0.28f;
        float brightness = 0.88f + (((hash >>> 17) & 0x1F) / 31.0f) * 0.12f;
        return Mth.hsvToRgb(hue, saturation, brightness);
    }
}
