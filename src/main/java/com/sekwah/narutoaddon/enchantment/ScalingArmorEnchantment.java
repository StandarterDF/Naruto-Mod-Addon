package com.sekwah.narutoaddon.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;

/**
 * Reusable armour enchantment with a configurable level ceiling.
 *
 * <p>The mod's armour enchantments all share the same shape - an uncommon enchantment for the four
 * armour slots with a linear cost curve - and differ only in how many levels they are allowed. The
 * effect itself is read from the level by the event that owns it, so a new enchantment is one
 * registration and one number, not another anonymous class.</p>
 */
public class ScalingArmorEnchantment extends Enchantment {

    private static final EquipmentSlot[] ARMOR_SLOTS = new EquipmentSlot[] {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final int maxLevel;

    public ScalingArmorEnchantment(int maxLevel) {
        super(Rarity.UNCOMMON, EnchantmentCategory.ARMOR, ARMOR_SLOTS);
        this.maxLevel = Math.max(1, maxLevel);
    }

    @Override
    public int getMaxLevel() {
        return this.maxLevel;
    }

    @Override
    public int getMinCost(int level) {
        return 10 + (level - 1) * 10;
    }

    @Override
    public int getMaxCost(int level) {
        return 25 + (level - 1) * 10;
    }
}
