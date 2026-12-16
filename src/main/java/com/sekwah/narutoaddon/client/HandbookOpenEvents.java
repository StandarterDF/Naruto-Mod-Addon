package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.client.gui.HandbookScreen;
import com.sekwah.narutoaddon.item.NinjaHandbook;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

/**
 * Opens the handbook screen on the client.
 *
 * <p>The item lives in common code and cannot mention {@link HandbookScreen} directly, or a
 * dedicated server would try to load a client class. The right-click event is client-only, so the
 * screen is opened here and the item itself stays a plain {@code Item}.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HandbookOpenEvents {

    private HandbookOpenEvents() {
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getSide() != LogicalSide.CLIENT || !NinjaHandbook.isHandbook(event.getItemStack())) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) {
            HandbookScreen.open();
        }
    }
}
