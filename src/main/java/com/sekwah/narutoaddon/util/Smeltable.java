package com.sekwah.narutoaddon.util;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;

/**
 * What a furnace would turn an item into, if anything.
 *
 * <p>Two places cook things without a furnace - the fire breath over items lying on the ground and
 * the loot modifier that roasts a body killed by fire - and both want the same answer. Vanilla keeps
 * most cooking in {@code SMELTING}, but modded food sometimes only registers a {@code SMOKING} or
 * campfire recipe; a modded mob whose meat only has those would otherwise stay raw forever. So the
 * lookup falls back down that list and returns the first result it finds.</p>
 *
 * <p>One unit in yields the recipe's result for one unit, exactly like a furnace slot; multiplying
 * the output by the input count is left to the caller, because the two callers count differently.</p>
 */
public final class Smeltable {

    private Smeltable() {
    }

    /** @return what one unit of {@code input} cooks into, or an empty stack when nothing matches. */
    public static ItemStack result(ServerLevel level, ItemStack input) {
        if (input.isEmpty()) {
            return ItemStack.EMPTY;
        }
        SimpleContainer container = new SimpleContainer(input);
        ItemStack cooked = level.getRecipeManager()
                .getRecipeFor(RecipeType.SMELTING, container, level)
                .map(recipe -> recipe.getResultItem(level.registryAccess()))
                .orElse(ItemStack.EMPTY);
        if (!cooked.isEmpty()) {
            return cooked;
        }
        cooked = level.getRecipeManager()
                .getRecipeFor(RecipeType.SMOKING, container, level)
                .map(recipe -> recipe.getResultItem(level.registryAccess()))
                .orElse(ItemStack.EMPTY);
        if (!cooked.isEmpty()) {
            return cooked;
        }
        return level.getRecipeManager()
                .getRecipeFor(RecipeType.CAMPFIRE_COOKING, container, level)
                .map(recipe -> recipe.getResultItem(level.registryAccess()))
                .orElse(ItemStack.EMPTY);
    }
}
