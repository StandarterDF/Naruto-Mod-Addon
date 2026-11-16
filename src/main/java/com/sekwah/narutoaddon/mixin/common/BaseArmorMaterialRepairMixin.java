package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutomod.item.armor.NarutoArmorMaterial;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The base mod's armour materials were written with the repair ingredient commented out, so every
 * one of them reports {@code null}. JEI walks every armour item when it builds anvil recipes and
 * throws on each of them, and a vanilla anvil repair would throw the same NPE in game. Nothing is
 * repairable there by design; an empty ingredient says exactly that instead of leaving a null that
 * every caller has to guard.
 */
@Mixin(NarutoArmorMaterial.class)
public class BaseArmorMaterialRepairMixin {

    @Inject(method = "getRepairIngredient", at = @At("RETURN"), cancellable = true, remap = false)
    private void narutoaddon$nonNullRepair(CallbackInfoReturnable<Ingredient> cir) {
        if (cir.getReturnValue() == null) {
            cir.setReturnValue(Ingredient.EMPTY);
        }
    }
}
