package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookCatalog;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookChapters;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookData;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookProgress;
import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatScrollArea;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The shinobi handbook screen: a two-column book opened by {@code ShinobiHandbookItem}.
 *
 * <p>The left page is the table of contents. Only chapters whose progression gate is satisfied are
 * printed - an unopened chapter is not a grey row, it simply does not exist yet. The selected chapter
 * expands into its subchapters, so the tree is two levels deep without a second screen. The right page
 * shows either the chapter's title page or the chosen subchapter.</p>
 *
 * <p>Chapter and subchapter text is read from the language files every time the screen opens; nothing
 * is baked into the item. Found notes are printed in one of two places: a page anchored to a
 * subchapter appears inside it as a correction or an addition, and every other found page waits in
 * the chapter's field-note appendix.</p>
 *
 * <p>The look is {@link FlatTheme}: a near-black card, a one-pixel frame and the Sharingan red accent
 * the other reworked menus use.</p>
 */
public class HandbookScreen extends Screen {

    private static final int BOOK_WIDTH = 322;
    private static final int BOOK_HEIGHT = 206;

    /** Top strip holding the title and the accent rule under it. */
    private static final int HEADER = 34;

    /** Bottom strip holding the journal counters and the close button. */
    private static final int FOOTER = 22;

    /** Width of the contents column, measured from the left edge of the card. */
    private static final int CONTENTS_WIDTH = 112;

    private static final int ROW_HEIGHT = 13;
    private static final int LINE_HEIGHT = 9;

    /** Room reserved at the bottom of the page for the page-turn arrows. */
    private static final int ARROW_STRIP = 14;

    /** Width of one page-turn arrow; the arrows sit on the outer edges of the page strip. */
    private static final int ARROW_WIDTH = 16;

    /** Breathing room kept between a page-turn arrow and the page counter. */
    private static final int ARROW_GAP = 8;

    /** Horizontal indent of a subchapter row under its chapter. */
    private static final int SUB_INDENT = 7;

    /** The text colour of the book body: warm white, a little softer than the menu headings. */
    private static final int BODY = 0xFFE4E4E4;

    /** Colour of a subchapter row that is not selected. */
    private static final int SUB_ROW = 0xFF9A9A9A;

    private final List<ChapterView> chapters;
    private final List<Row> rows = new ArrayList<>();
    private final FlatScrollArea contents = new FlatScrollArea();

    /** The chapter and subchapter the last opening ended on, so the book opens where it was closed. */
    private static String lastChapterId = "";
    private static String lastSubId = "";

    private int selectedChapter;
    private int selectedSub = -1;
    private int selectedRow;
    private int page;
    private List<List<FormattedCharSequence>> pages = List.of();

    private FlatCardButton prevButton;
    private FlatCardButton nextButton;

    private HandbookScreen() {
        super(Component.translatable("naruto.guide.title"));
        this.chapters = buildChapters();
        this.restoreSelection();
        this.rebuildRows();
        this.selectedRow = Math.max(0, this.rowOf(this.selectedChapter, this.selectedSub));
    }

    /** Opens the handbook for the local player; called from the item's right click. */
    public static void open() {
        Minecraft.getInstance().setScreen(new HandbookScreen());
    }

    // ---------------------------------------------------------------------------------------------
    // Content
    // ---------------------------------------------------------------------------------------------

    /**
     * One chapter of the table of contents.
     *
     * @param notesRead  how many of the chapter's pages the reader has found
     * @param notesTotal how many pages the chapter owns
     */
    private record ChapterView(String id, Component title, Component summary, List<SubView> subs,
                               int notesRead, int notesTotal) {
    }

    /** One subchapter; {@code notes} marks the generated field-note appendix. */
    private record SubView(String id, Component title, List<Component> paragraphs, boolean notes) {
    }

    /** One line of the contents tree; {@code sub == -1} means the chapter itself. */
    private record Row(int chapter, int sub) {
    }

    private static List<ChapterView> buildChapters() {
        INinjaData data = localNinjaData();
        GuidebookData journal = data == null ? null : data.getGuidebookData();
        List<ChapterView> built = new ArrayList<>();

        for (GuidebookCatalog.Chapter chapter : GuidebookCatalog.visible(data)) {
            List<SubView> subs = new ArrayList<>();
            for (GuidebookCatalog.Sub sub : chapter.subs()) {
                if ("progress".equals(sub.id())) {
                    // The live rank/boss checklist is generated from the synced ninja data, not from
                    // the language file, so it is never a stale snapshot.
                    List<Component> live = new ArrayList<>(GuidebookProgress.pages(data));
                    if (!live.isEmpty()) {
                        subs.add(new SubView(sub.id(),
                                Component.translatable("naruto.guide.chapter.path.progress.title"),
                                live, false));
                    }
                    continue;
                }
                String bodyKey = GuidebookCatalog.bodyKey(chapter, sub);
                if (!Language.getInstance().has(bodyKey)) {
                    continue;
                }
                List<Component> paragraphs = new ArrayList<>();
                paragraphs.add(Component.translatable(bodyKey));
                appendInlineNotes(paragraphs, journal, chapter.id(), sub.id());
                subs.add(new SubView(sub.id(), Component.translatable(GuidebookCatalog.titleKey(chapter, sub)),
                        paragraphs, false));
            }

            List<Integer> chapterNotes = GuidebookCatalog.notesForChapter(chapter.id());
            int readNotes = 0;
            List<Integer> appendix = new ArrayList<>();
            if (journal != null) {
                for (int note : chapterNotes) {
                    if (!journal.isRead(note)) {
                        continue;
                    }
                    readNotes++;
                    if (GuidebookCatalog.inlineFor(note) == null) {
                        appendix.add(note);
                    }
                }
            }
            if (!appendix.isEmpty()) {
                subs.add(new SubView("notes", Component.translatable("naruto.guide.notes.title"),
                        noteParagraphs(appendix), true));
            }

            if (subs.isEmpty()) {
                continue;
            }
            built.add(new ChapterView(chapter.id(), Component.translatable(chapter.titleKey()),
                    Component.translatable(chapter.summaryKey()), subs, readNotes, chapterNotes.size()));
        }
        return built;
    }

    /**
     * A found page printed inside its subchapter. The handbook's own paragraph stays untouched: the
     * page sits next to it as a note by a previous reader, marked as an addition or a correction.
     */
    private static void appendInlineNotes(List<Component> paragraphs, @Nullable GuidebookData journal,
                                          String chapterId, String subId) {
        if (journal == null) {
            return;
        }
        List<Integer> notes = GuidebookCatalog.inlineNotesFor(chapterId, subId);
        boolean first = true;
        for (int note : notes) {
            if (!journal.isRead(note)) {
                continue;
            }
            if (first) {
                paragraphs.add(Component.empty());
                first = false;
            }
            GuidebookCatalog.NoteAnchor anchor = GuidebookCatalog.inlineFor(note);
            String prefix = anchor != null && anchor.kind() == GuidebookCatalog.NoteKind.FIX
                    ? "naruto.guide.note.fix" : "naruto.guide.note.add";
            paragraphs.add(Component.translatable(prefix, note).withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(" "))
                    .append(Component.translatable("narutomod.note." + note)
                            .withStyle(ChatFormatting.GRAY)));
        }
    }

    /** The chapter's field-note appendix, in page order. */
    private static List<Component> noteParagraphs(List<Integer> notes) {
        List<Component> paragraphs = new ArrayList<>();
        for (int note : notes) {
            paragraphs.add(Component.translatable("naruto.guide.note.page", note)
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(" "))
                    .append(Component.translatable("narutomod.note." + note)
                            .withStyle(ChatFormatting.GRAY)));
        }
        return paragraphs;
    }

    @Nullable
    private static INinjaData localNinjaData() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        return player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
    }

    // ---------------------------------------------------------------------------------------------
    // Selection and navigation
    // ---------------------------------------------------------------------------------------------

    private void restoreSelection() {
        int chapter = this.indexOfChapter(lastChapterId);
        if (chapter < 0 && !this.chapters.isEmpty()) {
            chapter = 0;
        }
        this.selectedChapter = Math.max(0, chapter);
        this.selectedSub = -1;
        if (lastSubId != null && !lastSubId.isEmpty() && this.selectedChapter < this.chapters.size()) {
            List<SubView> subs = this.chapters.get(this.selectedChapter).subs();
            for (int i = 0; i < subs.size(); i++) {
                if (subs.get(i).id().equals(lastSubId)) {
                    this.selectedSub = i;
                    break;
                }
            }
        }
    }

    private int indexOfChapter(String id) {
        for (int i = 0; i < this.chapters.size(); i++) {
            if (this.chapters.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private void rebuildRows() {
        this.rows.clear();
        for (int chapter = 0; chapter < this.chapters.size(); chapter++) {
            this.rows.add(new Row(chapter, -1));
            if (chapter == this.selectedChapter) {
                List<SubView> subs = this.chapters.get(chapter).subs();
                for (int sub = 0; sub < subs.size(); sub++) {
                    this.rows.add(new Row(chapter, sub));
                }
            }
        }
        this.contents.setContentHeight(this.rows.size() * ROW_HEIGHT);
    }

    private int rowOf(int chapter, int sub) {
        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            if (row.chapter() == chapter && row.sub() == sub) {
                return i;
            }
        }
        return 0;
    }

    private void activateRow(int index) {
        if (index < 0 || index >= this.rows.size()) {
            return;
        }
        Row row = this.rows.get(index);
        if (row.sub() < 0) {
            this.selectChapter(row.chapter());
        } else {
            this.selectSub(row.chapter(), row.sub());
        }
    }

    private void selectChapter(int index) {
        if (index < 0 || index >= this.chapters.size()) {
            return;
        }
        this.selectedChapter = index;
        this.selectedSub = -1;
        this.page = 0;
        lastChapterId = this.chapters.get(index).id();
        lastSubId = "";
        this.rebuildRows();
        this.selectedRow = this.rowOf(index, -1);
        this.rebuildPages();
        this.keepSelectionVisible();
        this.updateArrows();
        this.playPageSound();
    }

    private void selectSub(int chapter, int sub) {
        if (chapter < 0 || chapter >= this.chapters.size()) {
            return;
        }
        List<SubView> subs = this.chapters.get(chapter).subs();
        if (sub < 0 || sub >= subs.size()) {
            return;
        }
        this.selectedChapter = chapter;
        this.selectedSub = sub;
        this.page = 0;
        lastChapterId = this.chapters.get(chapter).id();
        lastSubId = subs.get(sub).id();
        this.rebuildRows();
        this.selectedRow = this.rowOf(chapter, sub);
        this.rebuildPages();
        this.keepSelectionVisible();
        this.updateArrows();
        this.playPageSound();
    }

    private void moveRow(int delta) {
        int target = this.selectedRow + delta;
        if (target < 0 || target >= this.rows.size()) {
            return;
        }
        this.selectedRow = target;
        this.activateRow(target);
    }

    /** Scrolls the contents so the selected row is inside the viewport after a keyboard move. */
    private void keepSelectionVisible() {
        int rowTop = this.selectedRow * ROW_HEIGHT;
        if (rowTop < this.contents.offset()) {
            this.contents.setOffset(rowTop);
        } else if (rowTop + ROW_HEIGHT > this.contents.offset() + this.contents.height()) {
            this.contents.setOffset(rowTop + ROW_HEIGHT - this.contents.height());
        }
    }

    private void turnPage(int direction) {
        int target = this.page + direction;
        if (target < 0 || target >= this.pages.size()) {
            return;
        }
        this.page = target;
        this.updateArrows();
        this.playPageSound();
    }

    private void updateArrows() {
        if (this.prevButton != null) {
            this.prevButton.active = this.page > 0;
        }
        if (this.nextButton != null) {
            this.nextButton.active = this.page + 1 < this.pages.size();
        }
    }

    private void playPageSound() {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f));
    }

    // ---------------------------------------------------------------------------------------------
    // Layout
    // ---------------------------------------------------------------------------------------------

    private int bookWidth() {
        return Math.min(BOOK_WIDTH, Math.max(200, this.width - 8));
    }

    private int bookHeight() {
        return Math.min(BOOK_HEIGHT, Math.max(120, this.height - 8));
    }

    private int bookLeft() {
        return (this.width - this.bookWidth()) / 2;
    }

    private int bookTop() {
        return (this.height - this.bookHeight()) / 2;
    }

    private int contentsLeft() {
        return bookLeft() + 8;
    }

    private int dividerX() {
        return bookLeft() + CONTENTS_WIDTH;
    }

    private int pageLeft() {
        return dividerX() + 10;
    }

    private int pageRight() {
        return bookLeft() + this.bookWidth() - 8;
    }

    private int pageTop() {
        return bookTop() + HEADER;
    }

    /** The contents list starts below its own section label inside the column. */
    private int listTop() {
        return pageTop() + 13;
    }

    private int pageBottom() {
        return bookTop() + this.bookHeight() - FOOTER;
    }

    private int bodyTop() {
        return pageTop() + 15;
    }

    private int textWidth() {
        return pageRight() - pageLeft() - 4;
    }

    private int linesPerPage() {
        return Math.max(1, (pageBottom() - ARROW_STRIP - bodyTop()) / LINE_HEIGHT);
    }

    @Override
    protected void init() {
        this.contents.setBounds(contentsLeft(), listTop(), dividerX() - contentsLeft() - 4,
                pageBottom() - listTop());
        this.contents.setContentHeight(this.rows.size() * ROW_HEIGHT);
        this.keepSelectionVisible();
        this.rebuildPages();

        int bottom = bookTop() + this.bookHeight();
        this.prevButton = this.addRenderableWidget(new FlatCardButton(this.pageLeft(), pageBottom() - 13,
                ARROW_WIDTH, 12, Component.literal("<"), () -> this.turnPage(-1)));
        this.nextButton = this.addRenderableWidget(new FlatCardButton(this.pageRight() - ARROW_WIDTH,
                pageBottom() - 13, ARROW_WIDTH, 12, Component.literal(">"), () -> this.turnPage(1)));
        this.addRenderableWidget(new FlatCardButton(pageRight() - 58, bottom - 19, 50, 14,
                Component.translatable("naruto.guide.close"), this::onClose));
        this.updateArrows();
    }

    /** Re-wraps the selected chapter or subchapter at the current width and keeps the page. */
    private void rebuildPages() {
        List<Component> content = this.currentParagraphs();
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component paragraph : content) {
            if (paragraph.getString().isEmpty()) {
                lines.add(FormattedCharSequence.EMPTY);
                continue;
            }
            lines.addAll(this.font.split(paragraph, this.textWidth()));
            lines.add(FormattedCharSequence.EMPTY);
        }
        while (!lines.isEmpty() && lines.get(lines.size() - 1) == FormattedCharSequence.EMPTY) {
            lines.remove(lines.size() - 1);
        }
        if (lines.isEmpty()) {
            List<FormattedCharSequence> fallback =
                    this.font.split(Component.translatable("naruto.guide.empty"), this.textWidth());
            lines.add(fallback.isEmpty() ? FormattedCharSequence.EMPTY : fallback.get(0));
        }

        int perPage = this.linesPerPage();
        List<List<FormattedCharSequence>> wrapped = new ArrayList<>();
        for (int from = 0; from < lines.size(); from += perPage) {
            wrapped.add(new ArrayList<>(lines.subList(from, Math.min(lines.size(), from + perPage))));
        }
        this.pages = wrapped;
        this.page = Math.min(this.page, this.pages.size() - 1);
    }

    private List<Component> currentParagraphs() {
        List<Component> paragraphs = new ArrayList<>();
        if (this.chapters.isEmpty() || this.selectedChapter >= this.chapters.size()) {
            return paragraphs;
        }
        ChapterView chapter = this.chapters.get(this.selectedChapter);
        if (this.selectedSub < 0 || this.selectedSub >= chapter.subs().size()) {
            paragraphs.add(chapter.summary());
            paragraphs.add(Component.empty());
            paragraphs.add(Component.translatable("naruto.guide.chapter_map")
                    .withStyle(ChatFormatting.GOLD));
            for (SubView sub : chapter.subs()) {
                paragraphs.add(Component.literal("\u2022 ").withStyle(ChatFormatting.DARK_GRAY)
                        .append(sub.title().copy().withStyle(ChatFormatting.GRAY)));
            }
            if (chapter.notesTotal() > 0) {
                paragraphs.add(Component.empty());
                paragraphs.add(Component.translatable("naruto.guide.chapter_notes",
                        chapter.notesRead(), chapter.notesTotal()).withStyle(ChatFormatting.DARK_GRAY));
            }
            return paragraphs;
        }
        paragraphs.addAll(chapter.subs().get(this.selectedSub).paragraphs());
        return paragraphs;
    }

    // ---------------------------------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && this.contents.contains(mouseX, mouseY)) {
            int row = (int) ((mouseY - this.contents.y() + this.contents.offset()) / ROW_HEIGHT);
            if (row >= 0 && row < this.rows.size()) {
                this.selectedRow = row;
                this.activateRow(row);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.contents.contains(mouseX, mouseY) && this.contents.scroll(delta)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_PAGE_DOWN -> {
                this.turnPage(1);
                return true;
            }
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_PAGE_UP -> {
                this.turnPage(-1);
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                this.moveRow(1);
                return true;
            }
            case GLFW.GLFW_KEY_UP -> {
                this.moveRow(-1);
                return true;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics graphics) {
        FlatTheme.overlay(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        int left = this.bookLeft();
        int top = this.bookTop();
        int right = left + this.bookWidth();
        int bottom = top + this.bookHeight();

        // The card itself, with the red bookmark rule along the top edge.
        FlatTheme.frame(graphics, left, top, right, bottom, 0xE60C0C0C, FlatTheme.BORDER);
        graphics.fill(left + 1, top + 1, right - 1, top + 2, FlatTheme.ACCENT);

        // The contents column sits on a slightly darker plate compared with the page.
        graphics.fill(this.contentsLeft() - 4, this.pageTop(), this.dividerX(), this.pageBottom(), 0x50000000);
        graphics.fill(this.dividerX(), this.pageTop(), this.dividerX() + 1, this.pageBottom(), FlatTheme.BORDER);
        graphics.fill(this.pageLeft() - 6, this.pageTop(), this.pageRight() + 4, this.pageBottom(), 0x18FFFFFF);

        // Header: title and one muted line under it.
        graphics.pose().pushPose();
        graphics.pose().translate(left + this.bookWidth() / 2.0f, top + 7, 0.0f);
        graphics.pose().scale(FlatTheme.TITLE_SCALE, FlatTheme.TITLE_SCALE, 1.0f);
        graphics.drawCenteredString(this.font, this.title, 0, 0, FlatTheme.TEXT);
        graphics.pose().popPose();
        graphics.drawCenteredString(this.font, Component.translatable("naruto.guide.subtitle"),
                Math.round(left + this.bookWidth() / 2.0f), top + 19, FlatTheme.TEXT_MUTED);
        graphics.fill(left + 8, top + HEADER - 4, right - 8, top + HEADER - 3, FlatTheme.BORDER);

        graphics.drawString(this.font, Component.translatable("naruto.guide.contents"),
                this.contentsLeft(), this.pageTop() + 2, FlatTheme.TEXT_MUTED, false);

        this.renderContents(graphics, mouseX, mouseY);
        this.renderPage(graphics);

        this.renderFooter(graphics);

        // Buttons last, so their frames sit above the page plate.
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderContents(GuiGraphics graphics, int mouseX, int mouseY) {
        int hovered = this.rowAt(mouseX, mouseY);
        this.contents.begin(graphics);
        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            int y = this.contents.y() - this.contents.offset() + i * ROW_HEIGHT;
            if (y + ROW_HEIGHT < this.contents.y() || y > this.contents.y() + this.contents.height()) {
                continue;
            }
            ChapterView chapter = this.chapters.get(row.chapter());
            boolean active = i == this.selectedRow;
            if (active) {
                graphics.fill(this.contentsLeft() - 3, y, this.contents.x() + this.contents.width(), y + ROW_HEIGHT,
                        0x40D9524E);
                graphics.fill(this.contentsLeft() - 3, y, this.contentsLeft() - 1, y + ROW_HEIGHT,
                        FlatTheme.ACCENT);
            } else if (i == hovered) {
                graphics.fill(this.contentsLeft() - 3, y, this.contents.x() + this.contents.width(), y + ROW_HEIGHT,
                        0x20FFFFFF);
            }

            boolean subRow = row.sub() >= 0;
            Component title = subRow ? chapter.subs().get(row.sub()).title() : chapter.title();
            int colour = active ? FlatTheme.TEXT : subRow ? SUB_ROW : FlatTheme.TEXT_MUTED;
            int indent = subRow ? SUB_INDENT : 0;
            String label = FlatTheme.fit(this.font, title.getString(),
                    this.contents.width() - 4 - indent);
            graphics.drawString(this.font, label, this.contentsLeft() + 2 + indent, y + 3, colour, false);
        }
        this.contents.end(graphics);
        this.contents.renderScrollbar(graphics);
    }

    private void renderPage(GuiGraphics graphics) {
        if (this.chapters.isEmpty() || this.selectedChapter >= this.chapters.size()) {
            return;
        }
        ChapterView chapter = this.chapters.get(this.selectedChapter);
        boolean titlePage = this.selectedSub < 0 || this.selectedSub >= chapter.subs().size();
        Component heading = titlePage ? chapter.title() : chapter.subs().get(this.selectedSub).title();
        MutableComponent mutableHeading = heading.copy().withStyle(ChatFormatting.BOLD);
        graphics.drawString(this.font, mutableHeading, this.pageLeft(), this.pageTop() + 1,
                FlatTheme.ACCENT, false);
        graphics.fill(this.pageLeft(), this.pageTop() + 11, this.pageRight(), this.pageTop() + 12,
                FlatTheme.BORDER);

        List<FormattedCharSequence> lines = this.pages.isEmpty() ? List.of() : this.pages.get(this.page);
        int y = this.bodyTop();
        for (FormattedCharSequence line : lines) {
            graphics.drawString(this.font, line, this.pageLeft(), y, BODY, false);
            y += LINE_HEIGHT;
        }

        // The counter lives in the strip between the arrows and is centred in that strip, so a longer
        // number grows towards both arrows instead of growing over the left one.
        Component pageLabel = Component.literal((this.page + 1) + "/" + Math.max(1, this.pages.size()));
        int labelWidth = this.font.width(pageLabel);
        int labelMin = this.pageLeft() + ARROW_WIDTH + ARROW_GAP;
        int labelMax = this.pageRight() - ARROW_WIDTH - ARROW_GAP - labelWidth;
        int labelCenter = (this.pageLeft() + ARROW_WIDTH + this.pageRight() - ARROW_WIDTH) / 2 - labelWidth / 2;
        int labelX = Math.max(labelMin, Math.min(labelMax, labelCenter));
        graphics.drawString(this.font, pageLabel, labelX, this.pageBottom() - 11,
                FlatTheme.TEXT_DISABLED, false);
    }

    private void renderFooter(GuiGraphics graphics) {
        int notesRead = 0;
        INinjaData data = localNinjaData();
        if (data != null && data.getGuidebookData() != null) {
            notesRead = data.getGuidebookData().readCount();
        }
        Component counters = Component.translatable("naruto.guide.footer.open",
                this.chapters.size(), notesRead, GuidebookChapters.TOTAL_NOTES);
        graphics.drawString(this.font, counters, this.bookLeft() + 10, this.bookTop() + this.bookHeight() - 15,
                FlatTheme.TEXT_MUTED, false);
    }

    private int rowAt(int mouseX, int mouseY) {
        if (!this.contents.contains(mouseX, mouseY)) {
            return -1;
        }
        int row = (int) ((mouseY - this.contents.y() + this.contents.offset()) / ROW_HEIGHT);
        return row >= 0 && row < this.rows.size() ? row : -1;
    }
}
