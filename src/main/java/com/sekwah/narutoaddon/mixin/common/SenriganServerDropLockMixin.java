package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Refuses the server-side Q / Ctrl+Q drop of the locked first hotbar slot. */
@Mixin(ServerPlayer.class)
public abstract class SenriganServerDropLockMixin {

    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$lockDrop(boolean all, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (SenriganPossessionLock.isLockedSlot(self, self.getInventory().selected)) {
            cir.setReturnValue(false);
        }
    }
}
