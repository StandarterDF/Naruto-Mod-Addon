package com.sekwah.narutoaddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Ground broken by explosions, remembered for ten minutes so Earth Breath can fill it back in.
 *
 * <p>An explosion reports the blocks it is about to destroy before it removes them, so the spot is
 * noted in that moment. The memory lives in a {@link SavedData} because it has to survive a chunk
 * unload or a restart, just like the earth wall's borrowed ground.</p>
 *
 * <p>Only ordinary full solid blocks are remembered - earth, stone, sand, gravel, ores and the
 * like. Plants and flowers, containers and other block entities, torches, slabs and every other
 * partial block are left out: they are not the ground the breath is meant to mend. A remembered
 * spot is filled with plain earth or stone rather than the exact block that stood there: loose,
 * soil-like blocks (earth, grass, sand, gravel, clay and similar) become dirt, the rest becomes
 * stone, so ores, logs and player blocks are never conjured back. The memory is only a note of
 * where the ground broke - the breath still checks the current world before placing anything, so
 * a block a player has already put back is never overwritten.</p>
 */
public class EarthRestoreSavedData extends SavedData {

    /** How long a destroyed block stays restorable: ten minutes. */
    public static final long LIFETIME_TICKS = 20L * 60L * 10L;

    private static final String DATA_NAME = "narutomod_earth_restore";
    private static final String ENTRIES_TAG = "entries";
    private static final String POS_TAG = "pos";
    private static final String STATE_TAG = "state";
    private static final String TIME_TAG = "time";
    private static final long PRUNE_INTERVAL = 100L;

    /** Blocks that read as loose ground; a destroyed spot of one of these is filled with dirt. */
    private static final Set<Block> SOIL_BLOCKS = Set.of(
            Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.MYCELIUM,
            Blocks.ROOTED_DIRT, Blocks.FARMLAND, Blocks.DIRT_PATH, Blocks.SAND, Blocks.RED_SAND,
            Blocks.GRAVEL, Blocks.CLAY, Blocks.MUD, Blocks.PACKED_MUD, Blocks.MOSS_BLOCK,
            Blocks.SNOW_BLOCK);

    private record Entry(BlockState state, long brokenAt) {
    }

    private final Map<BlockPos, Entry> entries = new HashMap<>();
    private long lastPrune;

    public static EarthRestoreSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(EarthRestoreSavedData::load,
                EarthRestoreSavedData::new, DATA_NAME);
    }

    /** Remembers every block an explosion is about to destroy. */
    public void record(ServerLevel level, Collection<BlockPos> positions) {
        long now = level.getGameTime();
        prune(now);
        boolean changed = false;
        for (BlockPos pos : positions) {
            BlockState state = level.getBlockState(pos);
            // Only ordinary full blocks are ground worth mending: plants, flowers, containers,
            // torches and other partial blocks are not remembered at all.
            if (state.isAir() || state.hasBlockEntity() || !state.isSolidRender(level, pos)) {
                continue;
            }
            BlockState fill = SOIL_BLOCKS.contains(state.getBlock())
                    ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState();
            this.entries.put(pos.immutable(), new Entry(fill, now));
            changed = true;
        }
        if (changed) {
            this.setDirty();
        }
    }

    /**
     * The state remembered for a spot, or null when nothing was destroyed there or the memory has
     * outlived its ten minutes.
     */
    @Nullable
    public BlockState restoreState(BlockPos pos, long now) {
        Entry entry = this.entries.get(pos);
        if (entry == null) {
            return null;
        }
        if (now - entry.brokenAt() >= LIFETIME_TICKS) {
            this.entries.remove(pos);
            this.setDirty();
            return null;
        }
        return entry.state();
    }

    /** Drops a spot once it has been restored, so a later dig is not undone by an old memory. */
    public void forget(BlockPos pos) {
        if (this.entries.remove(pos) != null) {
            this.setDirty();
        }
    }

    /** Drops expired memories on a slow beat; called from the level tick. */
    public void pruneIfDue(ServerLevel level) {
        long now = level.getGameTime();
        if (now - this.lastPrune < PRUNE_INTERVAL) {
            return;
        }
        this.lastPrune = now;
        prune(now);
    }

    private void prune(long now) {
        if (this.entries.isEmpty()) {
            return;
        }
        boolean changed = this.entries.values().removeIf(
                entry -> now - entry.brokenAt() >= LIFETIME_TICKS);
        if (changed) {
            this.setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag saved = new ListTag();
        for (Map.Entry<BlockPos, Entry> mapEntry : this.entries.entrySet()) {
            CompoundTag entryTag = new CompoundTag();
            entryTag.putLong(POS_TAG, mapEntry.getKey().asLong());
            entryTag.put(STATE_TAG, NbtUtils.writeBlockState(mapEntry.getValue().state()));
            entryTag.putLong(TIME_TAG, mapEntry.getValue().brokenAt());
            saved.add(entryTag);
        }
        tag.put(ENTRIES_TAG, saved);
        return tag;
    }

    private static EarthRestoreSavedData load(CompoundTag tag) {
        EarthRestoreSavedData data = new EarthRestoreSavedData();
        ListTag saved = tag.getList(ENTRIES_TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag entryTag = saved.getCompound(i);
            BlockPos pos = BlockPos.of(entryTag.getLong(POS_TAG));
            BlockState state = NbtUtils.readBlockState(
                    BuiltInRegistries.BLOCK.asLookup(), entryTag.getCompound(STATE_TAG));
            data.entries.put(pos, new Entry(state, entryTag.getLong(TIME_TAG)));
        }
        return data;
    }
}
