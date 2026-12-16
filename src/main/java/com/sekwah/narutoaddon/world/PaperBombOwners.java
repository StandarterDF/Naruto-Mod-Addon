package com.sekwah.narutoaddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who placed each paper-bomb block, per dimension.
 *
 * <p>The base block only carries the entity that <em>triggered</em> it, not the player who planted
 * it, and the block itself has no block entity to hold a UUID. The owner therefore lives in world
 * save data: it survives a chunk unload, a relog and a server restart, which is what lets the bomb
 * spare its placer and lets the placer keep seeing an opaque sheet while everyone else sees the
 * translucent one.</p>
 */
public class PaperBombOwners extends SavedData {

    private static final String DATA_NAME = "narutoaddon_paper_bomb_owners";
    private static final String OWNERS_TAG = "owners";
    private static final String POS_TAG = "pos";
    private static final String OWNER_TAG = "owner";

    private final Map<BlockPos, UUID> owners = new HashMap<>();

    public static PaperBombOwners get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(PaperBombOwners::load,
                PaperBombOwners::new, DATA_NAME);
    }

    /** Stores the owner of a bomb block and returns whoever held that spot before, if anyone. */
    @Nullable
    public UUID setOwner(BlockPos pos, UUID owner) {
        UUID previous = this.owners.put(pos.immutable(), owner);
        this.setDirty();
        return previous;
    }

    /** The player who placed the bomb at this position, or null when the spot is not tracked. */
    @Nullable
    public UUID ownerOf(BlockPos pos) {
        return this.owners.get(pos);
    }

    /** Forgets a bomb block and returns its owner, or null when the spot was not tracked. */
    @Nullable
    public UUID removeOwner(BlockPos pos) {
        UUID previous = this.owners.remove(pos);
        if (previous != null) {
            this.setDirty();
        }
        return previous;
    }

    /** A copy of every tracked bomb, safe to iterate while stale entries are removed. */
    public Map<BlockPos, UUID> snapshot() {
        return new HashMap<>(this.owners);
    }

    /** Every paper bomb the player still has planted in this dimension. */
    public List<BlockPos> ownedBy(UUID player) {
        List<BlockPos> positions = new ArrayList<>();
        for (Map.Entry<BlockPos, UUID> entry : this.owners.entrySet()) {
            if (player.equals(entry.getValue())) {
                positions.add(entry.getKey());
            }
        }
        return positions;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag saved = new ListTag();
        for (Map.Entry<BlockPos, UUID> entry : this.owners.entrySet()) {
            CompoundTag ownerTag = new CompoundTag();
            ownerTag.putLong(POS_TAG, entry.getKey().asLong());
            ownerTag.putUUID(OWNER_TAG, entry.getValue());
            saved.add(ownerTag);
        }
        tag.put(OWNERS_TAG, saved);
        return tag;
    }

    private static PaperBombOwners load(CompoundTag tag) {
        PaperBombOwners data = new PaperBombOwners();
        ListTag saved = tag.getList(OWNERS_TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag ownerTag = saved.getCompound(i);
            BlockPos pos = BlockPos.of(ownerTag.getLong(POS_TAG));
            if (ownerTag.hasUUID(OWNER_TAG)) {
                data.owners.put(pos, ownerTag.getUUID(OWNER_TAG));
            }
        }
        return data;
    }
}
