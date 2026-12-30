package com.sekwah.narutoaddon.bounty;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The contracts a ninja carries, stored inside the player's ninja data next to the handbook
 * journal. Saved and synced with the rest of the ninja snapshot, so the tablet is only a view and
 * losing the item never loses the hunts.
 */
public class BountyData {

    /** Sub-tag inside the ninja data's NBT, shared by the save file and the sync snapshot. */
    public static final String DATA_TAG = "bounties";
    public static final int MAX_ACTIVE = 3;
    private static final String LIST_TAG = "contracts";

    private final List<BountyContract> contracts = new ArrayList<>();

    public static final int ADDED = 0;
    public static final int ADD_DUPLICATE = 1;
    public static final int ADD_LIMIT = 2;

    public List<BountyContract> getContracts() {
        return Collections.unmodifiableList(this.contracts);
    }

    public int activeCount() {
        int active = 0;
        for (BountyContract contract : this.contracts) {
            if (contract.isActive()) {
                active++;
            }
        }
        return active;
    }

    public BountyContract find(UUID id) {
        if (id == null) {
            return null;
        }
        for (BountyContract contract : this.contracts) {
            if (contract.getId().equals(id)) {
                return contract;
            }
        }
        return null;
    }

    /**
     * Adds a note's contract to the journal.
     *
     * @return {@link #ADDED}, {@link #ADD_DUPLICATE} or {@link #ADD_LIMIT}
     */
    public int tryAdd(BountyContract fromNote) {
        if (fromNote == null) {
            return ADD_DUPLICATE;
        }
        if (find(fromNote.getId()) != null) {
            return ADD_DUPLICATE;
        }
        if (activeCount() >= MAX_ACTIVE) {
            return ADD_LIMIT;
        }
        this.contracts.add(fromNote.copyForNote());
        return ADDED;
    }

    /** Removes a completed or failed contract; active hunts cannot be dropped this way. */
    public boolean removeFinished(UUID id) {
        if (id == null) {
            return false;
        }
        for (int i = 0; i < this.contracts.size(); i++) {
            BountyContract contract = this.contracts.get(i);
            if (contract.getId().equals(id) && contract.isFinished()) {
                this.contracts.remove(i);
                return true;
            }
        }
        return false;
    }

    /**
     * Gives up an active hunt at the holder's request: the contract is marked failed and can then
     * be dismissed like any other finished one. The caller removes the spawned target from the
     * world before this call.
     */
    public boolean abandon(UUID id) {
        BountyContract contract = find(id);
        if (contract == null || !contract.isActive()) {
            return false;
        }
        contract.setState(BountyContract.STATE_FAILED);
        contract.setMobUuid("");
        return true;
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (BountyContract contract : this.contracts) {
            list.add(contract.serializeNBT());
        }
        tag.put(LIST_TAG, list);
        return tag;
    }

    public void deserializeNBT(Tag raw) {
        this.contracts.clear();
        if (!(raw instanceof CompoundTag tag)) {
            return;
        }
        ListTag list = tag.getList(LIST_TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            BountyContract contract = BountyContract.deserializeNBT(list.getCompound(i));
            if (contract != null) {
                this.contracts.add(contract);
            }
        }
    }
}
