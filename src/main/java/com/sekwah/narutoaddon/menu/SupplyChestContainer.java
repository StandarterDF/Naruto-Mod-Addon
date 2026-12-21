package com.sekwah.narutoaddon.menu;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The caster's supply chest, the one place the harvest of their worker clones ends up.
 *
 * <p>It is not a block and there is only ever one per caster: the whole thing lives in the caster's
 * own data, so a worker can drop into it from any distance without a chunk being loaded.</p>
 *
 * <p>The chest starts at {@link #MIN_SIZE} slots - three rows, what the window shows at once - and
 * its slot count grows with the caster's mastery of the storage technique: a row is added as the
 * mastery rises, reaching {@link #MAX_FINITE_ROWS} rows ({@code 243} slots) at
 * {@link #FULL_FINITE_PERCENT} percent and becoming unlimited from {@link #UNLIMITED_PERCENT}
 * percent on. {@link #insert(ItemStack)} only uses slots inside the current capacity. If a death
 * lowers the mastery and the capacity shrinks, the grid is never cut below the last occupied slot:
 * existing items stay untouched and can still be taken out, only new deposits into slots past the
 * lowered capacity are refused. The window onto it only ever shows
 * {@link SupplyChestMenu#MAX_VISIBLE_ROWS} rows and was built at that height from the start, so the
 * extra rows wait out of sight until the caster scrolls down to them.</p>
 *
 * <p>A slot does not hold a vanilla stack. Vanilla writes a stack's size as a single byte, so a slot
 * could never hold more than one hundred and twenty-seven of anything. Instead every slot keeps a
 * count-one <em>template</em> of the item plus its own amount, which can go up to
 * {@link #MAX_AMOUNT}. The template is what vanilla syncs (a harmless stack of one), while the
 * amounts travel over the chest's own packet.</p>
 */
public class SupplyChestContainer implements Container {

    /** The chest is a nine wide grid; every row has nine slots. */
    public static final int COLUMNS = 9;

    /**
     * Three rows by default: exactly what the window shows at once, so an empty chest has no
     * scrollbar. Every row a worker fills past these is reached by scrolling, which the window
     * already does; see {@code SupplyChestMenu}.
     */
    public static final int MIN_SIZE = COLUMNS * 3;

    /** Default rows, the minimum the chest ever shows. */
    public static final int MIN_ROWS = MIN_SIZE / COLUMNS;

    /** The finite grid reaches this many rows at {@link #FULL_FINITE_PERCENT} mastery. */
    public static final int MAX_FINITE_ROWS = 27;

    /** At this mastery percent the chest has all {@code 27} rows, {@code 243} slots. */
    public static final int FULL_FINITE_PERCENT = 74;

    /** From this mastery percent on the chest has no slot limit. */
    public static final int UNLIMITED_PERCENT = 75;

    /** How much of one item a single slot can hold. */
    public static final int MAX_AMOUNT = 256;

    private static final String ITEMS_TAG = "Items";
    private static final String SLOT_TAG = "Slot";
    private static final String AMOUNT_TAG = "Amount";
    private static final String ITEM_TAG = "Item";
    private static final String SIZE_TAG = "Size";
    private static final String VIEW_ROWS_TAG = "ViewRows";

    private int size;
    private NonNullList<ItemStack> items;
    private int[] amounts;

    /**
     * How many slots may currently receive items. It is derived from the caster's mastery of the
     * storage technique, so it can rise and (on death decay) fall; {@link #size} may be larger when
     * old items live past the lowered limit and must never be truncated while they are there.
     * {@link Integer#MAX_VALUE} means unlimited.
     */
    private int capacity = MIN_SIZE;
    private int preferredVisibleRows = SupplyChestMenu.DEFAULT_VISIBLE_ROWS;

    /**
     * Set while the caster holds Shift inside the open window. A frozen chest keeps the picture of a
     * slot that was emptied (with a zero badge) instead of dropping it, and does not re-sort itself
     * when a worker delivers: the grid must not move under the cursor while the caster is working
     * through it. The ghosts are cleared by {@link #sort()} the moment the window thaws.
     */
    private boolean frozen;

    /**
     * Bumped on every change of a slot's template or amount. The menu compares it to know when it has
     * to look for changed item templates and send them to the client for localized search names.
     */
    private int revision;

    public SupplyChestContainer(int size) {
        this.resize(roundUp(size));
    }

    /** Rounds a slot count up to a whole number of rows, never below the default. */
    private static int roundUp(int size) {
        int clamped = Math.max(MIN_SIZE, size);
        return (clamped + COLUMNS - 1) / COLUMNS * COLUMNS;
    }

    /**
     * How many slots a chest may accept at a given mastery percentage (the rounded percentage shown
     * on the technique row). Linear in whole rows: {@code 0 %} is {@code 27} slots, {@code 74 %} is
     * {@code 243} slots, and from {@code 75 %} on the limit is gone ({@link Integer#MAX_VALUE}).
     */
    public static int capacityForPercent(int percent) {
        if (percent >= UNLIMITED_PERCENT) {
            return Integer.MAX_VALUE;
        }
        int clamped = Math.max(0, Math.min(FULL_FINITE_PERCENT, percent));
        int span = MAX_FINITE_ROWS - MIN_ROWS;
        int rows = MIN_ROWS + (int) Math.floor(span * (clamped / (double) FULL_FINITE_PERCENT));
        rows = Math.max(MIN_ROWS, Math.min(MAX_FINITE_ROWS, rows));
        return rows * COLUMNS;
    }

    /**
     * Applies the current allowed slot count. Increasing it opens the extra rows right away; a
     * decrease never deletes or hides stored items - the grid stays tall enough for the last
     * occupied slot, so old items remain reachable for taking.
     */
    public void setCapacity(int allowedSlots) {
        this.capacity = allowedSlots >= Integer.MAX_VALUE ? Integer.MAX_VALUE
                : roundUp(Math.max(MIN_SIZE, allowedSlots));
        int needed = Math.max(this.minGridSize(), this.lastNonEmptySlot() + 1);
        int target = roundUp(needed);
        if (target != this.size) {
            this.resize(target);
        }
    }

    /**
     * Visible grid floor: the open capacity while finite, the largest finite grid once unlimited so
     * crossing 75 % does not make the empty rows suddenly disappear; unlimited growth continues on
     * top of it as new kinds of items arrive.
     */
    private int minGridSize() {
        return this.capacity == Integer.MAX_VALUE ? MAX_FINITE_ROWS * COLUMNS
                : Math.max(MIN_SIZE, this.capacity);
    }

    /** The largest number of slots currently open for deposits; {@link Integer#MAX_VALUE} if unlimited. */
    public int getCapacity() {
        return this.capacity;
    }

    /** Whether a real slot lies inside the current deposit limit (taking is allowed past it). */
    public boolean allowsInsertAt(int slot) {
        return slot >= 0 && slot < this.capacity;
    }

    /** Index of the last slot holding anything, or {@code -1} when the chest is empty. */
    private int lastNonEmptySlot() {
        for (int slot = this.size - 1; slot >= 0; slot--) {
            if (this.amounts[slot] > 0 && !this.items.get(slot).isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    /** Rebuilds the grid at a new size, keeping whatever the old slots held. */
    private void resize(int newSize) {
        NonNullList<ItemStack> newItems = NonNullList.withSize(newSize, ItemStack.EMPTY);
        int[] newAmounts = new int[newSize];
        if (this.items != null) {
            int keep = Math.min(this.size, newSize);
            for (int slot = 0; slot < keep; slot++) {
                newItems.set(slot, this.items.get(slot));
                newAmounts[slot] = this.amounts[slot];
            }
        }
        this.size = newSize;
        this.items = newItems;
        this.amounts = newAmounts;
        this.revision++;
    }

    /**
     * Grows the grid to hold at least {@code size} slots. The client follows the server's chest with
     * this as it fills up, so scrolling down to a freshly added row always lands on a slot that
     * really exists on both ends rather than reading past the end of the grid.
     */
    public void ensureSize(int size) {
        int target = roundUp(size);
        if (target != this.size) {
            this.resize(target);
        }
    }

    /**
     * Compacts and sorts the chest: sorts the contents (most numerous first, then by name), then
     * shrinks the grid down to the smallest number of rows that still holds everything, never below
     * {@link #MIN_SIZE}. Empty trailing rows are dropped so the grid hugs its contents.
     */
    public void compactAndSort() {
        this.sort();
        int lastNonEmpty = this.lastNonEmptySlot();
        int needed = Math.max(this.minGridSize(), roundUp(lastNonEmpty + 1));
        if (needed < this.size) {
            this.resize(needed);
        }
    }

    /** Adds one row of empty slots while the current capacity allows it. */
    public boolean grow() {
        int next = this.size + COLUMNS;
        if (this.capacity != Integer.MAX_VALUE) {
            next = Math.min(next, this.capacity);
        }
        if (next <= this.size) {
            return false;
        }
        this.resize(next);
        return true;
    }

    /**
     * Whether a slot number addresses the grid. The window scrolls over the chest, so a slot past
     * the end must read as empty rather than throw: the chest can shrink under a window that was
     * scrolled further down, and an exception there would take the whole player tick with it.
     */
    private boolean inRange(int slot) {
        return slot >= 0 && slot < this.size;
    }

    public int getAmount(int slot) {
        return this.inRange(slot) ? this.amounts[slot] : 0;
    }

    /** Monotonic change counter for templates and amounts; see {@link #revision}. */
    public int getRevision() {
        return this.revision;
    }

    /**
     * The count-one item template of a slot, even when the slot's amount is zero (a frozen ghost keeps
     * its picture). Used to tell the client which item kinds are in the chest for localized search.
     */
    public ItemStack getTemplate(int slot) {
        return this.inRange(slot) ? this.items.get(slot) : ItemStack.EMPTY;
    }

    /** How many rows the owner chose to see at once; kept on the chest so reopening remembers it. */
    public int getPreferredVisibleRows() {
        return this.preferredVisibleRows;
    }

    public void setPreferredVisibleRows(int rows) {
        this.preferredVisibleRows = SupplyChestMenu.clampVisibleRows(rows);
    }

    /** A copy of every slot's amount, for the sync packet. */
    public int[] snapshotAmounts() {
        return this.amounts.clone();
    }

    /** Adds to (or takes from) a slot's amount, keeping its item template. */
    public void addAmount(int slot, int delta) {
        if (!this.inRange(slot)) {
            return;
        }
        this.setEntry(slot, this.items.get(slot), this.amounts[slot] + delta);
    }

    /** Freezes or thaws the grid for the caster's Shift key; see {@link #frozen}. */
    public void setFrozen(boolean frozen) {
        this.frozen = frozen;
    }

    public boolean isFrozen() {
        return this.frozen;
    }

    /** Writes one slot from a template (its own count is ignored) and an amount. */
    public void setEntry(int slot, ItemStack template, int amount) {
        if (!this.inRange(slot)) {
            return;
        }
        if (amount <= 0 || template.isEmpty()) {
            if (this.frozen && !template.isEmpty()) {
                // Empty slot, frozen window: keep the picture (a count-one template) so the screen
                // can draw the item with a zero next to it until the caster lets go.
                ItemStack ghost = template.copy();
                ghost.setCount(1);
                this.items.set(slot, ghost);
            } else {
                this.items.set(slot, ItemStack.EMPTY);
            }
            this.amounts[slot] = 0;
        } else {
            ItemStack copy = template.copy();
            copy.setCount(1);
            this.items.set(slot, copy);
            this.amounts[slot] = Math.min(amount, MAX_AMOUNT);
        }
        this.revision++;
    }

    /**
     * Merges a stack into the chest: matching items first, then empty slots, growing the grid by a
     * row whenever it runs out of room.
     *
     * @return what did not fit, or an empty stack when it all went in.
     */
    public ItemStack insert(ItemStack stack) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack remaining = stack.copy();
        int limit = Math.min(this.size, this.capacity);
        this.mergeWithExisting(remaining, limit);
        this.fillEmptySlots(remaining, limit);
        while (!remaining.isEmpty() && this.grow()) {
            limit = Math.min(this.size, this.capacity);
            this.mergeWithExisting(remaining, limit);
            this.fillEmptySlots(remaining, limit);
        }
        if (!this.frozen) {
            // A delivery during a frozen window is filed into the first free slot and sorted when the
            // caster lets go: sorting now would move the grid under their cursor.
            this.sort();
        }
        this.revision++;
        return remaining;
    }

    /** Tops up the slots already holding the same item, only inside the deposit limit. */
    private void mergeWithExisting(ItemStack remaining, int limit) {
        for (int slot = 0; slot < limit && !remaining.isEmpty(); slot++) {
            if (this.amounts[slot] <= 0 || !sameKind(this.items.get(slot), remaining)) {
                continue;
            }
            int space = MAX_AMOUNT - this.amounts[slot];
            if (space <= 0) {
                continue;
            }
            int moved = Math.min(space, remaining.getCount());
            this.amounts[slot] += moved;
            remaining.shrink(moved);
        }
    }

    /** Opens new slots for whatever is left over, only inside the deposit limit. */
    private void fillEmptySlots(ItemStack remaining, int limit) {
        for (int slot = 0; slot < limit && !remaining.isEmpty(); slot++) {
            if (this.amounts[slot] > 0) {
                continue;
            }
            if (this.frozen && !this.items.get(slot).isEmpty()) {
                // A slot the caster just emptied keeps its picture while the window is held; filing a
                // delivery into it would put a new item under their cursor.
                continue;
            }
            int moved = Math.min(MAX_AMOUNT, remaining.getCount());
            ItemStack template = remaining.copy();
            template.setCount(1);
            this.items.set(slot, template);
            this.amounts[slot] = moved;
            remaining.shrink(moved);
        }
    }

    /** The same item with the same tag; the amount is not part of it. */
    public static boolean sameKind(ItemStack a, ItemStack b) {
        return !a.isEmpty() && !b.isEmpty()
                && a.getItem() == b.getItem()
                && Objects.equals(a.getTag(), b.getTag());
    }

    @Override
    public int getContainerSize() {
        return this.size;
    }

    @Override
    public boolean isEmpty() {
        for (int amount : this.amounts) {
            if (amount > 0) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        if (!this.inRange(slot)) {
            return ItemStack.EMPTY;
        }
        if (this.amounts[slot] > 0) {
            return this.items.get(slot);
        }
        // A frozen chest still shows the item of a slot that was emptied, with a zero next to it.
        return this.frozen ? this.items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (!this.inRange(slot)) {
            return ItemStack.EMPTY;
        }
        int taken = Math.min(amount, this.amounts[slot]);
        if (taken <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack result = this.items.get(slot).copy();
        result.setCount(taken);
        this.setEntry(slot, this.items.get(slot), this.amounts[slot] - taken);
        return result;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (!this.inRange(slot) || this.amounts[slot] <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack result = this.items.get(slot).copy();
        result.setCount(this.amounts[slot]);
        this.items.set(slot, ItemStack.EMPTY);
        this.amounts[slot] = 0;
        this.revision++;
        return result;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        this.setEntry(slot, stack, stack.isEmpty() ? 0 : stack.getCount());
    }

    @Override
    public void setChanged() {
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void clearContent() {
        for (int slot = 0; slot < this.size; slot++) {
            this.items.set(slot, ItemStack.EMPTY);
            this.amounts[slot] = 0;
        }
        this.revision++;
    }

    /** Merges stacks of the same kind into the room they have, up to the per-slot cap. */
    private void mergeSameKind() {
        for (int from = 0; from < this.size; from++) {
            if (this.amounts[from] <= 0 || this.items.get(from).isEmpty()) continue;
            for (int to = 0; to < this.size && this.amounts[from] > 0; to++) {
                if (to == from || this.amounts[to] <= 0 || this.items.get(to).isEmpty()) continue;
                if (!sameKind(this.items.get(from), this.items.get(to))) continue;
                int space = MAX_AMOUNT - this.amounts[to];
                if (space <= 0) continue;
                int moved = Math.min(space, this.amounts[from]);
                this.amounts[to] += moved;
                this.amounts[from] -= moved;
                if (this.amounts[from] <= 0) {
                    this.items.set(from, ItemStack.EMPTY);
                    this.amounts[from] = 0;
                }
            }
        }
    }

    /**
     * Auto-sorts the chest: most numerous stacks first, then by item name when the counts match.
     * Empty slots are pushed to the end.
     */
    public void sort() {
        this.mergeSameKind();
        List<Map.Entry<ItemStack, Integer>> entries = new ArrayList<>();
        for (int slot = 0; slot < this.size; slot++) {
            if (this.amounts[slot] > 0 && !this.items.get(slot).isEmpty()) {
                entries.add(Map.entry(this.items.get(slot).copy(), this.amounts[slot]));
            }
        }
        entries.sort((a, b) -> {
            int byAmount = Integer.compare(b.getValue(), a.getValue());
            if (byAmount != 0) {
                return byAmount;
            }
            return a.getKey().getHoverName().getString()
                    .compareToIgnoreCase(b.getKey().getHoverName().getString());
        });
        this.clearContent();
        int slot = 0;
        for (Map.Entry<ItemStack, Integer> entry : entries) {
            if (slot >= this.size) {
                break;
            }
            this.setEntry(slot, entry.getKey(), entry.getValue());
            slot++;
        }
    }

    @Override
    public int getMaxStackSize() {
        return MAX_AMOUNT;
    }

    public void save(CompoundTag tag) {
        tag.putInt(SIZE_TAG, this.size);
        tag.putInt(VIEW_ROWS_TAG, this.preferredVisibleRows);
        ListTag list = new ListTag();
        for (int slot = 0; slot < this.size; slot++) {
            if (this.amounts[slot] <= 0 || this.items.get(slot).isEmpty()) {
                continue;
            }
            CompoundTag entry = new CompoundTag();
            entry.putInt(SLOT_TAG, slot);
            entry.putInt(AMOUNT_TAG, this.amounts[slot]);
            entry.put(ITEM_TAG, this.items.get(slot).save(new CompoundTag()));
            list.add(entry);
        }
        tag.put(ITEMS_TAG, list);
    }

    public void load(CompoundTag tag) {
        if (tag.contains(VIEW_ROWS_TAG)) {
            this.preferredVisibleRows = SupplyChestMenu.clampVisibleRows(tag.getInt(VIEW_ROWS_TAG));
        }
        ListTag list = tag.getList(ITEMS_TAG, Tag.TAG_COMPOUND);
        int needed = tag.contains(SIZE_TAG) ? tag.getInt(SIZE_TAG) : MIN_SIZE;
        for (int i = 0; i < list.size(); i++) {
            needed = Math.max(needed, list.getCompound(i).getInt(SLOT_TAG) + 1);
        }
        this.resize(roundUp(needed));
        this.clearContent();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getInt(SLOT_TAG);
            if (slot < 0 || slot >= this.size) {
                continue;
            }
            this.setEntry(slot, ItemStack.of(entry.getCompound(ITEM_TAG)), entry.getInt(AMOUNT_TAG));
        }
    }

    /**
     * Reads the plain container list an earlier build wrote ({@code SimpleContainer#createTag}):
     * each entry is a whole item stack with a {@code Slot}, so its count becomes the amount.
     */
    public void loadLegacy(ListTag list) {
        int needed = MIN_SIZE;
        for (int i = 0; i < list.size(); i++) {
            needed = Math.max(needed, (list.getCompound(i).getByte("Slot") & 255) + 1);
        }
        this.resize(roundUp(needed));
        this.clearContent();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getByte("Slot") & 255;
            if (slot < 0 || slot >= this.size) {
                continue;
            }
            ItemStack stack = ItemStack.of(entry);
            if (!stack.isEmpty()) {
                this.setEntry(slot, stack, stack.getCount());
            }
        }
    }
}
