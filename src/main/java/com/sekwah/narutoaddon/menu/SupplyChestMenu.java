package com.sekwah.narutoaddon.menu;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganSightAbility;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundSupplyChestPacket;
import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.network.chat.Component;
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
import net.minecraftforge.network.NetworkHooks;

import java.util.Arrays;

/**
 * The caster's supply chest, the one place the harvest of their worker clones ends up.
 *
 * <p>It is not a block and there is only ever one per caster: the whole thing lives in the caster's
 * own data (see {@code INinjaData#getSupplyChest}) and this menu is only the window onto it, opened
 * by {@code StorageChestAbility}. Because the container is not tied to the world, a worker can drop
 * into it from any distance without a chunk being loaded.</p>
 *
 * <p>The chest grows with its contents - {@link SupplyChestContainer#MIN_SIZE} slots to begin with,
 * more when a worker has more to put away - and this menu always shows {@link #MAX_VISIBLE_ROWS} rows
 * of it. The window is opened at that fixed height from the start, so its slot layout never has to
 * change as the chest fills; anything past the third row is simply reached by scrolling the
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

    /** How many rows fit on screen at once; anywhere past these is reached by scrolling. */
    public static final int MAX_VISIBLE_ROWS = 3;

    /** Layout of the vanilla chest sheet: three chest rows, three inventory rows and the hotbar. */
    public static final int CHEST_Y = 18;
    public static final int IMAGE_WIDTH = 176;
    /** Where the caster's inventory starts on a full three row window. */
    private static final int PLAYER_INV_BASE_Y = 85;
    private static final int PLAYER_INV_ROW_GAP = 18;

    /** The most of one item the caster may take at once, a plain vanilla stack. */
    public static final int CARRY_LIMIT = 64;
    public static final int MAX_AMOUNT = SupplyChestContainer.MAX_AMOUNT;

    private final SupplyChestContainer container;
    private final SupplyChestWindow window;
    private final Player player;

    /** How many rows of the chest the window shows, decided when it is opened. */
    private final int visibleRows;
    /** Number of chest slots actually in the menu, the visible window. */
    private final int windowSize;

    /** Which row of the chest the window currently starts at. */
    private int scrollRow;

    /** True while a rebuild of the window has been scheduled, so it is only done once. */
    private boolean reopening;

    /** Amounts last handed to the client, or all -1 until the first update. */
    private int[] syncedAmounts;

    /** Client side copy of the amounts, filled in by the sync packet. */
    private int[] clientAmounts;

    /**
     * The whole chest's slot count as last heard from the server. The window's own grid is fixed when
     * it is built, but the chest behind it can keep growing, and the window has to scroll over the
     * whole of it - not just the slice it happens to be showing.
     */
    private int syncedTotalSize;

    /**
     * True while the caster holds Shift inside the window. The server cannot read modifier keys while
     * a container screen is open, so the client reports the state ({@code ServerSupplyChestShiftPacket})
     * and the menu keeps the chest from compacting and re-sorting under the cursor until it is let go.
     */
    private boolean shiftHeld;

    public SupplyChestMenu(int id, Inventory playerInventory, SupplyChestContainer container) {
        super(NarutoMenus.SUPPLY_CHEST.get(), id);
        this.container = container;
        this.visibleRows = visibleRows(container.getContainerSize());
        this.windowSize = this.visibleRows * COLUMNS;
        this.window = new SupplyChestWindow(container, this.windowSize);
        this.player = playerInventory.player;
        if (!this.player.level().isClientSide) {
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
            this.addSlot(new Slot(playerInventory, column, 8 + column * 18, hotbarY));
        }
        this.syncedAmounts = new int[container.getContainerSize()];
        this.clientAmounts = new int[container.getContainerSize()];
        this.syncedTotalSize = container.getContainerSize();
        Arrays.fill(this.syncedAmounts, -1);
    }

    /** How many rows a chest of the given size needs, clamped to what a window can show. */
    public static int visibleRows(int size) {
        return Mth.clamp((size + COLUMNS - 1) / COLUMNS, MIN_ROWS, MAX_VISIBLE_ROWS);
    }

    /** The height of the screen for a window of the given number of rows. */
    public static int imageHeight(int rows) {
        return 114 + rows * 18;
    }

    /** Where the caster's own inventory starts, so the chest rows fit above it. */
    public static int playerInvY(int rows) {
        return PLAYER_INV_BASE_Y + (rows - MAX_VISIBLE_ROWS) * 18;
    }

    public int getVisibleRows() {
        return this.visibleRows;
    }

    public int getWindowSize() {
        return this.windowSize;
    }

    /** How many rows the chest currently has, whether or not the window shows them all. */
    public int getTotalRows() {
        int size = Math.max(this.container.getContainerSize(), this.syncedTotalSize);
        return (size + COLUMNS - 1) / COLUMNS;
    }

    /** The furthest row the window may be scrolled to. */
    public int getMaxScrollRow() {
        return Math.max(0, this.getTotalRows() - MAX_VISIBLE_ROWS);
    }

    /**
     * The amount to draw on a window slot. On the client this is the copy the sync packet brought
     * over; on the server it is the real thing, which only matters for tests and tooling.
     */
    public int getDisplayAmount(int windowSlot) {
        int real = this.realSlot(windowSlot);
        if (real < 0) {
            return 0;
        }
        if (this.player.level().isClientSide) {
            return real < this.clientAmounts.length ? this.clientAmounts[real] : 0;
        }
        return this.container.getAmount(real);
    }

    /**
     * Client side: drops in the amounts from the sync packet. The packet's array is the whole chest,
     * so its length is also the current size of the chest - which is how the client keeps up with a
     * chest that grew while the window was open. The container behind the window is stretched to
     * match, since scrolling past the old end would otherwise read off the end of the grid.
     */
    public void applyAmounts(int[] amounts) {
        int total = amounts.length;
        if (this.player.level().isClientSide) {
            this.container.ensureSize(total);
        }
        this.syncedTotalSize = total;
        this.clientAmounts = new int[total];
        System.arraycopy(amounts, 0, this.clientAmounts, 0, Math.min(amounts.length, total));
        // The chest may have shrunk while the window was scrolled down; follow it here as well so
        // the client never points at a slot the server has already dropped.
        this.clampScroll();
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
            this.container.compactAndSort();
            this.broadcastChanges();
        }
    }

    /** Real chest slot a window slot currently points at. */
    private int realSlot(int windowSlot) {
        return this.window.getOffset() + windowSlot;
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

    @Override
    public void broadcastChanges() {
        if (!this.player.level().isClientSide) {
            // The container's own size is the truth on the server; a stale larger total would keep
            // the window scrolled past the end after a compaction.
            this.syncedTotalSize = this.container.getContainerSize();
        }
        this.clampScroll();
        if (this.player instanceof ServerPlayer serverPlayer
                && visibleRows(this.container.getContainerSize()) != this.visibleRows
                && this.getCarried().isEmpty()) {
            // The window's slot layout is fixed once built, so a chest that has outgrown the tallest
            // shape a window can be given still has to be shown afresh rather than trying to move
            // slots around. Held back a tick so it never happens in the middle of the container tick
            // that noticed it, and while the caster is carrying something, since a window swap would
            // put the carried stack back - until then the window keeps syncing as it is.
            if (this.reopening) {
                this.reopen(serverPlayer);
                return;
            }
            this.reopening = true;
        }
        super.broadcastChanges();
        if (this.player instanceof ServerPlayer serverPlayer) {
            int[] amounts = this.container.snapshotAmounts();
            if (amounts.length != this.syncedAmounts.length) {
                // The chest grew (or was rebuilt): the array is the whole grid, so start the compare
                // over, which also tells the client the new size along with the contents.
                this.syncedAmounts = new int[amounts.length];
                Arrays.fill(this.syncedAmounts, -1);
            }
            if (!Arrays.equals(amounts, this.syncedAmounts)) {
                PacketHandler.sendToPlayer(
                        new ClientboundSupplyChestPacket(this.containerId, amounts), serverPlayer);
                System.arraycopy(amounts, 0, this.syncedAmounts, 0, amounts.length);
            }
        }
    }

    /** Opens the chest again so the window picks up a grid that changed size. */
    private void reopen(ServerPlayer serverPlayer) {
        if (serverPlayer.containerMenu != this || !this.getCarried().isEmpty()) {
            this.reopening = false;
            return;
        }
        SupplyChestContainer chest = this.container;
        NetworkHooks.openScreen(serverPlayer, new SimpleMenuProvider(
                        (id, inventory, p) -> new SupplyChestMenu(id, inventory, chest),
                        Component.translatable("narutoaddon:storage_chest")),
                buffer -> buffer.writeVarInt(chest.getContainerSize()));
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
     * still below the carry limit.
     */
    private void takeFromWindow(int windowSlot, int button) {
        int real = this.realSlot(windowSlot);
        int amount = this.container.getAmount(real);
        if (amount <= 0) {
            return;
        }
        ItemStack template = this.container.getItem(real);
        ItemStack carried = this.getCarried();
        if (carried.isEmpty()) {
            int take = button == 0 ? Math.min(amount, CARRY_LIMIT) : 1;
            ItemStack taken = template.copy();
            taken.setCount(take);
            this.setCarried(taken);
            this.container.addAmount(real, -take);
        } else if (SupplyChestContainer.sameKind(template, carried) && carried.getCount() < CARRY_LIMIT) {
            int take = button == 0 ? Math.min(amount, CARRY_LIMIT - carried.getCount()) : 1;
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
                || real < 0 || real >= this.container.getContainerSize()) {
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

    /** Shift-click from a chest slot: tips the whole amount out into the caster's own inventory. */
    private void takeFromChest(int windowSlot) {
        int real = this.realSlot(windowSlot);
        int amount = this.container.getAmount(real);
        if (amount <= 0) {
            return;
        }
        ItemStack template = this.container.getItem(real);
        int remaining = Math.min(amount, CARRY_LIMIT);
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

    /** Throws one item, or a vanilla stack with the right button, out of a chest slot. */
    private void throwFromChest(int windowSlot, int button, Player player) {
        int real = this.realSlot(windowSlot);
        int amount = this.container.getAmount(real);
        if (amount <= 0) {
            return;
        }
        int drop = button == 1 ? Math.min(amount, CARRY_LIMIT) : 1;
        ItemStack stack = this.container.getItem(real).copy();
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

