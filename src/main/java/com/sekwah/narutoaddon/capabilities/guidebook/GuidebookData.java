package com.sekwah.narutoaddon.capabilities.guidebook;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The player's own journal of pages found in torn notes.
 *
 * <p>The book an item shows is only a view: this holder is the source of truth. It lives inside the
 * player's ninja data, so it is written to the save file and carried in the same NBT snapshot the HUD
 * reads. A book lost, thrown into lava or given to another player never carries the journal with it -
 * crafting a fresh one rebuilds the pages from these notes.</p>
 *
 * <p>Only the notes are stored. Chapters are not unlocked here any more: {@link GuidebookCatalog}
 * derives their visibility from the reader's progression, so old saves keep their pages and gain the
 * new table of contents without a migration step. The old {@code unlockedChapters} tag is ignored and
 * disappears the next time the journal is saved.</p>
 */
public class GuidebookData {

    /** Sub-tag inside the ninja data's NBT, shared by the save file and the sync snapshot. */
    public static final String DATA_TAG = "guidebook";
    private static final String READ_NOTES_TAG = "readNotes";

    private final Set<Integer> readNotes = new LinkedHashSet<>();

    /**
     * Records a note as read.
     *
     * @return true when this note was not in the journal before
     */
    public boolean markRead(int note) {
        return note >= 1 && note <= GuidebookChapters.TOTAL_NOTES && this.readNotes.add(note);
    }

    /** @return true when this exact page has already been read. */
    public boolean isRead(int note) {
        return this.readNotes.contains(note);
    }

    /** @return how many different pages out of {@link GuidebookCatalog#TOTAL_NOTES} the player has read. */
    public int readCount() {
        return this.readNotes.size();
    }

    /** @return an immutable snapshot, in the order the notes were first read. */
    public Set<Integer> getReadNotes() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(this.readNotes));
    }

    /** Writes the journal as a self-contained tag; the player's NBT stores it under {@link #DATA_TAG}. */
    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        int[] notes = new int[this.readNotes.size()];
        int index = 0;
        for (int note : this.readNotes) {
            notes[index++] = note;
        }
        tag.put(READ_NOTES_TAG, new IntArrayTag(notes));
        return tag;
    }

    /** Loads the journal; a missing or empty tag gives the player a fresh one. */
    public void deserializeNBT(Tag tag) {
        this.readNotes.clear();
        if (!(tag instanceof CompoundTag compound)) {
            return;
        }
        for (int note : compound.getIntArray(READ_NOTES_TAG)) {
            if (note >= 1 && note <= GuidebookChapters.TOTAL_NOTES) {
                this.readNotes.add(note);
            }
        }
    }
}
