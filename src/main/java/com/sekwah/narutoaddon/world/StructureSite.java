package com.sekwah.narutoaddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Arrays;
import java.util.Optional;

/**
 * Picks a spot and an anchor height for a surface structure.
 *
 * <p>The first version of this code used {@code Structure#getLowestY}, which samples the
 * <em>lowest</em> corner of a 16x16 box: on a hillside the building was anchored at the foot of the
 * slope and the hill grew over it. The second version anchored on the 90th height percentile of the
 * whole footprint, which stopped the burying but made the structure hang in the air whenever the
 * ground under its centre was lower than the high side (a sacred tree standing on invisible roots
 * over water).</p>
 *
 * <p>This version anchors on the ground under the <em>centre</em> of the footprint, so the building
 * sits where a player standing there would expect it to. What remains is the footprint check: every
 * sampled point must stay within a few blocks of the centre height, otherwise the site is refused.
 * The pieces flatten their own footprint anyway ({@code clearAndFloor} cuts a few blocks above the
 * floor and lays a floor under it), so a gentle slope is fine - only cliffs and mountainsides are
 * rejected. Measuring deviation from the centre rather than the spread of all samples is what keeps
 * ordinary rolling hills from rejecting almost every candidate.</p>
 */
final class StructureSite {

    /** How many surface samples to take across the footprint: odd, so the centre is one of them. */
    private static final int SAMPLES = 9;

    /** Half-size of the small patch the anchor is taken from; 1 gives a 3x3 patch. */
    private static final int PATCH = 1;

    private StructureSite() {
    }

    /**
     * @param radius       half the footprint, in blocks, measured from the chunk centre
     * @param maxDeviation how many blocks a sampled point may differ from the centre height
     * @return the Y of the first free block above the ground at the centre of the footprint - the
     *     level a structure's base sits on - or empty when the site is too rough
     */
    static Optional<Integer> find(Structure.GenerationContext context, int radius, int maxDeviation) {
        ChunkPos chunk = context.chunkPos();
        BlockPos centre = chunk.getMiddleBlockPosition(0);
        int[] heights = new int[SAMPLES * SAMPLES];
        int index = 0;
        for (int i = 0; i < SAMPLES; i++) {
            int dx = -radius + (2 * radius * i) / (SAMPLES - 1);
            for (int j = 0; j < SAMPLES; j++) {
                int dz = -radius + (2 * radius * j) / (SAMPLES - 1);
                heights[index++] = heightAt(context, centre.getX() + dx, centre.getZ() + dz);
            }
        }

        int anchor = anchorHeight(context, centre);
        for (int height : heights) {
            if (Math.abs(height - anchor) > maxDeviation) {
                return Optional.empty();
            }
        }
        // The heightmap reports the top solid block; a structure's base (floor, trunk) belongs on the
        // block above it.
        return Optional.of(anchor + 1);
    }

    /**
     * Median surface of a small patch under the chunk centre, which is where a player standing there
     * would put their feet. A single column would be thrown off by a one-block hole or a tree trunk,
     * so a handful of columns are sampled and the middle one wins.
     */
    private static int anchorHeight(Structure.GenerationContext context, BlockPos centre) {
        int side = PATCH * 2 + 1;
        int[] patch = new int[side * side];
        int index = 0;
        for (int dx = -PATCH; dx <= PATCH; dx++) {
            for (int dz = -PATCH; dz <= PATCH; dz++) {
                patch[index++] = heightAt(context, centre.getX() + dx, centre.getZ() + dz);
            }
        }
        Arrays.sort(patch);
        return patch[patch.length / 2];
    }

    private static int heightAt(Structure.GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstOccupiedHeight(x, z,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                context.heightAccessor(), context.randomState());
    }
}
