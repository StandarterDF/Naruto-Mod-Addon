package com.sekwah.narutoaddon.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Temporary light left behind by a fire technique.
 *
 * <p>The light is a vanilla light block (invisible, no collision, no drops) placed only in air and
 * forgotten after a short while, so a breath or a fireball can illuminate a cave for a moment
 * without leaving permanent fire or torches behind. Each world keeps its own map of placed
 * positions and expiry ticks; the map is keyed weakly by the {@link ServerLevel} and cleared when
 * the world unloads.</p>
 */
public final class FireLight {

    private static final int LIGHT_LEVEL = 15;

    private static final Map<ServerLevel, Map<BlockPos, Long>> LIGHTS = new WeakHashMap<>();

    private FireLight() {
    }

    /**
     * Places or refreshes a temporary light at {@code pos}. Existing non-air blocks are never
     * replaced; an existing temporary light at the same position keeps the later expiry.
     */
    public static void place(ServerLevel level, BlockPos pos, int durationTicks) {
        if (durationTicks <= 0 || !level.hasChunkAt(pos)) {
            return;
        }
        BlockState existing = level.getBlockState(pos);
        if (!existing.isAir() && !existing.is(Blocks.LIGHT)) {
            return;
        }
        long until = level.getGameTime() + durationTicks;
        Map<BlockPos, Long> lights = LIGHTS.computeIfAbsent(level, key -> new HashMap<>());
        BlockPos key = pos.immutable();
        Long previous = lights.get(key);
        long expiry = previous == null ? until : Math.max(previous, until);
        lights.put(key, expiry);
        if (!existing.is(Blocks.LIGHT)) {
            level.setBlock(key, lightState(), 3);
        } else if (existing.getValue(LightBlock.LEVEL) < LIGHT_LEVEL) {
            level.setBlock(key, lightState(), 3);
        }
    }

    private static BlockState lightState() {
        return Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, LIGHT_LEVEL);
    }

    /** Removes expired temporary lights; called from the level tick event. */
    public static void tick(ServerLevel level) {
        Map<BlockPos, Long> lights = LIGHTS.get(level);
        if (lights == null || lights.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<Map.Entry<BlockPos, Long>> iterator = lights.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<BlockPos, Long> entry = iterator.next();
            if (now < entry.getValue()) {
                continue;
            }
            BlockPos pos = entry.getKey();
            if (!level.hasChunkAt(pos)) {
                // Keep the entry until the chunk is loaded, so the light is removed rather than
                // left behind for ever once the chunk comes back.
                continue;
            }
            iterator.remove();
            if (level.getBlockState(pos).is(Blocks.LIGHT)) {
                level.removeBlock(pos, false);
            }
        }
    }

    /** Drops all tracked lights for a world that is going away. */
    public static void forget(ServerLevel level) {
        Map<BlockPos, Long> lights = LIGHTS.remove(level);
        if (lights == null || lights.isEmpty()) {
            return;
        }
        for (BlockPos pos : lights.keySet()) {
            if (level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.LIGHT)) {
                level.removeBlock(pos, false);
            }
        }
    }
}
