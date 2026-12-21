package com.sekwah.narutoaddon.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A lightweight roster of every shadow clone body in the world, tied to its caster and current
 * position, so the clone recall technique can find a clone whose chunk is not loaded.
 *
 * <p>A clone in an unloaded chunk has no entity object in memory at all: it only exists as a record
 * in the world's region files. Scanning loaded entities therefore cannot see it, but a persistent
 * index can still say where it was left. The recall then briefly force-loads that position and pops
 * the clone once it comes back into memory.</p>
 *
 * <p>Entries are written when a clone enters the world and refreshed as it moves. They are removed
 * when a clone is truly destroyed (popped, killed or dismissed), but deliberately kept when a chunk
 * merely unloads, because that is exactly the case the index exists for. Stale entries are dropped
 * by the recall itself if the entity no longer turns up.</p>
 *
 * <p>Server side only; stored in the overworld's data storage alongside the other world data.</p>
 */
public class ShadowCloneIndex extends SavedData {

    public static final String DATA_NAME = "narutomod_addon_clones";

    private static final String CLONES_TAG = "Clones";
    private static final String CLONE_TAG = "Clone";
    private static final String OWNER_TAG = "Owner";
    private static final String DIMENSION_TAG = "Dimension";
    private static final String X_TAG = "X";
    private static final String Y_TAG = "Y";
    private static final String Z_TAG = "Z";
    private static final String PENDING_TAG = "PendingDispel";

    /** One known clone: its id, caster, dimension and last known position. */
    public record Entry(UUID cloneId, UUID ownerId, ResourceLocation dimension, Vec3 position) {
    }

    private final Map<UUID, Entry> entries = new HashMap<>();
    /**
     * Clones that a recall has already dismissed but whose chunk was not loaded yet. When such a
     * clone finally enters the world it sees its own mark and dispels itself at once.
     */
    private final java.util.Set<UUID> pendingDispel = new java.util.HashSet<>();

    public static ShadowCloneIndex get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                ShadowCloneIndex::load, ShadowCloneIndex::new, DATA_NAME);
    }

    /**
     * Records a clone, or replaces its position when it already has an entry.
     */
    public void register(UUID cloneId, UUID ownerId, ResourceLocation dimension, Vec3 position) {
        Entry old = this.entries.get(cloneId);
        if (old != null && old.ownerId().equals(ownerId) && old.dimension().equals(dimension)
                && old.position().distanceToSqr(position) < 0.01d) {
            return;
        }
        this.entries.put(cloneId, new Entry(cloneId, ownerId, dimension, position));
        this.setDirty();
    }

    public void remove(UUID cloneId) {
        boolean changed = this.entries.remove(cloneId) != null;
        changed |= this.pendingDispel.remove(cloneId);
        if (changed) {
            this.setDirty();
        }
    }

    public Entry get(UUID cloneId) {
        return this.entries.get(cloneId);
    }

    /** Drops the position record but keeps a pending-dismiss mark for when the chunk later loads. */
    public void removeEntry(UUID cloneId) {
        if (this.entries.remove(cloneId) != null) {
            this.setDirty();
        }
    }

    /** Every known clone of one caster in one dimension. */
    public List<Entry> ownedIn(UUID ownerId, ResourceLocation dimension) {
        List<Entry> found = new ArrayList<>();
        for (Entry entry : this.entries.values()) {
            if (entry.ownerId().equals(ownerId) && entry.dimension().equals(dimension)) {
                found.add(entry);
            }
        }
        return found;
    }

    /** Every known clone of one caster, across all dimensions and distances. */
    public List<Entry> ownedBy(UUID ownerId) {
        List<Entry> found = new ArrayList<>();
        for (Entry entry : this.entries.values()) {
            if (entry.ownerId().equals(ownerId)) {
                found.add(entry);
            }
        }
        return found;
    }

    /** Marks a dismissed clone whose chunk could not be loaded yet so it removes itself on load. */
    public void markPendingDispel(UUID cloneId) {
        if (this.pendingDispel.add(cloneId)) {
            this.setDirty();
        }
    }

    public boolean isPendingDispel(UUID cloneId) {
        return this.pendingDispel.contains(cloneId);
    }

    /** Returns whether the clone was marked, clearing the mark in the same step. */
    public boolean consumePendingDispel(UUID cloneId) {
        if (this.pendingDispel.remove(cloneId)) {
            this.setDirty();
            return true;
        }
        return false;
    }

    public void clearPendingDispel(UUID cloneId) {
        if (this.pendingDispel.remove(cloneId)) {
            this.setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Entry entry : this.entries.values()) {
            CompoundTag entryTag = new CompoundTag();
            entryTag.putUUID(CLONE_TAG, entry.cloneId());
            entryTag.putUUID(OWNER_TAG, entry.ownerId());
            entryTag.putString(DIMENSION_TAG, entry.dimension().toString());
            entryTag.putDouble(X_TAG, entry.position().x);
            entryTag.putDouble(Y_TAG, entry.position().y);
            entryTag.putDouble(Z_TAG, entry.position().z);
            list.add(entryTag);
        }
        tag.put(CLONES_TAG, list);
        ListTag pending = new ListTag();
        for (UUID id : this.pendingDispel) {
            CompoundTag pendingTag = new CompoundTag();
            pendingTag.putUUID(CLONE_TAG, id);
            pending.add(pendingTag);
        }
        tag.put(PENDING_TAG, pending);
        return tag;
    }

    private static ShadowCloneIndex load(CompoundTag tag) {
        ShadowCloneIndex data = new ShadowCloneIndex();
        ListTag list = tag.getList(CLONES_TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entryTag = list.getCompound(i);
            if (!entryTag.hasUUID(CLONE_TAG) || !entryTag.hasUUID(OWNER_TAG)) {
                continue;
            }
            ResourceLocation dimension = ResourceLocation.tryParse(entryTag.getString(DIMENSION_TAG));
            if (dimension == null) {
                continue;
            }
            UUID cloneId = entryTag.getUUID(CLONE_TAG);
            UUID ownerId = entryTag.getUUID(OWNER_TAG);
            Vec3 position = new Vec3(entryTag.getDouble(X_TAG), entryTag.getDouble(Y_TAG),
                    entryTag.getDouble(Z_TAG));
            data.entries.put(cloneId, new Entry(cloneId, ownerId, dimension, position));
        }
        ListTag pending = tag.getList(PENDING_TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < pending.size(); i++) {
            CompoundTag pendingTag = pending.getCompound(i);
            if (pendingTag.hasUUID(CLONE_TAG)) {
                data.pendingDispel.add(pendingTag.getUUID(CLONE_TAG));
            }
        }
        return data;
    }
}
