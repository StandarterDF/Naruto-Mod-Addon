package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Puts the world behind the Byakugan's cold, washed-out grade while the eye is open.
 *
 * <p>The grade is a vanilla {@code color_convolve} post chain shipped by the mod, so no custom GLSL
 * is compiled and a missing or broken shader only costs the tint: {@code GameRenderer.loadEffect}
 * logs the failure instead of throwing. The chain is loaded when the eye opens and shut down when
 * it closes, which keeps the cost off every other frame.</p>
 *
 * <p>The chain is held by identity rather than by a boolean on purpose. Anything that touches the
 * renderer - a resource reload, another mod's entity shader, the game dropping effects while a
 * screen is open - can close and clear {@code GameRenderer}'s chain without telling us, and the old
 * "did I load it?" flag then said yes forever: the eye stayed open, the veins stayed on the HUD, and
 * the world lost its grade until the eye was closed and opened again. The live chain is now held by
 * identity and re-checked every few ticks while the eye stays open, so a dropped grade is put back
 * without asking the renderer a question every frame.</p>
 *
 * <p>Only the level goes through the chain - the HUD is drawn after post-processing and therefore
 * keeps its colours, which is what lets the veins and the chakra readouts stay legible.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ByakuganPostEffect {

    private static final ResourceLocation EFFECT =
            new ResourceLocation("narutoaddon", "shaders/post/byakugan.json");

    /** The chain this class loaded, or null when the effect on screen is somebody else's. */
    private static PostChain active;

    /**
     * Set when the shader could not be loaded at all, so a broken or missing file is not retried
     * every tick and does not spam the log. Cleared when the eye closes.
     */
    private static boolean failed;

    /** Ticks between two liveness checks of the effect chain, once the eye is already open. */
    private static final int LIVENESS_CHECK_TICKS = 5;

    /** Ticks since the last liveness check, and whether the eye was open on the previous tick. */
    private static int checkTicker;
    private static boolean wasOpen;

    private ByakuganPostEffect() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            release(minecraft);
            wasOpen = false;
            return;
        }
        if (!eyeOpen(minecraft.player)) {
            release(minecraft);
            failed = false;
            wasOpen = false;
            return;
        }

        // Opening the eye is answered on the spot so the grade appears with it; while it stays open
        // the chain is only checked every few ticks - cheap enough to catch a drop, rare enough not
        // to ask the renderer a question every frame.
        boolean openedNow = !wasOpen;
        wasOpen = true;
        if (openedNow) {
            checkTicker = 0;
        } else if (++checkTicker < LIVENESS_CHECK_TICKS) {
            return;
        } else {
            checkTicker = 0;
        }

        PostChain current = minecraft.gameRenderer.currentEffect();
        if (active != null && current == active) {
            return;
        }
        if (current != null) {
            // Somebody else put a post effect on the camera (an entity shader and the like). Do not
            // fight over it: forget the chain we loaded and take the grade back once it is gone.
            active = null;
            return;
        }
        // The renderer has no chain at all but the eye is still open: ours was dropped. Wait until
        // the player is back in the world before reloading, so a menu cannot make this a per-frame
        // reload, and give up after a real load failure until the eye is reopened.
        if (minecraft.screen != null || failed) {
            return;
        }
        minecraft.gameRenderer.loadEffect(EFFECT);
        active = minecraft.gameRenderer.currentEffect();
        failed = active == null;
    }

    /** Takes the grade off, but only when the live chain is the one this class loaded. */
    private static void release(Minecraft minecraft) {
        if (active != null && minecraft.gameRenderer.currentEffect() == active) {
            minecraft.gameRenderer.shutdownEffect();
        }
        active = null;
    }

    private static boolean eyeOpen(Player player) {
        if (!NarutoConfig.byakuganScreenFx) {
            return false;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return data != null && ByakuganAbility.isActive(data);
    }
}
