package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Stops the client from predicting a Q drop of the locked first hotbar slot while possessing. */
@Mixin(LocalPlayer.class)
public abstract class SenriganLocalDropLockMixin {

    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockDrop(boolean all, CallbackInfoReturnable<Boolean> cir) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self, self.getInventory().selected)) {
            cir.setReturnValue(false);
        }
    }
}
