package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Guarantees that a wandering trader always has at least one technique on the stall.
 *
 * <p>Vanilla builds the trader's offers from a shared generic list once, when they are first asked
 * for. In a modded pack that list also collects entries from other mods, so the five picks can come
 * out as trail food and nothing else - the caster finds the one merchant who could have carried a
 * Mangekyo secret and walks away with none. This handler runs when the trader joins the level, lets
 * vanilla generate the offers, and, only when not a single technique is among them, adds one more:
 * Eight Gates and the Mangekyo scrolls are weighted high because those are the finds the wanderer
 * is meant to offer on a fresh save.</p>
 *
 * <p>The added offer is part of the trader's own {@link MerchantOffers} and is saved with the
 * entity, so a relog does not stack a second one: the next join simply finds a technique and does
 * nothing.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WanderingTraderAssortment {

    /** One possible guarantee offer: what, how many emeralds, how likely, how much xp. */
    private record Sale(Item item, int emeralds, int weight, int xp) {
    }

    private static List<Sale> sales;
    private static List<Item> wanted;

    private WanderingTraderAssortment() {
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof WanderingTrader trader)) {
            return;
        }
        MerchantOffers offers = trader.getOffers();
        for (MerchantOffer offer : offers) {
            if (wanted().contains(offer.getResult().getItem())) {
                return;
            }
        }
        Sale sale = pick(trader.level().random);
        if (sale == null) {
            return;
        }
        offers.add(new MerchantOffer(new ItemStack(Items.EMERALD, sale.emeralds()),
                new ItemStack(sale.item()), 1, sale.xp(), 0.05f));
    }

    /** The weighted fallback: Eight Gates first, then the seven Mangekyo secrets, then the base eyes. */
    private static List<Sale> sales() {
        if (sales == null) {
            sales = List.of(
                    new Sale(NarutoItems.SCROLL_EIGHT_GATES.get(), 48, 8, 20),
                    new Sale(NarutoItems.SCROLL_AMATERASU.get(), 40, 6, 25),
                    new Sale(NarutoItems.SCROLL_TSUKUYOMI.get(), 40, 6, 25),
                    new Sale(NarutoItems.SCROLL_SUSANOO.get(), 40, 6, 25),
                    new Sale(NarutoItems.SCROLL_KOTOAMATSUKAMI.get(), 40, 6, 25),
                    new Sale(NarutoItems.SCROLL_IZANAGI.get(), 40, 6, 25),
                    new Sale(NarutoItems.SCROLL_IZANAMI.get(), 40, 6, 25),
                    new Sale(NarutoItems.SCROLL_KAGUTSUCHI.get(), 40, 6, 25),
                    new Sale(NarutoItems.SCROLL_SHARINGAN.get(), 32, 1, 20),
                    new Sale(NarutoItems.SCROLL_BYAKUGAN.get(), 32, 1, 20));
        }
        return sales;
    }

    /**
     * The finds the wanderer exists for: the Eight Gates and the Mangekyo secrets. A base eye on the
     * stall does not satisfy the guarantee - those are already the easy half of the eye lines.
     */
    private static List<Item> wanted() {
        if (wanted == null) {
            wanted = sales().stream()
                    .map(Sale::item)
                    .filter(item -> item != NarutoItems.SCROLL_SHARINGAN.get()
                            && item != NarutoItems.SCROLL_BYAKUGAN.get())
                    .toList();
        }
        return wanted;
    }

    private static Sale pick(RandomSource random) {
        int total = 0;
        for (Sale sale : sales()) {
            total += sale.weight();
        }
        if (total <= 0) {
            return null;
        }
        int roll = random.nextInt(total);
        for (Sale sale : sales()) {
            roll -= sale.weight();
            if (roll < 0) {
                return sale;
            }
        }
        return null;
    }
}
