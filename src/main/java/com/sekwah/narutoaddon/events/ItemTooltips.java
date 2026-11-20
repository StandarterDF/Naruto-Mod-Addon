package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Tooltips for the items that are plain vanilla classes: the sentry seal is a block item and the
 * chakra seal is an ordinary item, so neither has a class of its own to hang a description on.
 *
 * <p>Only things with a behaviour worth explaining get a line. Food is not listed here: its effects
 * are printed by {@link com.sekwah.narutoaddon.item.ChakraFoodItem} for the dishes that have any,
 * and a plain meal needs no description at all.</p>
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
