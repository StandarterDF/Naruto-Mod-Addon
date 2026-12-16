package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.NinjaHandbook;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Binds a freshly crafted handbook to its crafter.
 *
 * <p>The new handbook holds no pages: the screen reads the journal from the reader's ninja data, so
 * there is nothing to rebuild on craft. The owner tags are kept anyway, because they are what the
 * tooltip and the legacy written book use to tell "my book" from "somebody else's book".</p>
 *
 * <p>Books from older builds are still written books with the {@link NinjaHandbook#GUIDEBOOK_TAG}
 * marker. Crafting one is the migration path: the guidebook recipe now returns the mod item, and the
 * old pages are rebuilt here for the last time in case a save still produces one.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GuidebookEvents {

    private GuidebookEvents() {
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        ItemStack crafted = event.getCrafting();
        Player player = event.getEntity();
        if (!NinjaHandbook.isHandbook(crafted) && !NinjaHandbook.isLegacyHandbook(crafted)) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        NinjaHandbook.refresh(crafted, data.getGuidebookData(), player);
    }
}
