package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.client.gui.TabletScreen;
import com.sekwah.narutoaddon.item.BountyNoteItem;
import com.sekwah.narutoaddon.item.NinjaTabletItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

/**
 * Opens the ninja tablet screen on the client. A note in the offhand takes priority: that
 * right-click is the "file the contract" action handled by the item on the server, so the screen
 * must stay closed.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TabletOpenEvents {

    private TabletOpenEvents() {
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getSide() != LogicalSide.CLIENT || !NinjaTabletItem.isTablet(event.getItemStack())) {
            return;
        }
        Player player = event.getEntity();
        if (player != null && player.getOffhandItem().getItem() instanceof BountyNoteItem) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) {
            TabletScreen.open();
        }
    }
}
