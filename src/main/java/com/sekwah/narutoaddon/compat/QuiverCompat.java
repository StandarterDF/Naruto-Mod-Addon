package com.sekwah.narutoaddon.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Reads arrows out of a worn or carried quiver.
 *
 * <p>A quiver is not a vanilla concept: Supplementaries keeps its arrows inside the quiver item's
 * own NBT, other mods do the same with slightly different keys, and Curios only decides where the
 * quiver is worn. Rather than take a compile-time dependency on any one of them, this scanner walks
 * the NBT of every worn or carried stack whose item looks like a quiver and picks out the saved
 * item-stack compounds it finds. A stack is recognised by the vanilla shape ({@code id} plus
 * {@code Count}), and the arrow test is the same one the clone's copied quiver uses.
 *
 * <p>Nothing here can crash without the mod: an unknown layout simply yields no arrows, which
 * leaves the clone's behaviour exactly as it was before quiver support.
 */
public final class QuiverCompat {

    /** How deep into a quiver's tag the scanner may descend before giving up. */
    private static final int MAX_DEPTH = 4;

    private QuiverCompat() {
    }

    /** @return how many arrows are stored in quivers the player carries or wears, zero if none. */
    public static int countArrows(Player player) {
        int[] total = {0};
        forEachArrow(player, stack -> total[0] += stack.getCount());
        return total[0];
    }

    /** @return the first arrow stack found in a quiver, a copy of the saved stack, or empty. */
    public static ItemStack firstArrow(Player player) {
        ItemStack[] found = {ItemStack.EMPTY};
        forEachArrow(player, stack -> {
            if (found[0].isEmpty()) {
                found[0] = stack.copy();
            }
        });
        return found[0];
    }

    /** Hands every arrow saved in a quiver to {@code action}; duplicates are possible by design. */
    private static void forEachArrow(Player player, Consumer<ItemStack> action) {
        if (player == null) {
            return;
        }
        for (ItemStack stack : player.getInventory().items) {
            scan(stack, action);
        }
        for (ItemStack stack : player.getInventory().offhand) {
            scan(stack, action);
        }
        CuriosCompat.forEachEquipped(player, stack -> scan(stack, action));
    }

    private static void scan(ItemStack quiver, Consumer<ItemStack> action) {
        if (quiver.isEmpty() || !isQuiver(quiver)) {
            return;
        }
        CompoundTag tag = quiver.getTag();
        if (tag != null) {
            walk(tag, 0, action);
        }
    }

    /** Walks a tag looking for saved item stacks, of which only arrows are reported. */
    private static void walk(CompoundTag tag, int depth, Consumer<ItemStack> action) {
        if (depth > MAX_DEPTH) {
            return;
        }
        // Vanilla ItemStack.save shape. ItemStack.of returns AIR for an id this instance does not
        // know (another mod's arrow, a removed item), which the arrow test filters out.
        if (tag.contains("id", Tag.TAG_STRING) && tag.contains("Count")) {
            ItemStack stack = ItemStack.of(tag);
            if (isArrow(stack)) {
                action.accept(stack);
            }
            return;
        }
        for (String key : tag.getAllKeys()) {
            Tag child = tag.get(key);
            if (child instanceof CompoundTag compound) {
                walk(compound, depth + 1, action);
            } else if (child instanceof ListTag list) {
                for (int index = 0; index < list.size(); index++) {
                    if (list.get(index) instanceof CompoundTag element) {
                        walk(element, depth + 1, action);
                    }
                }
            }
        }
    }

    /**
     * Whether this stack is a quiver. The id and the class name are both checked: a modded quiver
     * almost always says so in one of them, and a false positive only means the scanner looks at a
     * tag that holds no arrows.
     */
    private static boolean isQuiver(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id != null && id.getPath().toLowerCase(Locale.ROOT).contains("quiver")) {
            return true;
        }
        return stack.getItem().getClass().getName().toLowerCase(Locale.ROOT).contains("quiver");
    }

    private static boolean isArrow(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(ItemTags.ARROWS) || stack.getItem() instanceof ArrowItem);
    }
}
