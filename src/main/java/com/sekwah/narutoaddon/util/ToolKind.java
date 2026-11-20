package com.sekwah.narutoaddon.util;

import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraftforge.common.ToolActions;

/**
 * What a held item can be used as, asked by capability rather than by class.
 *
 * <p>The addon's mining techniques used to ask {@code instanceof PickaxeItem}, which is only true
 * for an item that extends that one vanilla class. The bone multitool - and any other modded tool
 * that advertises its actions through Forge's {@code ToolActions} instead of extending the vanilla
 * tool classes - digs like a pickaxe in the world but was turned away by every technique that looked
 * at the class. Here the item is asked what it can do, so "it digs stone" is what counts, not which
 * Java class the item happens to be.</p>
 */
public final class ToolKind {

    private ToolKind() {
    }

    /** Whether the stack works as a pickaxe: a vanilla one, or anything that can perform a pickaxe dig. */
    public static boolean isPickaxe(ItemStack stack) {
        return stack.getItem() instanceof PickaxeItem
                || stack.canPerformAction(ToolActions.PICKAXE_DIG);
    }

    /**
     * Whether the stack works as a fishing rod: a vanilla one, or anything that advertises a cast.
     * Asked by capability for the same reason as the pickaxe - a modded rod that does not extend
     * {@code FishingRodItem} still fishes.
     */
    public static boolean isFishingRod(ItemStack stack) {
        return stack.getItem() instanceof FishingRodItem
                || stack.canPerformAction(ToolActions.FISHING_ROD_CAST);
    }
}
