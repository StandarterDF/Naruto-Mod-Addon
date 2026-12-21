package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Server- and client-side guard against removing the locked first hotbar slot through the
 * inventory API, so a path that bypasses the menu slot checks (or another mod manipulating the
 * slot directly) cannot take or drop the clone's weapon either.
 */
@Mixin(Inventory.class)
public abstract class SenriganInventoryLockMixin {

    @Inject(method = "removeItem(II)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockRemove(int slot, int count, CallbackInfoReturnable<ItemStack> cir) {
        Inventory self = (Inventory) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self.player, slot)) {
            cir.setReturnValue(ItemStack.EMPTY);
        }
    }

    @Inject(method = "removeFromSelected(Z)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockRemoveSelected(boolean all, CallbackInfoReturnable<ItemStack> cir) {
        Inventory self = (Inventory) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self.player, self.selected)) {
            cir.setReturnValue(ItemStack.EMPTY);
        }
    }

    /** Middle-click "pick block" can swap the selected hotbar item; it must not move locked slots. */
    @Inject(method = "pickSlot(I)V", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockPickSlot(int slot, CallbackInfo ci) {
        Inventory self = (Inventory) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self.player, slot)
                || SenriganPossessionLock.isLockedSlot(self.player, self.selected)
                || SenriganPossessionLock.isLockedSlot(self.player, self.getSuitableHotbarSlot())) {
            ci.cancel();
        }
    }

    @Inject(method = "setPickedItem(Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockSetPickedItem(ItemStack stack, CallbackInfo ci) {
        Inventory self = (Inventory) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self.player, self.selected)) {
            ci.cancel();
            return;
        }
        int existing = self.findSlotMatchingItem(stack);
        if (Inventory.isHotbarSlot(existing)) {
            if (SenriganPossessionLock.isLockedSlot(self.player, existing)) {
                ci.cancel();
            }
        } else if (SenriganPossessionLock.isLockedSlot(self.player, self.getSuitableHotbarSlot())) {
            ci.cancel();
        }
    }

    /** Picked-up items must not be routed into a locked slot when it happens to be empty. */
    @Inject(method = "getFreeSlot()I", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$skipLockedFreeSlot(CallbackInfoReturnable<Integer> cir) {
        Inventory self = (Inventory) (Object) this;
        boolean anyLocked = false;
        for (int i = 0; i < self.items.size(); i++) {
            if (SenriganPossessionLock.isLockedSlot(self.player, i)) {
                anyLocked = true;
                break;
            }
        }
        if (!anyLocked) {
            return;
        }
        for (int i = 0; i < self.items.size(); i++) {
            if (!SenriganPossessionLock.isLockedSlot(self.player, i) && self.items.get(i).isEmpty()) {
                cir.setReturnValue(i);
                return;
            }
        }
        cir.setReturnValue(-1);
    }
}
