package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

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
        // Vanilla drops a blank line before the "When in main hand:" attribute block. It reads as a
        // missing description on short tooltips (a kunai looks like it has an empty line under the
        // name), so the blank is taken back out. Only that one is removed - our own sections keep
        // their spacing.
        List<Component> lines = event.getToolTip();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).getContents() instanceof TranslatableContents content
                    && content.getKey().startsWith("item.modifiers.")
                    && lines.get(i - 1).getString().isEmpty()) {
                lines.remove(i - 1);
                i--;
            }
        }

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
        if (stack.is(NarutoItems.COMPRESSED_CHAKRA_SEAL_1.get())) {
            event.getToolTip().add(Component.translatable("item.narutoaddon.compressed_chakra_seal_1.desc")
                    .withStyle(ChatFormatting.GRAY));
        }
        if (stack.is(NarutoItems.COMPRESSED_CHAKRA_SEAL_2.get())) {
            event.getToolTip().add(Component.translatable("item.narutoaddon.compressed_chakra_seal_2.desc")
                    .withStyle(ChatFormatting.GRAY));
        }
        if (stack.is(NarutoItems.HUNDRED_STRENGTH_SEAL.get()) && event.getEntity() != null) {
            event.getEntity().getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
                long now = event.getEntity().level().getGameTime();
                long free = data.getHundredSealFreeUntil() - now;
                if (free > 0) {
                    event.getToolTip().add(Component.translatable(
                                    "item.narutoaddon.hundred_strength_seal.active",
                                    (free + 19) / 20)
                            .withStyle(ChatFormatting.GOLD));
                }
                long cooldown = data.getHundredSealCooldownUntil() - now;
                if (cooldown > 0) {
                    event.getToolTip().add(Component.translatable(
                                    "item.narutoaddon.hundred_strength_seal.cooldown_active",
                                    (cooldown + 19) / 20)
                            .withStyle(ChatFormatting.RED));
                }
            });
        }
        if (stack.is(NarutoItems.CAPTURED_MOB_SCROLL.get())) {
            // The item's own hover lines carry the mob, health and owner.
            return;
        }
    }
}
