package com.sekwah.narutoaddon.util;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Cooks items lying on the ground, one unit at a time, at a pace the caller decides.
 *
 * <p>A breath or a black cone is a fire, not a moment: a stack of beef does not become a stack of
 * steaks the instant the flame touches it, it browns one piece after another. The caller keeps a
 * fractional budget (see {@link #accrue}) and hands this class however many whole units that budget
 * affords; each unit is taken off the dropped stack and its cooked result is spawned beside it. The
 * untouched remainder stays on the ground, so a slow roast is visibly gradual.</p>
 */
public final class GroundCooking {

    private GroundCooking() {
    }

    /** Whether the pair is a meal: either the raw thing or what it cooks into has to be edible. */
    public static boolean isFood(ItemStack raw, ItemStack cooked) {
        return raw.isEdible() || cooked.isEdible();
    }

    /**
     * Adds this pass's share to a fractional budget and caps it so hours without a target cannot be
     * banked into an instant burst. The cap is one whole item, or the full pass when a single pass
     * is already worth more than one item.
     */
    public static double accrue(double current, double perPass) {
        return Math.min(Math.max(1.0d, perPass), current + perPass);
    }

    /**
     * Cooks up to {@code budget} single units out of the given drops, skipping stacks a fire cannot
     * change (and, when {@code foodOnly} is set, anything that is not food). Returns how many units
     * were cooked, so the caller can subtract them from its budget.
     */
    public static int cook(ServerLevel level, List<ItemEntity> items, int budget, boolean foodOnly) {
        int cooked = 0;
        for (ItemEntity item : items) {
            if (cooked >= budget) {
                break;
            }
            if (!item.isAlive()) {
                continue;
            }
            while (cooked < budget && item.isAlive()) {
                ItemStack stack = item.getItem();
                if (stack.isEmpty()) {
                    item.discard();
                    break;
                }
                ItemStack result = Smeltable.result(level, stack);
                if (result.isEmpty() || (foodOnly && !isFood(stack, result))) {
                    // This stack is not something this fire changes; move on to the next one.
                    break;
                }
                // One unit leaves the pile and its cooked form appears where the pile lay. A recipe
                // with several outputs keeps all of them, exactly like a furnace slot.
                double x = item.getX();
                double y = item.getY();
                double z = item.getZ();
                ItemStack left = stack.copy();
                left.shrink(1);
                if (left.isEmpty()) {
                    item.discard();
                } else {
                    item.setItem(left);
                }
                ItemEntity cookedItem = new ItemEntity(level, x, y, z, result.copy());
                cookedItem.setDefaultPickUpDelay();
                level.addFreshEntity(cookedItem);
                cooked++;
            }
        }
        return cooked;
    }
}
