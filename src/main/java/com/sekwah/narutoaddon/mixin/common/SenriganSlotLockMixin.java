package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Locks the first hotbar slot while the player is wearing a Senrigan-possessed clone body.
 *
 * <p>That slot holds the clone's weapon copy. It has to stay in hand so the borrowed body cannot be
 * stripped of its gear and the item duplicated back home. Blocking the slot's pickup, placement and
 * direct set covers inventory clicks, drags, shift-clicks, throw clicks and creative slot writes on
 * both sides (the client has the mirrored possession flag from the server).</p>
 */
@Mixin(Slot.class)
public abstract class SenriganSlotLockMixin {

    @Inject(method = "mayPickup(Lnet/minecraft/world/entity/player/Player;)Z",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockPickup(Player player, CallbackInfoReturnable<Boolean> cir) {
        Slot self = (Slot) (Object) this;
        if (SenriganPossessionLock.isLockedContainerSlot(self.container, self.getContainerSlot())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "mayPlace(Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockPlace(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        Slot self = (Slot) (Object) this;
        if (SenriganPossessionLock.isLockedContainerSlot(self.container, self.getContainerSlot())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setByPlayer(Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockSet(ItemStack stack, CallbackInfo ci) {
        Slot self = (Slot) (Object) this;
        if (SenriganPossessionLock.isLockedContainerSlot(self.container, self.getContainerSlot())) {
            ci.cancel();
        }
    }
}
