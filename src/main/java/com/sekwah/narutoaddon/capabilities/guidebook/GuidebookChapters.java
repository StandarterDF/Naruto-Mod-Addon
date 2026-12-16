package com.sekwah.narutoaddon.capabilities.guidebook;

/**
 * Compatibility facade for the note-to-chapter table.
 *
 * <p>The handbook used to keep a flat list of thirty chapter ids here. The real table now lives in
 * {@link GuidebookCatalog}, together with subchapters and visibility gates; this class keeps the
 * note numbering API stable for the note item and the legacy written book.</p>
 */
public final class GuidebookChapters {

    /** Must match the number of {@code narutomod.note.N} keys in both language files. */
    public static final int TOTAL_NOTES = GuidebookCatalog.TOTAL_NOTES;

    private GuidebookChapters() {
    }

    /** @return the chapter id a note belongs to, or an empty string when the note is out of range. */
    public static String chapterForNote(int note) {
        return GuidebookCatalog.chapterForNote(note);
    }

    /** @return true when the id names a chapter the handbook can show. */
    public static boolean isChapter(String chapterId) {
        return GuidebookCatalog.byId(chapterId) != null;
    }

    /** @return how many chapters the book has, for the journal's progress display. */
    public static int chapterCount() {
        return GuidebookCatalog.chapters().size();
    }
}
