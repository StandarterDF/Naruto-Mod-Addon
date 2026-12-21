package com.sekwah.narutoaddon.menu;

import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A nine wide window onto the caster's supply chest, as tall as the window that was opened.
 *
 * <p>A slot's container index and its on-screen position are both fixed once it is built, so the only
 * way to scroll, search or sort is to keep the window's slots put and move what they look at. This
 * wrapper sits between the window's slots and the real container and maps every local slot through
 * the menu's current view order: {@code order[offset + local]} is the real chest slot shown there,
 * or -1 for an empty cell when a search has fewer results than the window has slots.</p>
 *
 * <p>The client window keeps its own local copy of the visible templates. The server streams those
 * templates over the normal slot sync and sends the matching amounts separately; the client never
 * needs the real chest order to draw or click a slot. That also means the initial container packet
 * cannot be lost while the first view order is still travelling.</p>
 */
public class SupplyChestWindow implements Container {

    private final SupplyChestContainer chest;
    private final int size;

    /** Client-side windows hold the visible templates locally instead of forwarding to the chest. */
    private final boolean clientView;
    private final NonNullList<ItemStack> localItems;

    /** Real chest slots in view order, set by the menu on the server and ignored on the client. */
    private int[] order = new int[0];

    /** First entry of {@link #order} shown in the first window slot; a multiple of the nine columns. */
    private int offset;

    public SupplyChestWindow(SupplyChestContainer chest, int size, boolean clientView) {
        this.chest = chest;
        this.size = size;
        this.clientView = clientView;
        this.localItems = clientView ? NonNullList.withSize(size, ItemStack.EMPTY) : null;
    }

    public int getOffset() {
        return this.offset;
    }

    public void setOffset(int offset) {
        this.offset = offset;
    }

    /** Replaces the real-slot order shown by this window; only meaningful on the server. */
    public void setOrder(int[] order) {
        if (!this.clientView) {
            this.order = order == null ? new int[0] : order;
        }
    }

    /** @return the real chest slot a window slot currently points at, or -1 for an empty window cell. */
    public int realSlot(int local) {
        if (this.clientView) {
            return local >= 0 && local < this.size ? local : -1;
        }
        if (local < 0 || local >= this.size) {
            return -1;
        }
        int index = this.offset + local;
        if (index < 0 || index >= this.order.length) {
            return -1;
        }
        return this.order[index];
    }

    @Override
    public int getContainerSize() {
        return this.size;
    }

    @Override
    public boolean isEmpty() {
        if (this.clientView) {
            for (int i = 0; i < this.size; i++) {
                if (!this.localItems.get(i).isEmpty()) {
                    return false;
                }
            }
            return true;
        }
        for (int i = 0; i < this.size; i++) {
            int real = this.realSlot(i);
            if (real >= 0 && this.chest.getAmount(real) > 0) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int local) {
        if (this.clientView) {
            return local >= 0 && local < this.size ? this.localItems.get(local) : ItemStack.EMPTY;
        }
        int real = this.realSlot(local);
        return real < 0 ? ItemStack.EMPTY : this.chest.getItem(real);
    }

    @Override
    public ItemStack removeItem(int local, int amount) {
        if (this.clientView) {
            if (local < 0 || local >= this.size) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = this.localItems.get(local);
            if (stack.isEmpty() || amount <= 0) {
                return ItemStack.EMPTY;
            }
            ItemStack taken = stack.split(amount);
            if (stack.isEmpty()) {
                this.localItems.set(local, ItemStack.EMPTY);
            }
            return taken;
        }
        int real = this.realSlot(local);
        return real < 0 ? ItemStack.EMPTY : this.chest.removeItem(real, amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int local) {
        if (this.clientView) {
            if (local < 0 || local >= this.size) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = this.localItems.get(local);
            this.localItems.set(local, ItemStack.EMPTY);
            return stack;
        }
        int real = this.realSlot(local);
        return real < 0 ? ItemStack.EMPTY : this.chest.removeItemNoUpdate(real);
    }

    @Override
    public void setItem(int local, ItemStack stack) {
        if (this.clientView) {
            if (local >= 0 && local < this.size) {
                this.localItems.set(local, stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
            }
            return;
        }
        int real = this.realSlot(local);
        if (real >= 0) {
            this.chest.setItem(real, stack);
        }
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
        if (this.clientView) {
            for (int i = 0; i < this.size; i++) {
                this.localItems.set(i, ItemStack.EMPTY);
            }
        }
    }

    @Override
    public int getMaxStackSize() {
        return SupplyChestContainer.MAX_AMOUNT;
    }
}
