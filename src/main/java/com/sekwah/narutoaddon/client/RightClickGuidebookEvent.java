package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.NinjaHandbook;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

/**
 * Brings an open guidebook up to date before the vanilla book screen is shown.
 *
 * <p>The server sends journal changes through the normal data snapshot, but a book item already in
 * the hotbar still holds the pages it was created with. Refreshing on the right click that opens it
 * keeps the book in step with the HUD counter without a custom screen or an extra packet. A book
 * without our marker - somebody else's written book - is left alone.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RightClickGuidebookEvent {

    private RightClickGuidebookEvent() {
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getSide() != LogicalSide.CLIENT) {
            return;
        }
        ItemStack stack = event.getItemStack();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.getBoolean(NinjaHandbook.GUIDEBOOK_TAG)) {
            return;
        }
        Player player = event.getEntity();
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        NinjaHandbook.refresh(stack, data.getGuidebookData(), player);
    }
}
