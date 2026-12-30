package com.sekwah.narutoaddon.loot;

import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraftforge.event.entity.living.LivingDropsEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Drop bundles for Naruto-styled mobs, cartographer bounty targets and vanilla boss bodies.
 *
 * <p>A single kunai from a mob that can throw a dozen of them at the player is a joke, so every
 * stackable drop is rolled as a bundle: tools and throwing weapons in the largest quantities,
 * food and medicine in medium bundles, crafting materials in small ones. Unique gear (Minato's
 * kunai, chakra batteries, scrolls, armour, named blades) still drops as one copy because it is
 * either non-stackable or a one-off unlock.</p>
 *
 * <p>Bosses are strictly above ordinary mobs: an elite styled mob is a rare mini-boss, a T1/T2
 * contract target is a stronger mini-boss, and a T3-T5 contract target or a vanilla boss body
 * (Wither, dragon, Warden, elder guardian, anything with 150+ max health) fields the largest
 * bundles and the richest pool (chakra batteries, seals, explosive tools, rations). Elite mobs,
 * every contract tier and boss bodies can also leave an enchanted book of one of the addon's
 * armour enchantments; the chance and the level range grow with the rank.</p>
 */
public final class NinjaMobDrops {

    private NinjaMobDrops() {
    }

    private enum Kind {
        AMMO, CONSUMABLE, MATERIAL, VALUABLE
    }

    private record Entry(Item item, int weight) {
    }

    /**
     * One drop rank. Each value in {@code rollChances} is an independent roll: the first 1.0 is a
     * guaranteed bundle, 0.4 is a 40% chance of a second bundle, and a lone 0.2 is the ordinary
     * styled mob's one-in-five drop.
     */
    private enum Rank {
        MOOK(new float[]{0.20f}, 3, 5, 2, 3, 2, 3, 0.0f, 0, 0),
        ELITE(new float[]{1.0f, 0.40f}, 5, 9, 3, 4, 3, 4, 0.10f, 1, 3),
        BOSS_BODY(new float[]{1.0f, 0.50f, 0.25f}, 10, 18, 4, 7, 4, 7, 0.75f, 2, 6),
        BOUNTY_T1(new float[]{1.0f, 0.25f}, 4, 7, 2, 4, 2, 4, 0.25f, 1, 2),
        BOUNTY_T2(new float[]{1.0f, 0.40f}, 6, 10, 3, 5, 3, 5, 0.40f, 1, 4),
        BOUNTY_T3(new float[]{1.0f, 0.60f}, 10, 16, 4, 7, 4, 7, 0.55f, 2, 5),
        BOUNTY_T4(new float[]{1.0f, 0.80f}, 14, 22, 6, 9, 6, 9, 0.70f, 3, 7),
        BOUNTY_T5(new float[]{1.0f, 0.50f}, 20, 30, 8, 12, 8, 12, 0.85f, 4, 10);

        private final float[] rollChances;
        private final int ammoMin;
        private final int ammoMax;
        private final int consumableMin;
        private final int consumableMax;
        private final int materialMin;
        private final int materialMax;
        private final float bookChance;
        private final int bookMinLevel;
        private final int bookMaxLevel;

        Rank(float[] rollChances, int ammoMin, int ammoMax, int consumableMin, int consumableMax,
             int materialMin, int materialMax, float bookChance, int bookMinLevel, int bookMaxLevel) {
            this.rollChances = rollChances;
            this.ammoMin = ammoMin;
            this.ammoMax = ammoMax;
            this.consumableMin = consumableMin;
            this.consumableMax = consumableMax;
            this.materialMin = materialMin;
            this.materialMax = materialMax;
            this.bookChance = bookChance;
            this.bookMinLevel = bookMinLevel;
            this.bookMaxLevel = bookMaxLevel;
        }
    }

    /** The addon's armour enchantments that can drop as books from bosses and bounties. */
    private static final ResourceLocation[] BOOK_ENCHANTMENTS = {
            new ResourceLocation("narutoaddon", "chakra_boost"),
            new ResourceLocation("narutoaddon", "chakra_regen"),
            new ResourceLocation("narutoaddon", "stamina_boost"),
            new ResourceLocation("narutoaddon", "stamina_regen"),
            new ResourceLocation("narutoaddon", "senin_chakra"),
            new ResourceLocation("narutoaddon", "senin_regen"),
            new ResourceLocation("narutoaddon", "chakra_efficiency"),
            new ResourceLocation("narutoaddon", "chakra_barrier")
    };

    private static List<Entry> mookPool;
    private static List<Entry> elitePool;
    private static List<Entry> bossPool;

    private static List<Entry> mookPool() {
        if (mookPool == null) {
            mookPool = List.of(
                    entry(NarutoItems.KUNAI.get(), 16),
                    entry(NarutoItems.SHURIKEN.get(), 16),
                    entry(NarutoItems.SENBON.get(), 14),
                    entry(NarutoItems.SMOKE_BOMB.get(), 6),
                    entry(NarutoItems.POISONED_NEEDLES.get(), 6),
                    entry(NarutoItems.EXPLOSIVE_KUNAI.get(), 3),
                    entry(NarutoItems.MILITARY_PILLS.get(), 8),
                    entry(NarutoItems.NINJA_RATION.get(), 6),
                    entry(NarutoItems.ONIGIRI.get(), 5),
                    entry(NarutoItems.DANGO.get(), 5),
                    entry(NarutoItems.CHAKRA_SEAL.get(), 6),
                    entry(NarutoItems.CHAKRA_CRYSTAL.get(), 6),
                    entry(NarutoItems.FABRIC.get(), 4),
                    entry(NarutoItems.ARMOR_PLATE.get(), 3),
                    entry(NarutoItems.NINJA_NOTE.get(), 3)
            );
        }
        return mookPool;
    }

    private static List<Entry> elitePool() {
        if (elitePool == null) {
            elitePool = List.of(
                    entry(NarutoItems.KUNAI.get(), 16),
                    entry(NarutoItems.SHURIKEN.get(), 16),
                    entry(NarutoItems.SENBON.get(), 14),
                    entry(NarutoItems.SMOKE_BOMB.get(), 8),
                    entry(NarutoItems.POISONED_NEEDLES.get(), 8),
                    entry(NarutoItems.EXPLOSIVE_KUNAI.get(), 7),
                    entry(NarutoItems.MILITARY_PILLS.get(), 8),
                    entry(NarutoItems.NINJA_RATION.get(), 6),
                    entry(NarutoItems.RAMEN.get(), 3),
                    entry(NarutoItems.ONIGIRI.get(), 4),
                    entry(NarutoItems.DANGO.get(), 4),
                    entry(NarutoItems.CHAKRA_SEAL.get(), 6),
                    entry(NarutoItems.CHAKRA_CRYSTAL.get(), 8),
                    entry(NarutoItems.FABRIC.get(), 4),
                    entry(NarutoItems.ARMOR_PLATE.get(), 4),
                    entry(NarutoItems.NINJA_NOTE.get(), 3),
                    entry(NarutoItems.TREASURE_MAP.get(), 3),
                    entry(NarutoItems.CHAKRA_BATTERY.get(), 2),
                    entry(NarutoItems.TRAINING_WEIGHTS.get(), 2),
                    entry(NarutoItems.CHAKRA_COMPASS.get(), 2),
                    entry(NarutoItems.HUNDRED_STRENGTH_SEAL.get(), 1)
            );
        }
        return elitePool;
    }

    private static List<Entry> bossPool() {
        if (bossPool == null) {
            bossPool = List.of(
                    entry(NarutoItems.KUNAI.get(), 18),
                    entry(NarutoItems.SHURIKEN.get(), 18),
                    entry(NarutoItems.SENBON.get(), 16),
                    entry(NarutoItems.SMOKE_BOMB.get(), 10),
                    entry(NarutoItems.POISONED_NEEDLES.get(), 10),
                    entry(NarutoItems.EXPLOSIVE_KUNAI.get(), 10),
                    entry(NarutoItems.MILITARY_PILLS.get(), 8),
                    entry(NarutoItems.NINJA_RATION.get(), 6),
                    entry(NarutoItems.RAMEN.get(), 4),
                    entry(NarutoItems.RAMEN_MISO.get(), 2),
                    entry(NarutoItems.RAMEN_PORK.get(), 2),
                    entry(NarutoItems.RAMEN_SEAFOOD.get(), 2),
                    entry(NarutoItems.CURRY.get(), 2),
                    entry(NarutoItems.SPINACH_PILL.get(), 2),
                    entry(NarutoItems.CURRY_PILL.get(), 2),
                    entry(NarutoItems.CHILI_PILL.get(), 2),
                    entry(NarutoItems.ONIGIRI.get(), 4),
                    entry(NarutoItems.DANGO.get(), 4),
                    entry(NarutoItems.CHAKRA_SEAL.get(), 8),
                    entry(NarutoItems.CHAKRA_CRYSTAL.get(), 10),
                    entry(NarutoItems.COMPRESSED_CHAKRA_SEAL_1.get(), 2),
                    entry(NarutoItems.FABRIC.get(), 4),
                    entry(NarutoItems.ARMOR_PLATE.get(), 4),
                    entry(NarutoItems.FABRIC_REINFORCED.get(), 3),
                    entry(NarutoItems.ARMOR_PLATE_GREEN.get(), 3),
                    entry(NarutoItems.NINJA_NOTE.get(), 3),
                    entry(NarutoItems.TREASURE_MAP.get(), 5),
                    entry(NarutoItems.CHAKRA_BATTERY.get(), 4),
                    entry(NarutoItems.TRAINING_WEIGHTS.get(), 3),
                    entry(NarutoItems.CHAKRA_COMPASS.get(), 4),
                    entry(NarutoItems.HUNDRED_STRENGTH_SEAL.get(), 2)
            );
        }
        return bossPool;
    }

    private static Entry entry(Item item, int weight) {
        return new Entry(item, weight);
    }

    private static Rank rankForTier(int tier) {
        return switch (Math.max(1, Math.min(5, tier))) {
            case 1 -> Rank.BOUNTY_T1;
            case 2 -> Rank.BOUNTY_T2;
            case 3 -> Rank.BOUNTY_T3;
            case 4 -> Rank.BOUNTY_T4;
            default -> Rank.BOUNTY_T5;
        };
    }

    private static List<Entry> poolFor(Rank rank) {
        return switch (rank) {
            case MOOK -> mookPool();
            case ELITE, BOUNTY_T1, BOUNTY_T2 -> elitePool();
            case BOSS_BODY, BOUNTY_T3, BOUNTY_T4, BOUNTY_T5 -> bossPool();
        };
    }

    /**
     * Rolls the drops of a styled mob or vanilla boss body and appends them to the death event.
     * Cartographer bounty targets are skipped: {@code BountyEvents} pays their promised reward
     * and calls {@link #dropBountyKit} itself so the two handlers never double up.
     */
    public static void onStyledMobDrops(Mob mob, ServerLevel level, LivingDropsEvent event) {
        if (mob == null || MobArts.isContractTarget(mob)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        boolean bossBody = MobArts.isBossBody(mob);
        boolean elite = data.getBoolean(MobArts.TAG_ELITE);
        boolean styled = !data.getString(MobArts.TAG_MOVES).isEmpty();
        if (!bossBody && !elite && !styled) {
            return;
        }
        Rank rank = bossBody ? Rank.BOSS_BODY : elite ? Rank.ELITE : Rank.MOOK;
        List<ItemStack> stacks = rollKit(rank, level.getRandom());
        if (stacks.isEmpty()) {
            return;
        }
        double x = mob.getX();
        double y = mob.getY() + mob.getBbHeight() * 0.5d;
        double z = mob.getZ();
        for (ItemStack stack : stacks) {
            event.getDrops().add(new ItemEntity(level, x, y, z, stack));
        }
    }

    /** Extra supplies a bounty target leaves beside its promised reward. */
    public static void dropBountyKit(ServerLevel level, Mob mob, int tier, RandomSource random) {
        List<ItemStack> stacks = rollKit(rankForTier(tier), random);
        double x = mob.getX();
        double y = mob.getY() + 0.4d;
        double z = mob.getZ();
        for (ItemStack stack : stacks) {
            ItemEntity item = new ItemEntity(level,
                    x + (random.nextDouble() - 0.5d) * 0.6d, y,
                    z + (random.nextDouble() - 0.5d) * 0.6d, stack);
            item.setDefaultPickUpDelay();
            level.addFreshEntity(item);
        }
    }

    /**
     * Bundle size for a stackable promise on a bounty note. Unique items always stay at one, and
     * the tier decides how many throwing weapons, rations or materials come in the stack.
     */
    public static int countForBountyDrop(Item item, int tier, RandomSource random) {
        return bundleSize(item, rankForTier(tier), random);
    }

    private static List<ItemStack> rollKit(Rank rank, RandomSource random) {
        List<ItemStack> result = new ArrayList<>();
        for (float chance : rank.rollChances) {
            if (chance < 1.0f && random.nextFloat() >= chance) {
                continue;
            }
            Entry picked = pick(poolFor(rank), random);
            if (picked == null) {
                continue;
            }
            int count = bundleSize(picked.item(), rank, random);
            if (count > 0) {
                result.add(new ItemStack(picked.item(), count));
            }
        }
        if (rank.bookChance > 0.0f && random.nextFloat() < rank.bookChance) {
            ItemStack book = rollEnchantedBook(rank, random);
            if (!book.isEmpty()) {
                result.add(book);
            }
        }
        return result;
    }

    /** One enchanted book from the addon's armour enchantments, its level scaled by the rank. */
    private static ItemStack rollEnchantedBook(Rank rank, RandomSource random) {
        ResourceLocation id = BOOK_ENCHANTMENTS[random.nextInt(BOOK_ENCHANTMENTS.length)];
        Enchantment enchantment = BuiltInRegistries.ENCHANTMENT.get(id);
        if (enchantment == null) {
            return ItemStack.EMPTY;
        }
        int maxLevel = Math.min(rank.bookMaxLevel, enchantment.getMaxLevel());
        int minLevel = Math.min(rank.bookMinLevel, maxLevel);
        int level = minLevel >= maxLevel ? maxLevel
                : minLevel + random.nextInt(maxLevel - minLevel + 1);
        return EnchantedBookItem.createForEnchantment(
                new EnchantmentInstance(enchantment, Math.max(1, level)));
    }

    private static int bundleSize(Item item, Rank rank, RandomSource random) {
        Kind kind = kindOf(item);
        int maxStack = Math.max(1, item.getMaxStackSize());
        if (kind == Kind.VALUABLE || maxStack <= 1) {
            return 1;
        }
        int min;
        int max;
        switch (kind) {
            case AMMO -> {
                min = rank.ammoMin;
                max = rank.ammoMax;
            }
            case CONSUMABLE -> {
                min = rank.consumableMin;
                max = rank.consumableMax;
            }
            case MATERIAL -> {
                min = rank.materialMin;
                max = rank.materialMax;
            }
            default -> {
                return 1;
            }
        }
        int rolled = min >= max ? min : min + random.nextInt(max - min + 1);
        return Math.max(1, Math.min(rolled, maxStack));
    }

    private static Kind kindOf(Item item) {
        if (item == NarutoItems.KUNAI.get()
                || item == NarutoItems.SHURIKEN.get()
                || item == NarutoItems.SENBON.get()
                || item == NarutoItems.EXPLOSIVE_KUNAI.get()
                || item == NarutoItems.SMOKE_BOMB.get()
                || item == NarutoItems.POISONED_NEEDLES.get()) {
            return Kind.AMMO;
        }
        if (item == NarutoItems.MILITARY_PILLS.get()
                || item == NarutoItems.NINJA_RATION.get()
                || item == NarutoItems.ONIGIRI.get()
                || item == NarutoItems.DANGO.get()
                || item == NarutoItems.RAMEN.get()
                || item == NarutoItems.RAMEN_MISO.get()
                || item == NarutoItems.RAMEN_PORK.get()
                || item == NarutoItems.RAMEN_SEAFOOD.get()
                || item == NarutoItems.CURRY.get()
                || item == NarutoItems.SPINACH_PILL.get()
                || item == NarutoItems.CURRY_PILL.get()
                || item == NarutoItems.CHILI_PILL.get()) {
            return Kind.CONSUMABLE;
        }
        if (item == NarutoItems.CHAKRA_CRYSTAL.get()
                || item == NarutoItems.CHAKRA_SEAL.get()
                || item == NarutoItems.COMPRESSED_CHAKRA_SEAL_1.get()
                || item == NarutoItems.COMPRESSED_CHAKRA_SEAL_2.get()
                || item == NarutoItems.FABRIC.get()
                || item == NarutoItems.ARMOR_PLATE.get()
                || item == NarutoItems.FABRIC_REINFORCED.get()
                || item == NarutoItems.ARMOR_PLATE_GREEN.get()) {
            return Kind.MATERIAL;
        }
        return Kind.VALUABLE;
    }

    private static Entry pick(List<Entry> entries, RandomSource random) {
        int total = 0;
        for (Entry entry : entries) {
            if (entry.weight() > 0) {
                total += entry.weight();
            }
        }
        if (total <= 0) {
            return null;
        }
        int roll = random.nextInt(total);
        for (Entry entry : entries) {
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
}
