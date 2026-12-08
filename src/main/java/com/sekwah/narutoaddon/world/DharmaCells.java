package com.sekwah.narutoaddon.world;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * Where each caster's Dharma box sits in the shared pocket dimension.
 *
 * <p>The dimension itself is one world, but every player gets a room of their own: the room is
 * placed in a deterministic cell of a large grid, and the cell is derived from the player's name.
 * The name is used rather than the UUID on purpose - on offline servers the same name can appear
 * with different UUIDs, while the name is what the player recognises as their box. The trade-off is
 * that a name change gives a new box; that is the cost of making the key the visible one.</p>
 *
 * <p>The old single room at {@code 0..47} is cell {@code (0, 0)}. It remains a valid cell, so old
 * worlds keep their block data, but only a name that hashes there lands in it.</p>
 *
 * <p>{@code LAYOUT_VERSION} is part of the hash. Bumping it moves every caster to a new cell in one
 * step - used when the grid itself changed (the pitch went from 128 blocks to 64 chunks), because a
 * room written under the old grid would otherwise sit in the middle of nowhere. Old rooms are not
 * deleted, just orphaned: their blocks stay in the save, no name resolves to them, and the new box
 * is generated fresh.</p>
 */
public final class DharmaCells {

    /**
     * Distance between neighbouring rooms, in blocks: sixty-four chunks. A room is 48 wide, so the
     * gap between two boxes is about a thousand blocks - one island per caster instead of the old
     * 128-block pitch, where several rooms fit inside a single view distance and looked like a
     * field of boxes.
     */
    public static final int CELL_SIZE = 64 * 16;

    /** Cells per axis. With the 1024-block pitch the furthest room is about 8.4 million blocks out. */
    public static final int GRID = 8192;

    /** Room side and height, shared with the chunk generator. */
    public static final int ROOM = 48;
    public static final int FLOOR_Y = 63;
    public static final int CEIL_Y = 110;

    /** Distance from the room's minimum corner to the usual arrival point. */
    private static final double ARRIVAL_OFFSET = 8.0d;

    private DharmaCells() {
    }

    /** @return the cell index on the X axis for this player name. */
    public static int cellX(String playerName) {
        return (int) Math.floorMod(hash(playerName, 0), (long) GRID);
    }

    /** @return the cell index on the Z axis for this player name. */
    public static int cellZ(String playerName) {
        return (int) Math.floorMod(hash(playerName, 1), (long) GRID);
    }

    public static int originX(String playerName) {
        return cellX(playerName) * CELL_SIZE;
    }

    public static int originZ(String playerName) {
        return cellZ(playerName) * CELL_SIZE;
    }

    /** The usual point a caster lands on inside their own box. */
    public static double arrivalX(String playerName) {
        return originX(playerName) + ARRIVAL_OFFSET;
    }

    public static double arrivalZ(String playerName) {
        return originZ(playerName) + ARRIVAL_OFFSET;
    }

    /** The middle of the room, where a banished body is dropped. */
    public static double centerX(String playerName) {
        return originX(playerName) + ROOM / 2.0d;
    }

    public static double centerZ(String playerName) {
        return originZ(playerName) + ROOM / 2.0d;
    }

    public static boolean validCell(int cellX, int cellZ) {
        return cellX >= 0 && cellX < GRID && cellZ >= 0 && cellZ < GRID;
    }

    /** @return whether the block column lies inside some room. */
    public static boolean insideRoom(int x, int z) {
        int cellX = Math.floorDiv(x, CELL_SIZE);
        int cellZ = Math.floorDiv(z, CELL_SIZE);
        if (!validCell(cellX, cellZ)) {
            return false;
        }
        int minX = cellX * CELL_SIZE;
        int minZ = cellZ * CELL_SIZE;
        return x >= minX && x < minX + ROOM && z >= minZ && z < minZ + ROOM;
    }

    /** @return whether this block is the one anchor of a room, at the middle of its ceiling. */
    public static boolean isSkyAnchor(net.minecraft.core.BlockPos pos) {
        if (pos.getY() != CEIL_Y) {
            return false;
        }
        int cellX = Math.floorDiv(pos.getX(), CELL_SIZE);
        int cellZ = Math.floorDiv(pos.getZ(), CELL_SIZE);
        if (!validCell(cellX, cellZ)) {
            return false;
        }
        return pos.getX() == cellX * CELL_SIZE + ROOM / 2
                && pos.getZ() == cellZ * CELL_SIZE + ROOM / 2;
    }

    /** @return whether the point is inside the room assigned to this player. */
    public static boolean insideOwnRoom(String playerName, double x, double y, double z) {
        int blockX = (int) Math.floor(x);
        int blockY = (int) Math.floor(y);
        int blockZ = (int) Math.floor(z);
        return blockY >= FLOOR_Y && blockY <= CEIL_Y
                && Math.floorDiv(blockX, CELL_SIZE) == cellX(playerName)
                && Math.floorDiv(blockZ, CELL_SIZE) == cellZ(playerName)
                && insideRoom(blockX, blockZ);
    }

    /**
     * Version of the room layout. Bumping it re-hashes every caster onto a fresh cell, which is how
     * an old world is moved off the boxes it used to share. The old rooms are simply left behind:
     * the dimension keeps their block data, but no name maps onto them any more.
     */
    private static final String LAYOUT_VERSION = "v2";

    private static long hash(String playerName, int axis) {
        String key = "narutoaddon:dharma:" + LAYOUT_VERSION + ":" + axis + ":"
                + (playerName == null ? "" : playerName.toLowerCase(Locale.ROOT));
        UUID id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        return id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 32);
    }
}
