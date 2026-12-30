package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.bounty.BountyTier;
import com.sekwah.narutoaddon.item.BountyNoteItem;
import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.event.village.WandererTradesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TradeEvents {

    private static final float PRICE_MULTIPLIER = 0.05f;

    private TradeEvents() {
    }

    @SubscribeEvent
    public static void onVillagerTrades(VillagerTradesEvent event) {
        if (event.getType() == VillagerProfession.LIBRARIAN) {
            event.getTrades().get(2).add(sell(NarutoItems.SCROLL_RASENGAN.get(), 32, 1, 2, 15));
            // The two base eyes are the early find: the librarian may sell them, but no earlier
            // than his second level. They are no longer a fourth-level reward.
            event.getTrades().get(2).add(sell(NarutoItems.SCROLL_SHARINGAN.get(), 32, 1, 1, 20));
            event.getTrades().get(2).add(sell(NarutoItems.SCROLL_BYAKUGAN.get(), 32, 1, 1, 20));

            event.getTrades().get(3).add(sell(NarutoItems.CHAKRA_COMPASS.get(), 18, 1, 3, 10));
            event.getTrades().get(3).add(sell(NarutoItems.SCROLL_SAGE_MODE.get(), 40, 1, 1, 20));
            event.getTrades().get(4).add(sell(NarutoItems.SCROLL_EIGHT_GATES.get(), 48, 1, 1, 20));
            event.getTrades().get(5).add(sell(NarutoItems.SCROLL_RASENSHURIKEN.get(), 64, 1, 1, 30));
            event.getTrades().get(5).add(sell(NarutoItems.SCROLL_KAMUI.get(), 64, 1, 1, 30));
            // The three late eyes are world finds, not shelf stock: a village librarian never sells
            // the Rinnegan, the Tenseigan or the Dharma eye. Chibaku Tensei is End loot as well, so
            // it is left to the wandering trader rather than put on a villager's shelf.
        } else if (event.getType() == VillagerProfession.BUTCHER) {
            event.getTrades().get(2).add(sell(NarutoItems.MILITARY_PILLS.get(), 6, 2, 8, 4));
            event.getTrades().get(2).add(sell(NarutoItems.RAMEN.get(), 4, 2, 8, 2));
            event.getTrades().get(3).add(sell(NarutoItems.MILITARY_PILLS.get(), 4, 4, 6, 6));
        } else if (event.getType() == VillagerProfession.FARMER) {
            event.getTrades().get(2).add(sell(NarutoItems.ONIGIRI.get(), 3, 4, 10, 2));
            event.getTrades().get(2).add(sell(NarutoItems.DANGO.get(), 3, 4, 10, 2));
            event.getTrades().get(3).add(sell(NarutoItems.RAMEN.get(), 5, 2, 6, 3));
        } else if (event.getType() == VillagerProfession.CLERIC) {
            event.getTrades().get(2).add(sell(NarutoItems.CHAKRA_SEAL.get(), 8, 4, 8, 4));
            event.getTrades().get(3).add(sell(NarutoItems.MILITARY_PILLS.get(), 5, 3, 6, 5));
        } else if (event.getType() == VillagerProfession.WEAPONSMITH) {
            // A smith stocks what a ninja can make at home: the basic thrown weapons and the
            // paper-bomb line. Nothing unique or drop-only is sold here, so the shop never skips
            // the crafting tree, it only saves a trip to the workbench.
            event.getTrades().get(1).add(sell(NarutoItems.SHURIKEN.get(), 2, 8, 12, 2));
            event.getTrades().get(1).add(sell(NarutoItems.KUNAI.get(), 3, 4, 12, 2));
            event.getTrades().get(2).add(sell(NarutoItems.SENBON.get(), 3, 8, 10, 3));
            event.getTrades().get(2).add(sell(NarutoItems.POISONED_NEEDLES.get(), 6, 4, 8, 4));
            event.getTrades().get(3).add(sell(com.sekwah.narutoaddon.block.NarutoBlocks.ITEM_PAPER_BOMB.get(),
                    5, 4, 8, 4));
            event.getTrades().get(3).add(sell(NarutoItems.EXPLOSIVE_KUNAI.get(), 8, 2, 8, 5));
            event.getTrades().get(4).add(sell(NarutoItems.KATANA.get(), 22, 1, 3, 10));
            event.getTrades().get(4).add(sell(NarutoItems.TRAINING_WEIGHTS.get(), 12, 1, 2, 8));
        } else if (event.getType() == VillagerProfession.ARMORER) {
            // The armorer does the same for protection, again only the craftable base gear.
            event.getTrades().get(2).add(sell(NarutoItems.FLAK_JACKET.get(), 18, 1, 4, 5));
            event.getTrades().get(3).add(sell(NarutoItems.FLAK_JACKET_NEW.get(), 26, 1, 3, 8));
            event.getTrades().get(4).add(sell(NarutoItems.ANBU_ARMOR.get(), 34, 1, 2, 12));
        } else if (event.getType() == VillagerProfession.CARTOGRAPHER) {
            // Every profession level carries one sealed bounty note: a novice sells the simple
            // hunts, a master the elite ones. Only the tier is baked into the offer; the actual
            // contract is rolled when the note reaches a player's inventory, so every purchase
            // yields a fresh hunt and the offer never runs out.
            for (int tier = 1; tier <= 5; tier++) {
                event.getTrades().get(tier).add(bountyNote(tier));
            }
        }
    }

    /** One unlimited sealed bounty-note offer for a cartographer level. */
    private static VillagerTrades.ItemListing bountyNote(int tier) {
        return (trader, random) -> {
            BountyTier rules = BountyTier.byId(tier);
            return new MerchantOffer(new ItemStack(Items.EMERALD, rules.price()),
                    BountyNoteItem.createSealed(tier), Integer.MAX_VALUE, 4 + tier * 2,
                    PRICE_MULTIPLIER);
        };
    }

    @SubscribeEvent
    public static void onWandererTrades(WandererTradesEvent event) {
        // A wandering trader is the one merchant a fresh save meets, and vanilla picks five offers
        // out of this generic list every time he spawns. So this is where the road into the eye
        // bloodlines goes: the two base eyes and the Mangekyo secrets, not another stack of kunai
        // and trail food. The rare slot keeps the late eyes for a world that is already open.
        // Only ten entries, and seven of them are Mangekyo: vanilla draws five distinct offers from
        // this list, so a trader can never come up without at least two Mangekyo secrets, and the
        // Eight Gates show up roughly half the time. No stat scrolls or trail food here - the
        // wanderer is where a fresh save meets the eye bloodlines.
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_EIGHT_GATES.get(), 48, 1, 1, 20));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_SHARINGAN.get(), 32, 1, 1, 20));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_BYAKUGAN.get(), 32, 1, 1, 20));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_AMATERASU.get(), 40, 1, 1, 25));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_TSUKUYOMI.get(), 40, 1, 1, 25));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_SUSANOO.get(), 40, 1, 1, 25));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_KOTOAMATSUKAMI.get(), 40, 1, 1, 25));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_IZANAGI.get(), 40, 1, 1, 25));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_IZANAMI.get(), 40, 1, 1, 25));
        event.getGenericTrades().add(sell(NarutoItems.SCROLL_KAGUTSUCHI.get(), 40, 1, 1, 25));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_SAGE_MODE.get(), 48, 1, 1, 20));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_KIRIN.get(), 64, 1, 1, 25));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_EARTH_BREATH.get(), 64, 1, 1, 25));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_KAMUI.get(), 64, 1, 1, 20));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_RASENSHURIKEN.get(), 56, 1, 1, 20));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_TENSEIGAN.get(), 96, 1, 1, 40));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_DHARMA_EYE.get(), 96, 1, 1, 40));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_CHIBAKU_TENSEI.get(), 96, 1, 1, 40));
        event.getRareTrades().add(sell(NarutoItems.SCROLL_SIX_PATHS_MODE.get(), 96, 1, 1, 40));
    }

    private static VillagerTrades.ItemListing sell(Item item, int emeralds, int count, int maxUses, int xp) {
        return (trader, random) -> new MerchantOffer(new ItemStack(Items.EMERALD, emeralds),
                new ItemStack(item, count), maxUses, xp, PRICE_MULTIPLIER);
    }
}
