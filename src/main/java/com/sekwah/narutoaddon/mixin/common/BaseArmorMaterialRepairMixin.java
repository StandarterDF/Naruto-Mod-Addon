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
 *
 * <p>The same method has two names, and which one is live depends on the build in front of us.
 * {@code getRepairIngredient} overrides {@code ArmorMaterial}, so a published jar of the base mod
 * carries the SRG name ({@code m_6230_}) while the deobfuscated jar this workspace compiles against
 * keeps the readable one. The refmap cannot bridge that: it is built from Minecraft's mapping set,
 * and {@code NarutoArmorMaterial} is not in it. With {@code remap = true} the processor does emit
 * an entry, but a dev run has no way to map that entry back, so the dev name is lost and the dev
 * run breaks instead of the released one. Both spellings are therefore listed, and
 * {@code require = 0} makes the one that matches nothing a skipped selector instead of a fatal
 * error: exactly one of the two matches in any given environment.</p>
 */
@Mixin(NarutoArmorMaterial.class)
public class BaseArmorMaterialRepairMixin {

    @Inject(
            method = {"getRepairIngredient", "m_6230_"},
            at = @At("RETURN"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void narutoaddon$nonNullRepair(CallbackInfoReturnable<Ingredient> cir) {
        if (cir.getReturnValue() == null) {
            cir.setReturnValue(Ingredient.EMPTY);
        }
    }
}
