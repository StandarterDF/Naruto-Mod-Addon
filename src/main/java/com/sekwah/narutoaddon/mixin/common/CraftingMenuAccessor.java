package com.sekwah.narutoaddon.mixin.common;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the crafter of a crafting menu for special recipes that compare against its owner. */
@Mixin(CraftingMenu.class)
public interface CraftingMenuAccessor {

    @Accessor("player")
    Player narutoaddon$getPlayer();
}
