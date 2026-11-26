package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.events.BlackRodEvents;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Re-applies black-rod pins after vanilla movement.
 *
 * <p>A pre-tick event cannot stop spiders and other climbers: their {@code aiStep/travel} runs later
 * in the same tick and changes position after velocity was zeroed. The head hook cancels pinned
 * {@code aiStep} before AI, jumping and travel run; the tail hook restores the saved anchor as a
 * backstop against external movement.</p>
 */
@Mixin(LivingEntity.class)
public class BlackRodPinMixin {

    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$stopPinnedAi(CallbackInfo ci) {
        if (BlackRodEvents.isPinned((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void narutoaddon$enforceBlackRodPin(CallbackInfo ci) {
        BlackRodEvents.enforcePin((LivingEntity) (Object) this);
    }
}
