package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops the number-key SWAP click from putting another item into the locked first hotbar slot.
 * The SWAP branch writes the hotbar side directly with {@code Inventory#setItem}, so the slot's own
 * mayPickup/mayPlace hooks are not consulted for that half of the swap.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class SenriganMenuLockMixin {

    @Inject(method = "doClick(IILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockHotbarSwap(int slotIndex, int button, ClickType clickType,
                                            Player player, CallbackInfo ci) {
        if (clickType == ClickType.SWAP && SenriganPossessionLock.isLockedSlot(player, button)) {
            ci.cancel();
        }
    }
}
