package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.network.s2c.ClientboundRevealPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Client end of the Byakugan's deeper sight: the blocks the server found, held until they fade.
 *
 * <p>The picture is deliberately short-lived. A reveal is a glance through a wall, not a map the
 * caster keeps; once the timer runs down the list is dropped and the renderer stops drawing. A new
 * cast replaces the old picture rather than stacking on it, so two looks in a row do not leave a
 * smear of old boxes behind.</p>
 *
 * <p>Alongside the markers the server sends one representative item per kind and the best stacks
 * from each container. The renderer uses them for the billboard labels and the contents row; the
 * data here is passive and is dropped with the pulse.</p>
 */
public final class ClientRevealData {

    private static final float FADE_OUT_TICKS = 10f;

    private static List<ClientboundRevealPacket.Marker> markers = List.of();
    private static List<ClientboundRevealPacket.KindIcon> kindIcons = List.of();
    private static List<ClientboundRevealPacket.ContainerInfo> containers = List.of();
    private static float remaining;
    private static float total = 1f;

    private ClientRevealData() {
    }

    /** Called from the packet handler. */
    public static void apply(List<ClientboundRevealPacket.Marker> incoming, int duration) {
        apply(incoming, duration, List.of(), List.of());
    }

    /** Called from the packet handler, with kind icons and container contents. */
    public static void apply(List<ClientboundRevealPacket.Marker> incoming, int duration,
                             List<ClientboundRevealPacket.KindIcon> incomingIcons,
                             List<ClientboundRevealPacket.ContainerInfo> incomingContainers) {
        if (incoming.isEmpty() && incomingIcons.isEmpty() && incomingContainers.isEmpty()) {
            // An empty pulse is the server saying there is nothing to see. Drop the previous
            // picture at once instead of letting its timer keep stale markers on screen.
            clear();
            return;
        }
        markers = new ArrayList<>(incoming);
        kindIcons = List.copyOf(incomingIcons);
        containers = List.copyOf(incomingContainers);
        remaining = duration;
        total = Math.max(1f, duration);
    }

    /**
     * Drops the current picture. Used when the body it belonged to is gone or the world changes:
     * block positions and container stacks from another level must never be drawn in this one.
     */
    public static void clear() {
        markers = List.of();
        kindIcons = List.of();
        containers = List.of();
        remaining = 0f;
        total = 1f;
    }

    /** Ticked by the client; the list clears itself when the glance is over. */
    public static void tick() {
        if (remaining <= 0f) {
            if (!markers.isEmpty()) {
                markers = List.of();
            }
            if (!kindIcons.isEmpty()) {
                kindIcons = List.of();
            }
            if (!containers.isEmpty()) {
                containers = List.of();
            }
            return;
        }
        remaining -= 1f;
    }

    public static List<ClientboundRevealPacket.Marker> markers() {
        return markers;
    }

    /** The representative stack for a marker kind, or EMPTY when the server did not send one. */
    public static ItemStack iconFor(byte kind) {
        for (ClientboundRevealPacket.KindIcon kindIcon : kindIcons) {
            if (kindIcon.kind() == kind) {
                // A copy: the HUD must never be able to shrink or alter the cached packet data.
                return kindIcon.icon().copy();
            }
        }
        return ItemStack.EMPTY;
    }

    /** Every container found by the pulse with its most valuable stacks. */
    public static List<ClientboundRevealPacket.ContainerInfo> containers() {
        return containers;
    }

    /** How solid the picture is, 1 at the moment of the cast and 0 when it is gone. */
    public static float alpha() {
        if (remaining <= 0f) {
            return 0f;
        }
        return Math.min(1f, remaining / FADE_OUT_TICKS) * Math.min(1f, remaining / total + 0.35f);
    }

    /** Whether a block position is currently part of the picture. Used by the field's HP overlay. */
    public static boolean holds(BlockPos pos) {
        for (ClientboundRevealPacket.Marker marker : markers) {
            if (marker.pos().equals(pos)) {
                return true;
            }
        }
        return false;
    }
}
