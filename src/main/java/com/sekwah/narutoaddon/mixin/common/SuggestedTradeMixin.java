package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.jutsus.SuggestionAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.world.entity.npc.AbstractVillager;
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
 * <p>Ordering matters. A villager runs {@code updateSpecialPrices} before it opens the menu, so the
 * gossip discount is already on the offers and ours is added on top; a wandering trader has no such
 * step. Closing a villager trade also resets its special prices, but a wandering trader's would keep
 * ours forever, so this menu clears its own discount on close.</p>
 */
@Mixin(MerchantMenu.class)
public abstract class SuggestedTradeMixin {

    /** Whether this menu is the one that put a suggested discount on the offers. */
    @Unique
    private boolean narutoaddon$suggestedDiscount;

    @Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/item/trading/Merchant;)V",
            at = @At("TAIL"))
    private void narutoaddon$applySuggestedPrice(int id, Inventory inventory, Merchant trader, CallbackInfo ci) {
        Player player = inventory.player;
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (!(trader instanceof AbstractVillager merchant)
                || !SuggestionAbility.hasSuggestedPrice(merchant, player)) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        for (MerchantOffer offer : trader.getOffers()) {
            int discount = SuggestionAbility.discountFor(offer, data);
            if (discount > 0) {
                offer.addToSpecialPriceDiff(-discount);
            }
        }
        this.narutoaddon$suggestedDiscount = true;
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void narutoaddon$clearSuggestedPrice(Player player, CallbackInfo ci) {
        if (!this.narutoaddon$suggestedDiscount) {
            return;
        }
        this.narutoaddon$suggestedDiscount = false;
        if (player.level().isClientSide) {
            return;
        }
        // Safe for a villager too: it has just reset its own prices in stopTrading, and the next
        // trade rebuilds the gossip discount. A wandering trader has no such reset of its own.
        MerchantMenu self = (MerchantMenu) (Object) this;
        for (MerchantOffer offer : self.getOffers()) {
            offer.resetSpecialPriceDiff();
        }
    }
}
