package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.item.ChakraFoodItem;
import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Tooltips for the items that are plain vanilla classes: a bowl of ramen has no class of its own to
 * hang a description on, and the same goes for a block item such as the sentry seal.
 *
 * <p>The one thing a player keeps forgetting is what a thing actually does, so every modded food
 * says what it feeds and what it puts back, and the few utility items say how they are used.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class ItemTooltips {

    private ItemTooltips() {
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || !"narutoaddon".equals(id.getNamespace())) {
            return;
        }
        // ChakraFoodItem writes its own lines; everything else with a food value is a plain Item.
        if (!(stack.getItem() instanceof ChakraFoodItem)) {
            FoodProperties food = stack.getItem().getFoodProperties(stack, null);
            if (food != null) {
                event.getToolTip().add(Component.translatable("item.narutoaddon.tooltip.food",
                        food.getNutrition(), Math.round(food.getSaturationModifier() * 100.0f))
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (stack.is(NarutoItems.MILITARY_PILLS.get())) {
            event.getToolTip().add(Component.translatable("item.narutoaddon.military_pills.tooltip")
                    .withStyle(ChatFormatting.GRAY));
        }
        if (stack.is(NarutoItems.CHAKRA_SEAL.get())) {
            event.getToolTip().add(Component.translatable("item.narutoaddon.chakra_seal.desc")
                    .withStyle(ChatFormatting.GRAY));
        }
        if (stack.is(NarutoBlocks.ITEM_SENTRY_SEAL.get())) {
            event.getToolTip().add(Component.translatable("block.narutoaddon.sentry_seal.desc")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
