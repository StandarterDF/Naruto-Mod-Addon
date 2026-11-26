package com.sekwah.narutoaddon.capabilities.guidebook;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The player's own journal of hints found in torn notes.
 *
 * <p>The book an item shows is only a view: this holder is the source of truth. It lives inside the
 * player's ninja data, so it is written to the save file and carried in the same NBT snapshot the HUD
 * reads. A book lost, thrown into lava or given to another player never carries the journal with it —
 * crafting a fresh one rebuilds the pages from these sets.</p>
 *
 * <p>Notes are numbered 1..{@link GuidebookChapters#TOTAL_NOTES}. Chapters are the short ids declared
 * in {@link GuidebookChapters}; they are unlocked by the first note of that chapter, not by a count,
 * so reading one page always reveals the explanation that goes with it.</p>
 */
public class GuidebookData {

    /** Sub-tag inside the ninja data's NBT, shared by the save file and the sync snapshot. */
    public static final String DATA_TAG = "guidebook";
    private static final String READ_NOTES_TAG = "readNotes";
    private static final String CHAPTERS_TAG = "unlockedChapters";

    private final Set<Integer> readNotes = new LinkedHashSet<>();
    private final Set<String> unlockedChapters = new LinkedHashSet<>();

    /**
     * Records a note as read and unlocks its chapter.
     *
     * @return true when this note was not in the journal before
     */
    public boolean markRead(int note) {
        if (note < 1 || note > GuidebookChapters.TOTAL_NOTES || !this.readNotes.add(note)) {
            return false;
        }
        this.unlockForNote(note);
        return true;
    }

    /** @return true when this exact page has already been read. */
    public boolean isRead(int note) {
        return this.readNotes.contains(note);
    }

    /** @return how many different pages of 388 the player has read. */
    public int readCount() {
        return this.readNotes.size();
    }

    /** @return an immutable snapshot, in the order the notes were first read. */
    public Set<Integer> getReadNotes() {
        return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(this.readNotes));
    }

    /** @return true when the chapter has been unlocked by one of its notes. */
    public boolean hasChapter(String chapterId) {
        return chapterId != null && this.unlockedChapters.contains(chapterId);
    }

    /**
     * Opens the chapter a note belongs to. Older saves that only carried the note list rely on this
     * during migration, so unlocking is idempotent and independent of {@link #markRead(int)}.
     */
    public boolean unlockForNote(int note) {
        String chapter = GuidebookChapters.chapterForNote(note);
        return !chapter.isEmpty() && this.unlockedChapters.add(chapter);
    }

    /** @return an immutable snapshot of the opened chapter ids, in the order they were opened. */
    public Set<String> getUnlockedChapters() {
        return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(this.unlockedChapters));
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
        ListTag chapters = new ListTag();
        for (String chapter : this.unlockedChapters) {
            chapters.add(StringTag.valueOf(chapter));
        }
        tag.put(CHAPTERS_TAG, chapters);
        return tag;
    }

    /** Loads the journal; a missing or empty tag gives the player a fresh one. */
    public void deserializeNBT(Tag tag) {
        this.readNotes.clear();
        this.unlockedChapters.clear();
        if (!(tag instanceof CompoundTag compound)) {
            return;
        }
        for (int note : compound.getIntArray(READ_NOTES_TAG)) {
            if (note >= 1 && note <= GuidebookChapters.TOTAL_NOTES) {
                this.readNotes.add(note);
            }
        }
        ListTag chapters = compound.getList(CHAPTERS_TAG, Tag.TAG_STRING);
        for (int i = 0; i < chapters.size(); i++) {
            String chapter = chapters.getString(i);
            if (GuidebookChapters.isChapter(chapter)) {
                this.unlockedChapters.add(chapter);
            }
        }
        // A save written before chapters existed still gets the explanations for the pages it has.
        for (int note : this.readNotes) {
            this.unlockForNote(note);
        }
    }
}
