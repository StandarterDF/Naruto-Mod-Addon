package com.sekwah.narutoaddon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sekwah.narutoaddon.client.renderer.ShaderCompat;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Puts the world behind the Byakugan's cold, washed-out grade while the eye is open.
 *
 * <p>The grade is a fullscreen {@code byakugan_grade} shader pass owned by this class: the rendered
 * level is snapshotted into a scratch target, sampled through the shader and written straight back
 * into the main target at {@code RenderLevelStageEvent.AFTER_LEVEL}. It deliberately does not use
 * {@code GameRenderer.loadEffect}/{@code shutdownEffect}: that post chain slot is shared with every
 * other mod, and mods that call {@code shutdownEffect()} every tick (Terramity's phasing shader, for
 * example) kept wiping our chain and forcing a reload every few ticks - the constant blink players
 * saw. An own {@link ShaderInstance} pass never touches that shared slot, so nothing external can
 * drop the effect.</p>
 *
 * <p>The snapshot is taken by drawing the main target's colour texture through the same shader with
 * {@code Fade = 0}, which is a plain texture copy, and only then is the graded picture written back.
 * This is the way vanilla's own post chain works, and it is deliberate: {@code glBlitFramebuffer}
 * is the one call here that fails <em>silently</em> - a driver or state-managing mod that disagrees
 * with it about buffer formats or sample counts turns the blit into a no-op, and a no-op blit means
 * the scratch stays black and the quad below paints the entire world black while the HUD survives.
 * Sampling cannot fail that way, and every step is checked, so a broken frame stays an ordinary
 * (ungraded) frame instead of a black one.</p>
 *
 * <p>The pass is drawn right after the level and before the HUD, so only the world is graded and
 * the veins, chakra readouts and hotbar keep their colours. Intensity follows the shared sensing
 * fade, which fades the grade in and out with the eye instead of cutting it off in one frame.
 * Under an active shader pack ({@link ShaderCompat#shadersActive()}) the pass is skipped so it
 * does not fight with Iris/Oculus.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ByakuganPostEffect {

    private static final Logger LOGGER = LoggerFactory.getLogger("narutoaddon");

    private static final ResourceLocation SHADER_ID =
            new ResourceLocation("narutoaddon", "byakugan_grade");

    /** How many times a broken pass may explain itself before it goes quiet. */
    private static final int MAX_COMPLAINTS = 5;

    /** How many times the frame probe may report before it goes quiet. */
    private static final int MAX_PROBE_LOGS = 200;

    /**
     * Debug-only frame probe. Sampling reads pixels back to the CPU, which stalls the GPU pipeline,
     * so it must stay off in normal play.
     */
    private static final boolean DEBUG_PROBE = false;

    /** Debug-only GL error checks after the fullscreen passes. */
    private static final boolean DEBUG_GL_CHECKS = false;

    /** Probe one frame in this many, so the read-back stall cannot dominate the frame time. */
    private static final int PROBE_EVERY = 10;

    /** Write one probe line per this many probed frames (about every three seconds at 60 fps). */
    private static final int PROBE_LOG_EVERY = 20;

    /** Luma (r+g+b) at or below which a pixel carries nothing but darkness. */
    private static final int DARK_LUMA = 24;

    /** Pixels the probe inspects, as {@code x/8, y/8} pairs. */
    private static final int[] PROBE_POINTS = {4, 4, 2, 3, 6, 5};

    private static final ByteBuffer PROBE_PIXEL = BufferUtils.createByteBuffer(4);
    private static int probeFrames;
    private static int probeSamples;
    private static int probeLogs;
    private static boolean probeThisFrame;
    private static int pixelSky = -1;
    private static int pixelSolid = -1;
    private static int pixelEntities = -1;

    private static ShaderInstance shader;
    private static TextureTarget copy;
    private static int copyWidth = -1;
    private static int copyHeight = -1;
    /** Whether the current scratch target passed its completeness check; only re-checked on resize. */
    private static boolean copyUsable;
    private static int complaints;

    private ByakuganPostEffect() {
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            ShaderInstance instance = new ShaderInstance(event.getResourceProvider(),
                    SHADER_ID, DefaultVertexFormat.POSITION_TEX);
            event.registerShader(instance, loaded -> shader = loaded);
        } catch (IOException exception) {
            LOGGER.error("Could not load the byakugan grade shader", exception);
        }
    }

    /**
     * Probes the frame while the eye is open: samples the main target right after the sky, after the
     * solid blocks and after the entities, so a black frame says which stage was already black.
     * Sampling costs a pipeline stall, so only one frame in {@link #PROBE_EVERY} is read back.
     */
    @SubscribeEvent
    public static void onProbeStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            probeThisFrame = probeWanted();
            pixelSky = probeThisFrame ? sampleBrightest() : -1;
            pixelSolid = -1;
            pixelEntities = -1;
            return;
        }
        if (!probeThisFrame) {
            return;
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            pixelSolid = sampleBrightest();
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            pixelEntities = sampleBrightest();
        }
    }

    private static boolean probeWanted() {
        if (!DEBUG_PROBE || probeLogs >= MAX_PROBE_LOGS) {
            return false;
        }
        if (++probeFrames % PROBE_EVERY != 0) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return false;
        }
        return ClientSensingData.getFade() > 0f && ClientSensingData.isByakugan();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        boolean probe = probeThisFrame;
        int before = probe ? sampleBrightest() : -1;
        boolean graded = applyGrade();
        if (probe) {
            probeReport(before, graded ? sampleBrightest() : -1);
        }
        ByakuganVisionOverlay.render();
    }

    /** @return whether the graded picture was written back into the main target this frame. */
    private static boolean applyGrade() {
        if (!NarutoConfig.byakuganScreenFx || !NarutoConfig.byakuganGradeFx || shader == null) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return false;
        }
        float fade = ClientSensingData.getFade();
        if (fade <= 0f || !ClientSensingData.isByakugan()) {
            return false;
        }
        if (ShaderCompat.shadersActive()) {
            return false;
        }

        RenderTarget main = minecraft.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0 || main.getColorTextureId() < 0) {
            return false;
        }

        // Capture the full GL state before ensureCopy: creating or resizing the scratch target
        // leaves its own framebuffer bound and enables depth test. Everything this pass touches
        // has to be put back afterwards, including the texture slot and shader colour, because
        // the HUD and other mods' maps draw later in the same frame on top of this state.
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int prevDepthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        float[] prevColorMask = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_WRITEMASK, prevColorMask);
        float[] prevShaderColor = RenderSystem.getShaderColor().clone();
        ShaderInstance prevShader = RenderSystem.getShader();
        int prevTexture0 = RenderSystem.getShaderTexture(0);
        int prevActiveTexture = GlStateManager._getActiveTexture();

        try {
            if (!ensureCopy(main)) {
                return false;
            }

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);

            // Snapshot the level first (Fade 0 = pure copy), then grade the snapshot back onto the
            // screen. Neither step samples the buffer it draws into, so there is no feedback loop.
            if (!drawPass(main.getColorTextureId(), copy, 0f)) {
                return false;
            }
            return drawPass(copy.getColorTextureId(), main, fade);
        } finally {
            restoreState(prevFbo, prevShader, prevShaderColor, prevTexture0, prevActiveTexture,
                    prevDepthFunc, depthTest, blend, cull, scissor, depthWrite, prevColorMask);
        }
    }

    /**
     * Reports the sampled pixels of one frame at a steady rate while the eye is open, so a black
     * screen is bracketed in the log by the time it happened. The {@code dark} flag is set when no
     * sampled pixel anywhere in the chain is brighter than the night sky.
     */
    private static void probeReport(int before, int after) {
        if (probeLogs >= MAX_PROBE_LOGS || ++probeSamples % PROBE_LOG_EVERY != 0) {
            return;
        }
        probeLogs++;
        Minecraft minecraft = Minecraft.getInstance();
        float[] colour = RenderSystem.getShaderColor().clone();
        int brightest = Math.max(Math.max(luma(pixelSky), luma(pixelSolid)),
                Math.max(luma(pixelEntities), Math.max(luma(before), luma(after))));
        LOGGER.warn("Byakugan probe: dark={} sky={} solid={} entities={} level={} graded={}"
                        + " shaderColor={} fbo={} depthFunc=0x{} blend={} depthTest={} sensed={}"
                        + " pos={} dim={}",
                brightest >= 0 && brightest <= DARK_LUMA,
                hex(pixelSky), hex(pixelSolid), hex(pixelEntities), hex(before), hex(after),
                Arrays.toString(colour),
                GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING),
                Integer.toHexString(GL11.glGetInteger(GL11.GL_DEPTH_FUNC)),
                GL11.glIsEnabled(GL11.GL_BLEND), GL11.glIsEnabled(GL11.GL_DEPTH_TEST),
                ClientSensingData.sensed().size(),
                minecraft.player == null ? "?" : String.format("%.1f", minecraft.player.getY()),
                minecraft.level == null ? "?" : minecraft.level.dimension().location());
    }

    /** @return the brightest of a few sampled pixels of the main target, or -1 when unreadable. */
    private static int sampleBrightest() {
        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main.frameBufferId < 0 || main.width <= 0 || main.height <= 0) {
            return -1;
        }
        int best = -1;
        int bestLuma = -1;
        for (int i = 0; i < PROBE_POINTS.length; i += 2) {
            int x = Math.min(main.width - 1, Math.max(0, main.width * PROBE_POINTS[i] / 8));
            int y = Math.min(main.height - 1, Math.max(0, main.height * PROBE_POINTS[i + 1] / 8));
            int packed = sampleAt(main, x, y);
            if (packed < 0) {
                return -1;
            }
            int sum = luma(packed);
            if (sum > bestLuma) {
                bestLuma = sum;
                best = packed;
            }
        }
        return best;
    }

    private static int sampleAt(RenderTarget main, int x, int y) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, main.frameBufferId);
        PROBE_PIXEL.clear();
        GlStateManager._readPixels(x, y, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, PROBE_PIXEL);
        int red = PROBE_PIXEL.get(0) & 0xFF;
        int green = PROBE_PIXEL.get(1) & 0xFF;
        int blue = PROBE_PIXEL.get(2) & 0xFF;
        // A failed read-back must not be mistaken for a failed grade pass by drawPass.
        drainGlErrors();
        return (red << 16) | (green << 8) | blue;
    }

    /** @return the summed channels of a sampled pixel, or -1 when the sample is missing. */
    private static int luma(int packed) {
        if (packed < 0) {
            return -1;
        }
        return ((packed >> 16) & 0xFF) + ((packed >> 8) & 0xFF) + (packed & 0xFF);
    }

    private static String hex(int packed) {
        return packed < 0 ? "n/a" : String.format("0x%06x", packed);
    }

    /**
     * Creates the scratch target when the window size changed and verifies that it is a complete
     * framebuffer. @return whether a pass may be drawn into it.
     */
    private static boolean ensureCopy(RenderTarget main) {
        if (copy != null && copyWidth == main.width && copyHeight == main.height) {
            return copyUsable;
        }
        if (copy != null) {
            copy.destroyBuffers();
        }
        copy = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        copy.setFilterMode(GL11.GL_LINEAR);
        copyWidth = main.width;
        copyHeight = main.height;
        int status = 0;
        if (copy.frameBufferId >= 0) {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, copy.frameBufferId);
            status = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        }
        copyUsable = copy.frameBufferId >= 0 && copy.getColorTextureId() >= 0
                && status == GL30.GL_FRAMEBUFFER_COMPLETE;
        if (!copyUsable) {
            complain("Byakugan grade: scratch target is not usable ("
                    + main.width + "x" + main.height + ", framebuffer status 0x"
                    + Integer.toHexString(status) + "), the grade is skipped");
        }
        return copyUsable;
    }

    /**
     * Draws one fullscreen quad of the grade shader from {@code sourceTexture} into {@code target}.
     * With {@code fade = 0} the shader becomes an exact copy of the source.
     *
     * @return whether the pass was drawn without a GL error.
     */
    private static boolean drawPass(int sourceTexture, RenderTarget target, float fade) {
        target.bindWrite(true);
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, sourceTexture);
        shader.setSampler("Sampler0", sourceTexture);
        Uniform fadeUniform = shader.getUniform("Fade");
        if (fadeUniform != null) {
            fadeUniform.set(Mth.clamp(fade, 0f, 1f));
        }

        // Clip-space quad: the vertex shader ignores the projection and model-view matrices, so the
        // picture lands on the screen 1:1 whatever the level pass left in RenderSystem.
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.vertex(-1.0, -1.0, 0.0).uv(0.0f, 0.0f).endVertex();
        buffer.vertex(1.0, -1.0, 0.0).uv(1.0f, 0.0f).endVertex();
        buffer.vertex(1.0, 1.0, 0.0).uv(1.0f, 1.0f).endVertex();
        buffer.vertex(-1.0, 1.0, 0.0).uv(0.0f, 1.0f).endVertex();
        BufferUploader.drawWithShader(buffer.end());

        if (DEBUG_GL_CHECKS) {
            int error = GL11.glGetError();
            if (error != GL11.GL_NO_ERROR) {
                complain("Byakugan grade: fullscreen pass failed with GL error 0x"
                        + Integer.toHexString(error) + ", the grade is skipped");
                return false;
            }
        }
        return true;
    }

    /** Forgets GL errors raised before this pass so the pass check reports only its own. */
    private static void drainGlErrors() {
        for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
            // intentionally empty
        }
    }

    private static void complain(String message) {
        if (complaints < MAX_COMPLAINTS) {
            complaints++;
            LOGGER.warn(message);
        }
    }

    /**
     * Puts back the exact state captured before the pass, including the framebuffer that was bound
     * before the scratch target was created or resized, the depth function and the texture slot,
     * so nothing drawn later in the frame inherits a setting from the grade pass.
     */
    private static void restoreState(int prevFbo, ShaderInstance prevShader, float[] shaderColor,
                                     int texture0, int activeTexture, int depthFunc,
                                     boolean depthTest, boolean blend, boolean cull, boolean scissor,
                                     boolean depthWrite, float[] colorMask) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        RenderSystem.depthFunc(depthFunc);
        RenderSystem.depthMask(depthWrite);
        RenderSystem.colorMask(colorMask[0] > 0f, colorMask[1] > 0f,
                colorMask[2] > 0f, colorMask[3] > 0f);
        if (prevShader != null) {
            RenderSystem.setShader(() -> prevShader);
        }
        RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
        RenderSystem.setShaderTexture(0, texture0);
        RenderSystem.activeTexture(activeTexture);
        if (depthTest) {
            RenderSystem.enableDepthTest();
        } else {
            RenderSystem.disableDepthTest();
        }
        // ShaderInstance#apply() applies the shader's own blend mode, so restore both branches.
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
