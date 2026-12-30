package com.sekwah.narutoaddon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The screen-space half of the Byakugan: swollen chakra veins creeping in from the corners with a
 * cold vignette behind them, both pulsing slowly.
 *
 * <p>The veins are one generated texture rather than geometry - they are decoration and nothing
 * more, so a single stretched quad keeps them almost free. The centre of the texture is fully
 * transparent, which is what keeps the middle of the screen readable; the vignette only bites at
 * the rim.</p>
 *
 * <p>Drawn at {@code RenderLevelStageEvent.AFTER_LEVEL}, right after the colour grade and before
 * the HUD, so every HUD layer - the hotbar, chat and other mods' maps - draws on top of it. It used
 * to be a {@code RenderGuiEvent.Pre} blit, but drawing a fullscreen quad into the main target in
 * the GUI pass left Xaero's minimap terrain transparent even after restoring the RenderSystem
 * fields; keeping it in the level stage leaves the GUI pass completely untouched.</p>
 *
 * <p>Uses the vanilla {@code position_tex} shader with a temporary GUI-style orthographic
 * projection instead of a custom core shader: that is the same draw the old HUD blit did, so the
 * blend mode and texture binding are known to work with modded worlds.</p>
 */
public final class ByakuganVisionOverlay {

    private static final ResourceLocation VEINS =
            new ResourceLocation("narutoaddon", "textures/gui/byakugan_veins.png");

    /** How opaque the texture is at its strongest; the texture itself already carries the shape. */
    private static final float BASE_ALPHA = 0.45f;

    /** How much the veins breathe. Kept small: a strong pulse reads as a warning, not as an eye. */
    private static final float PULSE = 0.14f;

    private ByakuganVisionOverlay() {
    }

    /**
     * Draws the vein overlay onto the current level target if the Byakugan is open. Called at the
     * end of the level pass, after the grade effect.
     */
    public static void render() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        if (minecraft.player.isSpectator()) {
            return;
        }
        float fade = ClientSensingData.getFade();
        if (fade <= 0f || !ClientSensingData.isByakugan()
                || !NarutoConfig.byakuganScreenFx || !NarutoConfig.byakuganVeins) {
            return;
        }

        long time = minecraft.level.getGameTime();
        float pulse = 0.5f + 0.5f * Mth.sin(time * 0.08f);
        float alpha = Mth.clamp(fade * (BASE_ALPHA - PULSE * 0.5f + PULSE * pulse), 0f, 1f);

        RenderTarget main = minecraft.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) {
            return;
        }

        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        float[] prevColorMask = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_WRITEMASK, prevColorMask);
        float[] prevShaderColor = RenderSystem.getShaderColor().clone();
        ShaderInstance prevShader = RenderSystem.getShader();
        int prevTexture0 = RenderSystem.getShaderTexture(0);
        int prevActiveTexture = GlStateManager._getActiveTexture();
        Matrix4f prevProjection = RenderSystem.getProjectionMatrix();
        VertexSorting prevSorting = RenderSystem.getVertexSorting();
        RenderSystem.getModelViewStack().pushPose();

        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, VEINS);

            // Pixel-space ortho with the origin at the top-left, same as the GUI projection.
            RenderSystem.setProjectionMatrix(
                    new Matrix4f().setOrtho(0f, (float) main.width, (float) main.height, 0f, 1000f, 3000f),
                    VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.getModelViewStack().setIdentity();
            RenderSystem.applyModelViewMatrix();

            BufferBuilder buffer = Tesselator.getInstance().getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            float w = main.width;
            float h = main.height;
            buffer.vertex(0.0, 0.0, 0.0).uv(0.0f, 0.0f).endVertex();
            buffer.vertex(0.0, h, 0.0).uv(0.0f, 1.0f).endVertex();
            buffer.vertex(w, h, 0.0).uv(1.0f, 1.0f).endVertex();
            buffer.vertex(w, 0.0, 0.0).uv(1.0f, 0.0f).endVertex();
            BufferUploader.drawWithShader(buffer.end());
        } finally {
            RenderSystem.getModelViewStack().popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(prevProjection, prevSorting);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            RenderSystem.colorMask(prevColorMask[0] > 0f, prevColorMask[1] > 0f,
                    prevColorMask[2] > 0f, prevColorMask[3] > 0f);
            RenderSystem.depthMask(depthWrite);
            if (prevShader != null) {
                RenderSystem.setShader(() -> prevShader);
            }
            RenderSystem.setShaderColor(prevShaderColor[0], prevShaderColor[1],
                    prevShaderColor[2], prevShaderColor[3]);
            RenderSystem.setShaderTexture(0, prevTexture0);
            RenderSystem.activeTexture(prevActiveTexture);
            if (depthTest) {
                RenderSystem.enableDepthTest();
            } else {
                RenderSystem.disableDepthTest();
            }
            if (blend) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            if (cull) {
                RenderSystem.enableCull();
            } else {
                RenderSystem.disableCull();
            }
            if (scissor) {
                GlStateManager._enableScissorTest();
            } else {
                GlStateManager._disableScissorTest();
            }
        }
    }
}
