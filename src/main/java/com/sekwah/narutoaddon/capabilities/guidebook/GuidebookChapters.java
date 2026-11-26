package com.sekwah.narutoaddon.capabilities.guidebook;

import java.util.List;

/**
 * Groups the 388 hint pages into the chapters the handbook shows.
 *
 * <p>The language files hold one short, deliberately vague text per note and one clear explanation
 * per chapter. The grouping is static and by page range: the notes were written in thematic batches,
 * so a contiguous range keeps related hints in one chapter and every page lands in exactly one of
 * them. Nothing here reads the old 104-note draft — the count follows the 388 keys actually present
 * in {@code narutomod.note.1..388}.</p>
 */
public final class GuidebookChapters {

    /** Must match the number of {@code narutomod.note.N} keys in both language files. */
    public static final int TOTAL_NOTES = 388;

    /** The order in which unlocked chapters are written into the book. */
    public static final List<String> CHAPTERS = List.of(
            "clones", "sharingan", "workers", "sage", "gates", "gear", "batteries", "size",
            "scrolls", "clones_deep", "loot", "mangekyo", "modes", "dojutsu", "gates_deep",
            "rebirth", "breath", "blades", "scrolls_deep", "mastery", "six_paths", "stances",
            "clone_variants", "ninjutsu", "projectiles", "resources", "structures", "breath_deep",
            "movement", "progression");

    /** Indexed by note number; slot zero is unused. */
    private static final String[] NOTE_CHAPTER = new String[TOTAL_NOTES + 1];

    static {
        assign(1, 4, "clones");
        assign(5, 7, "sharingan");
        assign(8, 11, "workers");
        assign(12, 17, "sage");
        assign(18, 20, "gates");
        assign(21, 22, "gear");
        assign(23, 25, "batteries");
        assign(26, 27, "size");
        assign(28, 30, "scrolls");
        assign(31, 37, "clones_deep");
        assign(38, 40, "loot");
        assign(41, 42, "mangekyo");
        assign(43, 45, "modes");
        assign(46, 51, "dojutsu");
        assign(52, 56, "gates_deep");
        assign(57, 67, "rebirth");
        assign(68, 86, "breath");
        assign(87, 96, "blades");
        assign(97, 104, "scrolls_deep");
        assign(105, 130, "mastery");
        assign(131, 150, "six_paths");
        assign(151, 167, "stances");
        assign(168, 176, "clone_variants");
        assign(177, 205, "ninjutsu");
        assign(206, 232, "projectiles");
        assign(233, 260, "resources");
        assign(261, 292, "structures");
        assign(293, 332, "breath_deep");
        assign(333, 360, "movement");
        assign(361, 388, "progression");
    }

    private GuidebookChapters() {
    }

    private static void assign(int first, int last, String chapter) {
        for (int note = first; note <= last; note++) {
            NOTE_CHAPTER[note] = chapter;
        }
    }

    /** @return the chapter id for a note, or an empty string when the note is out of range. */
    public static String chapterForNote(int note) {
        if (note < 1 || note > TOTAL_NOTES) {
            return "";
        }
        String chapter = NOTE_CHAPTER[note];
        return chapter == null ? "" : chapter;
    }

    /** @return true when the id is one of the chapters the handbook can show. */
    public static boolean isChapter(String chapterId) {
        return CHAPTERS.contains(chapterId);
    }

    /** @return how many chapters exist, for the journal's progress display. */
    public static int chapterCount() {
        return CHAPTERS.size();
    }
}
