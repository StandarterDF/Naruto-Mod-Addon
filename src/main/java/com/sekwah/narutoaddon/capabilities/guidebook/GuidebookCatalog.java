package com.sekwah.narutoaddon.capabilities.guidebook;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.skills.SkillBranch;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The table of contents of the shinobi handbook: chapters, their subchapters and the note pages
 * that belong to them.
 *
 * <p>The order is fixed and follows the way a ninja meets the material, not the order in which the
 * language file happened to be written: the introduction and the path first, the physical branches,
 * then clones, elements, mind and space, then the world, the sage arts and the gates, then the eyes
 * from Sharingan to Rinnegan, and the Six Paths last.</p>
 *
 * <p>Chapters are gated by {@link GuidebookGate}; subchapters are not. A chapter, once open, is a
 * textbook and reads from the first page to the last - no section is locked behind another note.
 * Notes either sit inside a subchapter as a correction or an addition, or wait in the chapter's
 * field-note appendix. The note text itself already lives in the language files as
 * {@code narutomod.note.N}; this class only decides where each page is printed.</p>
 */
public final class GuidebookCatalog {

    /** Must match the number of {@code narutomod.note.N} keys in both language files. */
    public static final int TOTAL_NOTES = 407;

    /** How a found page is printed: added to the text, or correcting what the handbook claims. */
    public enum NoteKind {
        ADD,
        FIX
    }

    /** Where a found page belongs: the chapter, the subchapter and the way it is printed. */
    public record NoteAnchor(String chapterId, String subId, NoteKind kind) {
    }

    /**
     * One subchapter. The id is also the last part of its language keys;
     * {@code overview} is special and reuses the chapter summary.
     */
    public record Sub(String id) {
        public boolean overview() {
            return "overview".equals(this.id);
        }
    }

    /** One chapter: a stable id, its position in the book, its gate and its subchapters. */
    public record Chapter(String id, int order, GuidebookGate gate, List<Sub> subs) {
        public String titleKey() {
            return "naruto.guide.chapter." + this.id + ".title";
        }

        public String summaryKey() {
            return "naruto.guide.chapter." + this.id + ".summary";
        }
    }

    private static final Chapter[] ORDERED = {
            chapter("intro", 10, GuidebookGate.always(),
                    "why", "how", "keys", "pools", "glossary"),
            chapter("path", 20, GuidebookGate.always(),
                    "ranks", "milestones", "ritual", "progress"),
            chapter("price", 30, GuidebookGate.always(),
                    "mastery", "scrolls", "body", "workbench"),
            chapter("core", 40, GuidebookGate.node("root"),
                    "overview", "reservoir", "return", "armor", "thrift", "meditation"),
            chapter("athletics", 50, GuidebookGate.branch(SkillBranch.ATHLETICS, 1),
                    "overview", "substitution", "double_jump", "water", "dash", "veil"),
            chapter("taijutsu", 60, GuidebookGate.ability("chakra_fist"),
                    "overview", "fist", "blocks", "cut", "flame", "drunk"),
            chapter("kenjutsu", 70, GuidebookGate.ability("kusa_giri"),
                    "overview", "stance", "cuts", "whetstone", "great_blades", "edge"),
            chapter("gear", 80, GuidebookGate.any(
                            GuidebookGate.ability("kusa_giri"),
                            GuidebookGate.notes(21, 22)),
                    "overview", "kunai", "paper", "great_blades", "armor"),
            chapter("medicine", 90, GuidebookGate.ability("chakra_feeding"),
                    "overview", "feeding", "shield", "regen", "katsuyu"),
            chapter("clones", 100, GuidebookGate.ability("shadow_clone"),
                    "overview", "shadow", "shuriken", "multi", "workers", "chest", "medic"),
            chapter("elements", 110, GuidebookGate.any(
                            GuidebookGate.ability("fireball"),
                            GuidebookGate.ability("water_bullet"),
                            GuidebookGate.ability("earth_wall"),
                            GuidebookGate.ability("wind_breath"),
                            GuidebookGate.ability("mokuton_growth")),
                    "overview", "fire", "water", "earth", "wind", "wood"),
            chapter("mind", 120, GuidebookGate.ability("genjutsu"),
                    "overview", "genjutsu", "kai", "henge", "sensing", "night"),
            chapter("space", 130, GuidebookGate.ability("chakra_marker"),
                    "overview", "marker", "thread", "adaptation", "phasing", "kamui", "forest"),
            chapter("world", 140, GuidebookGate.any(
                            GuidebookGate.notes(38, 40),
                            GuidebookGate.notes(233, 292)),
                    "overview", "loot", "structures", "resources", "maps"),
            chapter("sage", 150, GuidebookGate.ability("senjutsu_charging"),
                    "overview", "gathering", "cursed", "cloak", "tailed", "perfect", "mode"),
            chapter("gates", 160, GuidebookGate.ability("eight_gates"),
                    "overview", "fuel", "beasts", "eight", "backlash"),
            chapter("sharingan", 170, GuidebookGate.ability("sharingan"),
                    "awakening", "wheel", "whisper", "tsukuyomi", "amaterasu", "susanoo", "forbidden"),
            chapter("byakugan", 180, GuidebookGate.ability("byakugan"),
                    "overview", "awakening", "circle", "soft_fist", "palms", "rotation"),
            chapter("dharma", 190, GuidebookGate.ability("dharma_eye"),
                    "overview", "awakening", "size", "pocket", "step", "cube"),
            chapter("tenseigan", 200, GuidebookGate.ability("tenseigan"),
                    "overview", "awakening", "gravity", "orbs", "reflect", "wheel"),
            chapter("senrigan", 210, GuidebookGate.ability("senrigan"),
                    "overview", "awakening", "far", "deathmark", "world"),
            chapter("rinnegan", 220, GuidebookGate.ability("rinnegan"),
                    "overview", "awakening", "force", "paths", "limbo", "chibaku"),
            chapter("six_paths", 230, GuidebookGate.ability("six_paths_mode"),
                    "overview", "ritual", "shell", "gudodama", "yin_yang", "mode"),
    };

    private static final Map<String, Chapter> BY_ID = new LinkedHashMap<>();

    static {
        for (Chapter chapter : ORDERED) {
            BY_ID.put(chapter.id(), chapter);
        }
    }

    /** Indexed by note number; slot zero and out-of-range slots stay null. */
    private static final String[] NOTE_CHAPTER = new String[TOTAL_NOTES + 1];

    /** Pages that are printed inside a subchapter instead of the appendix. */
    private static final Map<Integer, NoteAnchor> INLINE = Map.of(
            5, new NoteAnchor("sharingan", "wheel", NoteKind.ADD),
            6, new NoteAnchor("sharingan", "wheel", NoteKind.ADD),
            7, new NoteAnchor("sharingan", "awakening", NoteKind.ADD),
            41, new NoteAnchor("sharingan", "amaterasu", NoteKind.FIX),
            46, new NoteAnchor("sharingan", "awakening", NoteKind.FIX));

    static {
        assign(1, 4, "clones");
        assign(5, 7, "sharingan");
        assign(8, 11, "clones");
        assign(12, 17, "sage");
        assign(18, 20, "gates");
        assign(21, 22, "gear");
        assign(23, 25, "core");
        assign(26, 27, "dharma");
        assign(28, 30, "price");
        assign(31, 37, "clones");
        assign(38, 40, "world");
        assign(41, 42, "sharingan");
        assign(43, 45, "sage");
        assign(46, 51, "sharingan");
        assign(52, 56, "gates");
        assign(57, 67, "medicine");
        assign(68, 86, "elements");
        assign(87, 96, "kenjutsu");
        assign(97, 104, "price");
        assign(105, 130, "price");
        assign(131, 150, "six_paths");
        assign(151, 167, "taijutsu");
        assign(168, 176, "clones");
        assign(177, 205, "elements");
        assign(206, 232, "gear");
        assign(233, 260, "world");
        assign(261, 292, "world");
        assign(293, 332, "elements");
        assign(333, 360, "athletics");
        assign(361, 388, "path");
        // The old "dojutsu" batch mixed several eyes. Pages that name one eye go to that eye.
        NOTE_CHAPTER[47] = "rinnegan";
        NOTE_CHAPTER[48] = "tenseigan";
        NOTE_CHAPTER[49] = "dharma";
        NOTE_CHAPTER[50] = "senrigan";
        NOTE_CHAPTER[51] = "byakugan";
        NOTE_CHAPTER[389] = "clones";
        NOTE_CHAPTER[390] = "clones";
        NOTE_CHAPTER[391] = "clones";
        NOTE_CHAPTER[392] = "clones";
        NOTE_CHAPTER[393] = "clones";
        NOTE_CHAPTER[394] = "clones";
        NOTE_CHAPTER[395] = "clones";
        NOTE_CHAPTER[396] = "clones";
        NOTE_CHAPTER[397] = "clones";
        NOTE_CHAPTER[398] = "clones";
        NOTE_CHAPTER[399] = "elements";
        NOTE_CHAPTER[400] = "elements";
        NOTE_CHAPTER[401] = "athletics";
        NOTE_CHAPTER[402] = "senrigan";
        NOTE_CHAPTER[403] = "sharingan";
        NOTE_CHAPTER[404] = "kenjutsu";
        NOTE_CHAPTER[405] = "six_paths";
        NOTE_CHAPTER[406] = "athletics";
        NOTE_CHAPTER[407] = "clones";
    }

    private GuidebookCatalog() {
    }

    private static Chapter chapter(String id, int order, GuidebookGate gate, String... subs) {
        List<Sub> list = new ArrayList<>(subs.length);
        for (String sub : subs) {
            list.add(new Sub(sub));
        }
        return new Chapter(id, order, gate, List.copyOf(list));
    }

    private static void assign(int first, int last, String chapterId) {
        for (int note = first; note <= last && note <= TOTAL_NOTES; note++) {
            NOTE_CHAPTER[note] = chapterId;
        }
    }

    /** @return every chapter, in the order the book prints them. */
    public static List<Chapter> chapters() {
        return List.of(ORDERED);
    }

    /** @return the chapters whose gate is satisfied by the reader's live progression. */
    public static List<Chapter> visible(@Nullable INinjaData data) {
        List<Chapter> open = new ArrayList<>();
        for (Chapter chapter : ORDERED) {
            if (chapter.gate().isOpen(data)) {
                open.add(chapter);
            }
        }
        return open;
    }

    @Nullable
    public static Chapter byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    /** @return true when the reader's progression has opened this chapter. */
    public static boolean isOpen(@Nullable INinjaData data, String chapterId) {
        Chapter chapter = byId(chapterId);
        return chapter != null && chapter.gate().isOpen(data);
    }

    /**
     * The language key of a subchapter body. The overview is the chapter's own summary, so a chapter
     * that has not been expanded into sections still has one readable page.
     */
    public static String bodyKey(Chapter chapter, Sub sub) {
        return sub.overview()
                ? chapter.summaryKey()
                : "naruto.guide.chapter." + chapter.id() + "." + sub.id() + ".body";
    }

    /** The language key of a subchapter heading. */
    public static String titleKey(Chapter chapter, Sub sub) {
        return "naruto.guide.chapter." + chapter.id() + "." + sub.id() + ".title";
    }

    /** @return the chapter a note page belongs to, or an empty string when the page is unknown. */
    public static String chapterForNote(int note) {
        if (note < 1 || note > TOTAL_NOTES) {
            return "";
        }
        String chapter = NOTE_CHAPTER[note];
        return chapter == null ? "" : chapter;
    }

    /** @return where the page is printed, or null when it belongs in the chapter appendix. */
    @Nullable
    public static NoteAnchor inlineFor(int note) {
        return INLINE.get(note);
    }

    /** @return every note number assigned to a chapter, in reading order. */
    public static List<Integer> notesForChapter(String chapterId) {
        List<Integer> notes = new ArrayList<>();
        if (chapterId == null || chapterId.isEmpty()) {
            return notes;
        }
        for (int note = 1; note <= TOTAL_NOTES; note++) {
            if (chapterId.equals(NOTE_CHAPTER[note])) {
                notes.add(note);
            }
        }
        return notes;
    }

    /** @return the inline pages of one subchapter, in reading order. */
    public static List<Integer> inlineNotesFor(String chapterId, String subId) {
        List<Integer> notes = new ArrayList<>();
        for (Map.Entry<Integer, NoteAnchor> entry : INLINE.entrySet()) {
            NoteAnchor anchor = entry.getValue();
            if (anchor.chapterId().equals(chapterId) && anchor.subId().equals(subId)) {
                notes.add(entry.getKey());
            }
        }
        notes.sort(Integer::compareTo);
        return notes;
    }
}
