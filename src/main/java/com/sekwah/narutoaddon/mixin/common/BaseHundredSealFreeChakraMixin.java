package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.events.HundredStrengthSealEvents;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies the Hundred Strength Seal to the base mod's own chakra pool as well as the addon layer.
 *
 * <p>The base 1.8.1 keeps a few native abilities and its own chakra-reading paths on its own
 * {@code NinjaData}, bypassing the addon adapter. The flag is refreshed from the attached addon
 * capability every server tick; while it is set, reading the pool reports a full bar and paying
 * anything is a no-op, so every technique, stance and upkeep - addon or base - costs no chakra.
 * Stamina, nature energy and cooldowns are untouched because those methods are not intercepted.</p>
 */
@Mixin(targets = "com.sekwah.narutomod.capabilities.NinjaData")
public abstract class BaseHundredSealFreeChakraMixin {

    @Unique
    private boolean narutoaddon$hundredSealFreeChakra;

    @Inject(method = "updateDataServer", at = @At("HEAD"), remap = false)
    private void narutoaddon$refreshHundredSealFree(Player player, CallbackInfo ci) {
        this.narutoaddon$hundredSealFreeChakra = false;
        if (player != null) {
            this.narutoaddon$hundredSealFreeChakra = player
                    .getCapability(NinjaCapabilityHandler.NINJA_DATA)
                    .map(HundredStrengthSealEvents::isFreeChakra)
                    .orElse(false);
        }
    }

    @Inject(method = "getChakra", at = @At("HEAD"), cancellable = true, remap = false)
    private void narutoaddon$freeGetChakra(CallbackInfoReturnable<Float> cir) {
        if (this.narutoaddon$hundredSealFreeChakra) {
            cir.setReturnValue(((com.sekwah.narutomod.capabilities.INinjaData) this).getMaxChakra());
        }
    }

    @Inject(method = "useChakra", at = @At("HEAD"), cancellable = true, remap = false)
    private void narutoaddon$freeUseChakra(float amount, int cooldown, CallbackInfo ci) {
        if (this.narutoaddon$hundredSealFreeChakra) {
            ci.cancel();
        }
    }
}
