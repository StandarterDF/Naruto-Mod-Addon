package com.sekwah.narutoaddon.client.vortex;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;

import com.sekwah.narutoaddon.config.NarutoConfig;

import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-side renderer for the Kamui vortex screen-space post effect.
 *
 * <p>The screen is copied into an off-screen target, a fullscreen quad samples that copy through
 * {@code kamui_swirl} and the twisted result is written back into the main target. Several active
 * vortices are chained: every pass copies the freshly rendered main target again, so each swirl
 * warps what the previous one produced.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = net.minecraftforge.api.distmarker.Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KamuiVortexRenderer {

    private static ShaderInstance shader;
    private static TextureTarget target;
    private static int targetWidth = -1;
    private static int targetHeight = -1;

    private KamuiVortexRenderer() {
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            ShaderInstance instance = new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("narutoaddon", "kamui_swirl"), DefaultVertexFormat.POSITION_TEX);
            event.registerShader(instance, loaded -> shader = loaded);
        } catch (IOException exception) {
            LoggerFactory.getLogger("narutoaddon").error("Could not load the kamui swirl shader", exception);
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        if (!NarutoConfig.kamuiVortexEnabled) {
            return;
        }
        if (shader == null) {
            return;
        }
        if (!KamuiVortexManager.hasActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        float partialTick = event.getPartialTick();
        List<KamuiVortexManager.Vortex> vortices = KamuiVortexManager.active(partialTick);
        if (vortices.isEmpty()) {
            return;
        }

        Camera camera = event.getCamera();
        Matrix4f projection = event.getProjectionMatrix();
        List<Resolved> resolved = new ArrayList<>();
        for (KamuiVortexManager.Vortex v : vortices) {
            if (v.type == KamuiVortexManager.TYPE_SELF_FULLSCREEN) {
                // The packet is sent to one player only and carries entityId 0, so 0 means "me".
                if (v.entityId != 0 && v.entityId != mc.player.getId()) {
                    continue;
                }
                // Outside first person the caster always has an entity-anchored twin of this swirl
                // (see KamuiSwirlTeleport), so drawing the screen one as well would warp the body
                // twice. The body swirl is the right visual from behind anyway.
                if (mc.options.getCameraType() != CameraType.FIRST_PERSON) {
                    continue;
                }
                resolved.add(new Resolved(v, 0.5f, 0.5f, 0.95f));
            } else if (v.type == KamuiVortexManager.TYPE_ENTITY_ANCHORED) {
                Entity entity = mc.level.getEntity(v.entityId);
                Vec3 centre;
                if (entity != null) {
                    centre = entity.getPosition(partialTick).add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
                } else if (v.entityId != 0) {
                    // The body is already gone (it was moved the moment the caster let go); keep the
                    // swirl at the spot the packet recorded so the unwind still has somewhere to play.
                    centre = new Vec3(v.x, v.y + (v.yOffset > 0.0f ? v.yOffset : 0.9d), v.z);
                } else {
                    continue;
                }
                Vector3f projected = projectToScreen(centre, camera, projection);
                if (projected == null) {
                    continue;
                }
                float r = Mth.clamp(v.worldRadius / projected.z, 0.04f, 0.75f);
                resolved.add(new Resolved(v, projected.x, projected.y, r));
            } else if (v.type == KamuiVortexManager.TYPE_WORLD_POS) {
                Vector3f projected = projectToScreen(new Vec3(v.x, v.y, v.z), camera, projection);
                if (projected == null) {
                    continue;
                }
                float r = Mth.clamp(v.worldRadius / projected.z, 0.04f, 0.75f);
                resolved.add(new Resolved(v, projected.x, projected.y, r));
            }
        }
        if (resolved.isEmpty()) {
            return;
        }

        RenderTarget main = mc.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) {
            return;
        }
        // Save the GL state before creating/resizing the scratch target: RenderTarget._resize()
        // leaves framebuffer 0 and depth test enabled, so reading the previous state afterwards
        // would restore the wrong framebuffer for the rest of the frame.
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        ShaderInstance prevShader = RenderSystem.getShader();
        final float[] prevColorMask = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_WRITEMASK, prevColorMask);

        if (target == null || targetWidth != main.width || targetHeight != main.height) {
            if (target != null) {
                target.destroyBuffers();
            }
            target = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            target.setFilterMode(GL11.GL_LINEAR);
            targetWidth = main.width;
            targetHeight = main.height;
        }
        if (target.frameBufferId < 0 || target.getColorTextureId() < 0) {
            restoreState(prevFbo, prevShader, depthTest, blend, cull, scissor, depthWrite, prevColorMask);
            return;
        }

        float intensity = NarutoConfig.kamuiVortexIntensity;
        float aspect = (float) main.width / (float) main.height;

        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);

            for (Resolved res : resolved) {
                KamuiVortexManager.Vortex vortex = res.vortex;
                float amp = vortex.amplitude(partialTick);
                if (amp <= 0.001f) {
                    continue;
                }

                // Copy what is on screen right now: with several vortices every pass warps the
                // result of the previous one instead of overwriting it.
                copyMainToBuffer(main, target);

                float maxStrength = vortex.isEmerge() ? -vortex.maxStrength : vortex.maxStrength;
                float strength = maxStrength * amp * intensity;
                float pull = Mth.clamp(0.70f * amp * intensity, 0.0f, 1.0f);
                float darken = Mth.clamp(0.90f * amp * Math.min(intensity, 1.0f), 0.0f, 1.0f);
                // The spin runs with the amplitude, so it winds up as the swirl bites and winds
                // down instead of freezing when the swirl lets go. It keeps turning the same way: a
                // release inherits the angle it had reached, so nothing snaps back to zero on screen.
                float spin = vortex.spinAngle(partialTick);

                RenderSystem.setShader(() -> shader);
                // Point both the shader sampler (bound by ShaderInstance#apply) and texture unit 0
                // (the immediate-draw shader texture slot) at the copied screen, so neither path can
                // leave the last game atlas bound to Sampler0.
                RenderSystem.setShaderTexture(0, target.getColorTextureId());
                shader.setSampler("Sampler0", target.getColorTextureId());
                setUniform(shader, "Center", res.centerU, res.centerV);
                setUniform(shader, "Radius", res.radius);
                setUniform(shader, "Aspect", aspect);
                setUniform(shader, "Strength", strength);
                setUniform(shader, "Spin", spin);
                setUniform(shader, "Pull", pull);
                setUniform(shader, "Darken", darken);

                Tesselator tesselator = Tesselator.getInstance();
                BufferBuilder buffer = tesselator.getBuilder();
                buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                buffer.vertex(-1.0, -1.0, 0.0).uv(0.0f, 0.0f).endVertex();
                buffer.vertex(1.0, -1.0, 0.0).uv(1.0f, 0.0f).endVertex();
                buffer.vertex(1.0, 1.0, 0.0).uv(1.0f, 1.0f).endVertex();
                buffer.vertex(-1.0, 1.0, 0.0).uv(0.0f, 1.0f).endVertex();
                BufferUploader.drawWithShader(buffer.end());
            }
        } finally {
            restoreState(prevFbo, prevShader, depthTest, blend, cull, scissor, depthWrite, prevColorMask);
        }
    }

    private static void restoreState(int prevFbo, ShaderInstance prevShader, boolean depthTest,
                                     boolean blend, boolean cull, boolean scissor, boolean depthWrite,
                                     float[] prevColorMask) {
        GlStateManager._depthMask(depthWrite);
        GlStateManager._colorMask(prevColorMask[0] > 0f, prevColorMask[1] > 0f, prevColorMask[2] > 0f, prevColorMask[3] > 0f);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        if (prevShader != null) {
            RenderSystem.setShader(() -> prevShader);
        }
        if (depthTest) {
            RenderSystem.enableDepthTest();
        } else {
            RenderSystem.disableDepthTest();
        }
        // ShaderInstance#apply() applies the shader's own blend mode, which re-enables blending,
        // so both branches have to be restored explicitly.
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

    /**
     * Blits the main target colour buffer into the scratch target and leaves the main target bound
     * for writing, so the swirl quad can be drawn over it.
     *
     * <p>Everything goes through {@link GlStateManager} rather than raw {@code GL30} calls on
     * purpose: Oculus keeps its own shadow of the bound framebuffer and cancels a bind it believes
     * is already in place, and a raw bind desynchronises that shadow. A desynced shadow then
     * swallows a later, legitimate bind - including the ones of the Byakugan passes - and the next
     * clear lands on the wrong target.</p>
     */
    private static void copyMainToBuffer(RenderTarget main, TextureTarget copy) {
        int w = main.width;
        int h = main.height;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        // Leave both read and draw framebuffer on the main target again.
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, main.frameBufferId);
        main.bindWrite(false);
    }

    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        int entityId = event.getEntity().getId();
        float partialTick = event.getPartialTick();
        // A held body is dragged in but stays visible: it only saturates at 55% so the caster can
        // still see what they are about to take. A finishing absorb goes all the way down.
        float progress = KamuiVortexManager.holdProgress(entityId, partialTick);
        float floor = 0.55f;
        if (progress < 0.0f) {
            progress = KamuiVortexManager.absorbProgress(entityId, partialTick);
            floor = 0.08f;
        }
        if (progress < 0.0f) {
            return;
        }
        // Squeeze towards the centre of the hitbox (not the feet) while the body spins in.
        float scale = Mth.lerp(progress * progress, 1.0f, floor);
        float halfHeight = event.getEntity().getBbHeight() * 0.5f;

        PoseStack poseStack = event.getPoseStack();
        poseStack.translate(0.0, halfHeight, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(progress * 540.0f));
        poseStack.scale(scale, scale, scale);
        poseStack.translate(0.0, -halfHeight, 0.0);
    }

    /**
     * Projects a world point to screen uv space without touching the PoseStack.
     *
     * <p>At {@code AFTER_LEVEL} the event pose stack already carries the projection, so the view
     * transform is built exactly like vanilla {@code GameRenderer.renderLevel}: the camera yaw is
     * offset by 180 degrees, because the projection expects the camera to look down -Z while
     * {@code camera.rotation()} keeps it looking down +Z.</p>
     */
    @Nullable
    private static Vector3f projectToScreen(Vec3 worldPos, Camera camera, Matrix4f projectionMatrix) {
        Vec3 camPos = camera.getPosition();
        float dx = (float) (worldPos.x - camPos.x);
        float dy = (float) (worldPos.y - camPos.y);
        float dz = (float) (worldPos.z - camPos.z);

        Matrix4f viewMatrix = new Matrix4f()
                .rotation(Axis.XP.rotationDegrees(camera.getXRot()))
                .rotate(Axis.YP.rotationDegrees(camera.getYRot() + 180.0f));

        Vector4f viewPos = new Vector4f(dx, dy, dz, 1.0f);
        viewPos.mul(viewMatrix);

        // The camera now looks strictly down -Z.
        float depth = -viewPos.z;
        if (depth <= 0.05f) {
            return null;
        }

        Vector4f clip = new Vector4f(viewPos);
        clip.mul(projectionMatrix);
        if (clip.w <= 0.0001f) {
            return null;
        }

        float ndcX = clip.x / clip.w;
        float ndcY = clip.y / clip.w;
        if (Math.abs(ndcX) > 2.0f || Math.abs(ndcY) > 2.0f) {
            return null;
        }

        return new Vector3f(ndcX * 0.5f + 0.5f, ndcY * 0.5f + 0.5f, depth);
    }

    private static void setUniform(ShaderInstance instance, String name, float... values) {
        com.mojang.blaze3d.shaders.Uniform uniform = instance.getUniform(name);
        if (uniform == null) {
            return;
        }
        if (values.length == 1) {
            uniform.set(values[0]);
        } else if (values.length == 2) {
            uniform.set(values[0], values[1]);
        } else if (values.length == 3) {
            uniform.set(values[0], values[1], values[2]);
        } else if (values.length >= 4) {
            uniform.set(values[0], values[1], values[2], values[3]);
        }
    }

    private record Resolved(KamuiVortexManager.Vortex vortex, float centerU, float centerV, float radius) {
    }
}
