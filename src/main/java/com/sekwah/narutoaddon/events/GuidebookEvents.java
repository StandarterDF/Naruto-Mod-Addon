package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.NinjaHandbook;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Rebuilds the guidebook when it is recrafted.
 *
 * <p>A copied written book keeps its pages, and a book taken from a chest keeps somebody else's
 * journal. Crafting is the one moment the player asks for a fresh book that belongs to them, so the
 * pages are regenerated from their own data at that point. Nothing is added to the journal here:
 * the recipe consumes the old book and a feather, and the chapters are already on the player.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GuidebookEvents {

    private GuidebookEvents() {
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        ItemStack crafted = event.getCrafting();
        CompoundTag tag = crafted.getTag();
        if (tag == null || !tag.getBoolean(NinjaHandbook.GUIDEBOOK_TAG)) {
            return;
        }
        Player player = event.getEntity();
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        CompoundTag rebuilt = NinjaHandbook.create(data.getGuidebookData(), player).getTag();
        if (rebuilt != null) {
            crafted.setTag(rebuilt.copy());
        }
    }
}
