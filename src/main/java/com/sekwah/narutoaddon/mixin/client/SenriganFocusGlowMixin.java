package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.SenriganThreatOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives the body under the Senrigan's crosshair the vanilla glowing outline, and only that body.
 *
 * <p>The outline is the one thing in vanilla that is drawn through every wall, so it reads exactly
 * like a spectral arrow's mark. It is granted on the client alone: the server is never told, no
 * packet is sent, and closing the eye drops {@code focusedEntity} on the next frame, which returns
 * the answer to whatever the entity's own state says.</p>
 */
@Mixin(Minecraft.class)
public class SenriganFocusGlowMixin {

    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$senriganFocusGlow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (SenriganThreatOverlay.isFocused(entity)) {
            cir.setReturnValue(true);
        }
    }
}
