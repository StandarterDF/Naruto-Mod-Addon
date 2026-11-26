package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.jutsus.SuggestionAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * The haggling half of Suggestion, applied to the one merchant that was swayed.
 *
 * <p>Vanilla discounts are read from the trading player: {@code Villager#updateSpecialPrices} asks
 * for reputation and for the hero-of-the-village effect on the <em>player</em>. That made a
 * suggestion either do nothing (when the effect was put on the villager) or turn the caster into a
 * village-wide hero who also collected gifts from every profession. Here the mark lives on the
 * merchant instead: while it lasts and for the caster who left it, every offer of that trade gets
 * a discount when the menu opens, and the prices are cleared again when the menu closes.</p>
 *
 * <p>The gate is {@link Merchant}, not {@code AbstractVillager}: modded traders (Goblin Traders,
 * Undergarden's Stoneborn, Ribbits) are merchants with their own entity classes, and they open the
 * same {@link MerchantMenu}. The mark still needs a {@link Mob}, because it lives in the entity's
 * persistent data.</p>
 *
 * <p>Ordering matters. A villager runs {@code updateSpecialPrices} before it opens the menu, so the
 * gossip discount is already on the offers and ours is added on top; a wandering trader has no such
 * step. Closing a villager trade also resets its special prices, but neither a wandering trader nor
 * a modded merchant does that, so this menu remembers how much it took off each offer and puts back
 * exactly that on close. A full reset would wipe price adjustments another mod made; the equality
 * check also skips offers whose diff was already reset by the villager's own {@code stopTrading},
 * which runs before {@code removed} reaches this hook.</p>
 */
@Mixin(MerchantMenu.class)
public abstract class SuggestedTradeMixin {

    /** Offers this menu discounted, with their diff before and after our change. */
    @Unique
    private List<MerchantOffer> narutoaddon$discountedOffers;
    @Unique
    private List<Integer> narutoaddon$diffsBefore;
    @Unique
    private List<Integer> narutoaddon$diffsAfter;

    @Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/item/trading/Merchant;)V",
            at = @At("TAIL"))
    private void narutoaddon$applySuggestedPrice(int id, Inventory inventory, Merchant trader, CallbackInfo ci) {
        Player player = inventory.player;
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (!(trader instanceof Mob merchant)
                || !SuggestionAbility.hasSuggestedPrice(merchant, player)) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        List<MerchantOffer> offers = new ArrayList<>();
        List<Integer> before = new ArrayList<>();
        List<Integer> after = new ArrayList<>();
        for (MerchantOffer offer : trader.getOffers()) {
            int discount = SuggestionAbility.discountFor(offer, data);
            if (discount <= 0) {
                continue;
            }
            int oldDiff = offer.getSpecialPriceDiff();
            int newDiff = oldDiff - discount;
            offer.setSpecialPriceDiff(newDiff);
            offers.add(offer);
            before.add(oldDiff);
            after.add(newDiff);
        }
        if (!offers.isEmpty()) {
            this.narutoaddon$discountedOffers = offers;
            this.narutoaddon$diffsBefore = before;
            this.narutoaddon$diffsAfter = after;
        }
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void narutoaddon$clearSuggestedPrice(Player player, CallbackInfo ci) {
        List<MerchantOffer> offers = this.narutoaddon$discountedOffers;
        if (offers == null) {
            return;
        }
        this.narutoaddon$discountedOffers = null;
        List<Integer> diffsBefore = this.narutoaddon$diffsBefore;
        List<Integer> diffsAfter = this.narutoaddon$diffsAfter;
        this.narutoaddon$diffsBefore = null;
        this.narutoaddon$diffsAfter = null;
        if (player.level().isClientSide) {
            return;
        }
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            int after = diffsAfter.get(i);
            // Only undo our own change. A villager has already zeroed every diff in stopTrading
            // (called from super.removed), and a merchant may have rebuilt its offers since.
            if (offer.getSpecialPriceDiff() == after) {
                offer.setSpecialPriceDiff(diffsBefore.get(i));
            }
        }
    }
}
