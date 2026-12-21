package com.sekwah.narutoaddon.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.item.StatScrollItem;
import com.sekwah.narutoaddon.item.TrainingScrollItem;
import com.sekwah.narutoaddon.ranks.NinjaRanks;
import com.sekwah.narutoaddon.skills.SkillBranch;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.LootModifier;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A global loot modifier that hands out one of a weighted handful of items.
 *
 * <p>It exists so the mod's own things - scrolls above all - can turn up in vanilla chests without
 * replacing the vanilla tables. One modifier is placed per tier of dungeon (see the JSON under
 * {@code data/narutoaddon/loot_modifiers/}), each with its own list of tables and its own odds; the
 * deeper the structure, the better the list behind the roll.</p>
 *
 * <p>The roll is luck aware: the Luck effect (and anything else that raises
 * {@link LootContext#getLuck()}) adds {@link #luckBonus()} to the chance per point, so a lucky ninja
 * finds more. That is the one line of luck handling the whole loot side needs - the tables are
 * otherwise plain data.</p>
 *
 * <p>A row may also scale with the opener's progress: {@code milestone_bonus} is added to the chance
 * for every tracked boss the player has already beaten (up to four). The roll happens when the chest
 * is opened and the opener is part of the loot context, so a ninja who has cleared the dragons,
 * the Wither, the guardian and the Warden simply finds more scrolls than a fresh genin - the tables
 * stay the same and nothing has to be re-generated.</p>
 */
public class AddLootModifier extends LootModifier {

    public static final Codec<AddLootModifier> CODEC = RecordCodecBuilder.create(instance ->
            codecStart(instance).and(instance.group(
                    WeightedItem.CODEC.listOf().fieldOf("entries").forGetter(AddLootModifier::entries),
                    Codec.FLOAT.optionalFieldOf("chance", 1.0f).forGetter(AddLootModifier::chance),
                    Codec.FLOAT.optionalFieldOf("luck_bonus", 0.05f).forGetter(AddLootModifier::luckBonus),
                    Codec.INT.optionalFieldOf("min", 1).forGetter(AddLootModifier::min),
                    Codec.INT.optionalFieldOf("max", 1).forGetter(AddLootModifier::max),
                    Codec.FLOAT.optionalFieldOf("milestone_bonus", 0.0f)
                            .forGetter(AddLootModifier::milestoneBonus),
                    Codec.STRING.listOf().optionalFieldOf("exclude_technique_branches", List.of())
                            .forGetter(AddLootModifier::excludedTechniqueBranches)
            )).apply(instance, AddLootModifier::new));

    private final List<WeightedItem> entries;
    private final float chance;
    private final float luckBonus;
    private final int min;
    private final int max;
    private final float milestoneBonus;
    private final List<String> excludedTechniqueBranches;
    private final java.util.Set<SkillBranch> excludedBranches;

    public AddLootModifier(LootItemCondition[] conditions, List<WeightedItem> entries, float chance,
                           float luckBonus, int min, int max, float milestoneBonus,
                           List<String> excludedTechniqueBranches) {
        super(conditions);
        this.entries = List.copyOf(entries);
        this.chance = chance;
        this.luckBonus = luckBonus;
        this.min = Math.max(0, min);
        this.max = Math.max(this.min, max);
        this.milestoneBonus = milestoneBonus;
        this.excludedTechniqueBranches = List.copyOf(excludedTechniqueBranches);
        java.util.EnumSet<SkillBranch> branches = java.util.EnumSet.noneOf(SkillBranch.class);
        for (String name : excludedTechniqueBranches) {
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                branches.add(SkillBranch.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                // Unknown branch names are ignored rather than breaking the whole loot modifier.
            }
        }
        this.excludedBranches = branches;
    }

    public List<WeightedItem> entries() {
        return this.entries;
    }

    public float chance() {
        return this.chance;
    }

    public float luckBonus() {
        return this.luckBonus;
    }

    public int min() {
        return this.min;
    }

    public int max() {
        return this.max;
    }

    /** Extra chance per boss milestone the opener has claimed; zero for rows that do not scale. */
    public float milestoneBonus() {
        return this.milestoneBonus;
    }

    /**
     * Skill branches excluded from random {@code technique_scroll} rolls in this modifier, for
     * example {@code ["dharma", "tenseigan"]} on the late boss fishing pool.
     */
    public List<String> excludedTechniqueBranches() {
        return this.excludedTechniqueBranches;
    }

    @NotNull
    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        if (this.entries.isEmpty()) {
            return generatedLoot;
        }
        if (!NarutoConfig.scrollLootEnabled) {
            return generatedLoot;
        }
        RandomSource random = context.getRandom();
        float effective = this.chance + this.luckBonus * Math.max(0f, context.getLuck())
                + this.milestoneBonus * bossMilestones(context);
        if (random.nextFloat() >= Mth.clamp(effective, 0f, 1f)) {
            return generatedLoot;
        }
        WeightedItem picked = pick(random);
        if (picked == null) {
            return generatedLoot;
        }
        int count = this.min >= this.max ? this.min : this.min + random.nextInt(this.max - this.min + 1);
        if (count > 0) {
            ItemStack stack;
            if (picked.enchantment().isPresent()) {
                Enchantment ench = BuiltInRegistries.ENCHANTMENT.get(picked.enchantment().get());
                if (ench != null) {
                    stack = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(ench, picked.level()));
                } else {
                    stack = new ItemStack(picked.item(), count);
                }
            } else if (picked.item() instanceof StatScrollItem statScroll) {
                // Every copy of a stat scroll is the same stackable item; the gift is rolled on read.
                stack = statScroll.createRolled();
            } else if (picked.item() == NarutoItems.TECHNIQUE_SCROLL.get()) {
                // The technique scroll is one item for every technique, so the roll decides which
                // technique it names rather than the JSON entry. The opener is passed along so the
                // scroll leans towards arts they do not know yet (see TrainingScrollItem).
                stack = TrainingScrollItem.randomScroll(random, opener(context), this.excludedBranches);
            } else {
                stack = new ItemStack(picked.item(), count);
            }
            generatedLoot.add(stack);
        }
        return generatedLoot;
    }

    /**
     * The ninja who is opening this loot, directly or through a clone that works for them. Fishing
     * clones put themselves in {@code THIS_ENTITY} and their caster in {@code KILLER_ENTITY}, so both
     * places have to be checked or a worker's catch would ignore the owner's progress.
     */
    @Nullable
    public static Player opener(LootContext context) {
        Entity entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (entity instanceof Player player) {
            return player;
        }
        Entity killer = context.getParamOrNull(LootContextParams.KILLER_ENTITY);
        return killer instanceof Player player ? player : null;
    }

    /** How many tracked boss milestones the opener has claimed; zero when there is no ninja. */
    private static int bossMilestones(LootContext context) {
        Player player = opener(context);
        if (player == null) {
            return 0;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        return data == null ? 0 : NinjaRanks.bossMilestoneCount(data);
    }

    /** Rolls one entry from the list by weight; a weight of zero or less is simply never picked. */
    private WeightedItem pick(RandomSource random) {
        int total = 0;
        for (WeightedItem entry : this.entries) {
            if (entry.weight() > 0) {
                total += entry.weight();
            }
        }
        if (total <= 0) {
            return null;
        }
        int roll = random.nextInt(total);
        for (WeightedItem entry : this.entries) {
            if (entry.weight() <= 0) {
                continue;
            }
            roll -= entry.weight();
            if (roll < 0) {
                return entry;
            }
        }
        return null;
    }

    @Override
    public Codec<? extends net.minecraftforge.common.loot.IGlobalLootModifier> codec() {
        return CODEC;
    }

    /** One item and how likely it is to be the one picked when the roll happens. */
    public record WeightedItem(Item item, int weight, java.util.Optional<ResourceLocation> enchantment, int level) {
        public static final Codec<WeightedItem> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ForgeRegistries.ITEMS.getCodec().fieldOf("item").forGetter(WeightedItem::item),
                Codec.intRange(0, 1000).optionalFieldOf("weight", 1).forGetter(WeightedItem::weight),
                ResourceLocation.CODEC.optionalFieldOf("enchantment").forGetter(WeightedItem::enchantment),
                Codec.INT.optionalFieldOf("level", 1).forGetter(WeightedItem::level)
        ).apply(instance, WeightedItem::new));
    }
}
