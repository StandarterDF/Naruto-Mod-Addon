package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps the spyglass from painting over the eye's world markers.
 *
 * <p>The vanilla spyglass scope is a GUI overlay: it is drawn after the world pass, so every
 * marker the eye puts into the world - Senrigan's diamonds and cards, the Byakugan's sensing, ore
 * sense, reveal - ends up behind its dark ring. Zooming in with a spyglass is exactly when those
 * markers are most useful, so while an eye or a world vision effect is up the scope texture yields
 * and the spyglass keeps only its field-of-view zoom. With no vision mode active the vanilla scope
 * is untouched.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class VisionScopeOverlay {

    private VisionScopeOverlay() {
    }

    @SubscribeEvent
    public static void onRenderOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.SPYGLASS.type()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null || !player.isScoping()) {
            return;
        }
        if (hasWorldVision(player)) {
            event.setCanceled(true);
        }
    }

    /** Whether this body is wearing an eye (or a sense) whose markers live in the world pass. */
    private static boolean hasWorldVision(Player player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data != null && (ByakuganAbility.isActive(data)
                || SenriganAbility.isActive(data)
                || TenseiganAbility.isActive(data)
                || RinneganAbility.isActive(data))) {
            return true;
        }
        return ClientSensingData.getFade() > 0.0f
                || ClientOreSenseData.alpha() > 0.0f
                || ClientOreSenseData.veinAlpha() > 0.0f
                || ClientRevealData.alpha() > 0.0f;
    }
}
