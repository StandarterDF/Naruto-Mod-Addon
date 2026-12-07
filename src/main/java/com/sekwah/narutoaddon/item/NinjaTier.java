package com.sekwah.narutoaddon.item;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.LazyLoadedValue;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;

import java.util.function.Supplier;

public enum NinjaTier implements Tier {
    KATANA(2, 250, 6.0F, 1.5F, 14,
            () -> {
        return Ingredient.of(Items.IRON_INGOT);
    }, BlockTags.NEEDS_IRON_TOOL),
    /**
     * The named blades: the same steel as a katana, but considerately more of it. A legendary sword
     * is a once-in-a-lifetime find, not something a caster should have to reforge every skirmish.
     */
    LEGENDARY(2, 1800, 6.0F, 1.5F, 18,
            () -> {
        return Ingredient.of(Items.PRISMARINE_SHARD);
    }, BlockTags.NEEDS_IRON_TOOL),
    /**
     * The seven great swords of the Mist. They hit no harder than the named blades, but they are
     * forged to outlast a war: 2500 uses, so a long-lived blade is not lost to a grind.
     */
    GREAT_SWORD(2, 2500, 6.0F, 6.0F, 18,
            () -> {
        return Ingredient.of(Items.PRISMARINE_SHARD);
    }, BlockTags.NEEDS_IRON_TOOL),
    /**
     * Hidan's scythe sits apart from the Mist blades: netherite-hardened and repaired with netherite,
     * but just as long-lived - 2500 uses.
     */
    JASHIN(4, 2500, 9.0F, 4.0F, 15,
            () -> {
        return Ingredient.of(Items.NETHERITE_INGOT);
    }, BlockTags.NEEDS_DIAMOND_TOOL),
    /**
     * The bone tools grown by the Kaguya. Under the bone they are the same steel as a katana, but
     * they are never repaired: a spent tool is grown again. A recipe viewer still derives its
     * anvil-repair page from {@link #getRepairIngredient()} without asking
     * {@code Item#isRepairable}, so this tier names no material at all instead of inheriting the
     * katana's iron ingot and making an unrepairable tool look repairable.
     */
    BONE(2, 250, 6.0F, 1.5F, 0,
            () -> Ingredient.EMPTY, BlockTags.NEEDS_IRON_TOOL),
    ;

    private final int level;
    private final int uses;
    private final float speed;
    private final float damage;
    private final int enchantmentValue;
    private final LazyLoadedValue<Ingredient> repairIngredient;

    private final TagKey<Block> tag;

    private NinjaTier(int level, int uses, float speed, float damage, int enchantmentValue, Supplier<Ingredient> repairIngredient, TagKey<Block> tag) {
        this.level = level;
        this.uses = uses;
        this.speed = speed;
        this.damage = damage;
        this.enchantmentValue = enchantmentValue;
        this.repairIngredient = new LazyLoadedValue<>(repairIngredient);
        this.tag = tag;
    }

    public int getUses() {
        return this.uses;
    }

    public float getSpeed() {
        return this.speed;
    }

    public float getAttackDamageBonus() {
        return this.damage;
    }

    public int getLevel() {
        return this.level;
    }

    public int getEnchantmentValue() {
        return this.enchantmentValue;
    }

    public Ingredient getRepairIngredient() {
        return this.repairIngredient.get();
    }
    public TagKey<Block> getTag() {
        return tag;
    }
}
