package com.sekwah.narutoaddon.menu;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganSightAbility;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerSupplyChestViewPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundSupplyChestContentsPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundSupplyChestPacket;
import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.network.NetworkHooks;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

/**
 * The caster's supply chest, the one place the harvest of their worker clones ends up.
 *
 * <p>It is not a block and there is only ever one per caster: the whole thing lives in the caster's
 * own data (see {@code INinjaData#getSupplyChest}) and this menu is only the window onto it, opened
 * by {@code StorageChestAbility}. Because the container is not tied to the world, a worker can drop
 * into it from any distance without a chunk being loaded.</p>
 *
 * <p>The chest grows with its contents - {@link SupplyChestContainer#MIN_SIZE} slots to begin with,
 * more when a worker has more to put away - and this menu shows between {@link #MIN_ROWS} and
 * {@link #MAX_VISIBLE_ROWS} rows of it. The window is opened at that fixed height from the start,
 * so its slot layout never has to change as the chest fills; anything past the visible rows is
 * simply reached by scrolling the
 * {@link SupplyChestWindow}, and the whole chest - however tall it grows - stays one screen. The
 * server streams the chest's current size to the client with the amounts so the scroll can reach a
 * row that was added after the window opened. A slot can hold far more
 * than a vanilla stack, so the click handling here is written by hand against
 * {@link SupplyChestContainer#getAmount(int)} rather than reusing the stack-size based vanilla
 * logic.</p>
 *
 * <p>Nothing may be <em>put into</em> the chest by hand: it is the workers' delivery box, and a
 * caster only looks inside to take what they brought. The one exception is a caster wearing a
 * Senrigan-possessed clone body: that borrowed body can use the chest like an ordinary chest, taking
 * from it and putting things back into it. Every other click that would insert - a held stack on a
 * slot, a shift-click from the inventory, a hotbar swap, a creative clone - is simply ignored, while
 * taking still works as it always did.</p>
 */
public class SupplyChestMenu extends AbstractContainerMenu {

    /** The chest is a nine wide grid. */
    public static final int COLUMNS = SupplyChestContainer.COLUMNS;

    /** The window shows at least this many rows, even for the smallest chest. */
    public static final int MIN_ROWS = 3;

    /**
     * How many rows fit on screen at once; anywhere past these is reached by scrolling.
     * Six is the height of the vanilla double chest sheet: a seventh row would sample the player
     * inventory part of the texture and draw the broken strip seen in the old layout.
     */
    public static final int MAX_VISIBLE_ROWS = 6;

    /** Rows visible when no choice has been made yet. */
    public static final int DEFAULT_VISIBLE_ROWS = MIN_ROWS;

    /** Width of the vanilla chest sheet; the sidebar sits outside it so the chest stays centred. */
    public static final int CHEST_WIDTH = 176;
    /** Width of the narrow square-button sidebar floating to the left of the chest. */
    public static final int SIDEBAR_WIDTH = 28;
    /** Centred image width: only the chest sheet and the player inventory it holds. */
    public static final int IMAGE_WIDTH = CHEST_WIDTH;

    /** Layout of the vanilla chest sheet: chest rows, inventory rows and hotbar. */
    public static final int CHEST_Y = 18;
    private static final int PLAYER_INV_BASE_Y = 85;
    private static final int PLAYER_INV_ROW_GAP = 18;

    /**
     * Upper bound on how many of one item the caster may take in a single click or shift-click. The
     * real limit is the item's own max stack size (64 for blocks and ingots, 16 for pearls, 1 for
     * tools); this cap only keeps a modded item with a larger stack from exceeding a vanilla stack.
     */
    public static final int CARRY_LIMIT = 64;
    public static final int MAX_AMOUNT = SupplyChestContainer.MAX_AMOUNT;

    /** How many of this item make up one stack on the caster's side (floor 1, capped by CARRY_LIMIT). */
    public static int carryLimit(ItemStack stack) {
        return Math.max(1, Math.min(CARRY_LIMIT, stack.getMaxStackSize()));
    }

    /** How the chest view is ordered; the direction is stored separately and can be flipped. */
    public enum SortMode {
        DEFAULT("naruto.gui.supply.sort.default", "naruto.gui.supply.sort.short.default", true),
        NAME("naruto.gui.supply.sort.name", "naruto.gui.supply.sort.short.name", false),
        AMOUNT("naruto.gui.supply.sort.amount", "naruto.gui.supply.sort.short.amount", true),
        MOD("naruto.gui.supply.sort.mod", "naruto.gui.supply.sort.short.mod", false);

        private final String translationKey;
        private final String shortTranslationKey;
        private final boolean defaultDescending;

        SortMode(String translationKey, String shortTranslationKey, boolean defaultDescending) {
            this.translationKey = translationKey;
            this.shortTranslationKey = shortTranslationKey;
            this.defaultDescending = defaultDescending;
        }

        public String translationKey() {
            return this.translationKey;
        }

        /** Single-glyph label for a square sort button; the full name lives in its tooltip. */
        public String shortTranslationKey() {
            return this.shortTranslationKey;
        }

        public boolean defaultDescending() {
            return this.defaultDescending;
        }

        public SortMode next() {
            SortMode[] values = values();
            return values[(this.ordinal() + 1) % values.length];
        }

        public static SortMode byOrdinal(int ordinal) {
            SortMode[] values = values();
            return values[Mth.clamp(ordinal, 0, values.length - 1)];
        }
    }

    /** One AND token of the search string; {@code kind} is 'n' name, '#' description, '$' tag, '@' mod. */
    private record QueryToken(char kind, String needle) {
    }

    private final SupplyChestContainer container;
    private final SupplyChestWindow window;
    private final Player player;
    private final boolean clientSide;

    /** How many rows of the chest the window shows, decided when it is opened. */
    private final int visibleRows;
    /** Number of chest slots actually in the menu, the visible window. */
    private final int windowSize;

    /** Which row of the chest the window currently starts at. */
    private int scrollRow;

    /** The requested row count, which becomes {@link #visibleRows} when the server reopens the menu. */
    private int requestedRows;

    /** Search query and sort choice, mirrored on both sides so the screen can label its controls. */
    private String query;
    private SortMode sortMode;
    private boolean sortDescending;

    /** Real chest slots matching the query, in display order. Server-side truth; empty on the client. */
    private int[] viewOrder = new int[0];
    private boolean viewDirty = true;
    private int[] lastViewAmounts;

    /** Client side amounts per window slot, filled in by the sync packet. */
    private int[] clientAmounts;
    private int clientResultRows;

    /** Server side amounts last handed to the client (per window slot), or all -1 until the first update. */
    private int[] syncedWindowAmounts;
    private int syncedResultRows = -1;

    /** Set by the view packet when the chosen row count differs and the menu has to be rebuilt. */
    private boolean pendingRowsReopen;
    private int pendingVisibleRows;

    /**
     * Server side: which template entry each chest slot currently uses, and the template of every
     * entry. A client only knows its own language, so the server cannot translate item names itself
     * on a dedicated server; instead it sends the occupied templates once and the client replies
     * with the localized display name and tooltip for each entry id. The maps below hold that reply.
     */
    private int[] slotEntries = new int[0];
    private final Map<Integer, ItemStack> entryTemplates = new LinkedHashMap<>();
    private int nextEntryId = 1;
    private int lastTemplateRevision = -1;
    private long lastTextsRequestTick = -1000L;
    /** Client-computed localized texts keyed by template entry id. */
    private final Map<Integer, String> clientNames = new HashMap<>();
    private final Map<Integer, String> clientDescriptions = new HashMap<>();

    /**
     * True while the caster holds Shift inside the window. The server cannot read modifier keys while
     * a container screen is open, so the client reports the state ({@code ServerSupplyChestShiftPacket})
     * and the menu keeps the chest from compacting and re-sorting under the cursor until it is let go.
     */
    private boolean shiftHeld;

    public SupplyChestMenu(int id, Inventory playerInventory, SupplyChestContainer container) {
        this(id, playerInventory, container, DEFAULT_VISIBLE_ROWS, "", SortMode.DEFAULT, true);
    }

    public SupplyChestMenu(int id, Inventory playerInventory, SupplyChestContainer container,
                           int visibleRows, String query, int sortOrdinal, boolean sortDescending) {
        this(id, playerInventory, container, visibleRows, query, SortMode.byOrdinal(sortOrdinal), sortDescending);
    }

    public SupplyChestMenu(int id, Inventory playerInventory, SupplyChestContainer container,
                           int visibleRows, String query, SortMode sortMode, boolean sortDescending) {
        super(NarutoMenus.SUPPLY_CHEST.get(), id);
        this.container = container;
        this.visibleRows = clampVisibleRows(visibleRows);
        this.requestedRows = this.visibleRows;
        this.windowSize = this.visibleRows * COLUMNS;
        this.clientSide = playerInventory.player.level().isClientSide;
        this.window = new SupplyChestWindow(container, this.windowSize, this.clientSide);
        this.player = playerInventory.player;
        this.query = query == null ? "" : query.length() > 100 ? query.substring(0, 100) : query;
        this.sortMode = sortMode == null ? SortMode.DEFAULT : sortMode;
        this.sortDescending = sortDescending;
        if (!this.clientSide) {
            // A window that was closed (or a session that ended) mid-hold must not reopen with ghosts
            // left in the grid: thaw it before the caster sees it.
            container.setFrozen(false);
        }
        container.startOpen(playerInventory.player);

        int playerInvY = playerInvY(this.visibleRows);
        for (int row = 0; row < this.visibleRows; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                this.addSlot(new SupplyChestSlot(this.window, column + row * COLUMNS,
                        8 + column * 18, CHEST_Y + row * 18));
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                this.addSlot(new Slot(playerInventory, column + row * 9 + 9,
                        8 + column * 18, playerInvY + row * PLAYER_INV_ROW_GAP));
            }
        }
        int hotbarY = playerInvY + 58;
        for (int column = 0; column < 9; column++) {
            this.addSlot(new Slot(playerInventory, column,
                    8 + column * 18, hotbarY));
        }
        this.syncedWindowAmounts = new int[this.windowSize];
        Arrays.fill(this.syncedWindowAmounts, -1);
        this.clientAmounts = new int[this.windowSize];
        if (!this.clientSide) {
            this.refreshView();
            this.lastViewAmounts = container.snapshotAmounts();
        }
    }

    public static int clampVisibleRows(int rows) {
        return Mth.clamp(rows, MIN_ROWS, MAX_VISIBLE_ROWS);
    }

    /** Kept for callers that only know the chest size; the explicit choice wins once one is made. */
    public static int visibleRows(int size) {
        return Mth.clamp((size + COLUMNS - 1) / COLUMNS, MIN_ROWS, MAX_VISIBLE_ROWS);
    }

    /** The height of the screen for a window of the given number of rows. */
    public static int imageHeight(int rows) {
        return 114 + clampVisibleRows(rows) * 18;
    }

    /** Where the caster's own inventory starts, so the chest rows fit above it. */
    public static int playerInvY(int rows) {
        return PLAYER_INV_BASE_Y + (clampVisibleRows(rows) - MIN_ROWS) * 18;
    }

    public int getVisibleRows() {
        return this.visibleRows;
    }

    /** The row count being requested; equals {@link #getVisibleRows()} except while a reopen is pending. */
    public int getRequestedRows() {
        return this.requestedRows;
    }

    public int getWindowSize() {
        return this.windowSize;
    }

    public String getQuery() {
        return this.query;
    }

    public SortMode getSortMode() {
        return this.sortMode;
    }

    public boolean isSortDescending() {
        return this.sortDescending;
    }

    /** How many rows of the current view (after search) the window can scroll through. */
    public int getTotalRows() {
        if (this.clientSide) {
            return this.clientResultRows;
        }
        return (this.viewOrder.length + COLUMNS - 1) / COLUMNS;
    }

    /** The furthest row the window may be scrolled to. */
    public int getMaxScrollRow() {
        return Math.max(0, this.getTotalRows() - this.visibleRows);
    }

    /**
     * The amount to draw on a window slot. On the client this is the copy the sync packet brought
     * over; on the server it is the real thing, which only matters for tests and tooling.
     */
    public int getDisplayAmount(int windowSlot) {
        if (this.clientSide) {
            return windowSlot >= 0 && windowSlot < this.clientAmounts.length
                    ? this.clientAmounts[windowSlot] : 0;
        }
        int real = this.realSlot(windowSlot);
        return real < 0 ? 0 : this.container.getAmount(real);
    }

    /**
     * Client side: drops in the amounts and result-row count from the sync packet. Amounts are
     * aligned with the visible window slots, so they survive any search, sort or scroll offset.
     */
    public void applyAmounts(int[] amounts, int resultRows) {
        if (!this.clientSide) {
            return;
        }
        this.clientAmounts = new int[this.windowSize];
        if (amounts != null) {
            System.arraycopy(amounts, 0, this.clientAmounts, 0, Math.min(amounts.length, this.windowSize));
        }
        this.clientResultRows = Math.max(0, resultRows);
        // The result count can shrink while the window is scrolled down; follow it here too so the
        // client never points at a row the server has already hidden.
        this.clampScroll();
    }

    /** Client side: records the chosen view settings and asks the server to apply them. */
    public void requestView(String query, SortMode sortMode, boolean descending, int rows) {
        this.query = query == null ? "" : query.length() > 100 ? query.substring(0, 100) : query;
        this.sortMode = sortMode == null ? SortMode.DEFAULT : sortMode;
        this.sortDescending = descending;
        this.requestedRows = clampVisibleRows(rows);
        PacketHandler.sendToServer(new ServerSupplyChestViewPacket(this.containerId, this.query,
                this.sortMode.ordinal(), this.sortDescending, this.requestedRows));
    }

    /** Server side: applies a view packet from the caster, reopening the menu when the row count changes. */
    public void applyClientView(String query, int sortOrdinal, boolean descending, int rows) {
        this.query = query == null ? "" : query.length() > 100 ? query.substring(0, 100) : query;
        this.sortMode = SortMode.byOrdinal(sortOrdinal);
        this.sortDescending = descending;
        int requested = clampVisibleRows(rows);
        this.requestedRows = requested;
        this.container.setPreferredVisibleRows(requested);
        if (requested != this.visibleRows) {
            this.pendingVisibleRows = requested;
            this.pendingRowsReopen = true;
            return;
        }
        this.viewDirty = true;
        this.scrollRow = 0;
        this.window.setOffset(0);
    }

    /** Opens the supply chest screen with the state the chest last remembered. */
    public static void openScreen(ServerPlayer player, SupplyChestContainer chest) {
        openScreen(player, chest, chest.getPreferredVisibleRows(), "", SortMode.DEFAULT, true);
    }

    /** Opens (or reopens) the supply chest screen with explicit view settings. */
    public static void openScreen(ServerPlayer player, SupplyChestContainer chest, int rows, String query,
                                  SortMode sortMode, boolean descending) {
        int clampedRows = clampVisibleRows(rows);
        String safeQuery = query == null ? "" : query.length() > 100 ? query.substring(0, 100) : query;
        SortMode safeSort = sortMode == null ? SortMode.DEFAULT : sortMode;
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                        (id, inventory, p) -> new SupplyChestMenu(id, inventory, chest, clampedRows,
                                safeQuery, safeSort, descending),
                        Component.translatable("narutoaddon:storage_chest")),
                buffer -> {
                    buffer.writeVarInt(chest.getContainerSize());
                    buffer.writeVarInt(clampedRows);
                    buffer.writeUtf(safeQuery, 100);
                    buffer.writeVarInt(safeSort.ordinal());
                    buffer.writeBoolean(descending);
                });
    }

    private static String normalizeSearch(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    /** Splits the query into AND tokens; a leading #, $ or @ narrows that token to one field. */
    private static List<QueryToken> parseQuery(String query) {
        List<QueryToken> tokens = new ArrayList<>();
        if (query == null || query.isBlank()) {
            return tokens;
        }
        for (String raw : query.trim().split("\\s+")) {
            if (raw.isEmpty()) {
                continue;
            }
            char kind = 'n';
            String needle = raw;
            char first = raw.charAt(0);
            if (first == '#' || first == '$' || first == '@') {
                kind = first;
                needle = raw.substring(1);
            }
            needle = normalizeSearch(needle);
            if (!needle.isEmpty()) {
                tokens.add(new QueryToken(kind, needle));
            }
        }
        return tokens;
    }

    private boolean matchesQuery(int real, List<QueryToken> tokens) {
        if (real < 0 || real >= this.container.getContainerSize()) {
            return false;
        }
        if (this.container.getAmount(real) <= 0 && !this.container.isFrozen()) {
            return false;
        }
        ItemStack stack = this.container.getItem(real);
        if (stack.isEmpty()) {
            return false;
        }
        if (tokens.isEmpty()) {
            return true;
        }
        String names = null;
        String descriptions = null;
        String tags = null;
        String mods = null;
        for (QueryToken token : tokens) {
            switch (token.kind()) {
                case '#' -> {
                    if (descriptions == null) {
                        descriptions = normalizeSearch(this.describe(real, stack));
                    }
                    if (!descriptions.contains(token.needle())) {
                        return false;
                    }
                }
                case '$' -> {
                    if (tags == null) {
                        tags = normalizeSearch(this.tagsText(stack));
                    }
                    if (!tags.contains(token.needle())) {
                        return false;
                    }
                }
                case '@' -> {
                    if (mods == null) {
                        mods = normalizeSearch(this.modsText(stack));
                    }
                    if (!mods.contains(token.needle())) {
                        return false;
                    }
                }
                default -> {
                    if (names == null) {
                        names = normalizeSearch(this.namesText(real, stack));
                    }
                    if (!names.contains(token.needle())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private String namesText(int real, ItemStack stack) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String id = key == null ? "" : key.toString();
        String localized = this.clientDisplayName(real);
        String name = localized != null ? localized : stack.getHoverName().getString();
        return name + " " + id + " " + (key == null ? "" : key.getPath());
    }

    /** Localized display name supplied by the caster's client, or {@code null} if not known yet. */
    private String clientDisplayName(int real) {
        if (this.clientSide || real < 0 || real >= this.slotEntries.length) {
            return null;
        }
        int entry = this.slotEntries[real];
        return entry == 0 ? null : this.clientNames.get(entry);
    }

    private String describe(int real, ItemStack stack) {
        if (!this.clientSide && real >= 0 && real < this.slotEntries.length) {
            String cached = this.clientDescriptions.get(this.slotEntries[real]);
            if (cached != null) {
                return cached;
            }
        }
        return tooltipDescription(stack, this.player);
    }

    /**
     * The tooltip text below the item name, used for {@code #} search tokens. Shared by the server
     * fallback and the client-side localized reply so both build the same blob.
     */
    public static String tooltipDescription(ItemStack stack, Player viewer) {
        if (stack.isEmpty()) {
            return "";
        }
        List<Component> lines = stack.getTooltipLines(viewer, TooltipFlag.Default.NORMAL);
        StringBuilder text = new StringBuilder();
        // The first line is the item name; the rest is what #description is meant to search.
        for (int i = 1; i < lines.size(); i++) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(lines.get(i).getString());
        }
        return text.toString();
    }

    private String tagsText(ItemStack stack) {
        StringBuilder text = new StringBuilder();
        stack.getTags().forEach(tag -> text.append(tag.location()).append(' ')
                .append(tag.location().getPath()).append(' '));
        return text.toString();
    }

    private String modsText(ItemStack stack) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String namespace = key == null ? "" : key.getNamespace();
        return namespace + " " + modDisplayName(namespace);
    }

    private static String modDisplayName(String namespace) {
        if (namespace == null || namespace.isEmpty()) {
            return "";
        }
        return ModList.get().getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .orElse(namespace);
    }

    private String itemName(int real) {
        ItemStack stack = this.container.getItem(real);
        if (stack.isEmpty()) {
            return "";
        }
        String localized = this.clientDisplayName(real);
        return localized != null ? localized : stack.getHoverName().getString();
    }

    private String itemModName(int real) {
        ItemStack stack = this.container.getItem(real);
        if (stack.isEmpty()) {
            return "";
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return modDisplayName(key == null ? "" : key.getNamespace());
    }

    private Comparator<Integer> viewComparator() {
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.PRIMARY);
        Comparator<Integer> primary = switch (this.sortMode) {
            case NAME -> (a, b) -> collator.compare(this.itemName(a), this.itemName(b));
            case MOD -> (a, b) -> collator.compare(this.itemModName(a), this.itemModName(b));
            default -> (a, b) -> Integer.compare(this.container.getAmount(a), this.container.getAmount(b));
        };
        if (this.sortDescending) {
            primary = primary.reversed();
        }
        // Ties always fall back to the name so equal amounts or one mod stay readable.
        return primary.thenComparing((a, b) -> collator.compare(this.itemName(a), this.itemName(b)))
                .thenComparingInt(Integer::intValue);
    }

    /**
     * Rebuilds the visible order from the real chest contents. While Shift freezes the grid the
     * previous order is kept (ghost slots included) so the slot under the cursor never moves.
     */
    private void refreshView() {
        int total = this.container.getContainerSize();
        List<QueryToken> tokens = parseQuery(this.query);
        List<Integer> order = new ArrayList<>();
        if (this.container.isFrozen()) {
            boolean[] seen = new boolean[total];
            for (int real : this.viewOrder) {
                if (real >= 0 && real < total && !seen[real]) {
                    seen[real] = true;
                    if (this.matchesQuery(real, tokens)) {
                        order.add(real);
                    }
                }
            }
            for (int real = 0; real < total; real++) {
                if (!seen[real] && this.matchesQuery(real, tokens)) {
                    order.add(real);
                }
            }
        } else {
            for (int real = 0; real < total; real++) {
                if (this.matchesQuery(real, tokens)) {
                    order.add(real);
                }
            }
            order.sort(this.viewComparator());
        }
        int[] next = new int[order.size()];
        for (int i = 0; i < next.length; i++) {
            next[i] = order.get(i);
        }
        this.viewOrder = next;
        this.window.setOrder(next);
        this.clampScroll();
        this.viewDirty = false;
    }

    public int getScrollRow() {
        return this.scrollRow;
    }

    /** Called on both ends: the client from its wheel, the server from the scroll packet. */
    public void setScrollRow(int row) {
        int clamped = Mth.clamp(row, 0, this.getMaxScrollRow());
        if (clamped == this.scrollRow) {
            return;
        }
        this.scrollRow = clamped;
        this.window.setOffset(clamped * COLUMNS);
        if (this.player instanceof ServerPlayer) {
            // Nudge the item sync so the client is told what the new slice holds right away.
            this.broadcastChanges();
        }
    }

    /** @return whether the caster is holding Shift in the window right now. */
    public boolean isShiftHeld() {
        return this.shiftHeld;
    }

    /**
     * Freezes the chest while the caster holds Shift and thaws it when the key is let go.
     *
     * <p>Frozen: a slot emptied by a take keeps its picture (the screen draws a zero next to it), the
     * grid is not compacted or sorted, and a worker's delivery is filed without re-sorting. That is
     * what makes it possible to shift-click the same slot until it is empty - the chest used to sort
     * itself after every take, so the slot under the cursor was a different item each click.
     * Thawed: the ghosts are dropped, the chest compacts and sorts, and the client is sent the result.
     * Closing the window always thaws it, so a caster who walks away mid-hold still gets a tidy chest.</p>
     */
    public void setShiftHeld(boolean held) {
        if (this.shiftHeld == held) {
            return;
        }
        this.shiftHeld = held;
        if (this.player.level().isClientSide) {
            return;
        }
        this.container.setFrozen(held);
        if (!held) {
            this.viewDirty = true;
            this.container.compactAndSort();
            this.broadcastChanges();
        }
    }

    /** Real chest slot a window slot currently points at. */
    private int realSlot(int windowSlot) {
        return this.window.realSlot(windowSlot);
    }

    /**
     * Pulls the window back inside the chest if the chest has shrunk under it. Taking items out
     * compacts and sorts the chest, which can drop its trailing empty rows while the caster is still
     * scrolled down to them; the window would then look at slots past the end of the grid and the
     * read would throw out of the player tick (and get the caster kicked by Neruina). This is cheap,
     * so it runs before every sync rather than only after the paths that can shrink the chest.
     */
    private void clampScroll() {
        this.scrollRow = Mth.clamp(this.scrollRow, 0, this.getMaxScrollRow());
        this.window.setOffset(this.scrollRow * COLUMNS);
    }

    /**
     * Server side: walks the chest templates after a change and asks the client to localize every
     * template it has not seen yet. Templates keep their entry id across sorting and compaction, so
     * an item that only moved to another slot keeps its localized name without a new round trip.
     */
    private void syncChestTemplates() {
        if (this.clientSide) {
            return;
        }
        int revision = this.container.getRevision();
        if (revision == this.lastTemplateRevision) {
            return;
        }
        this.lastTemplateRevision = revision;
        int total = this.container.getContainerSize();
        int[] entries = new int[total];
        Set<Integer> usedIds = new HashSet<>();
        List<Integer> newIds = new ArrayList<>();
        List<ItemStack> newStacks = new ArrayList<>();
        for (int slot = 0; slot < total; slot++) {
            ItemStack template = this.container.getTemplate(slot);
            if (template.isEmpty()) {
                continue;
            }
            int id = 0;
            for (Map.Entry<Integer, ItemStack> entry : this.entryTemplates.entrySet()) {
                if (ItemStack.isSameItemSameTags(entry.getValue(), template)) {
                    id = entry.getKey();
                    break;
                }
            }
            if (id == 0) {
                id = this.nextEntryId++;
                ItemStack copy = template.copy();
                copy.setCount(1);
                this.entryTemplates.put(id, copy);
                this.clientNames.remove(id);
                this.clientDescriptions.remove(id);
                newIds.add(id);
                newStacks.add(copy);
            }
            entries[slot] = id;
            usedIds.add(id);
        }
        this.entryTemplates.keySet().removeIf(id -> !usedIds.contains(id));
        this.clientNames.keySet().removeIf(id -> !usedIds.contains(id));
        this.clientDescriptions.keySet().removeIf(id -> !usedIds.contains(id));
        this.slotEntries = entries;
        if (!newIds.isEmpty()) {
            this.lastTextsRequestTick = this.player.level().getGameTime();
            this.sendTemplateRequest(newIds, newStacks);
        }
    }

    /** Re-asks for still-unlocalized templates once a second, in case the first packet came too early. */
    private void resendPendingTemplateRequests() {
        if (this.clientSide || this.entryTemplates.isEmpty()) {
            return;
        }
        long now = this.player.level().getGameTime();
        if (now - this.lastTextsRequestTick < 20L) {
            return;
        }
        List<Integer> ids = new ArrayList<>();
        List<ItemStack> stacks = new ArrayList<>();
        for (Map.Entry<Integer, ItemStack> entry : this.entryTemplates.entrySet()) {
            if (!this.clientNames.containsKey(entry.getKey())) {
                ids.add(entry.getKey());
                stacks.add(entry.getValue());
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        this.lastTextsRequestTick = now;
        this.sendTemplateRequest(ids, stacks);
    }

    private void sendTemplateRequest(List<Integer> ids, List<ItemStack> stacks) {
        if (!(this.player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        int[] idArray = new int[ids.size()];
        ItemStack[] stackArray = new ItemStack[stacks.size()];
        for (int i = 0; i < idArray.length; i++) {
            idArray[i] = ids.get(i);
            stackArray[i] = stacks.get(i);
        }
        PacketHandler.sendToPlayer(new ClientboundSupplyChestContentsPacket(
                this.containerId, idArray, stackArray), serverPlayer);
    }

    /**
     * Server side: receives the caster's localized display names and tooltips for template entries.
     * Values are clamped; ids the menu no longer knows are ignored. Triggers a view rebuild so search
     * and name sorting use the client's language.
     */
    public void applyClientTexts(int[] ids, String[] names, String[] descriptions) {
        if (this.clientSide || ids == null) {
            return;
        }
        boolean changed = false;
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            if (!this.entryTemplates.containsKey(id)) {
                continue;
            }
            if (names != null && i < names.length && names[i] != null) {
                String name = clip(names[i], 256);
                if (!name.equals(this.clientNames.put(id, name))) {
                    changed = true;
                }
            }
            if (descriptions != null && i < descriptions.length && descriptions[i] != null) {
                String desc = clip(descriptions[i], 2048);
                if (!desc.equals(this.clientDescriptions.put(id, desc))) {
                    changed = true;
                }
            }
        }
        if (changed) {
            this.viewDirty = true;
        }
    }

    private static String clip(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }

    @Override
    public void broadcastChanges() {
        if (this.pendingRowsReopen) {
            if (this.player instanceof ServerPlayer serverPlayer
                    && serverPlayer.containerMenu == this) {
                if (!this.getCarried().isEmpty()) {
                    return;
                }
                this.pendingRowsReopen = false;
                openScreen(serverPlayer, this.container, this.pendingVisibleRows,
                        this.query, this.sortMode, this.sortDescending);
                return;
            }
            this.pendingRowsReopen = false;
        }
        if (!this.clientSide) {
            this.syncChestTemplates();
            this.resendPendingTemplateRequests();
            int[] amounts = this.container.snapshotAmounts();
            if (this.viewDirty || this.lastViewAmounts == null
                    || !Arrays.equals(amounts, this.lastViewAmounts)) {
                this.refreshView();
                this.lastViewAmounts = amounts;
            }
        }
        this.clampScroll();
        super.broadcastChanges();
        if (!this.clientSide && this.player instanceof ServerPlayer serverPlayer) {
            int[] windowAmounts = this.snapshotWindowAmounts();
            int resultRows = this.getTotalRows();
            if (!Arrays.equals(windowAmounts, this.syncedWindowAmounts)
                    || resultRows != this.syncedResultRows) {
                PacketHandler.sendToPlayer(new ClientboundSupplyChestPacket(
                        this.containerId, windowAmounts, resultRows), serverPlayer);
                this.syncedWindowAmounts = windowAmounts;
                this.syncedResultRows = resultRows;
            }
        }
    }

    /** Amounts of the currently shown window slots, aligned one-to-one with the window. */
    private int[] snapshotWindowAmounts() {
        int[] amounts = new int[this.windowSize];
        for (int i = 0; i < this.windowSize; i++) {
            int real = this.window.realSlot(i);
            if (real >= 0) {
                amounts[i] = this.container.getAmount(real);
            }
        }
        return amounts;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    /** Whether this caster is currently in a borrowed clone body and may put things into the chest. */
    private boolean canDeposit() {
        return SenriganPossessionLock.isPossessing(this.player);
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < this.windowSize) {
            switch (clickType) {
                case PICKUP -> {
                    if (this.canDeposit() && !this.getCarried().isEmpty()) {
                        this.putFromHand(slotId, button);
                    } else {
                        this.takeFromWindow(slotId, button);
                    }
                }
                case QUICK_MOVE -> this.takeFromChest(slotId);
                case THROW -> this.throwFromChest(slotId, button, player);
                case SWAP -> {
                    if (this.canDeposit()) {
                        this.putFromHotbar(slotId, button);
                    }
                }
                default -> {
                    // Dragging, creative clones: all of them could put something in; only ordinary
                    // clicks, shift-clicks and hotbar swaps deposit while possessing a clone.
                }
            }
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index >= 0 && index < this.windowSize) {
            this.takeFromChest(index);
        } else if (index >= this.windowSize && index < this.slots.size()) {
            if (this.canDeposit()) {
                this.putFromInventory(index);
            } else {
                // A shift-click in the caster's own inventory just shuffles it about; it never
                // reaches the chest, which is take-only outside a possessed clone.
                this.moveWithinInventory(index);
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) {
            // Closing always thaws the chest, even if the caster walked away still holding Shift.
            this.shiftHeld = false;
            this.container.setFrozen(false);
            this.container.compactAndSort();
        }
        this.container.stopOpen(player);
    }

    /**
     * Takes from a chest slot into the caster's hand. Unlike a vanilla chest there is no putting
     * back: a click with a stack already in hand only tops it up when it is the same kind and
     * still below one stack of that item (16 for pearls, 64 for blocks, 1 for tools).
     */
    private void takeFromWindow(int windowSlot, int button) {
        int real = this.realSlot(windowSlot);
        int amount = this.container.getAmount(real);
        if (amount <= 0) {
            return;
        }
        ItemStack template = this.container.getItem(real);
        ItemStack carried = this.getCarried();
        int limit = carryLimit(template);
        if (carried.isEmpty()) {
            int take = button == 0 ? Math.min(amount, limit) : 1;
            ItemStack taken = template.copy();
            taken.setCount(take);
            this.setCarried(taken);
            this.container.addAmount(real, -take);
        } else if (SupplyChestContainer.sameKind(template, carried) && carried.getCount() < limit) {
            int take = button == 0 ? Math.min(amount, limit - carried.getCount()) : 1;
            if (take > 0) {
                carried.grow(take);
                this.container.addAmount(real, -take);
                this.setCarried(carried);
            }
        }
        if (!this.player.level().isClientSide) {
            // Held Shift keeps the grid still: the emptied slot stays where it is (showing zero) and
            // the chest is compacted and sorted only when the key is let go.
            if (!this.shiftHeld) {
                this.container.compactAndSort();
            }
            this.broadcastChanges();
        }
    }

    /**
     * Puts the stack in hand into a chest slot. Only reachable while the caster wears a
     * Senrigan-possessed clone body; the server performs the move and syncs the result back.
     */
    private void putFromHand(int windowSlot, int button) {
        if (this.player.level().isClientSide) {
            return;
        }
        ItemStack carried = this.getCarried();
        if (carried.isEmpty() || SenriganSightAbility.isBorrowedCopy(carried)) {
            return;
        }
        int requested = button == 0 ? carried.getCount() : 1;
        if (this.depositIntoSlot(this.realSlot(windowSlot), carried, requested) <= 0) {
            return;
        }
        this.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
        this.afterDeposit();
    }

    /** Number-key swap: puts the selected hotbar stack into a chest slot while possessing. */
    private void putFromHotbar(int windowSlot, int hotbarIndex) {
        if (this.player.level().isClientSide || hotbarIndex < 0 || hotbarIndex > 8) {
            return;
        }
        ItemStack hotbar = this.player.getInventory().getItem(hotbarIndex);
        if (hotbar.isEmpty() || SenriganSightAbility.isBorrowedCopy(hotbar)) {
            return;
        }
        if (this.depositIntoSlot(this.realSlot(windowSlot), hotbar, hotbar.getCount()) <= 0) {
            return;
        }
        this.player.getInventory().setChanged();
        this.afterDeposit();
    }

    /** Shift-click from the caster's inventory into the chest while possessing. */
    private void putFromInventory(int index) {
        if (this.player.level().isClientSide) {
            return;
        }
        Slot slot = this.slots.get(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty() || SenriganSightAbility.isBorrowedCopy(stack)) {
            return;
        }
        ItemStack leftover = this.container.insert(stack);
        int moved = stack.getCount() - leftover.getCount();
        if (moved <= 0) {
            return;
        }
        stack.setCount(leftover.getCount());
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (!this.shiftHeld) {
            this.container.compactAndSort();
        }
        this.broadcastChanges();
    }

    /**
     * Moves up to {@code requested} of {@code source} into one chest slot.
     *
     * @return how many items were actually moved.
     */
    private int depositIntoSlot(int real, ItemStack source, int requested) {
        if (source.isEmpty() || SenriganSightAbility.isBorrowedCopy(source)
                || real < 0 || real >= this.container.getContainerSize()
                || !this.container.allowsInsertAt(real)) {
            return 0;
        }
        int amount = this.container.getAmount(real);
        if (amount > 0 && !SupplyChestContainer.sameKind(this.container.getItem(real), source)) {
            return 0;
        }
        if (amount <= 0) {
            ItemStack ghost = this.container.getItem(real);
            if (this.container.isFrozen() && !ghost.isEmpty()
                    && !SupplyChestContainer.sameKind(ghost, source)) {
                return 0;
            }
        }
        int room = MAX_AMOUNT - amount;
        int move = Math.min(room, requested);
        if (move <= 0) {
            return 0;
        }
        if (amount > 0) {
            this.container.addAmount(real, move);
        } else {
            this.container.setEntry(real, source, move);
        }
        source.shrink(move);
        return move;
    }

    private void afterDeposit() {
        if (!this.shiftHeld) {
            this.container.compactAndSort();
        }
        this.broadcastChanges();
    }

    /**
     * Shift-click from a chest slot: moves one stack of the item (its own max stack size, not
     * always 64) into the caster's inventory, filling matching stacks first.
     */
    private void takeFromChest(int windowSlot) {
        int real = this.realSlot(windowSlot);
        int amount = this.container.getAmount(real);
        if (amount <= 0) {
            return;
        }
        ItemStack template = this.container.getItem(real);
        int remaining = Math.min(amount, carryLimit(template));
        int moved = 0;
        for (int i = this.windowSize; i < this.slots.size() && remaining > 0; i++) {
            Slot slot = this.slots.get(i);
            ItemStack inv = slot.getItem();
            if (inv.isEmpty() || !SupplyChestContainer.sameKind(inv, template)) {
                continue;
            }
            int space = Math.min(slot.getMaxStackSize(), inv.getMaxStackSize()) - inv.getCount();
            if (space <= 0) {
                continue;
            }
            int move = Math.min(space, remaining);
            inv.grow(move);
            slot.setChanged();
            remaining -= move;
            moved += move;
        }
        for (int i = this.windowSize; i < this.slots.size() && remaining > 0; i++) {
            Slot slot = this.slots.get(i);
            if (!slot.getItem().isEmpty()) {
                continue;
            }
            int move = Math.min(Math.min(slot.getMaxStackSize(), template.getMaxStackSize()), remaining);
            ItemStack placed = template.copy();
            placed.setCount(move);
            slot.set(placed);
            remaining -= move;
            moved += move;
        }
        if (moved > 0) {
            this.container.addAmount(real, -moved);
        }
        if (!this.player.level().isClientSide && moved > 0) {
            if (!this.shiftHeld) {
                this.container.compactAndSort();
            }
            this.broadcastChanges();
        }
    }

    /** Throws one item, or one stack of the item with the right button, out of a chest slot. */
    private void throwFromChest(int windowSlot, int button, Player player) {
        int real = this.realSlot(windowSlot);
        int amount = this.container.getAmount(real);
        if (amount <= 0) {
            return;
        }
        ItemStack template = this.container.getItem(real);
        int drop = button == 1 ? Math.min(amount, carryLimit(template)) : 1;
        ItemStack stack = template.copy();
        stack.setCount(drop);
        player.drop(stack, false);
        this.container.addAmount(real, -drop);
        if (!this.player.level().isClientSide) {
            // Held Shift keeps the grid still: the emptied slot stays where it is (showing zero) and
            // the chest is compacted and sorted only when the key is let go.
            if (!this.shiftHeld) {
                this.container.compactAndSort();
            }
            this.broadcastChanges();
        }
    }

    /** Shuffles a stack between the caster's main inventory and their hotbar, the usual shift-click. */
    private void moveWithinInventory(int index) {
        Slot slot = this.slots.get(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return;
        }
        int mainStart = this.windowSize;
        int hotbarStart = mainStart + 27;
        boolean moved;
        if (index < hotbarStart) {
            moved = this.moveItemStackTo(stack, hotbarStart, this.slots.size(), false);
        } else {
            moved = this.moveItemStackTo(stack, mainStart, hotbarStart, false);
        }
        if (moved) {
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
    }

    /** A chest slot: holds up to {@link #MAX_AMOUNT} of one item. */
    public static class SupplyChestSlot extends Slot {

        public SupplyChestSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public int getMaxStackSize() {
            return MAX_AMOUNT;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return MAX_AMOUNT;
        }
    }

    /** The amount badge: a plain number, since a slot never holds more than {@link #MAX_AMOUNT}. */
    public static String formatAmount(int amount) {
        return Integer.toString(amount);
    }
}

