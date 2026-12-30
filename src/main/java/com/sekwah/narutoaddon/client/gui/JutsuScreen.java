package com.sekwah.narutoaddon.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ComboGroup;
import com.sekwah.narutoaddon.client.keybinds.NarutoKeyHandler;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.TechniqueDependencies;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraSensingAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraShieldAbility;
import com.sekwah.narutoaddon.abilities.jutsus.HengeJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.JutsuScrollItem;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerAbilityActivatePacket;
import com.sekwah.narutoaddon.network.c2s.ServerAbilityChannelPacket;
import com.sekwah.narutoaddon.network.c2s.ServerToggleAbilityDisabledPacket;
import com.sekwah.narutoaddon.network.c2s.ServerToggleNinjaPacket;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.GuiUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The jutsu menu, opened with the jutsu key: the whole technique list on one page instead of telling
 * the player to go and run a command.
 *
 * <p>Techniques are listed by name with the keys that cast them, read from the same combo map the
 * casting itself uses, so the list can never drift away from what the keys actually do. They are
 * grouped by what they are for - clones together, elements together, and each eye's techniques under
 * that eye rather than all dojutsu in one lump - and within a group sorted by combo, which is far
 * easier to search through than one long run ordered by key presses. The groups are drawn as headers,
 * and a group that spills onto the next page keeps its header.</p>
 *
 * <p>The menu is a reference, so it remembers where the reader was: the page and the unlocked-only
 * filter are kept for the rest of the session, and closing the menu or stepping into the skill tree
 * and back opens it exactly where it was left. The filter hides techniques that are still locked,
 * which is the difference between "what can I cast" and "what is there to learn".</p>
 *
 * <p>The list is only worth showing to an actual ninja, so until the player has taken the title up
 * the menu is just the two lines explaining that and the button to do it; the techniques appear the
 * moment they do.</p>
 */
public class JutsuScreen extends Screen {

    /** How many lines fit on one page before the arrows have to be used. */
    private static final int ROWS_PER_PAGE = 10;
    private static final int ROW_HEIGHT = 11;

    /**
     * Width a hover description is wrapped to. Narrow enough to stay a tooltip rather than a wall
     * of text, wide enough that a normal sentence still fits on one line.
     */
    private static final int TOOLTIP_WIDTH = 190;

    /** Smallest width the panel will take, and how far the list runs from the middle of it. */
    private static final int MIN_PANEL_HALF_WIDTH = 132;

    /** The bottom row of buttons for a ninja: skill tree, done, and the unlocked-only filter. */
    private static final int BUTTON_WIDTH = 96;
    private static final int BUTTON_GAP = 4;
    private static final int NINJA_BUTTON_ROW_WIDTH = BUTTON_WIDTH * 3 + BUTTON_GAP * 2;

    /** The little mastery bar drawn on every technique row, next to its percentage. */
    private static final int BAR_WIDTH = 26;
    private static final int BAR_HEIGHT = 5;

    /** Fixed width of the percentage slot on the left of a row, so the numbers line up. */
    private static final String PERCENT_SLOT = "100%";

    /** Marker set before a technique that is running in the background right now, and its colour. */
    private static final String ACTIVE_MARKER = "[+]";
    private static final int ACTIVE_COLOUR = 0xFF55FF55;

    /**
     * A technique that is up without draining chakra every tick - a shield that is holding, a
     * disguise that is worn. Same marker, amber instead of green, so "paying for this right now"
     * and "this is still in effect" do not look alike.
     */
    private static final String ARMED_MARKER = "[*]";
    private static final int ARMED_COLOUR = 0xFFFFC94A;

    /** Suffix printed after a technique that is still locked behind the skill tree. */
    private static final Component LOCK_SUFFIX = Component.translatable("naruto.gui.jutsu.locked_suffix");

    /** Suffix printed after a technique the caster has switched off in the menu. */
    private static final Component DISABLED_SUFFIX = Component.translatable("naruto.gui.jutsu.disabled_suffix");

    /** Dimmed colour a locked technique's name and keys are drawn in. */
    private static final int LOCKED_COLOUR = 0xFF808080;

    /** Even dimmer: a technique that is learned but switched off, so it reads as "put aside". */
    private static final int DISABLED_COLOUR = 0xFF6A6A6A;

    /** The list starts this far below the panel top, matching {@link #renderTechniqueList}. */
    private static final int LIST_TOP_OFFSET = 42;

    /** How far in from the panel edge the list runs, on both sides. */
    private static final int LIST_PADDING = 10;

    /**
     * The groups the list is broken into, in the order they are shown. A technique that has its own
     * entry in {@link #CATEGORIES} goes there; everything else follows the branch of its skill-tree
     * node through {@link #BRANCHES}, so filing a technique in the tree also files it in this menu.
     * Only a technique with neither - a stray id nobody placed anywhere - falls into {@link #OTHER},
     * which keeps it visible instead of dropping it from the menu.
     */
    private enum Category {
        BASICS("naruto.gui.jutsu.category.basics"),
        BODY("naruto.gui.jutsu.category.body"),
        DEFENCE("naruto.gui.jutsu.category.defence"),
        ELEMENTAL("naruto.gui.jutsu.category.elemental"),
        TAIJUTSU("naruto.gui.jutsu.category.taijutsu"),
        CLONES("naruto.gui.jutsu.category.clones"),
        SPACE("naruto.gui.jutsu.category.space"),
        GATES("naruto.gui.jutsu.category.gates"),
        ILLUSION("naruto.gui.jutsu.category.illusion"),
        SHARINGAN("naruto.gui.jutsu.category.sharingan"),
        BYAKUGAN("naruto.gui.jutsu.category.byakugan"),
        DHARMA("naruto.gui.jutsu.category.dharma"),
        TENSEIGAN("naruto.gui.jutsu.category.tenseigan"),
        SENRIGAN("naruto.gui.jutsu.category.senrigan"),
        RINNEGAN("naruto.gui.jutsu.category.rinnegan"),
        SIX_PATHS("naruto.gui.jutsu.category.six_paths"),
        SAGE("naruto.gui.jutsu.category.sage"),
        CURSE_SEAL("naruto.gui.jutsu.category.curse_seal"),
        TAILED("naruto.gui.jutsu.category.tailed"),
        OTHER("naruto.gui.jutsu.category.other"),
        PASSIVE("naruto.gui.jutsu.category.passive");

        private final String translationKey;

        Category(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    /** Which group each technique belongs to, keyed by the ability id's path. */
    private static final Map<String, Category> CATEGORIES = Map.ofEntries(
            Map.entry("chakra_charge", Category.BASICS),
            Map.entry("water_walk", Category.BASICS),
            Map.entry("chakra_fist", Category.BASICS),
            Map.entry("field_repair", Category.BASICS),
            Map.entry("leap", Category.PASSIVE),
            Map.entry("double_jump", Category.PASSIVE),
            Map.entry("blade_parry", Category.PASSIVE),
            Map.entry("hiramekarei", Category.PASSIVE),
            Map.entry("shibuki", Category.PASSIVE),
            Map.entry("blade_rain", Category.TAIJUTSU),

            Map.entry("shadow_clone", Category.CLONES),
            Map.entry("multi_shadow_clone", Category.CLONES),
            Map.entry("clone_recall", Category.CLONES),
            Map.entry("shuriken_shadow", Category.CLONES),

            Map.entry("chakra_shield", Category.DEFENCE),

            Map.entry("chakra_regeneration", Category.DEFENCE),

            Map.entry("fireball", Category.ELEMENTAL),
            Map.entry("fire_breath", Category.ELEMENTAL),
            Map.entry("campfire", Category.ELEMENTAL),
            Map.entry("water_bullet", Category.ELEMENTAL),
            Map.entry("water_breath", Category.ELEMENTAL),
            Map.entry("wind_breath", Category.ELEMENTAL),
            Map.entry("wood_breath", Category.ELEMENTAL),
            Map.entry("earth_breath", Category.ELEMENTAL),
            Map.entry("rasengan", Category.ELEMENTAL),
            Map.entry("rasenshuriken", Category.ELEMENTAL),
            Map.entry("kirin", Category.ELEMENTAL),
            Map.entry("ore_excavation", Category.ELEMENTAL),
            Map.entry("wide_dig", Category.ELEMENTAL),
            Map.entry("earth_wall", Category.ELEMENTAL),

            Map.entry("substitution", Category.SPACE),
            Map.entry("chakra_marker", Category.SPACE),
            // The two Kamui arts belong to the eye, not to the space branch: they are Mangekyo
            // techniques and read as Sharingan rows.
            Map.entry("kamui", Category.SHARINGAN),
            Map.entry("kamui_travel", Category.SHARINGAN),
            Map.entry("kamui_phasing", Category.SHARINGAN),
            Map.entry("chakra_thread", Category.SPACE),
            Map.entry("chakra_workbench", Category.SPACE),

            Map.entry("senjutsu_charging", Category.SAGE),
            Map.entry("sage_mode", Category.SAGE),
            // The sage branch's summons live in the sage section rather than falling through to
            // "body": Katsuyu's healing network and the iron guardian are both called with nature
            // chakra and play no part in a physical build. The Chakra Seal Bomb learns on the
            // taijutsu board and keeps its own entry above there. Everything else in the sage
            // branch either has its own entry above (curse seals, cloaks) or is a plain stat node.
            Map.entry("katsuyu_network", Category.SAGE),
            Map.entry("iron_guardian", Category.SAGE),
            Map.entry("great_regeneration", Category.SAGE),
            Map.entry("impure_resurrection", Category.SAGE),
            Map.entry("chakra_seal_bomb", Category.TAIJUTSU),
            Map.entry("chakra_sensing", Category.BODY),
            Map.entry("ore_sense", Category.BODY),
            Map.entry("eight_gates", Category.GATES),
            Map.entry("storage_chest", Category.BODY),
            Map.entry("chakra_adhesion", Category.BODY),
            Map.entry("body_adaptation", Category.BODY),
            Map.entry("bone_tools", Category.BODY),
            Map.entry("curse_seal_one", Category.CURSE_SEAL),
            Map.entry("curse_seal_two", Category.CURSE_SEAL),
            Map.entry("chakra_feeding", Category.BODY),
            // No combo of its own: the meditation pair is raised by tapping Chakra Charge, so it
            // reads as a passive row that explains what the clones do.
            Map.entry("chakra_meditation", Category.PASSIVE),

            Map.entry("chakra_cloak", Category.TAILED),
            Map.entry("tailed_cloak", Category.TAILED),
            Map.entry("seal_vessel", Category.TAILED),
            Map.entry("seal_break", Category.TAILED),
            Map.entry("divided_cloak", Category.TAILED),
            Map.entry("perfect_cloak", Category.TAILED),
            Map.entry("tailed_ball", Category.TAILED),

            Map.entry("genjutsu", Category.ILLUSION),
            Map.entry("henge", Category.ILLUSION),
            Map.entry("smoke_screen", Category.ILLUSION),
            Map.entry("silence", Category.ILLUSION),

            Map.entry("rinnegan", Category.RINNEGAN),
            Map.entry("mass_genjutsu", Category.RINNEGAN),
            Map.entry("universal_force", Category.RINNEGAN),
            Map.entry("chibaku_tensei", Category.RINNEGAN),
            Map.entry("momoshiki_absorption", Category.RINNEGAN),
            Map.entry("limbo", Category.RINNEGAN),

            Map.entry("sharingan", Category.SHARINGAN),
            Map.entry("amaterasu", Category.SHARINGAN),
            Map.entry("kagutsuchi", Category.SHARINGAN),
            // No combo of its own: forged by a short tap of the Rasenshuriken combo, so it reads as
            // a passive row that explains the road instead of a key row.
            Map.entry("izanami", Category.SHARINGAN),
            Map.entry("susanoo_kagutsuchi", Category.SHARINGAN),

            Map.entry("byakugan", Category.BYAKUGAN),
            Map.entry("rotation", Category.BYAKUGAN),

            Map.entry("senrigan", Category.SENRIGAN),
            Map.entry("senrigan_sight", Category.SENRIGAN),
            Map.entry("senrigan_flight", Category.SENRIGAN),
            Map.entry("senrigan_pulse", Category.SENRIGAN),
            Map.entry("senrigan_freecam", Category.SENRIGAN),
            Map.entry("senrigan_deathmark", Category.SENRIGAN),
            Map.entry("senrigan_deathstep", Category.SENRIGAN),
            Map.entry("senrigan_world", Category.SENRIGAN)
    );

    /**
     * Where a technique goes when it has no entry of its own in {@link #CATEGORIES}: the branch of
     * the node that teaches it. That is the same board the caster learns it on, so the menu and the
     * tree never disagree - a technique filed under Taijutsu in the tree is listed under Taijutsu
     * here. Branches that already share a group (the five natures, the three physical pools) map to
     * one category, and a technique that needs a different home despite its branch keeps an entry in
     * {@link #CATEGORIES} to override this.
     */
    private static final Map<SkillBranch, Category> BRANCHES = Map.ofEntries(
            Map.entry(SkillBranch.CORE, Category.BASICS),
            Map.entry(SkillBranch.ATHLETICS, Category.BASICS),
            Map.entry(SkillBranch.TAIJUTSU, Category.TAIJUTSU),
            Map.entry(SkillBranch.KENJUTSU, Category.TAIJUTSU),
            Map.entry(SkillBranch.GATES, Category.GATES),
            Map.entry(SkillBranch.MEDICINE, Category.DEFENCE),

            Map.entry(SkillBranch.FIRE, Category.ELEMENTAL),
            Map.entry(SkillBranch.WATER, Category.ELEMENTAL),
            Map.entry(SkillBranch.EARTH, Category.ELEMENTAL),
            Map.entry(SkillBranch.WIND, Category.ELEMENTAL),
            Map.entry(SkillBranch.WOOD, Category.ELEMENTAL),

            Map.entry(SkillBranch.CLONES, Category.CLONES),
            Map.entry(SkillBranch.SPACE, Category.SPACE),
            Map.entry(SkillBranch.MIND, Category.ILLUSION),
            Map.entry(SkillBranch.SAGE, Category.BODY),

            Map.entry(SkillBranch.SHARINGAN, Category.SHARINGAN),
            Map.entry(SkillBranch.BYAKUGAN, Category.BYAKUGAN),
            Map.entry(SkillBranch.DHARMA, Category.DHARMA),
            Map.entry(SkillBranch.TENSEIGAN, Category.TENSEIGAN),
            Map.entry(SkillBranch.SENRIGAN, Category.SENRIGAN),
            Map.entry(SkillBranch.RINNEGAN, Category.RINNEGAN),
            Map.entry(SkillBranch.SIX_PATHS, Category.SIX_PATHS)
    );

    /**
     * The Byakugan branch's quieter mechanic: reading the tenketsu closely enough to lift a block
     * out whole. It is not a technique and has no row of its own - the eye is what reads the body,
     * so the line belongs in the eye's own card, shown once the node is bought.
     */
    private static final String SURGICAL_EXTRACTION_NODE = "mechanic:surgical_extraction";

    /** Files a technique by its explicit entry first, then by the branch that teaches it. */
    private static Category categoryOf(ResourceLocation id) {
        Category explicit = CATEGORIES.get(id.getPath());
        if (explicit != null) {
            return explicit;
        }
        Skill node = SkillTree.byUnlock("ability:" + id.getPath());
        Category fromBranch = node == null ? null : BRANCHES.get(node.branch());
        return fromBranch == null ? Category.OTHER : fromBranch;
    }

    /**
     * Chains that read base-first no matter what their combos say: the cloak before the tail, the
     * gates opened before their arts, the mode before its orbs, the charging before the sage form,
     * the eye before its gaze. Numbers only order within one group - a 0 in one group and a 0 in
     * another never meet, because the group itself sorts first. Anything without an entry keeps the
     * combo order it always had.
     */
    private static final Map<String, Integer> ORDER_OVERRIDES = Map.ofEntries(
            Map.entry("chakra_cloak", 0),
            Map.entry("tailed_cloak", 1),
            Map.entry("seal_vessel", 2),
            Map.entry("seal_break", 3),
            Map.entry("divided_cloak", 4),
            Map.entry("perfect_cloak", 5),
            Map.entry("tailed_ball", 6),

            Map.entry("eight_gates", 0),
            Map.entry("gate_peacock", 1),
            Map.entry("gate_tiger", 2),
            Map.entry("gate_elephant", 3),

            // The eye of a branch reads before the techniques it pays for.
            Map.entry("byakugan", 0),
            Map.entry("dharma_eye", 0),
            Map.entry("tenseigan", 0),

            // The Rinnegan section is ordered by the tap arm of each group, its fixed anchor (see
            // orderOf). The arms that used to carry the only numbers were universal_force and
            // momoshiki_absorption - exactly the titles a row takes when its tap arm is still
            // locked, which pushed the two groups to the bottom instead of the head of the section.
            Map.entry("rinnegan", 0),
            Map.entry("asura_missiles", 1),
            Map.entry("universal_force", 1),
            Map.entry("chibaku_tensei", 2),
            Map.entry("outer_armor", 3),
            Map.entry("momoshiki_absorption", 3),
            Map.entry("limbo", 4),

            Map.entry("six_paths_mode", 0),
            Map.entry("gudodama_launch", 1),
            Map.entry("gudodama_guard", 2),
            Map.entry("gudodama_form", 3),
            Map.entry("yin_yang_heal", 4),

            Map.entry("senjutsu_charging", 0),
            Map.entry("sage_mode", 1),
            Map.entry("great_regeneration", 2),
            Map.entry("impure_resurrection", 3),
            Map.entry("katsuyu_network", 4),
            Map.entry("iron_guardian", 5),

            Map.entry("curse_seal_one", 0),
            Map.entry("curse_seal_two", 1)
    );

    /**
     * A technique's place in its group: the chain order above, or the combo order after it.
     *
     * <p>A combo-group row is titled by whichever arm the caster has learned (see
     * {@link #groupDisplay(ComboGroup.Group)}), so its order is read from the group's fixed anchor -
     * the tap arm - rather than from the title. Without that, the same Rinnegan row moved to the
     * bottom of its section the moment it was titled by {@code universal_force} or
     * {@code momoshiki_absorption} instead of {@code asura_missiles} or {@code outer_armor}.</p>
     */
    private static int orderOf(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.nameKey());
        ComboGroup.Group group = id == null ? null : ComboGroup.groupOf(id);
        ResourceLocation anchor = group == null ? id : group.click();
        return anchor == null ? Integer.MAX_VALUE
                : ORDER_OVERRIDES.getOrDefault(anchor.getPath(), Integer.MAX_VALUE);
    }

    private Button becomeANinja;
    private Button changeBack;
    private Button skillTree;
    private Button previousPage;
    private Button nextPage;
    private Button done;
    private Button onlyUnlockedButton;

    private List<Entry> entries;
    private List<List<Row>> pages;
    private int page;

    /**
     * The page the list was last on. Static so closing the menu and opening it again - or coming back
     * from the skill tree - lands where the reader left off instead of at the top every time.
     */
    private static int rememberedPage = 0;

    /**
     * Whether the list is showing only the techniques already learned. Static like the page, so the
     * menu opens in the same mode it was left in.
     */
    private static boolean onlyUnlocked = true;

    /** Whether the player has taken up the title, which is what the list is for. */
    private boolean ninjaModeEnabled;

    /**
     * The width of the widest combo on the list, used when sizing the panel so a row always has room
     * for its keys. The keys themselves are right aligned against the mastery bar.
     */
    private int keyColumnWidth;

    /**
     * The player's cast count per technique, straight off the synced ninja data, which is what the
     * mastery bars on each row are drawn from. Empty until the first tick.
     */
    private Map<ResourceLocation, Integer> masteryCasts = Map.of();

    /**
     * Techniques that are up in the background right now - the stances, sage mode and a held sense -
     * read from the same synced state the techniques themselves run on, so the menu can never claim
     * something is active that is not.
     */
    private Set<ResourceLocation> activeAbilities = Set.of();

    /** Techniques whose effect is still holding without a per-tick drain, shown with the amber marker. */
    private Set<ResourceLocation> armedAbilities = Set.of();

    /**
     * Techniques the caster has switched off. Read from the same synced data the server gates casts
     * on, so a grey row in the menu is exactly a technique the server would refuse.
     */
    private Set<ResourceLocation> disabledAbilities = Set.of();

    /**
     * Whether the caster asked to be able to click any technique in the list, not only the ones that
     * stay on, see {@code MenuClickCommand}. Read from the synced data, since the client is what
     * decides whether a row responds to a click at all.
     */
    private boolean clickAnyTechnique;

    /** Space kept free for {@link #ACTIVE_MARKER} on every row, so names all start in one column. */
    private int markerColumnWidth;

    /**
     * The synced ninja data, kept so a row can ask the same question the server asks before it runs a
     * technique: is this one unlocked yet. Null until the screen is ticked once.
     */
    private INinjaData ninjaData;

    /**
     * Which eye/mode toggles were running the last time the list was built. The list itself depends
     * on them (a closed eye hides its branch), so opening or closing an eye rebuilds it in place
     * instead of waiting for the menu to be reopened.
     */
    private Set<ResourceLocation> activeRequirements = Set.of();

    /**
     * The skill-tree unlocks the list was last built for. Learning a technique changes the locked
     * suffix on its row and may retitle a combo group with a newly learned arm, so the list follows
     * the synced set - the tree can be bought into while the menu stays open behind it.
     */
    private Set<ResourceLocation> unlockedSnapshot = Set.of();

    /** One technique: its translation key, the combo that casts it and where it is filed. */
    private record Entry(String nameKey, long combo, Category category,
                         com.sekwah.narutoaddon.abilities.ComboGroup.Modifier modifier) {
    }

    /** One line of a page: either a group header, or a technique under the header above it. */
    private record Row(Category category, Entry entry) {
        boolean isHeader() {
            return this.entry == null;
        }
    }

    private final Component noticeLine = Component.translatable("naruto.gui.jutsu.notice");
    private final Component toggleLine = Component.translatable("naruto.gui.jutsu.notice2");
    private final Component skillLine = Component.translatable("naruto.gui.jutsu.notice3");

    public JutsuScreen() {
        super(Component.translatable("naruto.gui.jutsu.title"));
    }

    @Override
    protected void init() {
        if (this.minecraft != null && this.minecraft.player != null) {
            // Read the synced data before the first build: which eye is open decides what the list
            // contains, and waiting for the first tick would flash an eye-less list.
            this.ninjaData = this.minecraft.player
                    .getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        }
        this.activeRequirements = activeRequirementsOf(this.ninjaData);
        this.unlockedSnapshot = unlockedOf(this.ninjaData);
        this.markerColumnWidth = Math.max(this.font.width(ACTIVE_MARKER),
                this.font.width(ARMED_MARKER)) + 4;
        this.entries = buildEntries();
        this.measureKeyColumn();
        this.rebuildPages();
        this.addButtons();
        this.page = rememberedPage;
        this.applyState();
    }

    /**
     * Sizes the key column from the current list. Called again whenever the list is rebuilt, because
     * opening an eye adds rows whose combo and modifier are wider than anything on an eye-less list.
     */
    private void measureKeyColumn() {
        this.keyColumnWidth = this.entries.stream()
                .mapToInt(entry -> {
                    int width = this.font.width(comboKeys(entry.combo()));
                    ComboGroup.Modifier modifier = entry.modifier();
                    if (modifier == ComboGroup.Modifier.SHIFT) {
                        width += this.font.width(" ")
                                + this.font.width(Component.translatable("naruto.gui.jutsu.modifier.shift"));
                    } else if (modifier == ComboGroup.Modifier.HOLD) {
                        width += this.font.width(" ")
                                + this.font.width(Component.translatable("naruto.gui.jutsu.modifier.hold"));
                    }
                    return width;
                })
                .max().orElse(0);
    }

    // ---------------------------------------------------------------------------------------------
    // Layout
    // ---------------------------------------------------------------------------------------------

    /** How far below {@link #panelTop()} the content runs, which is what the panel is sized to. */
    private int contentBottom() {
        return this.ninjaModeEnabled ? 214 : 110;
    }

    /**
     * Top of the content: centred on the screen, but never so low that the buttons would fall off a
     * small window.
     */
    private int panelTop() {
        int panelHeight = contentBottom() + 10;
        return Math.max(4, Math.min(this.height / 2 - panelHeight / 2, this.height - panelHeight - 4));
    }

    /**
     * Half the panel's width, wide enough for whatever is actually drawn on it. The text is wider
     * than the list, so a fixed width would leave the notices hanging over the panel's edges.
     */
    private int panelHalfWidth() {
        int widest = this.font.width(this.title);
        for (Component line : this.visibleLines()) {
            widest = Math.max(widest, this.font.width(line));
        }
        for (Category category : Category.values()) {
            widest = Math.max(widest, this.font.width(Component.translatable(category.translationKey)));
        }
        if (this.ninjaModeEnabled && this.entries != null) {
            for (Entry entry : this.entries) {
                int row = this.font.width(PERCENT_SLOT) + 10 + this.markerColumnWidth
                        + this.font.width(Component.translatable(entry.nameKey())) + 14
                        + BAR_WIDTH + 14 + this.keyColumnWidth + 8;
                if (!this.isUnlocked(entry)) {
                    row += this.font.width(LOCK_SUFFIX);
                } else if (this.isDisabled(entry)) {
                    row += this.font.width(DISABLED_SUFFIX);
                }
                widest = Math.max(widest, row);
            }
        } else {
            widest = Math.max(widest, this.font.width(Component.translatable("naruto.gui.jutsu.locked")));
        }
        // The row of buttons under the list is fixed width, so the panel has to be at least wide
        // enough to hold it with a margin on either side.
        widest = Math.max(widest, NINJA_BUTTON_ROW_WIDTH + 24);
        int half = Math.max(MIN_PANEL_HALF_WIDTH, widest / 2 + 16);
        // A long technique name must not push the panel past the window edge on a large GUI scale;
        // the row itself is clipped to whatever room is left instead.
        return Math.min(half, Math.max(MIN_PANEL_HALF_WIDTH, this.width / 2 - 4));
    }

    /**
     * The lines under the title. The first one talks about the list below, so it is only true for a
     * ninja; anybody else just gets told how to become one.
     */
    private List<Component> visibleLines() {
        if (this.ninjaModeEnabled) {
            return List.of(this.noticeLine, this.skillLine);
        }
        return List.of(this.toggleLine, Component.translatable("naruto.gui.jutsu.locked"));
    }

    private void addButtons() {
        int centreX = this.width / 2;
        int top = panelTop();

        previousPage = this.addRenderableWidget(Button.builder(Component.literal("<"), (button) -> {
            if (this.page > 0) {
                this.page--;
                this.applyState();
            }
        }).pos(centreX - 74, top + 158).size(20, 20).build());

        nextPage = this.addRenderableWidget(Button.builder(Component.literal(">"), (button) -> {
            if (this.page < this.pageCount() - 1) {
                this.page++;
                this.applyState();
            }
        }).pos(centreX + 54, top + 158).size(20, 20).build());

        becomeANinja = this.addRenderableWidget(Button.builder(Component.translatable("naruto.gui.jutsu.enable"), (button) -> {
            PacketHandler.sendToServer(new ServerToggleNinjaPacket(true));
        }).pos(centreX - 102, top + 184).size(98, 20).build());
        becomeANinja.active = false;

        changeBack = this.addRenderableWidget(Button.builder(Component.translatable("naruto.gui.jutsu.disable"), (button) -> {
            PacketHandler.sendToServer(new ServerToggleNinjaPacket(false));
        }).pos(centreX + 4, top + 184).size(98, 20).build());
        changeBack.active = false;

        // Once the title is taken the two buttons above are gone for good and this takes their place:
        // the menu becomes a way into the skill tree rather than a way to stop being a ninja.
        skillTree = this.addRenderableWidget(Button.builder(Component.translatable("naruto.gui.jutsu.skilltree"), (button) -> {
            this.minecraft.setScreen(new SkillTreeScreen());
        }).pos(centreX - 49, top + 184).size(BUTTON_WIDTH, 20).build());
        skillTree.visible = false;

        done = this.addRenderableWidget(Button.builder(Component.translatable("naruto.gui.jutsu.done"), (button) -> {
            this.minecraft.popGuiLayer();
        }).pos(centreX - 49, top + 210).size(BUTTON_WIDTH, 20).build());

        // The list can be narrowed to what this caster has actually learned. On by default: the
        // list opens showing only what this caster can already cast.
        onlyUnlockedButton = this.addRenderableWidget(Button.builder(onlyUnlockedLabel(), (button) -> {
            onlyUnlocked = !onlyUnlocked;
            this.rebuildPages();
            this.page = 0;
            this.applyState();
        }).pos(centreX + 54, top + 184).size(BUTTON_WIDTH, 20).build());
        onlyUnlockedButton.setTooltip(Tooltip.create(
                Component.translatable("naruto.gui.jutsu.only_unlocked.tip")));
        onlyUnlockedButton.visible = false;
    }

    /** The filter button's label turns green while the filter is on, so its state is visible at a glance. */
    private static Component onlyUnlockedLabel() {
        return Component.translatable("naruto.gui.jutsu.only_unlocked")
                .withStyle(onlyUnlocked ? ChatFormatting.GREEN : ChatFormatting.GRAY);
    }

    /**
     * Puts the buttons where the current state wants them. A ninja gets the paging arrows and the
     * buttons under the list; anybody else gets a short menu with no list to page through.
     */
    private void layoutButtons() {
        int centreX = this.width / 2;
        int top = panelTop();

        previousPage.visible = this.ninjaModeEnabled;
        nextPage.visible = this.ninjaModeEnabled;

        if (this.ninjaModeEnabled) {
            previousPage.setPosition(centreX - 74, top + 158);
            nextPage.setPosition(centreX + 54, top + 158);

            // One row under the list, left to right: Skill Tree, Done, Unlocked Only.
            int rowLeft = centreX - NINJA_BUTTON_ROW_WIDTH / 2;
            skillTree.setPosition(rowLeft, top + 184);
            done.setPosition(rowLeft + BUTTON_WIDTH + BUTTON_GAP, top + 184);
            onlyUnlockedButton.setPosition(rowLeft + 2 * (BUTTON_WIDTH + BUTTON_GAP), top + 184);
        } else {
            becomeANinja.setPosition(centreX - 102, top + 58);
            changeBack.setPosition(centreX + 4, top + 58);
            done.setPosition(centreX - BUTTON_WIDTH / 2, top + 84);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The list itself
    // ---------------------------------------------------------------------------------------------

    /**
     * The technique list, taken from the combo map so it shows exactly what the keys can cast.
     */
    private List<Entry> buildEntries() {
        List<Entry> result = new ArrayList<>();
        NarutoAbilities.COMBO_MAP.forEach((combo, id) -> {
            // The group carriers sit in the map only so the base key handler can find them; their
            // techniques are listed below, one row per modifier, so the carrier itself is skipped.
            if (id.equals(com.sekwah.narutoaddon.abilities.ComboGroup.CARRIER)) { return; }
            if (com.sekwah.narutoaddon.abilities.ComboGroup.isMember(id)) {
                return;
            }
            // A technique that runs on an eye or a mode is listed only while that stance is up:
            // a closed eye hides its branch instead of offering techniques the body cannot shape.
            if (!requirementActive(id)) {
                return;
            }
            result.add(new Entry(id.toString(), combo, categoryOf(id), null));
        });
        // Combo groups: one base combo casts three techniques depending on how the last key is
        // pressed. A group belongs to an eye or a mode, so only the running one is listed.
        Map<Long, List<ComboGroup.Group>> groupsByCombo = new LinkedHashMap<>();
        for (ComboGroup.Group group : ComboGroup.groups()) {
            groupsByCombo.computeIfAbsent(group.combo(), key -> new ArrayList<>()).add(group);
        }
        for (List<ComboGroup.Group> groups : groupsByCombo.values()) {
            // A combo may carry both a mode technique and a contextual donor. While the mode group is
            // up the donor row steps aside so the list does not offer two casts for the same keys.
            boolean modeClaimsCombo = false;
            for (ComboGroup.Group group : groups) {
                ResourceLocation required = ComboGroup.requiredFor(group.click());
                if (required != null && ComboGroup.isRunning(required, this.ninjaData)) {
                    modeClaimsCombo = true;
                    break;
                }
            }
            for (ComboGroup.Group group : groups) {
                // The donor (no requirement of its own) hides under the running mode; with the mode
                // closed it shows again as the only cast on that combo.
                if (modeClaimsCombo && ComboGroup.requiredFor(group.click()) == null) {
                    continue;
                }
                if (!requirementActive(group.click())) {
                    continue;
                }
                // One row per group: the shift and hold arms live in that row's tooltip instead of
                // being rows of their own, which read as duplicates of one technique. The row stays
                // visible if any arm is learned (see isUnlocked(Entry)) and is titled by the learned
                // arm, so the reader never sees a technique they cannot cast at the top of a tooltip.
                ResourceLocation display = this.groupDisplay(group);
                result.add(new Entry(display.toString(), group.combo(),
                        categoryOf(display), null));
            }
        }
        // Hidden passives: techniques that are never cast through a combo (double jump, leap and
        // the like) but are still learned in the skill tree. They are filed on the last page so the
        // reader can see what their passives actually do instead of hunting for them in the tree.
        Set<String> comboPaths = new HashSet<>();
        for (ResourceLocation id : NarutoAbilities.COMBO_MAP.values()) {
            comboPaths.add(id.getPath());
        }
        for (ComboGroup.Group group : ComboGroup.groups()) {
            comboPaths.add(group.click().getPath());
            if (group.shift() != null) {
                comboPaths.add(group.shift().getPath());
            }
            if (group.hold() != null) {
                comboPaths.add(group.hold().getPath());
            }
        }
        for (String path : CATEGORIES.keySet()) {
            if (comboPaths.contains(path)) {
                continue;
            }
            Ability passive = NarutoAbilities.byId(new ResourceLocation("narutoaddon", path));
            if (passive == null) {
                continue;
            }
            // A passive that still runs on an eye or a mode obeys the same rule as a combo row: a
            // closed eye hides its arts instead of offering them.
            ResourceLocation passiveId = NarutoAbilities.idOf(passive);
            if (!requirementActive(passiveId == null ? new ResourceLocation("narutoaddon", path) : passiveId)) {
                continue;
            }
            // The row is titled by the id the ability is actually registered under. Building it as
            // "narutomod:<path>" left passives with no such lang key showing the raw key (the Double
            // Jump row read "narutomod:double_jump" instead of its translated name).
            ResourceLocation id = NarutoAbilities.idOf(passive);
            if (id == null) {
                id = new ResourceLocation("narutoaddon", path);
            }
            // Every technique without a combo of its own is a passive row: it always files on the
            // passive page at the very end of the menu, whatever branch or category it belongs to.
            result.add(new Entry(id.toString(), 0L, Category.PASSIVE, null));
        }
        result.sort(Comparator.comparingInt((Entry entry) -> entry.category().ordinal())
                .thenComparingInt(JutsuScreen::orderOf)
                .thenComparingLong(Entry::combo)
                .thenComparingInt(entry -> entry.modifier() == null ? -1 : entry.modifier().ordinal()));
        return result;
    }

    /** @return whether a technique's eye or mode requirement is satisfied right now. */
    private boolean requirementActive(ResourceLocation abilityId) {
        // The Six Paths are opened on top of a late eye (the Rinnegan or the Tenseigan) and leave that
        // eye's own section standing behind them, so both blocks used to fill the list at once. The
        // mode is the body past the eye, and its rows are the ones the caster is actually reaching
        // for, so the holding eye's arts are held back until the mode closes. The mode's own row
        // stays, and so does the eye's: one is how the caster leaves the mode, the other is how the
        // eye itself is closed.
        if (sixPathsOpen() && hiddenUnderSixPaths(abilityId)) {
            return false;
        }
        return ComboGroup.isRunning(ComboGroup.requiredFor(abilityId), this.ninjaData);
    }

    /**
     * @return whether a technique belongs to the late eye the Six Paths mode supersedes.
     *     The mode is held by any late eye, so whichever eye opened it (the Rinnegan or the
     *     Tenseigan) is the section whose arts are held back. Neither the mode's own row nor the
     *     eye's row is included: they are the two ways out.
     */
    private static boolean hiddenUnderSixPaths(ResourceLocation abilityId) {
        String path = abilityId.getPath();
        if ("six_paths_mode".equals(path) || "rinnegan".equals(path) || "tenseigan".equals(path)) {
            return false;
        }
        Category category = categoryOf(abilityId);
        if (Category.RINNEGAN == category || Category.TENSEIGAN == category) {
            return true;
        }
        ResourceLocation required = ComboGroup.requiredFor(abilityId);
        if (required == null) {
            return false;
        }
        String requiredPath = required.getPath();
        return "rinnegan".equals(requiredPath) || "tenseigan".equals(requiredPath);
    }

    /** @return whether the Six Paths mode is running, read from the same toggle set the mode uses. */
    private boolean sixPathsOpen() {
        return ToggleState.isActive(this.ninjaData, SixPathsModeAbility.ID);
    }

    /**
     * Splits the techniques into pages, group header and all.
     *
     * <p>A page is filled with whole groups where it can be: a header and at least one technique stay
     * together, so a page never ends on a bare header, and a group that carries on over the break
     * gets its header printed again at the top of the next page - otherwise the reader would be
     * looking at a run of technique names with no idea what they belong to.</p>
     */
    private static List<List<Row>> buildPages(List<Entry> entries) {
        List<List<Row>> pages = new ArrayList<>();
        List<Row> current = new ArrayList<>();
        Category openCategory = null;
        for (Entry entry : entries) {
            boolean headerNeeded = entry.category() != openCategory;
            // Passives always start on their own page, so the last page is always theirs.
            if (entry.category() == Category.PASSIVE && openCategory != Category.PASSIVE && !current.isEmpty()) {
                pages.add(current);
                current = new ArrayList<>();
                headerNeeded = true;
            }
            // A page must not end on a header, so the entry is made to fit alongside it.
            int needed = headerNeeded ? 2 : 1;
            if (current.size() + needed > ROWS_PER_PAGE) {
                pages.add(current);
                current = new ArrayList<>();
                headerNeeded = true;
            }
            if (headerNeeded) {
                current.add(new Row(entry.category(), null));
                openCategory = entry.category();
            }
            current.add(new Row(entry.category(), entry));
        }
        if (!current.isEmpty()) {
            pages.add(current);
        }
        if (pages.isEmpty()) {
            pages.add(new ArrayList<>());
        }
        return pages;
    }

    private int pageCount() {
        return Math.max(1, this.pages.size());
    }

    /**
     * Rebuilds the paged list from the entries, applying the unlocked-only filter when it is on.
     * Called when the synced ninja data first arrives and whenever the filter is switched, not every
     * tick: the list only changes when the player learns something, which happens in the skill tree.
     */
    private void rebuildPages() {
        List<Entry> visible = this.entries;
        if (onlyUnlocked) {
            visible = new ArrayList<>();
            for (Entry entry : this.entries) {
                if (this.isUnlocked(entry)) {
                    visible.add(entry);
                }
            }
        }
        this.pages = buildPages(visible);
    }

    @Override
    public void tick() {
        var player = this.minecraft.player;
        var ninjaData = player == null ? null
                : player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        boolean dataChanged = this.ninjaData != ninjaData;
        this.ninjaModeEnabled = ninjaData != null && ninjaData.isNinjaModeEnabled();
        this.ninjaData = ninjaData;
        this.masteryCasts = ninjaData == null ? Map.of() : ninjaData.getMasteryData().getCasts();
        this.activeAbilities = activeAbilitiesOf(ninjaData);
        this.armedAbilities = armedAbilitiesOf(ninjaData);
        this.disabledAbilities = ninjaData == null ? Set.of()
                : Set.copyOf(ninjaData.getDisabledAbilityData().getAbilities());
        this.clickAnyTechnique = ninjaData != null && ninjaData.isMenuClickAll();
        // Which eyes/modes are running decides which branches are listed at all, so a change there
        // rebuilds the list while the menu is open - opening an eye shows its techniques at once.
        Set<ResourceLocation> requirements = activeRequirementsOf(ninjaData);
        boolean requirementsChanged = !requirements.equals(this.activeRequirements);
        this.activeRequirements = requirements;
        // A technique bought in the skill tree changes its row and can retitle a combo group, so the
        // list follows the synced unlocks the same way it follows an eye opening.
        Set<ResourceLocation> unlocked = unlockedOf(ninjaData);
        boolean unlockedChanged = !unlocked.equals(this.unlockedSnapshot);
        this.unlockedSnapshot = unlocked;
        // The first tick is when the synced data first arrives, and the unlocked-only filter needs it
        // to know what to show. After that the list changes when an eye or mode opens, the filter
        // flips, or the caster learns something.
        if (dataChanged || requirementsChanged || unlockedChanged) {
            this.entries = buildEntries();
            this.measureKeyColumn();
            this.rebuildPages();
        }
        this.applyState();
    }

    /** @return a stable copy of the synced skill-tree unlocks, safe to compare between ticks. */
    private static Set<ResourceLocation> unlockedOf(INinjaData ninjaData) {
        return ninjaData == null ? Set.of() : Set.copyOf(ninjaData.getSkillData().getUnlocked());
    }

    /**
     * @return the eye, mode and body-state requirements that techniques in this project depend on,
     *     as they are satisfied right now.
     *
     * <p>Every technique with a combo, every arm of a combo group and every passive listed in
     * {@link #CATEGORIES} is asked, because a requirement is not always a toggle in either set: Sage
     * Mode is a flag on the caster, the Eight Gates are a count, and the beast's chakra is any of
     * three cloaks. Scanning only the tap arms through {@link ToggleState} never saw those, so their
     * sections appeared only after the menu was reopened.</p>
     */
    private static Set<ResourceLocation> activeRequirementsOf(INinjaData ninjaData) {
        Set<ResourceLocation> active = new HashSet<>();
        for (ResourceLocation id : NarutoAbilities.COMBO_MAP.values()) {
            addActiveRequirement(active, id, ninjaData);
        }
        for (ComboGroup.Group group : ComboGroup.groups()) {
            addActiveRequirement(active, group.click(), ninjaData);
            addActiveRequirement(active, group.shift(), ninjaData);
            addActiveRequirement(active, group.hold(), ninjaData);
        }
        // Passives have no combo of their own, so they are reachable only through the category table.
        for (String path : CATEGORIES.keySet()) {
            addActiveRequirement(active, new ResourceLocation("narutoaddon", path), ninjaData);
        }
        return active;
    }

    /** Adds the requirement of one technique when that requirement is satisfied right now. */
    private static void addActiveRequirement(Set<ResourceLocation> active, ResourceLocation abilityId,
                                             INinjaData ninjaData) {
        ResourceLocation required = ComboGroup.requiredFor(abilityId);
        if (required != null && ComboGroup.isRunning(required, ninjaData)) {
            active.add(required);
        }
    }

    /**
     * The techniques that are up in the background right now, read from the same synced state they
     * run on: the stances from the toggle set, sage mode from its flag, and a held chakra sense from
     * its radius. Nothing here is guessed, so the marker can never disagree with what is running.
     */
    private static Set<ResourceLocation> activeAbilitiesOf(INinjaData ninjaData) {
        if (ninjaData == null) {
            return Set.of();
        }
        Set<ResourceLocation> active = new HashSet<>(ToggleState.activeToggles(ninjaData));
        if (ninjaData.isSageMode()) {
            addKnown(active, NarutoAbilities.SAGE_MODE.get());
        }
        // The gates are a count on the caster rather than a toggle, so the opening row would never
        // get the running marker from the toggle sets alone.
        if (ninjaData.getGateCount() > 0) {
            addKnown(active, NarutoAbilities.EIGHT_GATES.get());
        }
        if (ninjaData.getSensingRadius() > 0f || ninjaData.getNightVisionTicks() > 0) {
            addKnown(active, NarutoAbilities.CHAKRA_SENSING.get());
        }
        if (ninjaData.isGreatRegenActive()) {
            addKnown(active, NarutoAbilities.GREAT_REGENERATION.get());
        }
        return active;
    }

    /**
     * Adds the registry id of a technique, which is what the row keys and the toggle set use.
     * The classes' own {@code ID} constants still say {@code narutomod}, so building the marker sets
     * from them meant no marker ever matched its row.
     */
    private static void addKnown(Set<ResourceLocation> target, Ability ability) {
        if (ability == null) {
            return;
        }
        ResourceLocation id = NarutoAbilities.idOf(ability);
        if (id != null) {
            target.add(id);
        }
    }

    /**
     * Techniques that are in effect but are not being paid for every tick: the chakra shield while
     * it holds points and a henge while the disguise is worn. These get the amber marker rather than
     * the green one - the green means "the chakra is running right now", which is a different thing
     * from "this is still doing something".
     */
    private static Set<ResourceLocation> armedAbilitiesOf(INinjaData ninjaData) {
        if (ninjaData == null) {
            return Set.of();
        }
        Set<ResourceLocation> armed = new HashSet<>();
        if (ninjaData.getShieldPoints() > 0f) {
            addKnown(armed, NarutoAbilities.CHAKRA_SHIELD.get());
        }
        if (!ninjaData.getHengeTarget().isEmpty() || !ninjaData.getHengeEntityType().isEmpty()) {
            addKnown(armed, NarutoAbilities.HENGE.get());
        }
        return armed;
    }

    /** Whether the technique on a row is one of the ones currently running in the background. */
    private boolean isActive(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.nameKey());
        if (id == null) {
            return false;
        }
        if (this.activeAbilities.contains(id)) {
            return true;
        }
        // A combo group is one row named after its tap arm, but the stance that is running may be
        // another arm (the living pickaxe is the hold arm of the ore-excavation row), so the marker
        // has to look at every arm or the row reads as inactive while the technique is up.
        ComboGroup.Group group = ComboGroup.groupOf(id);
        if (group == null) {
            return false;
        }
        for (ResourceLocation arm : new ResourceLocation[]{group.click(), group.shift(), group.hold()}) {
            if (arm != null && this.activeAbilities.contains(arm)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The technique a row actually stands for in the menu.
     *
     * <p>A combo group is one row named after its tap arm, but its tap arm may be a one-shot cast
     * while the stance the menu can switch lives in the hold arm - the ore row's living pickaxe is
     * exactly that. When the tap arm is not menu-controllable, the first controllable arm is used
     * instead, so the marker, the right-click and the click all talk about the stance rather than
     * about the cast.
     */
    private ResourceLocation menuTarget(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.nameKey());
        if (id == null) {
            return null;
        }
        Ability own = NarutoAbilities.byId(id);
        if (own != null && own.isMenuControllable()) {
            return id;
        }
        ComboGroup.Group group = ComboGroup.groupOf(id);
        if (group == null) {
            return id;
        }
        for (ResourceLocation arm : new ResourceLocation[]{group.hold(), group.shift()}) {
            if (arm == null) {
                continue;
            }
            Ability ability = NarutoAbilities.byId(arm);
            if (ability != null && ability.isMenuControllable()) {
                return arm;
            }
        }
        return id;
    }

    /** Whether the technique on a row is in effect without a per-tick drain. */
    private boolean isArmed(Entry entry) {
        ResourceLocation id = this.menuTarget(entry);
        return id != null && this.armedAbilities.contains(id);
    }

    /** Whether the caster has switched the technique on a row off in the menu. */
    private boolean isDisabled(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.nameKey());
        if (id == null) {
            return false;
        }
        if (this.isDisabledId(id)) {
            return true;
        }
        // One row stands for a whole combo group: if any of its arms was put aside (the server
        // switches them together), the row is off, whatever arm the row happens to be titled by.
        ComboGroup.Group group = ComboGroup.groupOf(id);
        if (group != null) {
            for (ResourceLocation arm : new ResourceLocation[]{group.click(), group.shift(), group.hold()}) {
                if (arm != null && this.isDisabledId(arm)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isDisabledId(ResourceLocation id) {
        if (this.disabledAbilities.contains(id)) {
            return true;
        }
        String twin = "narutomod".equals(id.getNamespace()) ? "narutoaddon" : "narutomod";
        return this.disabledAbilities.contains(new ResourceLocation(twin, id.getPath()));
    }

    /**
     * Whether the menu offers click actions for this technique. Only techniques that stay on are
     * controllable - stances, the armed chakra shield and sage mode - so a stray click cannot fire a
     * one-shot cast like a fireball.
     */
    private boolean isControllable(Entry entry) {
        ResourceLocation id = this.menuTarget(entry);
        Ability ability = id == null ? null : NarutoAbilities.byId(id);
        return ability != null && ability.isMenuControllable();
    }

    /**
     * Whether the row can be put aside with a right click. Every learned technique can, including a
     * one-shot cast: the fireball's row has no left-click action, but its keys still need a switch.
     */
    private boolean canBeDisabled(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.nameKey());
        Ability ability = id == null ? null : NarutoAbilities.byId(id);
        return ability != null && ability.canBeDisabledFromMenu() && this.isUnlocked(entry);
    }

    /**
     * Whether a row reacts to a click at all: either the technique stays on and the menu controls it,
     * or the caster turned on click-any-technique with {@code /naruto menuclick}. Locked rows are
     * never clickable - there is nothing to cast yet.
     */
    private boolean isClickable(Entry entry) {
        return (this.clickAnyTechnique || this.isControllable(entry)) && this.isUnlocked(entry);
    }

    /**
     * Whether the caster may use the technique on a row yet. The menu lists every technique so the
     * tree has something to point at - a locked row is dimmed and says so rather than hiding, which is
     * how the menu tells a new ninja what there is to learn.
     *
     * <p>A combo-group row stands for the whole group: learning any arm of it counts, and the row is
     * titled by the learned arm (see {@link #groupDisplay(ComboGroup.Group)}), so a caster who bought
     * only the hold arm still sees a row they can actually use.</p>
     */
    private boolean isUnlocked(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.nameKey());
        if (AbilityUnlocks.isUnlocked(this.ninjaData, id)) {
            return true;
        }
        ComboGroup.Group group = ComboGroup.groupOf(id);
        return group != null && (this.armLearned(group.shift()) || this.armLearned(group.hold()));
    }

    /** @return whether the caster bought the Byakugan's surgical extraction node. */
    private boolean knowsSurgicalExtraction() {
        return this.ninjaData != null && SkillTree.hasUnlock(
                this.ninjaData.getSkillData().getUnlocked(), SURGICAL_EXTRACTION_NODE);
    }

    /** @return whether a shift or hold arm exists and is learned. */
    private boolean armLearned(ResourceLocation arm) {
        return arm != null && AbilityUnlocks.isUnlocked(this.ninjaData, arm);
    }

    /**
     * The arm a combo-group row is titled by.
     *
     * <p>When the tap arm is a one-shot and the row's click controls a stance instead (the ore
     * pickaxe, the flame and water hands), the row is titled by that stance: the button on the row
     * switches it on, so its name belongs on top. Otherwise the learned arm with the most practice
     * behind it wins, so a caster who trained a shift or hold arm does not stare at an untouched tap
     * name. Ties keep the tap arm, and an arm that has not been learned is never chosen.</p>
     */
    private ResourceLocation groupDisplay(ComboGroup.Group group) {
        // Only a tap arm that is not a stance leaves the row without a stance name of its own; the
        // rows whose tap already is a stance keep it, even when a hold arm is a stance as well.
        Ability tap = NarutoAbilities.byId(group.click());
        if (tap != null && !tap.isMenuControllable()) {
            ResourceLocation controllable = this.controllableArm(group);
            if (controllable != null && this.armLearned(controllable)) {
                return controllable;
            }
        }
        ResourceLocation best = null;
        float bestMastery = -1f;
        for (ResourceLocation arm : new ResourceLocation[]{group.click(), group.shift(), group.hold()}) {
            if (!this.armLearned(arm)) {
                continue;
            }
            float mastery = this.masteryOfId(arm);
            if (mastery > bestMastery) {
                best = arm;
                bestMastery = mastery;
            }
        }
        return best == null ? group.click() : best;
    }

    /** @return the stance arm the row's click would switch on, or null when a group has none. */
    private ResourceLocation controllableArm(ComboGroup.Group group) {
        for (ResourceLocation arm : new ResourceLocation[]{group.hold(), group.shift()}) {
            Ability ability = arm == null ? null : NarutoAbilities.byId(arm);
            if (ability != null && ability.isMenuControllable()) {
                return arm;
            }
        }
        return null;
    }

    /** Pushes the state into the widgets: which are lit, where they sit and whether they show. */
    private void applyState() {
        // The title, once taken, hides both "become" and "change back": from then on the menu offers
        // the skill tree instead.
        becomeANinja.visible = !this.ninjaModeEnabled;
        changeBack.visible = !this.ninjaModeEnabled;
        skillTree.visible = this.ninjaModeEnabled;
        becomeANinja.active = !this.ninjaModeEnabled;
        changeBack.active = this.ninjaModeEnabled;
        onlyUnlockedButton.visible = this.ninjaModeEnabled;
        onlyUnlockedButton.active = this.ninjaModeEnabled;
        onlyUnlockedButton.setMessage(onlyUnlockedLabel());

        // The page count can shrink under us if the list is ever rebuilt or filtered.
        if (this.page >= pageCount()) {
            this.page = pageCount() - 1;
        }
        if (this.page < 0) {
            this.page = 0;
        }
        // Remembered for the next time the menu is opened from the same position.
        rememberedPage = this.page;

        previousPage.active = this.ninjaModeEnabled && this.page > 0;
        nextPage.active = this.ninjaModeEnabled && this.page < pageCount() - 1;

        this.layoutButtons();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics);

        int centreX = this.width / 2;
        int top = panelTop();

        // A dark panel behind the text: the menu is drawn over the world, and pale text on a bright
        // field is unreadable without it.
        guiGraphics.fill(centreX - panelHalfWidth(), Math.max(0, top - 10), centreX + panelHalfWidth(),
                top + contentBottom(), 0xA0000000);

        GuiUtils.centeredText(guiGraphics, this.font, this.title, centreX, top);
        List<Component> lines = this.visibleLines();
        for (int i = 0; i < lines.size(); i++) {
            String text = FlatTheme.fit(this.font, lines.get(i).getString(), this.width - 16);
            GuiUtils.centeredText(guiGraphics, this.font, text, centreX, top + 14 + 10 * i, 0xFFFFFF);
        }

        if (this.ninjaModeEnabled) {
            this.renderTechniqueList(guiGraphics, centreX, top + LIST_TOP_OFFSET, mouseX, mouseY);
        }

        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.renderHoverTooltip(guiGraphics, mouseX, mouseY);
    }

    private void renderTechniqueList(GuiGraphics guiGraphics, int centreX, int listTop,
                                     int mouseX, int mouseY) {
        int halfWidth = panelHalfWidth();
        int listLeft = centreX - halfWidth + LIST_PADDING;
        int listRight = centreX + halfWidth - LIST_PADDING;
        int percentSlot = this.font.width(PERCENT_SLOT);
        // The marker sits just before the name in a column reserved on every row, so active and
        // inactive names still line up.
        int markerX = listLeft + 6 + percentSlot + 10;
        int nameX = markerX + this.markerColumnWidth;

        List<Row> rows = this.pages.get(this.page);
        int hovered = this.rowIndexAt(mouseX, mouseY);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = listTop + 4 + i * ROW_HEIGHT;
            if (row.isHeader()) {
                guiGraphics.drawString(this.font,
                        FlatTheme.fit(this.font,
                                Component.translatable(row.category().translationKey).getString(),
                                listRight - listLeft),
                        listLeft, y, 0xFFD37F, false);
                continue;
            }

            // A light band under the row the pointer is on, so it is obvious which technique a click
            // would use before it is clicked. A row that would not react at all gets no band:
            // promising a click that does nothing is worse than not offering it. A one-shot cast
            // still reacts to the right click, so it keeps its band.
            if (i == hovered && (this.isClickable(row.entry()) || this.canBeDisabled(row.entry()))) {
                guiGraphics.fill(listLeft - 2, y - 2, listRight + 2, y + ROW_HEIGHT - 2, 0x30FFFFFF);
            }

            // Fixed columns, left to right: the percentage is parked in its own slot on the far left,
            // then the name, then the keys in a right aligned column, and the mastery bar last, on
            // the far right. Reading a column of bars down the list is the point, so nothing here
            // may drift with the width of a name or a combo.
            boolean locked = !this.isUnlocked(row.entry());
            boolean off = !locked && this.isDisabled(row.entry());
            int colour = locked ? LOCKED_COLOUR : off ? DISABLED_COLOUR : 0xFFFFFF;
            Component percent = locked
                    ? Component.literal("-")
                    : Component.literal(Math.round(this.masteryOf(row.entry()) * 100f) + "%");
            guiGraphics.drawString(this.font, percent,
                    listLeft + 6 + percentSlot - this.font.width(percent), y,
                    locked ? LOCKED_COLOUR : 0xD8D8D8, false);

            if (!locked && !off && this.isActive(row.entry())) {
                guiGraphics.drawString(this.font, ACTIVE_MARKER, markerX, y, ACTIVE_COLOUR, false);
            } else if (!locked && !off && this.isArmed(row.entry())) {
                guiGraphics.drawString(this.font, ARMED_MARKER, markerX, y, ARMED_COLOUR, false);
            }

            Component name = Component.translatable(row.entry().nameKey());
            if (locked) {
                name = name.copy().append(LOCK_SUFFIX);
            } else if (off) {
                name = name.copy().append(DISABLED_SUFFIX);
            }
            Component keys = comboKeys(row.entry().combo());
            ComboGroup.Modifier modifier = row.entry().modifier();
            if (modifier == ComboGroup.Modifier.SHIFT) {
                keys = keys.copy().append(" ").append(Component.translatable("naruto.gui.jutsu.modifier.shift"));
            } else if (modifier == ComboGroup.Modifier.HOLD) {
                keys = keys.copy().append(" ").append(Component.translatable("naruto.gui.jutsu.modifier.hold"));
            }
            int keysWidth = this.font.width(keys);
            int keysX = listRight - BAR_WIDTH - 14 - keysWidth;
            // On a narrow window the name column gives way to the fixed columns: clip it with an
            // ellipsis instead of letting it print over the keys.
            int nameRoom = Math.max(10, keysX - 6 - nameX);
            guiGraphics.drawString(this.font, FlatTheme.fit(this.font, name.getString(), nameRoom),
                    nameX, y, colour, false);

            guiGraphics.drawString(this.font, keys, keysX, y,
                    locked || off ? DISABLED_COLOUR : 0x55FFFF, false);

            this.renderMasteryBar(guiGraphics, row.entry(), listRight, y, locked, off);
        }

        GuiUtils.centeredText(guiGraphics, this.font,
                Component.translatable("naruto.gui.jutsu.page", this.page + 1, this.pageCount()),
                centreX, listTop + 122);
    }

    /**
     * The techniques this one grows from, named under its description. Only the names are shown: the
     * percentage already on the row is the already-multiplied result, and the weights would read as
     * arithmetic homework rather than a hint.
     */
    private void appendDependencies(List<FormattedText> lines, ResourceLocation id) {
        if (id == null) {
            return;
        }
        List<TechniqueDependencies.Part> parts = TechniqueDependencies.parts(id);
        if (parts.isEmpty()) {
            return;
        }
        MutableComponent names = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                names.append(Component.literal(", ").withStyle(ChatFormatting.DARK_PURPLE));
            }
            names.append(JutsuScrollItem.abilityName(parts.get(i).id()));
        }
        lines.add(Component.translatable("naruto.gui.jutsu.hover.depends", names)
                .withStyle(ChatFormatting.DARK_PURPLE));
    }

    /**
     * How developed the whole skill-tree branch is, when branch mastery is switched on. The row's
     * percentage already includes it; this line is what stops a fully practised technique from
     * looking like a bug when its neighbours are untouched.
     */
    private void appendBranch(List<FormattedText> lines, ResourceLocation id) {
        if (this.ninjaData == null) {
            return;
        }
        int percent = TechniqueDependencies.branchPercent(this.ninjaData, id);
        if (percent < 0) {
            return;
        }
        lines.add(Component.translatable("naruto.gui.jutsu.hover.branch",
                        Component.literal(percent + "%").withStyle(ChatFormatting.AQUA))
                .withStyle(ChatFormatting.DARK_AQUA));
    }

    /**
     * The Eight Gates row shows effective mastery (own practice blended with {@code chakra_fist}
     * and the GATES branch), but the gate cap reads own practice. Without this line the row can
     * read 87% while the eighth gate is already available - or the player can keep training the
     * row and never move the cap, which reads as a stuck technique.
     */
    private void appendGateCap(List<FormattedText> lines, ResourceLocation id) {
        if (this.ninjaData == null || id == null
                || !Mastery.canonical(id).equals(NarutoAbilities.EIGHT_GATES.getId())) {
            return;
        }
        int own = Math.round(Mastery.rawLevel(this.ninjaData, id) * 100f);
        int cap = ProgressionRules.maxGates(this.ninjaData);
        lines.add(Component.translatable("naruto.gui.jutsu.hover.gates", own, cap)
                .withStyle(ChatFormatting.GOLD));
    }

    /**
     * The reference card for the row under the pointer: what the technique is, how it is cast, and
     * what the row itself cannot say - the activation type and the click hints. Drawn as a tooltip
     * rather than permanent lines so the list stays readable and the explanation appears exactly
     * where it applies.
     *
     * <p>Only techniques the caster has actually learned are described; a locked row shows its name,
     * its kind and the line that says to unlock it in the skill tree, and the tree itself is where
     * the lesson is read. Showing a locked technique's full text here read as if it were already
     * available, and a group row dumped the description of every arm - including the ones the caster
     * had not bought - on top of the one they could cast.</p>
     */
    private void renderHoverTooltip(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        if (!this.ninjaModeEnabled || this.pages == null || this.entries == null) {
            return;
        }
        int index = this.rowIndexAt(mouseX, mouseY);
        if (index < 0) {
            return;
        }
        Row row = this.pages.get(this.page).get(index);
        if (row.isHeader()) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(row.entry().nameKey());
        Ability ability = id == null ? null : NarutoAbilities.byId(id);
        boolean locked = !this.isUnlocked(row.entry());
        boolean off = !locked && this.isDisabled(row.entry());
        boolean disableable = ability != null && ability.canBeDisabledFromMenu();

        List<FormattedText> lines = new ArrayList<>();
        lines.add(Component.translatable(row.entry().nameKey())
                .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        if (ability != null) {
            lines.add(Component.translatable(switch (ability.activationType()) {
                        case INSTANT -> "naruto.gui.jutsu.hover.instant";
                        case TOGGLE -> "naruto.gui.jutsu.hover.toggle";
                        case CHANNELED -> "naruto.gui.jutsu.hover.channeled";
                    }).withStyle(ChatFormatting.AQUA));
        }
        // Whether the row is learned is already answered for every kind of row - ability, combo
        // group arm or mechanic - so the tooltip asks the same question instead of the ability gate,
        // which knows nothing about mechanics.
        Component description = locked ? null : this.descriptionOf(id);
        if (description != null) {
            lines.add(Component.empty());
            lines.addAll(this.font.getSplitter().splitLines(description.getString(), TOOLTIP_WIDTH,
                    Style.EMPTY.withColor(ChatFormatting.GRAY)));
        }
        if (!locked) {
            appendDependencies(lines, id);
            appendBranch(lines, id);
            appendGateCap(lines, id);
        }
        // The surgical extraction has no row of its own: the eye is what reads the tenketsu, so
        // its line belongs under the eye's description, and only once the node is bought.
        if (!locked && id != null && "byakugan".equals(id.getPath()) && knowsSurgicalExtraction()) {
            lines.add(Component.empty());
            lines.addAll(this.font.getSplitter().splitLines(
                    Component.translatable("narutoaddon:byakugan.surgical_hint").getString(),
                    TOOLTIP_WIDTH, Style.EMPTY.withColor(ChatFormatting.GREEN)));
        }
        appendGroupVariants(lines, id);
        appendForms(lines, id);
        if (locked) {
            lines.add(Component.empty());
            String lockedKey = AbilityUnlocks.isScrollOnly(id)
                    ? "naruto.gui.jutsu.hover.locked_scroll" : "naruto.gui.jutsu.hover.locked";
            lines.add(Component.translatable(lockedKey).withStyle(ChatFormatting.RED));
        } else {
            if (this.isClickable(row.entry())) {
                lines.add(Component.empty());
                lines.add(Component.translatable(off ? "naruto.gui.jutsu.hint.enable"
                        : "naruto.gui.jutsu.hint.cast").withStyle(ChatFormatting.GRAY));
            }
            // Every learned technique can be put aside with a right click - a one-shot cast included,
            // even though its left click only casts when the menu is set to click any technique.
            // Menu buttons such as the supply chest are the exception: they open rather than cast.
            if (disableable) {
                if (!this.isClickable(row.entry())) {
                    lines.add(Component.empty());
                }
                lines.add(Component.translatable(off ? "naruto.gui.jutsu.hint.enabled"
                        : "naruto.gui.jutsu.hint.disable").withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        guiGraphics.renderComponentTooltip(this.font, lines, mouseX, mouseY, ItemStack.EMPTY);
    }

    /**
     * The explanation for a technique, preferring the combat description over the skill-tree line.
     * The tree line is only a lesson title ("Learn the Fireball technique"), so it is a fallback
     * for a technique that has no description of its own yet, not the normal reading.
     *
     * @return the description, or null when neither the technique nor its node has one.
     */
    private Component descriptionOf(ResourceLocation id) {
        if (id == null) {
            return null;
        }
        // The key is built from the technique's own namespace: addon techniques live under
        // `narutoaddon:` and base ones under `narutomod:`, and a hardcoded prefix silently dropped
        // every description of the branch techniques. The other namespace is still tried, because
        // an addon alias may point at a base technique whose text was written under narutomod.
        Component description = translatedDescription(id.getNamespace() + ":" + id.getPath() + ".desc");
        if (description == null && !"narutomod".equals(id.getNamespace())) {
            description = translatedDescription("narutomod:" + id.getPath() + ".desc");
        }
        if (description != null) {
            if ("great_regeneration".equals(id.getPath())) {
                float stored = this.ninjaData == null ? 0.0f : this.ninjaData.getGreatRegenBuffer();
                return description.copy()
                        .append(Component.literal("\n"))
                        .append(Component.translatable("narutoaddon:great_regeneration.buffer_line",
                                String.format(java.util.Locale.ROOT, "%.1f", stored)));
            }
            return description;
        }
        Skill node = SkillTree.byUnlock("ability:" + id.getPath());
        if (node == null) {
            return null;
        }
        String nodeKey = node.descriptionKey();
        Component fallback = Component.translatable(nodeKey);
        return fallback.getString().equals(nodeKey) ? null : fallback;
    }

    /** @return the translation behind a description key, or null when the language file has none. */
    private static Component translatedDescription(String key) {
        Component text = Component.translatable(key);
        return text.getString().equals(key) ? null : text;
    }

    /**
     * The shift and hold arms of the row's combo, spelled out in its tooltip. They used to be rows of
     * their own, which tripled the list and read as three separate techniques instead of one combo
     * with three ways to press it. Only the arms the caster has learned are listed: a locked arm is
     * the skill tree's business, not the menu's.
     */
    private void appendGroupVariants(List<FormattedText> lines, ResourceLocation id) {
        ComboGroup.Group group = ComboGroup.groupOf(id);
        if (group == null) {
            return;
        }
        // Every other way the same combo can be pressed, so a row titled by one arm still explains
        // what the other two do.
        appendGroupVariant(lines, "naruto.gui.jutsu.hover.click", group.click(), id);
        // When the shift tap answers with the same technique as the hold (the space drill's mode
        // switch), one line describes both gestures instead of printing the name twice.
        if (!ComboGroup.sameId(group.shift(), group.hold())) {
            appendGroupVariant(lines, "naruto.gui.jutsu.hover.shift", group.shift(), id);
        }
        appendGroupVariant(lines, "naruto.gui.jutsu.hover.hold", group.hold(), id);
    }

    private void appendGroupVariant(List<FormattedText> lines, String labelKey,
                                    ResourceLocation variant, ResourceLocation rowId) {
        if (variant == null || variant.equals(rowId)) {
            return;
        }
        // An arm that is not learned yet stays out of the tooltip entirely: its description belongs
        // to the skill tree until the caster buys it.
        if (!AbilityUnlocks.isUnlocked(this.ninjaData, variant)) {
            return;
        }
        lines.add(Component.empty());
        // Each arm is trained on its own, so the tooltip carries its own percentage: the row's
        // single bar cannot show the stance's progress and the wave's at once.
        MutableComponent label = Component.translatable(variant.toString()).withStyle(ChatFormatting.WHITE);
        label.append(Component.literal(" " + Math.round(this.masteryOfId(variant) * 100f) + "%")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(labelKey, label).withStyle(ChatFormatting.GOLD));
        Component description = this.descriptionOf(variant);
        if (description != null) {
            lines.addAll(this.font.getSplitter().splitLines(description.getString(), TOOLTIP_WIDTH,
                    Style.EMPTY.withColor(ChatFormatting.DARK_GRAY)));
        }
    }

    /**
     * The other ways the same keys press a technique that is not a combo group: a tap of Chakra
     * Charge raises the meditation pair and a tap of Senjutsu Charging raises the senin one.
     * They are drawn exactly like a group's arms - gold label, white technique name, dark grey
     * description - so the menu does not explain one technique in a sentence and another in a
     * labelled block. A form that is not learned yet is left out, like a locked arm.
     */
    private void appendForms(List<FormattedText> lines, ResourceLocation id) {
        Ability ability = id == null ? null : NarutoAbilities.byId(id);
        if (!(ability instanceof Ability.Forms forms)) {
            return;
        }
        for (Ability.Form form : forms.forms()) {
            if (form.abilityId().equals(id)) {
                continue;
            }
            if (!this.formUnlocked(id, form.abilityId())) {
                continue;
            }
            lines.add(Component.empty());
            lines.add(Component.translatable(form.labelKey(),
                    Component.translatable(form.abilityId().toString()).withStyle(ChatFormatting.WHITE))
                    .withStyle(ChatFormatting.GOLD));
            Component description = this.descriptionOf(form.abilityId());
            if (description != null) {
                lines.addAll(this.font.getSplitter().splitLines(description.getString(), TOOLTIP_WIDTH,
                        Style.EMPTY.withColor(ChatFormatting.DARK_GRAY)));
            }
        }
    }

    /**
     * Whether a form is learned. Most forms name a real technique and answer through the same gate
     * as a row; the senin pair is a menu-only id with no node of its own, so it is learned with the
     * technique whose keys raise it.
     */
    private boolean formUnlocked(ResourceLocation ownerId, ResourceLocation formId) {
        if (AbilityUnlocks.isUnlocked(this.ninjaData, formId)) {
            return true;
        }
        return NarutoAbilities.byId(formId) == null
                && AbilityUnlocks.isUnlocked(this.ninjaData, ownerId);
    }

    /**
     * Which row of the current page is under the pointer, or -1. Headers count as rows: they take a
     * line like everything else, so the index is the same one the drawing loop uses.
     */
    private int rowIndexAt(int mouseX, int mouseY) {
        if (this.pages == null || this.page < 0 || this.page >= this.pages.size()) {
            return -1;
        }
        int halfWidth = this.panelHalfWidth();
        int left = this.width / 2 - halfWidth + LIST_PADDING - 4;
        int right = this.width / 2 + halfWidth - LIST_PADDING + 4;
        if (mouseX < left || mouseX > right) {
            return -1;
        }
        int listTop = panelTop() + LIST_TOP_OFFSET;
        int index = (mouseY - (listTop + 4)) / ROW_HEIGHT;
        if (index < 0 || index >= this.pages.get(this.page).size()) {
            return -1;
        }
        return index;
    }

    /**
     * Left click uses a technique from the list: a stance is toggled on or off, an armed instant
     * like the chakra shield is cast. The server is asked and answers - it owns the locked and
     * disabled sets and says why it refused - so the only rows stopped here are one-shot casts with
     * the click-any-technique preference off, which a stray click must not fire.
     */
    private void activate(Entry entry) {
        ResourceLocation id = this.menuTarget(entry);
        if (id == null) {
            return;
        }
        Ability ability = NarutoAbilities.byId(id);
        if (ability == null) {
            return;
        }
        if (ability.activationType() == Ability.ActivationType.CHANNELED) {
            PacketHandler.sendToServer(new ServerAbilityChannelPacket(id,
                    ServerAbilityChannelPacket.ChannelStatus.MIN_ACTIVATE));
        } else {
            PacketHandler.sendToServer(new ServerAbilityActivatePacket(id));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (!this.ninjaModeEnabled || (button != 0 && button != 1)) {
            return false;
        }
        int index = this.rowIndexAt((int) mouseX, (int) mouseY);
        if (index < 0) {
            return false;
        }
        Row row = this.pages.get(this.page).get(index);
        if (row.isHeader()) {
            return false;
        }
        boolean controllable = this.isControllable(row.entry());
        if (button == 1) {
            // Right click puts any learned technique aside, or brings it back: the server
            // refuses casts of a disabled technique from both the menu and the combo.
            // Menu buttons such as the supply chest stay exempt - they open rather than cast.
            ResourceLocation rowId = ResourceLocation.tryParse(row.entry().nameKey());
            Ability menuAbility = rowId == null ? null : NarutoAbilities.byId(rowId);
            if (menuAbility == null || !menuAbility.canBeDisabledFromMenu()) {
                return false;
            }
            // The client only asks; the server owns the set and syncs it straight back.
            ResourceLocation id = rowId;
            if (id != null) {
                PacketHandler.sendToServer(new ServerToggleAbilityDisabledPacket(id,
                        !this.isDisabled(row.entry())));
            }
            return true;
        }
        // Left click always asks the server.
        //
        // The menu used to refuse the click itself when its own copy of the locked/disabled state
        // said no, and that copy is only a mirror of the server's: it arrives late, and it compares
        // ids by full name while the server compares them after resolving the namespace, so a row
        // whose id is spelled with the base namespace could be refused here and cast fine from its
        // keys - a click that did nothing and said nothing. The server checks the same rules again
        // (and answers with the exact reason), so sending the request is both correct and honest.
        // Only one rule is kept here, because it is about the menu rather than the technique: a
        // one-shot cast is not something a stray click should fire.
        if (!this.clickAnyTechnique && !controllable) {
            ResourceLocation id = this.menuTarget(row.entry());
            Ability ability = id == null ? null : NarutoAbilities.byId(id);
            if (ability != null && this.minecraft != null && this.minecraft.player != null) {
                // Two reasons a one-shot row is refused here, and the player is told which one it is:
                // not learned yet, or simply not something the menu switches.
                String reason;
                if (this.isUnlocked(row.entry())) {
                    reason = "jutsu.fail.notcontrollable";
                } else if (AbilityUnlocks.isScrollOnly(id)) {
                    reason = "jutsu.fail.scroll_required";
                } else {
                    reason = "jutsu.fail.notunlocked";
                }
                this.minecraft.player.displayClientMessage(
                        Component.translatable(reason,
                                Component.translatable(ability.getTranslationKey(this.ninjaData))
                                        .withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        this.activate(row.entry());
        return true;
    }


    /**
     * The mastery bar, drawn at the far right of the row, after the keys, and at a fixed offset in
     * from the right edge so every bar on the page lines up in one column regardless of how wide
     * that row's name or keys are. A locked technique's bar stays empty: there is no progress to show
     * on something that cannot be cast yet.
     */
    private void renderMasteryBar(GuiGraphics guiGraphics, Entry entry, int listRight, int y, boolean locked,
                                  boolean off) {
        float mastery = locked || off ? 0f : this.masteryOf(entry);

        int barRight = listRight;
        int barLeft = barRight - BAR_WIDTH;
        int barY = y + 3;
        guiGraphics.fill(barLeft, barY, barRight, barY + BAR_HEIGHT, 0xFF2A2A2A);
        int filled = Math.round(BAR_WIDTH * mastery);
        if (filled > 0) {
            guiGraphics.fill(barLeft, barY, barLeft + filled, barY + BAR_HEIGHT, masteryColour(mastery));
        }
    }

    /** How far the technique on a row is mastered, including the techniques it grows from. */
    private float masteryOf(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.nameKey());
        if (id == null) {
            return 0f;
        }
        // A combo-group row stands for several techniques that are trained separately: the tap
        // wave and the held stance have their own mastery. Reading only the arm the row is titled
        // by left a caster who practised the stance looking at the untouched wave's 0%, as if the
        // technique they levelled were not in the menu at all. The row shows the best arm.
        ComboGroup.Group group = ComboGroup.groupOf(id);
        if (group != null) {
            return Math.max(masteryOfId(id),
                    Math.max(masteryOfId(group.click()),
                            Math.max(masteryOfId(group.shift()), masteryOfId(group.hold()))));
        }
        return masteryOfId(id);
    }

    /** Mastery of one technique id, from the synced data or from the cast counts in the snapshot. */
    private float masteryOfId(ResourceLocation id) {
        if (id == null) {
            return 0f;
        }
        if (this.ninjaData != null) {
            return Mastery.level(this.ninjaData, id);
        }
        Integer casts = this.masteryCasts.get(id);
        return casts == null ? 0f : Mastery.level(casts);
    }

    /** A bar colour that slides from a plain green to a ripe gold as the technique is finished. */
    private static int masteryColour(float mastery) {
        int red = Math.round(0x55 + (0xFF - 0x55) * mastery);
        int green = Math.round(0xCC + (0xD3 - 0xCC) * mastery);
        int blue = Math.round(0x55 + (0x7F - 0x55) * mastery);
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    /**
     * The combo drawn as the keys it is made of. Digits map to the three casting keys, the same way
     * the caster's own key presses do.
     */
    private static Component comboKeys(long combo) {
        if (combo <= 0) {
            return Component.translatable("naruto.gui.jutsu.passive");
        }
        MutableComponent keys = Component.empty();
        String digits = Long.toString(combo);
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0) {
                keys.append(Component.literal(" "));
            }
            keys.append(Component.literal(keyLetter(digits.charAt(i) - '0')));
        }
        return keys;
    }

    /**
     * The name of the key a combo digit is bound to, as it is printed on an English keyboard.
     *
     * <p>Vanilla's own keybind components ask the operating system for the key's name, which follows
     * the keyboard layout: with a Cyrillic layout the three keys come back as Cyrillic letters and
     * the menu reads like nonsense. The key code is the same whatever the layout, so the letter is
     * worked out from that instead, and only keys that are not letters or digits fall back to the
     * localised name.</p>
     */
    private static String keyLetter(int digit) {
        KeyMapping mapping = NarutoKeyHandler.getJutsuKey(digit);
        if (mapping == null) {
            return String.valueOf(digit);
        }
        InputConstants.Key key = mapping.getKey();
        if (key.getType() == InputConstants.Type.KEYSYM) {
            int code = key.getValue();
            if (code >= GLFW.GLFW_KEY_A && code <= GLFW.GLFW_KEY_Z) {
                return String.valueOf((char) ('A' + (code - GLFW.GLFW_KEY_A)));
            }
            if (code >= GLFW.GLFW_KEY_0 && code <= GLFW.GLFW_KEY_9) {
                return String.valueOf((char) ('0' + (code - GLFW.GLFW_KEY_0)));
            }
        }
        return key.getDisplayName().getString();
    }
}
