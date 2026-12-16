package com.sekwah.narutoaddon.item.armor;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The armour bonuses of pieces this mod does not own as a class.
 *
 * <p>Every piece that uses this table - the village headbands, the ANBU masks, the flak jackets,
 * the ANBU field armour and the Akatsuki cloak - is an item of the base 1.8.1 aliased in
 * {@code item/NarutoItems}, so its class has no bonus field at all. {@code NarutoItems#registerArmorBonuses}
 * fills this table once, and the armour events read from it. Without this table those pieces would
 * give nothing, which is exactly the difference between "kit" and "plate" that the fork's armour is
 * built around.</p>
 *
 * <p>The table is filled once, after the registries are frozen, from {@code item/NarutoItems}, and is
 * keyed by item instance because that is what a lookup from an {@link ItemStack} can answer without
 * building a string.</p>
 */
public final class ArmorBonuses {

    private static final Map<Item, NarutoArmorItem.Bonus> BONUSES = new IdentityHashMap<>();

    private ArmorBonuses() {
    }

    /** Records the bonus of one piece; called once per item during common setup. */
    public static void register(RegistryObject<? extends Item> item, NarutoArmorItem.Bonus bonus) {
        if (item == null || bonus == null || bonus.isEmpty()) {
            return;
        }
        Item value = item.get();
        if (value != null) {
            BONUSES.put(value, bonus);
        }
    }

    /**
     * @return the bonus of the piece in the stack, or {@code null} when it carries none
     */
    public static NarutoArmorItem.Bonus bonusFor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return BONUSES.get(stack.getItem());
    }
}
