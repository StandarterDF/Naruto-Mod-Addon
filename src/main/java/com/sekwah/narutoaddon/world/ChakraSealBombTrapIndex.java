package com.sekwah.narutoaddon.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent roster of armed Chakra Seal Bomb traps per owner. Loaded-entity scans miss traps in
 * unloaded chunks, which let a caster exceed the per-player limit by walking away; this index
 * survives chunk unloads and world saves so the limit holds everywhere.
 */
public class ChakraSealBombTrapIndex extends SavedData {

    public static final String DATA_NAME = "narutomod_addon_chakra_seal_bombs";

    private static final String TRAPS_TAG = "Traps";
    private static final String OWNER_TAG = "Owner";
    private static final String TRAP_TAG = "Trap";

    private final Map<UUID, Set<UUID>> trapsByOwner = new HashMap<>();

    public static ChakraSealBombTrapIndex get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                ChakraSealBombTrapIndex::load, ChakraSealBombTrapIndex::new, DATA_NAME);
    }

    public void register(UUID ownerId, UUID trapId) {
        if (this.trapsByOwner.computeIfAbsent(ownerId, ignored -> new HashSet<>()).add(trapId)) {
            this.setDirty();
        }
    }

    public void remove(UUID ownerId, UUID trapId) {
        Set<UUID> traps = this.trapsByOwner.get(ownerId);
        if (traps != null && traps.remove(trapId)) {
            if (traps.isEmpty()) {
                this.trapsByOwner.remove(ownerId);
            }
            this.setDirty();
        }
    }

    public int count(UUID ownerId) {
        Set<UUID> traps = this.trapsByOwner.get(ownerId);
        return traps == null ? 0 : traps.size();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, Set<UUID>> owner : this.trapsByOwner.entrySet()) {
            for (UUID trapId : owner.getValue()) {
                CompoundTag entry = new CompoundTag();
                entry.putUUID(OWNER_TAG, owner.getKey());
                entry.putUUID(TRAP_TAG, trapId);
                list.add(entry);
            }
        }
        tag.put(TRAPS_TAG, list);
        return tag;
    }

    private static ChakraSealBombTrapIndex load(CompoundTag tag) {
        ChakraSealBombTrapIndex data = new ChakraSealBombTrapIndex();
        ListTag list = tag.getList(TRAPS_TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.hasUUID(OWNER_TAG) || !entry.hasUUID(TRAP_TAG)) {
                continue;
            }
            data.trapsByOwner.computeIfAbsent(entry.getUUID(OWNER_TAG), ignored -> new HashSet<>())
                    .add(entry.getUUID(TRAP_TAG));
        }
        return data;
    }
}
