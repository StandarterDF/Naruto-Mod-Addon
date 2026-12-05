package com.sekwah.narutoaddon.util;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.common.ToolActions;

/**
 * What the blade in the hand lends to a sword technique, read off the stack itself.
 *
 * <p>A kenjutsu cut is thrown with the weapon the caster actually holds, not with a number written
 * into the class, so the technique has to ask the stack two things: whether it is a blade at all,
 * and how much edge it carries. Asking by class alone is too narrow for modded swords, so the sweep
 * action counts as well; asking the stack means vanilla tiers, the addon's own blades and another
 * mod's sword all read correctly.</p>
 */
public final class BladePower {

    /**
     * The wooden sword's attack modifier, and the baseline every cut is measured against: a cut
     * thrown with a wooden blade is exactly as written, anything sharper is thrown harder in
     * proportion.
     */
    public static final float WOODEN_REFERENCE = 3.0f;

    /** What each level of Sharpness adds to the blade's share, in the same points. */
    private static final float SHARPNESS_PER_LEVEL = 0.5f;

    private BladePower() {
    }

    /** Whether the stack is a sword: a vanilla or addon blade, or anything advertising a sweep. */
    public static boolean isSword(ItemStack stack) {
        return stack.getItem() instanceof SwordItem
                || stack.canPerformAction(ToolActions.SWORD_SWEEP);
    }

    /**
     * The blade's attack modifier in the hand plus the Sharpness laid on it. The modifier is the
     * weapon's own share, so a wooden sword reads 3, diamond 6 and netherite 7 regardless of the
     * caster's strength; the technique adds its own bite on top.
     */
    public static float attackOf(ItemStack stack) {
        double attack = 0.0d;
        for (AttributeModifier modifier : stack.getAttributeModifiers(EquipmentSlot.MAINHAND)
                .get(Attributes.ATTACK_DAMAGE)) {
            attack += modifier.getAmount();
        }
        attack += SHARPNESS_PER_LEVEL
                * EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SHARPNESS, stack);
        return (float) Math.max(1.0d, attack);
    }

    /** How much edge the blade lends a cut relative to a wooden sword: 1.0 wood, 2.0 diamond. */
    public static float shareOf(ItemStack stack) {
        return attackOf(stack) / WOODEN_REFERENCE;
    }
}
