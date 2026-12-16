package com.sekwah.narutoaddon.client.renderer;

import com.sekwah.narutoaddon.network.s2c.ClientboundRevealPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Groups one pulse picture into veins: blocks of the same kind that touch face to face.
 *
 * <p>A single ore vein arrives as a dozen markers and should read as one thing, with one glow
 * and one label, rather than a dozen overlapping boxes. The flood fill only walks the six face
 * neighbours, so two veins touching at a corner stay two clusters on purpose.</p>
 */
public final class XrayClusterer {

    private XrayClusterer() {
    }

    /** One vein of the picture: every block, its centre and its block-space bounds. */
    public record Cluster(byte kind, List<BlockPos> blocks, Vec3 center, AABB bounds) {
        public int count() {
            return blocks.size();
        }
    }

    /**
     * Groups markers by kind and face adjacency. The returned list and every block list in it
     * are immutable; an empty input returns {@code List.of()}.
     */
    public static List<Cluster> cluster(List<ClientboundRevealPacket.Marker> markers) {
        return cluster(markers, Map.of());
    }

    /**
     * Groups markers by a per-position group id and face adjacency, falling back to the marker
     * kind where no explicit group is given. Modded ores all arrive as {@code KIND_ORE_OTHER}, so
     * the renderer uses this to keep two different ores that happen to touch in separate clusters.
     */
    public static List<Cluster> cluster(List<ClientboundRevealPacket.Marker> markers,
                                        Map<Long, Long> groups) {
        if (markers == null || markers.isEmpty()) {
            return List.of();
        }
        Map<Long, ClientboundRevealPacket.Marker> byPos = new HashMap<>(markers.size() * 2);
        for (ClientboundRevealPacket.Marker marker : markers) {
            if (marker == null || marker.pos() == null) {
                continue;
            }
            byPos.putIfAbsent(marker.pos().asLong(), marker);
        }
        if (byPos.isEmpty()) {
            return List.of();
        }
        Set<Long> visited = new HashSet<>(byPos.size() * 2);
        List<Cluster> out = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (ClientboundRevealPacket.Marker seed : byPos.values()) {
            long seedKey = seed.pos().asLong();
            if (!visited.add(seedKey)) {
                continue;
            }
            byte kind = seed.kind();
            long seedGroup = groupOf(groups, seed);
            List<BlockPos> blocks = new ArrayList<>();
            blocks.add(seed.pos());
            int minX = seed.pos().getX();
            int minY = seed.pos().getY();
            int minZ = seed.pos().getZ();
            int maxX = minX;
            int maxY = minY;
            int maxZ = minZ;
            queue.clear();
            queue.add(seed.pos());
            while (!queue.isEmpty()) {
                BlockPos current = queue.removeFirst();
                for (Direction direction : Direction.values()) {
                    BlockPos next = current.relative(direction);
                    long nextKey = next.asLong();
                    if (visited.contains(nextKey)) {
                        continue;
                    }
                    ClientboundRevealPacket.Marker found = byPos.get(nextKey);
                    if (found == null || found.kind() != kind || groupOf(groups, found) != seedGroup) {
                        continue;
                    }
                    visited.add(nextKey);
                    queue.add(next);
                    blocks.add(next);
                    minX = Math.min(minX, next.getX());
                    minY = Math.min(minY, next.getY());
                    minZ = Math.min(minZ, next.getZ());
                    maxX = Math.max(maxX, next.getX());
                    maxY = Math.max(maxY, next.getY());
                    maxZ = Math.max(maxZ, next.getZ());
                }
            }
            Vec3 sum = Vec3.ZERO;
            for (BlockPos pos : blocks) {
                sum = sum.add(Vec3.atCenterOf(pos));
            }
            Vec3 center = sum.scale(1.0d / blocks.size());
            AABB bounds = new AABB(minX, minY, minZ, maxX + 1.0d, maxY + 1.0d, maxZ + 1.0d);
            out.add(new Cluster(kind, List.copyOf(blocks), center, bounds));
        }
        return List.copyOf(out);
    }

    private static long groupOf(Map<Long, Long> groups, ClientboundRevealPacket.Marker marker) {
        if (groups == null || groups.isEmpty()) {
            return marker.kind();
        }
        Long custom = groups.get(marker.pos().asLong());
        return custom != null ? custom : marker.kind();
    }

    /**
     * The kind of every marked block by packed position. Used by the renderer to drop the faces
     * two blocks of the same kind share, even when they somehow ended up in different clusters.
     */
    public static Map<Long, Byte> kindsByPos(List<ClientboundRevealPacket.Marker> markers) {
        if (markers == null || markers.isEmpty()) {
            return Map.of();
        }
        Map<Long, Byte> kinds = new HashMap<>(markers.size() * 2);
        for (ClientboundRevealPacket.Marker marker : markers) {
            if (marker == null || marker.pos() == null) {
                continue;
            }
            kinds.putIfAbsent(marker.pos().asLong(), marker.kind());
        }
        return Map.copyOf(kinds);
    }

    /** True when the face neighbour exists in the picture and has the same kind. */
    public static boolean sameKind(Map<Long, Byte> kindsByPos, BlockPos pos, Direction direction) {
        if (kindsByPos == null || kindsByPos.isEmpty() || pos == null || direction == null) {
            return false;
        }
        Byte own = kindsByPos.get(pos.asLong());
        if (own == null) {
            return false;
        }
        Byte neighbour = kindsByPos.get(pos.relative(direction).asLong());
        return neighbour != null && neighbour.byteValue() == own.byteValue();
    }
}
