package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Passive Senrigan perk: "Merchant Sympathy".
 *
 * <p>While the far eye is open, traders read the caster's intent and offer their goods at the best
 * possible price: every offer's effective cost A is clamped to a single item of its base currency
 * when the player interacts with a trader.</p>
 *
 * <p>The gate is {@link Merchant}, not {@code AbstractVillager}. All traders in the pack - villagers,
 * the wandering trader, Goblin Traders, Undergarden's Stoneborn, Ribbit merchants, Legendary
 * Monsters' Stratling, Supplementaries' Red Merchant - trade through the same {@code Merchant}
 * contract; several of them are not villagers at all, and Red Merchant even opens its own trade
 * window instead of {@code MerchantMenu}. An interaction event is therefore the one hook they all
 * share.</p>
 *
 * <p>Because an interaction only <em>starts</em> a trade, the perk has to be taken back when the
 * trade ends: a villager resets its special prices in {@code stopTrading}, but a modded merchant
 * does not, and cheap prices left on the offers would stay cheap for every other customer. The
 * discount is recorded per offer and put back as soon as {@code getTradingPlayer()} is empty again
 * (with a short grace so the trade window can open; if the interaction was refused, the grace simply
 * expires and the prices are restored). Only the share this class took off is returned - a diff the
 * merchant changed meanwhile is left alone. A vanilla {@link Villager} is skipped only if its window
 * actually opened, because then it has already zeroed every diff itself before the menu removal is
 * seen here; a villager that never opened a window never ran {@code stopTrading}, so its borrowed
 * diffs are still ours and are given back like any other merchant's.</p>
 *
 * <p>The discount is applied through {@link MerchantOffer#setSpecialPriceDiff(int)} rather than by
 * rewriting the offer, so the underlying trades and their demand/stock state stay intact.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganTradeEvents {

    /** Ticks the trade window is given to open before an unclaimed discount is taken back. */
    private static final long OPEN_GRACE_TICKS = 2L;

    /** Discounts currently out on loan, by trader UUID. Server thread only. */
    private static final Map<UUID, Deal> DEALS = new HashMap<>();

    private SenriganTradeEvents() {
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Entity target = event.getTarget();
        if (!(target instanceof Merchant merchant)) return;
        if (!NarutoConfig.senriganEnabled) return;
        // Somebody else is already at this counter: the interaction will not open a trade, and the
        // offers it is using are shared, so leave them alone.
        if (merchant.getTradingPlayer() != null) return;
        UUID id = target.getUUID();
        if (DEALS.containsKey(id)) return;

        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !SenriganAbility.isActive(ninjaData)) return;

        MerchantOffers offers = merchant.getOffers();
        if (offers.isEmpty()) return;

        int[] before = new int[offers.size()];
        int[] after = new int[offers.size()];
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            int oldDiff = offer.getSpecialPriceDiff();
            before[i] = oldDiff;
            after[i] = oldDiff;
            if (offer.getBaseCostA().isEmpty()) continue;
            // Clamp the asking stack to one item, exactly as the old villager-only perk did.
            int newDiff = 1 - offer.getBaseCostA().getCount();
            if (newDiff != oldDiff) {
                offer.setSpecialPriceDiff(newDiff);
                after[i] = newDiff;
            }
        }
        DEALS.put(id, new Deal(merchant, target, offers, before, after, target.level().getGameTime()));
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DEALS.isEmpty()) return;
        if (!(event.level instanceof ServerLevel)) return;
        Iterator<Map.Entry<UUID, Deal>> iterator = DEALS.entrySet().iterator();
        while (iterator.hasNext()) {
            Deal deal = iterator.next().getValue();
            if (deal.trader.isRemoved()) {
                iterator.remove();
                continue;
            }
            if (deal.merchant.getTradingPlayer() != null) {
                // The window really opened; a vanilla villager owns the diffs from now on.
                deal.tradeOpened = true;
                continue;
            }
            if (deal.trader.level().getGameTime() - deal.appliedAt < OPEN_GRACE_TICKS) continue;
            restore(deal);
            iterator.remove();
        }
    }

    /** Puts back only the diffs this class changed, and only if nobody has reset them since. */
    private static void restore(Deal deal) {
        // A villager that really opened its window has zeroed every diff in stopTrading already, and
        // touching them again could bring back the hero/gossip discount after the trade has ended. A
        // villager whose window never opened never ran stopTrading, so the diffs are still ours and
        // must be given back - otherwise a refused interaction leaves the trader cheap forever.
        if (deal.tradeOpened && deal.merchant instanceof Villager) return;
        MerchantOffers offers = deal.merchant.getOffers();
        if (offers != deal.offers || offers.size() != deal.before.length) return;
        for (int i = 0; i < offers.size(); i++) {
            if (deal.after[i] == deal.before[i]) continue;
            MerchantOffer offer = offers.get(i);
            if (offer.getSpecialPriceDiff() == deal.after[i]) {
                offer.setSpecialPriceDiff(deal.before[i]);
            }
        }
    }

    /** One trade's borrowed discount: what each offer had before and what this class set. */
    private static final class Deal {
        private final Merchant merchant;
        private final Entity trader;
        private final MerchantOffers offers;
        private final int[] before;
        private final int[] after;
        private final long appliedAt;
        /** Set once the trade window was seen open, i.e. the merchant owns the diffs again. */
        private boolean tradeOpened;

        private Deal(Merchant merchant, Entity trader, MerchantOffers offers,
                     int[] before, int[] after, long appliedAt) {
            this.merchant = merchant;
            this.trader = trader;
            this.offers = offers;
            this.before = before;
            this.after = after;
            this.appliedAt = appliedAt;
        }
    }
}
