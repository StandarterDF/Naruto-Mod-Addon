package com.sekwah.narutoaddon.recipes;

import com.google.gson.JsonObject;
import com.sekwah.narutoaddon.item.ChakraBatteryItem;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.mixin.common.CraftingMenuAccessor;
import com.sekwah.narutoaddon.mixin.common.TransientCraftingContainerAccessor;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Hundred Strength Seal: a special 3x3 recipe of nine chakra batteries, each at full 500/500 charge
 * and bound to the crafter. Any other battery (someone else's or partly drained) refuses the
 * recipe. Only the crafter's own crafting menu is consulted, so the ownership check always
 * compares against the person actually placing the items.
 */
public class HundredStrengthSealRecipe extends CustomRecipe {

    public HundredStrengthSealRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer container, Level level) {
        if (container.getWidth() != 3 || container.getHeight() != 3
                || container.getContainerSize() != 9) {
            return false;
        }
        if (!(container instanceof TransientCraftingContainer transientContainer)) {
            return false;
        }
        AbstractContainerMenu menu = ((TransientCraftingContainerAccessor) transientContainer)
                .narutoaddon$getMenu();
        if (!(menu instanceof CraftingMenu craftingMenu)) {
            return false;
        }
        Player player = ((CraftingMenuAccessor) craftingMenu).narutoaddon$getPlayer();
        if (player == null) {
            return false;
        }
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.is(NarutoItems.CHAKRA_BATTERY.get())) {
                return false;
            }
            if (!ChakraBatteryItem.hasOwner(stack) || !ChakraBatteryItem.isOwner(stack, player)) {
                return false;
            }
            if (ChakraBatteryItem.getStoredChakra(stack) < ChakraBatteryItem.CAPACITY - 0.001f) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack assemble(CraftingContainer container, RegistryAccess registryAccess) {
        return new ItemStack(NarutoItems.HUNDRED_STRENGTH_SEAL.get());
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width == 3 && height == 3;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registryAccess) {
        return new ItemStack(NarutoItems.HUNDRED_STRENGTH_SEAL.get());
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return NarutoRecipes.HUNDRED_STRENGTH_SEAL.get();
    }

    public static class Serializer implements RecipeSerializer<HundredStrengthSealRecipe> {

        @Override
        public HundredStrengthSealRecipe fromJson(ResourceLocation id, JsonObject json) {
            CraftingBookCategory category = CraftingBookCategory.MISC;
            if (json.has("category")) {
                String name = GsonHelper.getAsString(json, "category");
                for (CraftingBookCategory candidate : CraftingBookCategory.values()) {
                    if (candidate.getSerializedName().equals(name)) {
                        category = candidate;
                        break;
                    }
                }
            }
            return new HundredStrengthSealRecipe(id, category);
        }

        @Override
        public HundredStrengthSealRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new HundredStrengthSealRecipe(id, buffer.readEnum(CraftingBookCategory.class));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, HundredStrengthSealRecipe recipe) {
            buffer.writeEnum(recipe.category());
        }
    }
}
