package com.sekwah.narutoaddon.mixin.common;

import net.minecraft.world.inventory.TransientCraftingContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the owning menu of a crafting grid so a special recipe can reach the crafter. */
@Mixin(TransientCraftingContainer.class)
public interface TransientCraftingContainerAccessor {

    @Accessor("menu")
    net.minecraft.world.inventory.AbstractContainerMenu narutoaddon$getMenu();
}
