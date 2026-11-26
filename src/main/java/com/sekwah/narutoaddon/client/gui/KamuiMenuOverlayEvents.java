package com.sekwah.narutoaddon.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Small client-side overlay rules for the Kamui travel menu.
 *
 * <p>While the menu is open the crosshair is meaningless - the menu is a list, not aiming - and it
 * would sit right on top of the title, so its vanilla overlay is cancelled for as long as the
 * screen is up.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KamuiMenuOverlayEvents {

    private KamuiMenuOverlayEvents() {
    }

    @SubscribeEvent
    public static void hideCrosshair(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() == VanillaGuiOverlay.CROSSHAIR.type()
                && Minecraft.getInstance().screen instanceof KamuiFriendsScreen) {
            event.setCanceled(true);
        }
    }
}
