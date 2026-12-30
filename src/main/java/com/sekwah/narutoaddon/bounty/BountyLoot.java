package com.sekwah.narutoaddon.bounty;

import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.item.StatScrollItem;
import com.sekwah.narutoaddon.item.TrainingScrollItem;
import com.sekwah.narutoaddon.loot.NinjaMobDrops;
import com.sekwah.narutoaddon.skills.SkillBranch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * Weighted loot tables of the bounty ladder. One promised reward is rolled per kill: the tier's
 * drop chance decides whether it falls, then a weighted pick decides what. Stackable supplies
 * come as a bundle whose size grows with the tier (see {@code NinjaMobDrops}); unique items
 * such as Minato's kunai, chakra batteries or scrolls always drop as one copy.
 *
 * <p>Weights are relative, not percentages. Variant rows (a stat scroll, an ANBU mask, a flak
 * jacket, a named Mist blade) resolve to one concrete item when the note is written, so the
 * reward printed on the paper is always the exact item the target can drop.</p>
 */
public final class BountyLoot {

    private BountyLoot() {
    }

    /** How one row resolves to a concrete item. */
    private enum Variant {
        FIXED, STAT_SCROLL, MASK, FLAK, NAMED_BLADE
    }

    private record Entry(Item item, Variant variant, int weight) {
    }

    /** Stat scroll items with their relative roll weights (the flow scrolls are the rare ones). */
    private static final Item[] STAT_SCROLL_ITEMS = {
            NarutoItems.SCROLL_CHAKRA.get(), NarutoItems.SCROLL_STAMINA.get(),
            NarutoItems.SCROLL_VITALITY.get(), NarutoItems.SCROLL_STRENGTH.get(),
            NarutoItems.SCROLL_CHAKRA_REGEN.get(), NarutoItems.SCROLL_STAMINA_REGEN.get()
    };
    private static final int[] STAT_SCROLL_WEIGHTS = {10, 8, 8, 5, 1, 1};

    private static final Item[] MASK_ITEMS = {
            NarutoItems.RED_ANBU_MASK.get(), NarutoItems.YELLOW_ANBU_MASK.get(),
            NarutoItems.GREEN_ANBU_MASK.get(), NarutoItems.BLUE_ANBU_MASK.get(),
            NarutoItems.MIST_ANBU_MASK.get()
    };

    private static final Item[] NAMED_BLADE_ITEMS = {
            NarutoItems.SAMEHADA.get(), NarutoItems.KUBIKIRIBOCHO.get(),
            NarutoItems.HIDAN_SCYTHE.get(), NarutoItems.HIRAMEKAREI.get(),
            NarutoItems.SHIBUKI.get(), NarutoItems.KIBA.get(), NarutoItems.NUIBARI.get(),
            NarutoItems.KABUTOWARI.get()
    };

    private static final Set<SkillBranch> EXCLUDED_TECHNIQUE_BRANCHES =
            Set.of(SkillBranch.DHARMA, SkillBranch.TENSEIGAN);

    private static List<Entry>[] tables;

    @SuppressWarnings("unchecked")
    private static List<Entry> entries(int tier) {
        if (tables == null) {
            List<Entry>[] built = new List[5];
            built[0] = List.of(
                    fixed(NarutoItems.MINATO_KUNAI.get(), 16),
                    fixed(NarutoItems.SMOKE_BOMB.get(), 14),
                    fixed(NarutoItems.POISONED_NEEDLES.get(), 12),
                    fixed(NarutoItems.MILITARY_PILLS.get(), 12),
                    fixed(NarutoItems.NINJA_RATION.get(), 10),
                    fixed(NarutoItems.TREASURE_MAP.get(), 10),
                    fixed(NarutoItems.CHAKRA_CRYSTAL.get(), 10),
                    fixed(NarutoItems.CHAKRA_SEAL.get(), 8),
                    variant(Variant.STAT_SCROLL, 8)
            );
            built[1] = List.of(
                    variant(Variant.STAT_SCROLL, 14),
                    fixed(NarutoItems.MINATO_KUNAI.get(), 14),
                    fixed(NarutoItems.CHAKRA_CRYSTAL.get(), 12),
                    fixed(NarutoItems.TECHNIQUE_SCROLL.get(), 10),
                    fixed(NarutoItems.TREASURE_MAP.get(), 10),
                    fixed(NarutoItems.EXPLOSIVE_KUNAI.get(), 8),
                    variant(Variant.FLAK, 8),
                    fixed(NarutoItems.CHAKRA_BATTERY.get(), 6),
                    fixed(NarutoItems.CHAKRA_COMPASS.get(), 6),
                    variant(Variant.MASK, 6),
                    fixed(NarutoItems.TRAINING_WEIGHTS.get(), 6)
            );
            built[2] = List.of(
                    variant(Variant.STAT_SCROLL, 16),
                    fixed(NarutoItems.TECHNIQUE_SCROLL.get(), 14),
                    fixed(NarutoItems.MINATO_KUNAI.get(), 10),
                    fixed(NarutoItems.CHAKRA_BATTERY.get(), 10),
                    variant(Variant.FLAK, 10),
                    fixed(NarutoItems.CHAKRA_CRYSTAL.get(), 8),
                    variant(Variant.MASK, 8),
                    fixed(NarutoItems.TREASURE_MAP.get(), 8),
                    fixed(NarutoItems.ANBU_ARMOR.get(), 6),
                    fixed(NarutoItems.TRAINING_WEIGHTS.get(), 6),
                    fixed(NarutoItems.HUNDRED_STRENGTH_SEAL.get(), 4)
            );
            built[3] = List.of(
                    variant(Variant.STAT_SCROLL, 16),
                    fixed(NarutoItems.TECHNIQUE_SCROLL.get(), 14),
                    fixed(NarutoItems.CHAKRA_BATTERY.get(), 10),
                    fixed(NarutoItems.HUNDRED_STRENGTH_SEAL.get(), 8),
                    fixed(NarutoItems.ANBU_ARMOR.get(), 8),
                    fixed(NarutoItems.MINATO_KUNAI.get(), 8),
                    variant(Variant.MASK, 6),
                    fixed(NarutoItems.CHAKRA_CRYSTAL.get(), 6),
                    fixed(NarutoItems.AKATSUKI_CLOAK.get(), 5),
                    fixed(NarutoItems.TRAINING_WEIGHTS.get(), 5),
                    fixed(NarutoItems.TREASURE_MAP.get(), 4),
                    fixed(NarutoItems.CHAKRA_COMPASS.get(), 4),
                    variant(Variant.FLAK, 4),
                    fixed(NarutoItems.TONERI_SCARF.get(), 2)
            );
            built[4] = List.of(
                    variant(Variant.STAT_SCROLL, 16),
                    fixed(NarutoItems.TECHNIQUE_SCROLL.get(), 14),
                    fixed(NarutoItems.HUNDRED_STRENGTH_SEAL.get(), 12),
                    fixed(NarutoItems.CHAKRA_BATTERY.get(), 10),
                    fixed(NarutoItems.AKATSUKI_CLOAK.get(), 8),
                    fixed(NarutoItems.ANBU_ARMOR.get(), 6),
                    fixed(NarutoItems.MINATO_KUNAI.get(), 6),
                    fixed(NarutoItems.CHAKRA_CRYSTAL.get(), 6),
                    variant(Variant.MASK, 5),
                    fixed(NarutoItems.TONERI_SCARF.get(), 4),
                    fixed(NarutoItems.TREASURE_MAP.get(), 4),
                    fixed(NarutoItems.TRAINING_WEIGHTS.get(), 3),
                    fixed(NarutoItems.CHAKRA_COMPASS.get(), 3),
                    variant(Variant.NAMED_BLADE, 3)
            );
            tables = built;
        }
        return tables[Math.max(0, Math.min(tables.length - 1, tier - 1))];
    }

    private static Entry fixed(Item item, int weight) {
        return new Entry(item, Variant.FIXED, weight);
    }

    private static Entry variant(Variant variant, int weight) {
        return new Entry(null, variant, weight);
    }

    /** Picks one concrete reward item for a freshly written note with this tier. */
    public static Item rollRewardItem(int tier, RandomSource random) {
        Entry picked = pick(entries(tier), random);
        if (picked == null) {
            return NarutoItems.CHAKRA_CRYSTAL.get();
        }
        switch (picked.variant()) {
            case STAT_SCROLL: {
                int total = 0;
                for (int weight : STAT_SCROLL_WEIGHTS) {
                    total += weight;
                }
                int roll = random.nextInt(total);
                for (int i = 0; i < STAT_SCROLL_ITEMS.length; i++) {
                    roll -= STAT_SCROLL_WEIGHTS[i];
                    if (roll < 0) {
                        return STAT_SCROLL_ITEMS[i];
                    }
                }
                return STAT_SCROLL_ITEMS[0];
            }
            case MASK:
                return MASK_ITEMS[random.nextInt(MASK_ITEMS.length)];
            case FLAK:
                return random.nextBoolean() ? NarutoItems.FLAK_JACKET.get()
                        : NarutoItems.FLAK_JACKET_NEW.get();
            case NAMED_BLADE:
                return NAMED_BLADE_ITEMS[random.nextInt(NAMED_BLADE_ITEMS.length)];
            default:
                return picked.item();
        }
    }

    /**
     * Builds the stack a slain target drops for its promised reward: the exact item printed on
     * the note, in a bundle sized by the contract tier for stackable supplies and one copy for
     * unique gear. A technique scroll rolls its technique on the spot and leans towards arts the
     * killer does not know yet, the same way chest scrolls do.
     */
    public static ItemStack createDrop(String itemId, int tier, RandomSource random,
                                       @Nullable Player killer) {
        ResourceLocation key = ResourceLocation.tryParse(itemId);
        Item item = key == null ? null : ForgeRegistries.ITEMS.getValue(key);
        if (item == null || item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        if (item == NarutoItems.TECHNIQUE_SCROLL.get()) {
            return TrainingScrollItem.randomScroll(random, killer, EXCLUDED_TECHNIQUE_BRANCHES);
        }
        if (item instanceof StatScrollItem statScroll) {
            return statScroll.createRolled();
        }
        int count = NinjaMobDrops.countForBountyDrop(item, tier, random);
        return new ItemStack(item, count);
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
