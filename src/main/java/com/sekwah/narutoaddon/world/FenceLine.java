package com.sekwah.narutoaddon.world;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.HashSet;
import java.util.Set;

/**
 * Connection bookkeeping for the fence outlines built by structure code.
 *
 * <p>Structure pieces write through {@link net.minecraft.server.level.WorldGenRegion}, whose
 * {@code setBlock} ignores the update flags entirely: no neighbour shape is ever recalculated. A fence
 * therefore keeps whatever connections are in the state we hand it, and a plain
 * {@code defaultBlockState()} renders as an isolated post in the middle of its block.</p>
 *
 * <p>The layout is known here, so the outline itself becomes the source of truth: cells are declared
 * either as rails (fences) or as anchors (solid posts, which rails attach to like walls). Each rail is
 * then placed with its four connection properties already set, which also works across chunk borders,
 * where the neighbouring chunk has not been written yet.</p>
 */
final class FenceLine {

    private final Set<Long> rails = new HashSet<>();
    private final Set<Long> anchors = new HashSet<>();

    /** Declares a cell that carries a fence. */
    void rail(int x, int z) {
        this.rails.add(key(x, z));
    }

    /** Declares a solid post; rails next to it connect to it the way they connect to a wall. */
    void anchor(int x, int z) {
        this.anchors.add(key(x, z));
    }

    /** True when the cell was declared as an anchor (so callers can place a pillar there instead). */
    boolean isAnchor(int x, int z) {
        return this.anchors.contains(key(x, z));
    }

    boolean hasRail(int x, int z) {
        return this.rails.contains(key(x, z));
    }

    /** Every rail cell registered so far, as {x, z} pairs. */
    java.util.List<int[]> cells() {
        java.util.List<int[]> cells = new java.util.ArrayList<>(this.rails.size());
        for (long key : this.rails) {
            cells.add(new int[]{(int) (key >> 32), (int) key});
        }
        return cells;
    }

    /** The fence state for one rail cell, with every connection this outline implies. */
    BlockState state(BlockState base, int x, int z) {
        BlockState state = base;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            int nx = x + direction.getStepX();
            int nz = z + direction.getStepZ();
            long neighbour = key(nx, nz);
            boolean connect = this.rails.contains(neighbour) || this.anchors.contains(neighbour);
            state = state.setValue(property(direction), connect);
        }
        return state;
    }

    private static BooleanProperty property(Direction direction) {
        return switch (direction) {
            case NORTH -> CrossCollisionBlock.NORTH;
            case SOUTH -> CrossCollisionBlock.SOUTH;
            case EAST -> CrossCollisionBlock.EAST;
            default -> CrossCollisionBlock.WEST;
        };
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
