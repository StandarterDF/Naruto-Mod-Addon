package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.utility.WaterWalkAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Powder snow as another surface for Water Walking.
 *
 * <p>Vanilla only gives a body the full powder-snow collision top when it wears leather boots or is
 * in {@code powder_snow_walkable_mobs}. Answering that same hook for a Water Walking body makes the
 * chakra film carry it across powder snow the way leather boots do, on both the server and the
 * client's own movement prediction. Clones use the same flag they use for water.</p>
 */
@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowBlockMixin {

    @Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
    private static void narutoaddon$walkOnPowderSnow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player player) {
            INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                    .resolve().orElse(null);
            if (WaterWalkAbility.isActive(data)) {
                cir.setReturnValue(true);
            }
        } else if (entity instanceof ShadowCloneEntity clone && clone.isWaterWalking()) {
            cir.setReturnValue(true);
        }
    }
}
