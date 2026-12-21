package com.sekwah.narutoaddon.client.gui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerBuySkillPointsPacket;
import com.sekwah.narutoaddon.network.c2s.ServerUnlockSkillPacket;
import com.sekwah.narutoaddon.item.JutsuScrollItem;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.skills.SkillPoints;
import com.sekwah.narutoaddon.skills.SkillSection;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.skills.SkillBranchTiers;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.ExperienceUtils;
import com.sekwah.narutoaddon.util.GuiUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The skill tree: a board of nodes a caster buys with skill points.
 *
 * <p>The board is drawn in its own coordinates and then panned and zoomed as a whole, so the layout
 * in {@link Skill} is all the screen needs to place anything. Nodes are coloured by what they are
 * waiting on - locked, ready, ready but unaffordable, learned - and a click sends the node's path to
 * the server, which is the only side allowed to spend the points. Experience is first exchanged for
 * points with the buttons at the bottom left, so a caster can bank what they have earned and spend
 * it at their own pace. Everything the screen knows comes from the synced {@code SkillData}, so it
 * can never show a node open that the server has not agreed to.</p>
 *
 * <h2>Two levels of tabs</h2>
 * <p>The tree is far too big for one strip of tabs, so the navigation is two rows deep. The top row
 * is the four {@link SkillSection sections} (the physical path, the natures, the special techniques
 * and the eye bloodlines); the row below it is the {@link SkillBranch branches} of the active
 * section. Each branch is its own constellation around its own centre, panned and zoomed on its own,
 * and switching a branch snaps the view back to that centre. A section is only a grouping - it holds
 * no nodes - so a caster picks a discipline first and a speciality second.</p>
 *
 * <p>A branch with no nodes yet (the eye bloodlines) is still a selectable tab: the board is simply
 * empty and says so, which is what leaves room for the next set of techniques without reshaping the
 * screen again.</p>
 *
 * <h2>Keeping it light</h2>
 * <p>A board this size is easy to make stutter, so the drawing is deliberately cheap. Every node's
 * position, name and price is worked out once when the class loads rather than every frame; nodes and
 * links that are not on screen are skipped before they cost anything; the links - the only thing here
 * that needs a hand-drawn line - are added to a single buffer and drawn in one call instead of one
 * call per pixel, and the line is thickened when the view is zoomed out so fewer, larger blocks cover
 * the same distance. Node names and prices are always drawn, even on the zoomed-out board.</p>
 */
public class SkillTreeScreen extends Screen {

    /** The node box, in tree units. */
    private static final int NODE = 22;
    private static final int HALF = NODE / 2;

    /** One grid step between nodes, in tree units. */
    private static final int GRID_X = 132;
    private static final int GRID_Y = 94;

    private static final float MIN_ZOOM = 0.35f;
    private static final float MAX_ZOOM = 1.6f;

    /** How far the mouse may move on a press before it counts as a drag rather than a click. */
    private static final double DRAG_THRESHOLD = 4.0;

    /** Colour of the route lit up to the node under the cursor. */
    private static final int HIGHLIGHT_COLOUR = 0xFFFFD37F;

    // ---------------------------------------------------------------------------------------------
    // The tree, flattened once
    // ---------------------------------------------------------------------------------------------

    /** Every node, in declaration order. Flat arrays so the render loop allocates nothing. */
    private static final Skill[] NODES = Skill.all().toArray(new Skill[0]);

    /** Node to its index in {@link #NODES}, used to resolve links by number. */
    private static final Map<Skill, Integer> INDEX = new IdentityHashMap<>();

    /** Pre-built name and price text, which would otherwise be rebuilt every frame. */
    private static final Component[] NODE_NAME = new Component[NODES.length];

    /** For each node, the indices of the nodes that must be learned first. */
    private static final int[][] PREREQUISITES = new int[NODES.length][];

    /** The sections of the top row, in display order. */
    private static final SkillSection[] SECTIONS = SkillSection.values();

    /** For each section, the branches of its sub-tab row, in declaration order. */
    private static final SkillBranch[][] SECTION_BRANCHES = new SkillBranch[SECTIONS.length][];

    /** Every branch, in display order (section by section). */
    private static final SkillBranch[] BRANCHES = SkillBranch.values();

    /** For each branch, the indices into {@link #NODES} of the nodes that belong to it. */
    private static final int[][] BRANCH_NODES = new int[BRANCHES.length][];

    static {
        for (int i = 0; i < NODES.length; i++) {
            INDEX.put(NODES[i], i);
        }
        for (int i = 0; i < NODES.length; i++) {
            NODE_NAME[i] = Component.translatable(NODES[i].nameKey());
            List<Skill> prerequisites = SkillTree.prerequisites(NODES[i]);
            int[] indices = new int[prerequisites.size()];
            for (int j = 0; j < indices.length; j++) {
                indices[j] = INDEX.getOrDefault(prerequisites.get(j), -1);
            }
            PREREQUISITES[i] = indices;
        }
        for (int s = 0; s < SECTIONS.length; s++) {
            SECTION_BRANCHES[s] = SkillBranch.of(SECTIONS[s]);
        }
        for (int b = 0; b < BRANCHES.length; b++) {
            SkillBranch branch = BRANCHES[b];
            int count = 0;
            for (Skill node : NODES) {
                if (node.branch() == branch) {
                    count++;
                }
            }
            int[] members = new int[count];
            int at = 0;
            for (int i = 0; i < NODES.length; i++) {
                if (NODES[i].branch() == branch) {
                    members[at++] = i;
                }
            }
            BRANCH_NODES[b] = members;
        }
    }

    /** Section row geometry: the first strip of equal cells across the top of the board. */
    private static final int SECTION_TOP = 28;
    private static final int TAB_HEIGHT = 16;
    /** Vertical gap between two tab rows when a strip has to wrap on a narrow window. */
    private static final int TAB_ROW_GAP = 2;
    /** Free space kept at both sides of a tab strip, so a tab never touches the window edge. */
    private static final int TAB_MARGIN = 6;

    /**
     * Preferred cell widths. A strip uses these while every label fits; when the window is narrower
     * than the strip would be, it wraps into more rows instead of running off the screen.
     */
    private static final int SECTION_TAB_MAX = 150;
    private static final int BRANCH_TAB_MAX = 74;

    private double panX;
    private double panY;
    private float zoom = 0.6f;

    /** Which section is open; its branch row is the one on screen. */
    private int activeSection;

    /** Which branch's board is on screen; the others are hidden entirely. */
    private int activeBranch;

    /** The two tab strips, laid out in {@link #rebuildTabs()} for the current window width. */
    private TabStrip sectionTabs;
    private TabStrip branchTabs;

    private boolean dragging;
    private boolean pressMoved;
    private double pressX;
    private double pressY;
    private double lastX;
    private double lastY;

    private Set<ResourceLocation> unlocked = Set.of();
    private Set<ResourceLocation> scrolls = Set.of();
    /**
     * The local caster's data, refreshed in {@link #tick()}. The server answers every gate through
     * {@code AbilityUnlocks}, which also knows about scrolls and transitive dependencies, so the
     * screen needs the same view to avoid offering or greying the wrong nodes.
     */
    private INinjaData ninjaData;
    /** One-time scroll discounts on tree nodes, by unlock key; synced with the rest of SkillData. */
    private java.util.Map<String, Float> scrollDiscounts = java.util.Map.of();

    /** Skill points already banked, and the experience that can still be turned into more. */
    private int skillPoints;
    private int xp;

    private Skill hovered;
    private Button done;
    private Button center;
    private Button friends;
    private Button buyOne;
    private Button buyTen;
    private Button buyMax;

    /** The part of the window the board may draw into, between the tab rows and the bottom bar. */
    private int boardTop;
    private int boardBottom;
    /** Wrapped bottom-bar captions, recomputed whenever the window size changes. */
    private List<FormattedCharSequence> hintLines = List.of();
    private List<FormattedCharSequence> exchangeLines = List.of();
    private int hintTop;
    private int exchangeTop;
    private int exchangeLeft;

    /** Per node: whether it is on the route to the hovered one. Reused every frame. */
    private final boolean[] highlighted = new boolean[NODES.length];

    public SkillTreeScreen() {
        super(Component.translatable("naruto.gui.skill.title"));
    }

    @Override
    protected void init() {
        this.refreshNinjaData();
        this.rebuildTabs();
        this.done = this.addRenderableWidget(Button.builder(Component.translatable("naruto.gui.skill.done"),
                        button -> this.onClose())
                .pos(0, 0).size(98, 20).build());
        this.center = this.addRenderableWidget(Button.builder(Component.translatable("naruto.gui.skill.center"),
                        button -> this.center())
                .pos(0, 0).size(98, 20).build());
        // Friends sit at the bottom right, next to the view reset: the list belongs to the same
        // social side of the menu as the tree, not to the techniques screen.
        this.friends = this.addRenderableWidget(Button.builder(Component.translatable("naruto.friends.button"),
                        button -> this.minecraft.setScreen(new FriendsScreen(this)))
                .pos(0, 0).size(98, 20).build());
        // The exchange lives in the free space at the bottom left: one, ten, or everything the
        // experience on hand affords. Buying is a request to the server either way.
        this.buyOne = this.addRenderableWidget(Button.builder(Component.literal("+1"),
                        button -> this.buyPoints(1))
                .pos(0, 0).size(30, 20).build());
        this.buyTen = this.addRenderableWidget(Button.builder(Component.literal("+10"),
                        button -> this.buyPoints(10))
                .pos(0, 0).size(38, 20).build());
        this.buyMax = this.addRenderableWidget(Button.builder(Component.translatable("naruto.gui.skill.buy.max"),
                        button -> this.buyPoints(0))
                .pos(0, 0).size(46, 20).build());
        this.layoutChrome();
        this.fitView();
    }

    /**
     * Lays the bottom controls out for the current window. A wide window keeps them in one row;
     * on a narrow one (large GUI scale) the exchange and Back go on the bottom row and Center /
     * Friends on the row above it, so nothing ever overlaps. The captions wrap as well, and the
     * board area shrinks to the space left between the tabs and the first caption.
     */
    private void layoutChrome() {
        int margin = 10;
        int gap = 6;
        int buttonHeight = 20;
        boolean twoRows = this.width < 456;
        int rowY = this.height - (twoRows ? 6 : 10) - buttonHeight;

        this.buyOne.setPosition(10, rowY);
        this.buyTen.setPosition(44, rowY);
        this.buyMax.setPosition(86, rowY);

        if (!twoRows) {
            if (this.width >= 546) {
                this.done.setPosition(this.width / 2 - 49, rowY);
                this.center.setPosition(this.width - 218, rowY);
                this.friends.setPosition(this.width - 108, rowY);
            } else {
                int friendsX = this.width - margin - 98;
                int centerX = friendsX - gap - 98;
                int doneX = centerX - gap - 98;
                this.done.setPosition(doneX, rowY);
                this.center.setPosition(centerX, rowY);
                this.friends.setPosition(friendsX, rowY);
            }
            this.exchangeLeft = 10;
            this.exchangeLines = this.font.split(Component.translatable("naruto.gui.skill.buy"),
                    this.width - 20);
            this.exchangeTop = rowY - 5 - this.exchangeLines.size() * 10;

            this.hintLines = this.font.split(Component.translatable("naruto.gui.skill.hint"),
                    this.width - 20);
            this.hintTop = this.exchangeTop - 4 - this.hintLines.size() * 10;
        } else {
            this.done.setPosition(this.width - margin - 98, rowY);
            int upperY = rowY - 2 - buttonHeight;
            int friendsX = this.width - margin - 98;
            int centerX = friendsX - gap - 98;
            this.center.setPosition(centerX, upperY);
            this.friends.setPosition(friendsX, upperY);

            this.exchangeLeft = 10;
            int labelMax = Math.max(40, centerX - this.exchangeLeft - 6);
            this.exchangeLines = this.font.split(Component.translatable("naruto.gui.skill.buy"), labelMax);
            int exchangeHeight = this.exchangeLines.size() * 10;
            this.exchangeTop = upperY + Math.max(0, (buttonHeight - exchangeHeight) / 2);

            this.hintLines = this.font.split(Component.translatable("naruto.gui.skill.hint"),
                    this.width - 20);
            this.hintTop = upperY - 5 - this.hintLines.size() * 10;
        }

        this.boardTop = this.tabsBottom() + 4;
        this.boardBottom = this.hintTop - 4;
        if (this.boardBottom < this.boardTop + 20) {
            this.boardBottom = this.boardTop + 20;
        }
    }

    /** Bottom edge of the lower tab row, in screen pixels. */
    private int tabsBottom() {
        int bottom = SECTION_TOP;
        bottom = Math.max(bottom, stripBottom(this.sectionTabs));
        bottom = Math.max(bottom, stripBottom(this.branchTabs));
        return bottom;
    }

    private static int stripBottom(TabStrip strip) {
        if (strip == null) {
            return 0;
        }
        int bottom = 0;
        for (int y : strip.y()) {
            bottom = Math.max(bottom, y + TAB_HEIGHT);
        }
        return bottom;
    }

    @Override
    public void tick() {
        INinjaData ninjaData = this.refreshNinjaData();
        var player = this.minecraft == null ? null : this.minecraft.player;
        this.unlocked = ninjaData == null ? Set.of() : new HashSet<>(ninjaData.getSkillData().getUnlocked());
        this.scrolls = ninjaData == null ? Set.of() : new HashSet<>(ninjaData.getSkillData().getScrolls());
        this.scrollDiscounts = ninjaData == null ? java.util.Map.of()
                : new java.util.HashMap<>(ninjaData.getSkillData().getScrollDiscounts());
        this.skillPoints = ninjaData == null ? 0 : ninjaData.getSkillData().getPoints();
        this.xp = player == null ? 0 : ExperienceUtils.currentPoints(player);
    }

    /** Reads the caster's data into {@link #ninjaData}; called from {@code init} and every tick. */
    private INinjaData refreshNinjaData() {
        var player = this.minecraft == null ? null : this.minecraft.player;
        this.ninjaData = player == null ? null
                : player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        return this.ninjaData;
    }

    /**
     * Asks the server to exchange experience for points. A non-positive amount means "everything
     * affordable"; the server trims the request to the experience actually on hand either way.
     */
    private void buyPoints(int amount) {
        if (this.minecraft == null || this.minecraft.player == null) {
            return;
        }
        int affordable = SkillPoints.affordable(this.minecraft.player);
        if (affordable <= 0) {
            return;
        }
        // Keep "All" as the packet's non-positive sentinel. Turning it into a positive number here
        // made the server treat it as an ordinary capped purchase instead of buying everything the
        // caster can currently afford.
        int wanted = amount <= 0 ? 0 : Math.min(amount, affordable);
        PacketHandler.sendToServer(new ServerBuySkillPointsPacket(wanted));
    }

    /** Snaps the board back to its centre node at a readable scale. */
    private void center() {
        this.zoom = 1.0f;
        this.centerOn(0.0, 0.0);
    }

    /**
     * Fits the open branch into the board area between the tabs and the bottom bar. The zoom is
     * capped at 1:1 so a small branch is not blown up, and clamped to the normal zoom range so the
     * player can always zoom in from here. This is what the screen opens with after a tab switch,
     * which is what keeps the whole branch visible on a small logical screen.
     */
    private void fitView() {
        int[] members = BRANCH_NODES[this.activeBranch];
        if (members.length == 0) {
            this.zoom = 1.0f;
            this.centerOn(0.0, 0.0);
            return;
        }
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int index : members) {
            Skill skill = NODES[index];
            int x = nodeX(skill);
            int y = nodeY(skill);
            minX = Math.min(minX, x - HALF);
            maxX = Math.max(maxX, x + HALF);
            minY = Math.min(minY, y - HALF);
            maxY = Math.max(maxY, y + HALF);
        }
        int availableWidth = Math.max(1, this.width - 16);
        int availableHeight = Math.max(1, this.boardBottom - this.boardTop - 8);
        float fit = Math.min(availableWidth / (float) Math.max(1, maxX - minX),
                availableHeight / (float) Math.max(1, maxY - minY));
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, Math.min(1.0f, fit)));
        this.centerOn((minX + maxX) / 2.0, (minY + maxY) / 2.0);
    }

    /** Places the given tree point at the centre of the drawable board area. */
    private void centerOn(double treeX, double treeY) {
        double viewCentreX = this.width / 2.0;
        double viewCentreY = (this.boardTop + this.boardBottom) / 2.0;
        this.panX = viewCentreX - (this.width / 2.0 + this.zoom * treeX);
        this.panY = viewCentreY - (this.height / 2.0 + this.zoom * treeY);
    }

    /** Shows another section and opens its first branch, so the board is never left blank. */
    private void switchSection(int section) {
        if (section < 0 || section >= SECTIONS.length || section == this.activeSection) {
            return;
        }
        this.activeSection = section;
        SkillBranch[] branches = SECTION_BRANCHES[section];
        this.activeBranch = branches.length == 0 ? 0 : indexOf(branches[0]);
        this.rebuildBranchTabs();
        this.layoutChrome();
        this.fitView();
        this.hovered = null;
    }

    /** Shows another branch of the open section: the board is per-branch, so the view snaps back. */
    private void switchBranch(int branch) {
        if (branch < 0 || branch >= BRANCHES.length || branch == this.activeBranch) {
            return;
        }
        if (BRANCHES[branch].section() != SECTIONS[this.activeSection]) {
            return;
        }
        this.activeBranch = branch;
        this.fitView();
        this.hovered = null;
    }

    private static int indexOf(SkillBranch branch) {
        for (int i = 0; i < BRANCHES.length; i++) {
            if (BRANCHES[i] == branch) {
                return i;
            }
        }
        return 0;
    }

    // ---------------------------------------------------------------------------------------------
    // Board coordinates
    // ---------------------------------------------------------------------------------------------

    private static int nodeX(Skill skill) {
        return skill.x() * GRID_X;
    }

    private static int nodeY(Skill skill) {
        return skill.y() * GRID_Y;
    }

    private Skill nodeAt(double mouseX, double mouseY) {
        double treeX = (mouseX - (this.width / 2.0 + this.panX)) / this.zoom;
        double treeY = (mouseY - (this.height / 2.0 + this.panY)) / this.zoom;
        // When the view is zoomed far out the boxes shrink below a comfortable click target; keep
        // at least five screen pixels of slack around them so a node can still be picked.
        double pickHalf = Math.max(HALF, 5.0 / this.zoom);
        for (int index : BRANCH_NODES[this.activeBranch]) {
            Skill skill = NODES[index];
            if (Math.abs(treeX - nodeX(skill)) <= pickHalf
                    && Math.abs(treeY - nodeY(skill)) <= pickHalf) {
                return skill;
            }
        }
        return null;
    }

    /** Left edge of the visible board area, in tree units. */
    private double viewLeft() {
        return -(this.width / 2.0 + this.panX) / this.zoom;
    }

    private double viewRight() {
        return (this.width - (this.width / 2.0 + this.panX)) / this.zoom;
    }

    private double viewTop() {
        return -(this.height / 2.0 + this.panY) / this.zoom;
    }

    private double viewBottom() {
        return (this.height - (this.height / 2.0 + this.panY)) / this.zoom;
    }

    // ---------------------------------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            int section = sectionAt(mouseX, mouseY);
            if (section >= 0) {
                switchSection(section);
                return true;
            }
            int branch = branchAt(mouseX, mouseY);
            if (branch >= 0) {
                switchBranch(branch);
                return true;
            }
            this.dragging = true;
            this.pressMoved = false;
            this.pressX = mouseX;
            this.pressY = mouseY;
            this.lastX = mouseX;
            this.lastY = mouseY;
            return true;
        }
        return false;
    }

    /** The section tab under the cursor, or -1. */
    private int sectionAt(double mouseX, double mouseY) {
        return this.tabAt(this.sectionTabs, mouseX, mouseY);
    }

    /** The branch tab under the cursor, or -1 when the cursor is not on the open section's row. */
    private int branchAt(double mouseX, double mouseY) {
        int index = this.tabAt(this.branchTabs, mouseX, mouseY);
        return index < 0 ? -1 : indexOf(SECTION_BRANCHES[this.activeSection][index]);
    }

    /** The tab of a strip under the cursor, or -1 when the cursor is between or beside the tabs. */
    private int tabAt(TabStrip strip, double mouseX, double mouseY) {
        if (strip == null) {
            return -1;
        }
        for (int i = 0; i < strip.count(); i++) {
            if (mouseX >= strip.x()[i] && mouseX < strip.x()[i] + strip.cellWidth()
                    && mouseY >= strip.y()[i] && mouseY < strip.y()[i] + TAB_HEIGHT) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Lays both strips out for the current window. A strip is one row of equal cells whenever all
     * of its labels fit across the window; on a narrow window it wraps into as many rows as it
     * needs, so on the smallest GUI scale no tab is cut off and no label runs into its neighbour.
     */
    private void rebuildTabs() {
        String[] sectionKeys = new String[SECTIONS.length];
        for (int i = 0; i < SECTIONS.length; i++) {
            sectionKeys[i] = SECTIONS[i].translationKey();
        }
        this.sectionTabs = this.layoutStrip(sectionKeys, SECTION_TOP, SECTION_TAB_MAX);
        this.rebuildBranchTabs();
    }

    /** Lays the branch row out again after the section changed, since each section has its own. */
    private void rebuildBranchTabs() {
        SkillBranch[] branches = SECTION_BRANCHES[this.activeSection];
        String[] keys = new String[branches.length];
        for (int i = 0; i < branches.length; i++) {
            keys[i] = branches[i].translationKey();
        }
        this.branchTabs = this.layoutStrip(keys,
                SECTION_TOP + this.sectionTabs.height() + TAB_ROW_GAP, BRANCH_TAB_MAX);
    }

    /**
     * Places {@code keys.length} equal cells in as few rows as the windows width allows. The cell
     * is never narrower than the widest label, and never wider than {@code preferred}, except when
     * even the widest label needs more room than that.
     */
    private TabStrip layoutStrip(String[] keys, int top, int preferred) {
        int count = keys.length;
        if (count == 0) {
            return new TabStrip(new int[0], new int[0], 0, 0);
        }
        int widestLabel = 0;
        for (String key : keys) {
            widestLabel = Math.max(widestLabel, this.font.width(Component.translatable(key)));
        }
        // One pixel of border on each side is the least a label can be given without clipping.
        int fit = widestLabel + 2;
        int available = Math.max(1, this.width - TAB_MARGIN * 2);
        int columns = Math.max(1, Math.min(count, available / fit));
        int rows = (count + columns - 1) / columns;
        // Spread the tabs evenly: 7 branches are 4 + 3 rather than 4 + 2 + 1.
        int perRow = (count + rows - 1) / rows;
        int cellWidth = Math.min(Math.max(preferred, fit), Math.max(fit, available / perRow));

        int[] x = new int[count];
        int[] y = new int[count];
        for (int i = 0; i < count; i++) {
            int row = i / perRow;
            int rowStart = row * perRow;
            int rowCount = Math.min(perRow, count - rowStart);
            int rowLeft = this.width / 2 - rowCount * cellWidth / 2;
            x[i] = rowLeft + (i - rowStart) * cellWidth;
            y[i] = top + row * (TAB_HEIGHT + TAB_ROW_GAP);
        }
        return new TabStrip(x, y, cellWidth, rows);
    }

    /** Where one tab strip sits: the cell of every tab, its width and how many rows it took. */
    private record TabStrip(int[] x, int[] y, int cellWidth, int rows) {
        /** The number of tabs in the strip, and the length of both coordinate arrays. */
        int count() {
            return this.x.length;
        }

        int height() {
            return this.rows == 0 ? 0 : this.rows * TAB_HEIGHT + (this.rows - 1) * TAB_ROW_GAP;
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && this.dragging) {
            if (Math.abs(mouseX - this.pressX) > DRAG_THRESHOLD
                    || Math.abs(mouseY - this.pressY) > DRAG_THRESHOLD) {
                this.pressMoved = true;
            }
            if (this.pressMoved) {
                this.panX += mouseX - this.lastX;
                this.panY += mouseY - this.lastY;
            }
            this.lastX = mouseX;
            this.lastY = mouseY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && this.dragging) {
            this.dragging = false;
            if (!this.pressMoved) {
                Skill skill = nodeAt(mouseX, mouseY);
                if (skill != null) {
                    tryUnlock(skill);
                }
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        float previous = this.zoom;
        this.zoom = (float) Math.max(MIN_ZOOM, Math.min(MAX_ZOOM,
                this.zoom * (float) Math.pow(1.1, delta)));
        // Keep the point under the cursor where it is, so zooming does not slide the tree away.
        double centreX = this.width / 2.0 + this.panX;
        double centreY = this.height / 2.0 + this.panY;
        this.panX += (mouseX - centreX) * (1.0 - this.zoom / previous);
        this.panY += (mouseY - centreY) * (1.0 - this.zoom / previous);
        return true;
    }

    /**
     * Asks the server to buy the node. The screen only sends the request when the node looks
     * buyable; the server checks it all again, because the points and the set are its to hold.
     */
    private void tryUnlock(Skill skill) {
        if (this.unlocked.contains(skill.id())) {
            return;
        }
        // The server owns progression config and rechecks every requirement before spending points.
        // A client-side precheck could refuse a purchase merely because its local COMMON config differs
        // from the dedicated server, so only the synced point balance is checked here.
        if (this.skillPoints < this.costOf(skill)) {
            return;
        }
        PacketHandler.sendToServer(new ServerUnlockSkillPacket(skill.path()));
    }

    // ---------------------------------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics guiGraphics) {
        FlatTheme.overlay(guiGraphics);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics);
        this.hovered = nodeAt(mouseX, mouseY);
        this.drawChromeBackdrops(guiGraphics);

        int viewTop = Math.max(0, Math.min(this.height, this.boardTop));
        int viewBottom = Math.max(viewTop, Math.min(this.height, this.boardBottom));
        if (viewBottom > viewTop) {
            guiGraphics.enableScissor(0, viewTop, this.width, viewBottom);
            guiGraphics.pose().pushPose();
            guiGraphics.pose().translate(this.width / 2.0 + this.panX, this.height / 2.0 + this.panY, 0);
            guiGraphics.pose().scale(this.zoom, this.zoom, 1.0f);

            // Links first, so the nodes sit on top of them. They go into one shared buffer and are
            // drawn in a single call, which is what keeps a tree this size from stuttering.
            this.drawLinks(guiGraphics);
            for (int index : BRANCH_NODES[this.activeBranch]) {
                this.drawNode(guiGraphics, index);
            }

            guiGraphics.pose().popPose();
            guiGraphics.disableScissor();
        }

        GuiUtils.centeredText(guiGraphics, this.font, this.title, this.width / 2, 10, 0xFFFFFF);
        this.drawTabs(guiGraphics, mouseX, mouseY);
        this.drawWallet(guiGraphics);
        if (BRANCH_NODES[this.activeBranch].length == 0) {
            GuiUtils.centeredText(guiGraphics, this.font,
                    Component.translatable("naruto.gui.skill.section.empty"),
                    this.width / 2, (this.boardTop + this.boardBottom) / 2, 0x9A9A9A);
        }
        for (int i = 0; i < this.hintLines.size(); i++) {
            guiGraphics.drawCenteredString(this.font, this.hintLines.get(i),
                    this.width / 2, this.hintTop + i * 10, 0xAAAAAA);
        }

        super.render(guiGraphics, mouseX, mouseY, partialTick);

        if (this.hovered != null) {
            guiGraphics.renderComponentTooltip(this.font, tooltipFor(this.hovered), mouseX, mouseY);
        }
    }

    /** Dark strips behind the header and bottom controls so the HUD behind cannot make them unreadable. */
    private void drawChromeBackdrops(GuiGraphics guiGraphics) {
        int headerBottom = Math.max(0, Math.min(this.height, this.boardTop - 2));
        if (headerBottom > 0) {
            guiGraphics.fill(0, 0, this.width, headerBottom, 0xA0000000);
            guiGraphics.fill(0, headerBottom - 1, this.width, headerBottom, 0xFF3A3A3A);
        }
        int footerTop = Math.max(0, Math.min(this.height, this.hintTop - 2));
        if (footerTop < this.height) {
            guiGraphics.fill(0, footerTop, this.width, this.height, 0xA0000000);
            guiGraphics.fill(0, footerTop, this.width, footerTop + 1, 0xFF3A3A3A);
        }
    }

    /** The two currencies top left, and the exchange label above the buy buttons bottom left. */
    private void drawWallet(GuiGraphics guiGraphics) {
        guiGraphics.drawString(this.font,
                Component.translatable("naruto.gui.skill.points", grouped(this.skillPoints)),
                10, 8, 0xFFD37F, true);
        guiGraphics.drawString(this.font,
                Component.translatable("naruto.gui.skill.xp", grouped(this.xp)),
                10, 19, 0xFFE8E8E8, true);
        for (int i = 0; i < this.exchangeLines.size(); i++) {
            guiGraphics.drawString(this.font, this.exchangeLines.get(i),
                    this.exchangeLeft, this.exchangeTop + i * 10, 0xFFD37F, true);
        }
    }

    /** Both tab rows: the sections on top, the branches of the open section right below. */
    private void drawTabs(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        TabStrip sections = this.sectionTabs;
        int hoveredSection = sectionAt(mouseX, mouseY);
        for (int i = 0; i < SECTIONS.length; i++) {
            SkillSection section = SECTIONS[i];
            int x = sections.x()[i];
            int y = sections.y()[i];
            int width = sections.cellWidth() - 2;
            boolean active = i == this.activeSection;
            boolean over = i == hoveredSection;
            drawTab(guiGraphics, x, y, width,
                    active ? section.colour() : (over ? 0xFFAAAAAA : 0xFF4A4A4A),
                    active ? 0xFF2C2C2C : (over ? 0xFF232323 : 0xFF161616));
            GuiUtils.centeredText(guiGraphics, this.font,
                    Component.translatable(section.translationKey()),
                    x + width / 2, y + 4,
                    active ? section.colour() : (over ? 0xFFFFFFFF : 0xFFB0B0B0));
        }

        TabStrip branches = this.branchTabs;
        int hoveredBranch = branchAt(mouseX, mouseY);
        for (int i = 0; i < branches.count(); i++) {
            SkillBranch branch = SECTION_BRANCHES[this.activeSection][i];
            int x = branches.x()[i];
            int y = branches.y()[i];
            int width = branches.cellWidth() - 2;
            boolean active = indexOf(branch) == this.activeBranch;
            boolean over = indexOf(branch) == hoveredBranch;
            drawTab(guiGraphics, x, y, width,
                    active ? branch.colour() : (over ? 0xFF8A8A8A : 0xFF3A3A3A),
                    active ? 0xFF242424 : (over ? 0xFF1D1D1D : 0xFF121212));
            GuiUtils.centeredText(guiGraphics, this.font,
                    Component.translatable(branch.translationKey()),
                    x + width / 2, y + 4,
                    active ? branch.colour() : (over ? 0xFFE8E8E8 : 0xFF909090));
        }
    }

    private static void drawTab(GuiGraphics guiGraphics, int x, int y, int width, int border, int fill) {
        guiGraphics.fill(x, y, x + width, y + TAB_HEIGHT, border);
        guiGraphics.fill(x + 1, y + 1, x + width - 1, y + TAB_HEIGHT - 1, fill);
    }

    /**
     * Every link, added to one buffer. The link is stepped by a block whose size grows as the view
     * zooms out, so a long link costs fewer quads when the whole tree is on screen and keeps its
     * detail when the caster leans in.
     *
     * <p>While a node is hovered, the whole route that leads to it - the node itself and every
     * prerequisite up to the root - is lit in {@link #HIGHLIGHT_COLOUR} and drawn a step thicker on
     * a second pass, so it sits on top of the rest and the caster can read at a glance what a node
     * is still waiting on.</p>
     */
    private void drawLinks(GuiGraphics guiGraphics) {
        Matrix4f matrix = guiGraphics.pose().last().pose();
        VertexConsumer consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui());
        int cell = Math.max(1, (int) Math.ceil(1.0f / this.zoom));
        double margin = HALF + cell;

        double left = viewLeft() - margin;
        double right = viewRight() + margin;
        double top = viewTop() - margin;
        double bottom = viewBottom() + margin;

        this.markHighlighted();

        // Two passes: pass 0 draws the dim links, pass 1 the lit route on top of them.
        for (int pass = 0; pass < 2; pass++) {
            for (int i : BRANCH_NODES[this.activeBranch]) {
                int x2 = nodeX(NODES[i]);
                int y2 = nodeY(NODES[i]);
                for (int j : PREREQUISITES[i]) {
                    if (j < 0) {
                        continue;
                    }
                    boolean onRoute = this.highlighted[i];
                    if ((pass == 1) != onRoute) {
                        continue;
                    }
                    int x1 = nodeX(NODES[j]);
                    int y1 = nodeY(NODES[j]);
                    // Cheap reject: a link entirely off one edge is never partly on screen.
                    if ((x1 < left && x2 < left) || (x1 > right && x2 > right)
                            || (y1 < top && y2 < top) || (y1 > bottom && y2 > bottom)) {
                        continue;
                    }
                    int colour;
                    int width = cell;
                    if (onRoute) {
                        colour = HIGHLIGHT_COLOUR;
                        width = cell + 1;
                    } else {
                        boolean threaded = this.unlocked.contains(NODES[j].id())
                                && this.unlocked.contains(NODES[i].id());
                        colour = threaded ? NODES[i].branch().colour() : 0xFF3A3A3A;
                    }
                    addLine(consumer, matrix, x1, y1, x2, y2, width, colour);
                }
            }
        }
        // One flush for the whole set: this is the difference between one draw call and thousands.
        guiGraphics.flush();
    }

    /**
     * Marks the hovered node and, following its prerequisites up, everything it waits on. A link is
     * lit when the node it feeds is marked, so the whole route from the root to the cursor glows.
     */
    private void markHighlighted() {
        Arrays.fill(this.highlighted, false);
        if (this.hovered == null) {
            return;
        }
        int start = INDEX.getOrDefault(this.hovered, -1);
        if (start >= 0) {
            this.markHighlighted(start);
        }
    }

    private void markHighlighted(int index) {
        if (this.highlighted[index]) {
            return;
        }
        this.highlighted[index] = true;
        for (int prerequisite : PREREQUISITES[index]) {
            if (prerequisite >= 0) {
                this.markHighlighted(prerequisite);
            }
        }
    }

    private void drawNode(GuiGraphics guiGraphics, int index) {
        Skill skill = NODES[index];
        int cx = nodeX(skill);
        int cy = nodeY(skill);
        if (cx < viewLeft() - HALF || cx > viewRight() + HALF
                || cy < viewTop() - HALF || cy > viewBottom() + HALF) {
            return;
        }

        boolean learned = this.unlocked.contains(skill.id());
        boolean ready = AbilityUnlocks.purchaseBlockReason(skill, this.ninjaData) == null;
        boolean affordable = this.skillPoints >= this.costOf(skill);

        int border;
        int fill;
        if (learned) {
            border = skill.branch().colour();
            fill = 0xFF20391F;
        } else if (ready) {
            border = affordable ? 0xFFEDEDED : 0xFF707070;
            fill = affordable ? 0xFF2A2A2A : 0xFF1E1E1E;
        } else {
            border = 0xFF444444;
            fill = 0xFF141414;
        }

        guiGraphics.fill(cx - HALF - 1, cy - HALF - 1, cx + HALF + 1, cy + HALF + 1, border);
        guiGraphics.fill(cx - HALF, cy - HALF, cx + HALF, cy + HALF, fill);

        int costColour = learned ? 0xFF9FE89F : (ready && affordable ? 0xFFFFE082 : 0xFFB0B0B0);
        GuiUtils.centeredText(guiGraphics, this.font,
                Component.literal(formatCost(this.costOf(NODES[index]))), cx, cy - 4, costColour);
        GuiUtils.centeredText(guiGraphics, this.font, NODE_NAME[index],
                cx, cy + HALF + 4, learned ? 0xFFB8FFB8 : 0xFFD8D8D8);
    }

    /**
     * The node's price after any scroll discount. The client mirrors the server's rule (see
     * {@code SkillData#cost(Skill)}) so the price shown is the price actually charged.
     */
    private int costOf(Skill skill) {
        float discount = skill.unlock() == null ? 0f
                : this.scrollDiscounts.getOrDefault(skill.unlock(), 0f);
        return Math.max(1, Math.round(skill.cost() * (1f - discount)));
    }

    /**
     * The reason this node is held back by a technique the caster has not learned, or {@code null}
     * when every such gate is met. The keys are the ones the server checks, so both sides agree; the
     * first missing one is the one named, which is always the outermost reason.
     */
    private Component baseGate(Skill skill) {
        if (!skill.isUnlock()) {
            return null;
        }
        if (AbilityUnlocks.purchaseBlockReason(skill, this.ninjaData)
                != AbilityUnlocks.PurchaseBlockReason.BASE_REQUIREMENT_MISSING) {
            return null;
        }
        ResourceLocation baseId = AbilityUnlocks.firstMissingBase(this.ninjaData,
                new ResourceLocation("narutoaddon", skill.unlock().substring("ability:".length())));
        if (baseId == null) {
            return null;
        }
        Skill baseSkill = SkillTree.byUnlock("ability:" + baseId.getPath());
        Component baseName = baseSkill != null
                ? Component.translatable(baseSkill.nameKey())
                : JutsuScrollItem.abilityName(baseId);
        return Component.translatable("naruto.skill.fail.base_required", baseName);
    }

    private Component eyeGate(Skill skill) {
        // The Mangekyo node is a plain node rather than an ability unlock, so it needs its own pass
        // through the gate; everything else that is not an unlock has no eye-gate text of its own.
        if (!skill.isUnlock() && !"sharingan_mangekyo".equals(skill.path())) {
            return null;
        }
        AbilityUnlocks.PurchaseBlockReason reason =
                AbilityUnlocks.purchaseBlockReason(skill, this.ninjaData);
        if (reason == null) {
            return null;
        }
        return switch (reason) {
            case BRANCH_TIER_TOO_LOW -> {
                int currentNodes = (this.ninjaData == null || this.ninjaData.getSkillData() == null)
                        ? 0 : ProgressionRules.branchNodeCount(skill.branch(), this.unlocked);
                int requiredNodes = SkillBranchTiers.requiredNodeCount(skill);
                yield Component.translatable("naruto.gui.skill.branch_tier",
                        Component.translatable(skill.branch().translationKey()),
                        currentNodes, requiredNodes);
            }
            case KAMUI_REQUIRES_SHARINGAN -> Component.translatable("naruto.skill.fail.sharingan");
            case SIX_PATHS_REQUIRES_EYE -> Component.translatable("skill.unlock.reason.six_paths_eye_required");
            case RINNEGAN_REQUIRES_SHARINGAN -> Component.translatable("skill.unlock.reason.sharingan_required");
            case RINNEGAN_REQUIRES_MANGEKYO -> Component.translatable("skill.unlock.reason.mangekyo_required");
            case MANGEKYO_REQUIRES_LOSS -> Component.translatable("naruto.gui.skill.mangekyo_loss");
            case BOSS_MILESTONE_REQUIRED -> {
                String milestone = AbilityUnlocks.firstMissingBossMilestone(skill, this.ninjaData);
                yield Component.translatable("naruto.gui.skill.boss_milestone",
                        milestone == null ? Component.empty()
                                : Component.translatable("naruto.boss.milestone." + milestone));
            }
            default -> null;
        };
    }

    private List<Component> tooltipFor(Skill skill) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(skill.nameKey()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable(skill.branch().translationKey()).withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable(skill.descriptionKey()).withStyle(ChatFormatting.GRAY));
        if (this.unlocked.contains(skill.id())) {
            lines.add(Component.translatable("naruto.gui.skill.unlocked").withStyle(ChatFormatting.GREEN));
            // A node can be learned and still be unusable: cross-technique bases are checked when
            // the technique is cast, and the tree may have gained one after the node was bought.
            // Without this the tooltip said "learned" while the cast said "unlock it".
            Component learnedBaseGate = this.baseGate(skill);
            if (learnedBaseGate != null) {
                lines.add(learnedBaseGate.copy().withStyle(ChatFormatting.RED));
            }
            Component learnedEyeGate = this.eyeGate(skill);
            if (learnedEyeGate != null) {
                lines.add(learnedEyeGate.copy().withStyle(ChatFormatting.RED));
            }
        } else {
            if (!SkillTree.prerequisitesMet(skill, this.unlocked)) {
                lines.add(Component.translatable("naruto.gui.skill.locked", prerequisiteNames(skill))
                        .withStyle(ChatFormatting.RED));
            }
            Component baseGate = this.baseGate(skill);
            if (baseGate != null) {
                lines.add(baseGate.copy().withStyle(ChatFormatting.RED));
            }
            if (skill.requiresScroll() && !AbilityUnlocks.hasScroll(this.ninjaData, skill.scrollKnowledge())) {
                lines.add(Component.translatable("naruto.gui.skill.scroll").withStyle(ChatFormatting.RED));
            }
            Component gate = this.eyeGate(skill);
            if (gate != null) {
                lines.add(gate.copy().withStyle(ChatFormatting.RED));
            }
            if (this.skillPoints < this.costOf(skill)) {
                lines.add(Component.translatable("naruto.gui.skill.poor", grouped(this.costOf(skill) - this.skillPoints))
                        .withStyle(ChatFormatting.RED));
            }
            lines.add(Component.translatable("naruto.gui.skill.cost", grouped(this.costOf(skill)))
                    .withStyle(ChatFormatting.YELLOW));
        }
        return lines;
    }

    private static Component prerequisiteNames(Skill skill) {
        MutableComponent names = Component.empty();
        List<Skill> prerequisites = SkillTree.prerequisites(skill);
        for (int i = 0; i < prerequisites.size(); i++) {
            if (i > 0) {
                names.append(Component.literal(", "));
            }
            names.append(Component.translatable(prerequisites.get(i).nameKey()));
        }
        return names;
    }

    /** A plain grouped number, e.g. {@code 12,345}. */
    private static String grouped(int points) {
        return String.format(Locale.ROOT, "%,d", points);
    }

    /** A node has little room, so thousands are shortened, e.g. {@code 1.2k}. */
    private static String formatCost(int cost) {
        if (cost < 1000) {
            return Integer.toString(cost);
        }
        float thousands = cost / 1000f;
        if (thousands == Math.floor(thousands)) {
            return (int) thousands + "k";
        }
        return String.format(Locale.ROOT, "%.1fk", thousands);
    }

    /**
     * Steps one link and adds its quads to the shared buffer. The whole line is a run of {@code cell}
     * sized blocks, so the number of quads falls as the view zooms out while the line still reads as
     * continuous.
     */
    private static void addLine(VertexConsumer consumer, Matrix4f matrix,
                                int x1, int y1, int x2, int y2, int cell, int colour) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        int cells = Math.max(1, (int) Math.ceil((double) steps / cell));
        for (int i = 0; i <= cells; i++) {
            double t = (double) i / cells;
            int x = (int) Math.round(x1 + (x2 - x1) * t);
            int y = (int) Math.round(y1 + (y2 - y1) * t);
            addQuad(consumer, matrix, x - cell / 2, y - cell / 2, cell, colour);
        }
    }

    private static void addQuad(VertexConsumer consumer, Matrix4f matrix,
                                int x, int y, int size, int colour) {
        float a = ((colour >>> 24) & 0xFF) / 255.0f;
        float r = ((colour >> 16) & 0xFF) / 255.0f;
        float g = ((colour >> 8) & 0xFF) / 255.0f;
        float b = (colour & 0xFF) / 255.0f;
        consumer.vertex(matrix, x, y, 0.0f).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x, y + size, 0.0f).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x + size, y + size, 0.0f).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x + size, y, 0.0f).color(r, g, b, a).endVertex();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The tree is a submenu of the jutsu menu, so closing it goes back there rather than to the game. */
    @Override
    public void onClose() {
        this.minecraft.setScreen(new JutsuScreen());
    }
}
