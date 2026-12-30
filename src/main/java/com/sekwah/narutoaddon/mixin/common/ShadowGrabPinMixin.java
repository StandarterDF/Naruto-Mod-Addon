package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.events.ShadowGrabEvents;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Roots a body held by Shadow Imitation.
 *
 * <p>Mobs are already stopped by their AI flag; players are moved by their own client, so the
 * server cancels their movement step and re-applies the saved anchor at the tail of the tick.
 * Clones and other mobs also get the early movement cut as a backstop.</p>
 */
@Mixin(LivingEntity.class)
public class ShadowGrabPinMixin {

    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$stopShadowHeldAi(CallbackInfo ci) {
        if (ShadowGrabEvents.isShadowHeld((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void narutoaddon$enforceShadowHold(CallbackInfo ci) {
        ShadowGrabEvents.enforceShadowHold((LivingEntity) (Object) this);
    }
}
