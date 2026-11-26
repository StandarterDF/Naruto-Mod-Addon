package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.network.s2c.ClientboundOreSensePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Client end of the ore sense pulse: the blocks the server found and how long the picture has left.
 *
 * <p>A pulse is a moment, not a stance. The positions arrive once, are drawn for five seconds and
 * then dropped; nothing asks the server for a refresh. The last second fades out so the boxes do not
 * blink off all at once. The state is cleared when the level goes away, so leaving a world does not
 * leave the previous pulse hanging in the next one.</p>
 */
public final class ClientOreSenseData {

    /** How long a pulse stays visible when the server does not say, in client ticks. */
    private static final int DEFAULT_DURATION = 20 * 5;

    /** How long the fade at the end of the pulse lasts, in ticks. */
    private static final float FADE_TICKS = 20f;

    private static List<ClientboundOreSensePacket.Marker> markers = List.of();
    private static List<ClientboundOreSensePacket.Kind> kinds = List.of();
    private static long expiresAt;

    /** Blocks of a Byakugan sonar vein, drawn until their own clock runs out. */
    private static List<BlockPos> veinPositions = List.of();
    private static long veinExpiresAt;

    private ClientOreSenseData() {
    }

    /** Stores a freshly found pulse and starts its clock. */
    public static void apply(List<ClientboundOreSensePacket.Marker> incoming,
                             List<ClientboundOreSensePacket.Kind> incomingKinds) {
        apply(incoming, incomingKinds, DEFAULT_DURATION);
    }

    /**
     * Stores a freshly found pulse with the duration the caster's mastery bought: a beginner's read
     * is short, a mastered one lingers long enough to plan a dig.
     */
    public static void apply(List<ClientboundOreSensePacket.Marker> incoming,
                             List<ClientboundOreSensePacket.Kind> incomingKinds, int duration) {
        markers = new ArrayList<>(incoming);
        kinds = List.copyOf(incomingKinds);
        Minecraft mc = Minecraft.getInstance();
        expiresAt = mc.level == null ? 0L : mc.level.getGameTime() + Math.max(1, duration);
    }

    /** Stores a Byakugan sonar vein and starts its clock. */
    public static void applyVein(List<BlockPos> incoming) {
        applyVein(incoming, 200);
    }

    public static void applyVein(List<BlockPos> incoming, int duration) {
        veinPositions = new ArrayList<>(incoming);
        Minecraft mc = Minecraft.getInstance();
        veinExpiresAt = mc.level == null ? 0L : mc.level.getGameTime() + Math.max(1, duration);
    }

    /** The blocks still being drawn. Empty once the pulse has run out. */
    public static List<ClientboundOreSensePacket.Marker> markers() {
        if (alpha() <= 0f) {
            return List.of();
        }
        return markers;
    }

    /** The palette of the current pulse: one item and colour per distinct block kind. */
    public static List<ClientboundOreSensePacket.Kind> kinds() {
        return alpha() <= 0f ? List.of() : kinds;
    }

    /** 1 while the pulse is solid, sliding to 0 over its final second, and 0 once it is gone. */
    public static float alpha() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || expiresAt <= 0L) {
            return 0f;
        }
        long left = expiresAt - mc.level.getGameTime();
        if (left <= 0L) {
            return 0f;
        }
        return Math.min(1f, left / FADE_TICKS);
    }

    /** The blocks of the sonar vein still being drawn. Empty once it has run out. */
    public static List<BlockPos> veinPositions() {
        if (veinAlpha() <= 0f) {
            return List.of();
        }
        return veinPositions;
    }

    /** 1 while the vein is solid, sliding to 0 over its final second. */
    public static float veinAlpha() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || veinExpiresAt <= 0L) {
            return 0f;
        }
        long left = veinExpiresAt - mc.level.getGameTime();
        if (left <= 0L) {
            return 0f;
        }
        return Math.min(1f, left / FADE_TICKS);
    }

    /** Drops the pulse when the level is gone or the time is up. Called once per client tick. */
    public static void tick(Minecraft mc) {
        if (mc.level == null) {
            markers = List.of();
            kinds = List.of();
            expiresAt = 0L;
            veinPositions = List.of();
            veinExpiresAt = 0L;
            return;
        }
        if (expiresAt > 0L && mc.level.getGameTime() >= expiresAt) {
            markers = List.of();
            kinds = List.of();
            expiresAt = 0L;
        }
        if (veinExpiresAt > 0L && mc.level.getGameTime() >= veinExpiresAt) {
            veinPositions = List.of();
            veinExpiresAt = 0L;
        }
    }
}
