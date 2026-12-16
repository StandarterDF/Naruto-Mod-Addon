package com.sekwah.narutoaddon.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Tells the phasing body renderer whether the current picture is the world or a menu.
 *
 * <p>The ghost body is a world look: a phased ninja should not turn into a translucent, unarmoured
 * silhouette in the inventory preview, which is drawn through the same
 * {@code LivingEntityRenderer#render} after the level has been rendered. Vanilla's own stage events
 * bracket the world pass exactly - {@code AFTER_SKY} fires before the entities and {@code AFTER_LEVEL}
 * when the level is done - so a single flag is enough. It is written only when those two stages
 * fire, so a frame that skips the level pass leaves the flag unchanged until the next world pass.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PhasingRenderPass {

    private static volatile boolean inWorld;

    private PhasingRenderPass() {
    }

    /** @return whether entities drawn right now belong to the world, not to a GUI. */
    public static boolean inWorld() {
        return inWorld;
    }

    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            inWorld = true;
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            inWorld = false;
        }
    }
}
