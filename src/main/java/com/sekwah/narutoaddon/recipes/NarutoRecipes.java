package com.sekwah.narutoaddon.recipes;

import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Custom recipe serializers registered by the addon. */
public final class NarutoRecipes {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, "narutoaddon");

    /** Nine full, crafter-bound chakra batteries -> one Hundred Strength Seal. */
    public static final RegistryObject<RecipeSerializer<?>> HUNDRED_STRENGTH_SEAL =
            RECIPE_SERIALIZERS.register("hundred_strength_seal",
                    () -> new HundredStrengthSealRecipe.Serializer());

    private NarutoRecipes() {
    }

    public static void register(IEventBus eventBus) {
        RECIPE_SERIALIZERS.register(eventBus);
    }
}
