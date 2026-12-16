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

    /** Middle-click "pick block" can swap the selected hotbar item; it must not move slot 0. */
    @Inject(method = "pickSlot(I)V", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockPickSlot(int slot, CallbackInfo ci) {
        Inventory self = (Inventory) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self.player, SenriganPossessionLock.LOCKED_HOTBAR_SLOT)) {
            ci.cancel();
        }
    }

    @Inject(method = "setPickedItem(Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockSetPickedItem(ItemStack stack, CallbackInfo ci) {
        Inventory self = (Inventory) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self.player, SenriganPossessionLock.LOCKED_HOTBAR_SLOT)) {
            ci.cancel();
        }
    }

    /** Picked-up items must not be routed into the locked slot when it happens to be empty. */
    @Inject(method = "getFreeSlot()I", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$skipLockedFreeSlot(CallbackInfoReturnable<Integer> cir) {
        Inventory self = (Inventory) (Object) this;
        if (!SenriganPossessionLock.isLockedSlot(self.player, SenriganPossessionLock.LOCKED_HOTBAR_SLOT)) {
            return;
        }
        for (int i = SenriganPossessionLock.LOCKED_HOTBAR_SLOT + 1; i < self.items.size(); i++) {
            if (self.items.get(i).isEmpty()) {
                cir.setReturnValue(i);
                return;
            }
        }
        cir.setReturnValue(-1);
    }
}
