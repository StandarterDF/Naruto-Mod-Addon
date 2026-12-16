package com.sekwah.narutoaddon.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * World-space render stage hooks for the addon. Currently a placeholder: the handler gathers the
 * camera, projection, pose stack and buffer source at {@code AFTER_LEVEL} but draws nothing yet.
 */
public class NarutoWorldRenderEvents {


    /**
     * No-op placeholder at {@code AFTER_LEVEL}: it collects the camera, projection, pose stack and
     * buffer source but renders nothing.
     */
    @SubscribeEvent
    public static void renderLevelLast(RenderLevelStageEvent event) {
        if(event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if(mc.options.hideGui || mc.level == null || mc.player == null) {
            return;
        }
        Camera camera = mc.getEntityRenderDispatcher().camera;
        PoseStack poseStack = event.getPoseStack();
        Matrix4f matrix = event.getProjectionMatrix();
        float partialTicks = event.getPartialTick();
        MultiBufferSource multiBufferSource = mc.renderBuffers().bufferSource();
    }
}
