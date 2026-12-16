package com.sekwah.narutoaddon.client.sky;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.Camera;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.io.IOException;

/**
 * The sky picture that the sky blocks show.
 *
 * <p>Once per frame - and only while a sky block is in view - the real sky of the current level is
 * drawn into an off-screen texture: the vanilla sky pass, the sun and moon, the stars and the
 * clouds. Every sky-block face then samples that texture through projected coordinates, so the
 * block shows exactly the piece of sky that lies behind it, and the picture slides with the camera
 * like a window. Nothing here is a texture standing in for the sky: it is the same sky the level
 * itself draws.</p>
 */
public final class SkyBlockSky {

    /** The off-screen sky. Sized to the window; recreated when the window changes. */
    private static TextureTarget target;
    private static int width = -1;
    private static int height = -1;

    /** The off-screen sky is sampled through screen coordinates, so it never needs a 4K buffer. */
    private static final int MAX_TARGET_WIDTH = 1280;
    private static final int MAX_TARGET_HEIGHT = 720;

    private static ShaderInstance shader;
    private static RenderType renderType;

    /** Set by the block renderer whenever a face was actually drawn this frame. */
    private static boolean requested;

    private SkyBlockSky() {
    }

    /** Marks that at least one sky face was drawn, so the sky texture has to be refreshed. */
    public static void request() {
        requested = true;
    }

    /** @return the draw type of the sky faces, or null until the shader has loaded. */
    public static RenderType renderType() {
        return renderType;
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            ShaderInstance instance = new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("narutoaddon_sky"), DefaultVertexFormat.POSITION);
            event.registerShader(instance, loaded -> {
                // A resource reload registers a fresh shader; the old program has to be released or
                // every F3+T leaks a compiled GL program for the rest of the session.
                if (shader != null && shader != loaded) {
                    shader.close();
                }
                shader = loaded;
                renderType = createRenderType();
            });
        } catch (IOException exception) {
            org.slf4j.LoggerFactory.getLogger("narutoaddon").error("Could not load the sky block shader", exception);
        }
    }

    private static RenderType createRenderType() {
        return RenderType.create("narutoaddon_sky", DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS, 256,
                false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(() -> shader))
                        // Both sides of every room face are drawn: the quads are emitted from the
                        // room's inner surface and either winding must show the sky.
                        .setCullState(new RenderStateShard.CullStateShard(false))
                        .setTextureState(new RenderStateShard.EmptyTextureStateShard(
                                SkyBlockSky::bindSkyTexture, () -> {
                        }))
                        .createCompositeState(false));
    }

    private static void bindSkyTexture() {
        if (target != null) {
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
        } else {
            RenderSystem.setShaderTexture(0, 0);
        }
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!requested && !cameraInsideDharmaRoom(minecraft)) {
            return;
        }
        if (renderType == null) {
            return;
        }
        requested = false;
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        Window window = minecraft.getWindow();
        int windowWidth = window.getWidth();
        int windowHeight = window.getHeight();
        if (windowWidth <= 0 || windowHeight <= 0) {
            return;
        }
        // The picture is sampled through screen coordinates, so it does not need the full window:
        // the caps are 1280x720, about a third of a 4K frame per axis and a ninth of the area,
        // which is still a sharp sky. The old full-window target was a large native allocation
        // that stayed for the whole session.
        int targetWidth = Math.max(1, Math.min(windowWidth, MAX_TARGET_WIDTH));
        int targetHeight = Math.max(1, Math.min(windowHeight, MAX_TARGET_HEIGHT));
        if (target == null || width != targetWidth || height != targetHeight) {
            if (target != null) {
                target.destroyBuffers();
            }
            target = new TextureTarget(targetWidth, targetHeight, true, Minecraft.ON_OSX);
            width = targetWidth;
            height = targetHeight;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        try {
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            drawSky(minecraft, event.getPoseStack(), event.getPartialTick(), event.getProjectionMatrix());
        } finally {
            // The main target has to be rebound even if a shader or a dimension effect throws,
            // otherwise the rest of the frame is painted into the off-screen sky.
            target.unbindWrite();
            main.bindWrite(true);
        }
    }

    /** @return whether the camera is inside a Dharma room, so the box is being looked at. */
    private static boolean cameraInsideDharmaRoom(Minecraft minecraft) {
        if (minecraft.level == null) {
            return false;
        }
        if (!minecraft.level.dimension().equals(
                com.sekwah.narutoaddon.abilities.jutsus.DimensionStepAbility.DHARMA_DIMENSION)) {
            return false;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        int x = (int) Math.floor(camera.x);
        int y = (int) Math.floor(camera.y);
        int z = (int) Math.floor(camera.z);
        return y >= com.sekwah.narutoaddon.world.DharmaCells.FLOOR_Y
                && y <= com.sekwah.narutoaddon.world.DharmaCells.CEIL_Y
                && com.sekwah.narutoaddon.world.DharmaCells.insideRoom(x, z);
    }

    /**
     * The same steps the level runs for its own sky, aimed at the off-screen target instead of the
     * screen. Weather and clouds are left out on purpose: rain in a sealed cube would be a lie, and
     * a second cloud pass every frame meant the cloud buffer could be rebuilt twice a frame for a
     * picture that is mostly hidden behind the room.
     */
    private static void drawSky(Minecraft minecraft, PoseStack poseStack, float partialTick,
                                Matrix4f projectionMatrix) {
        GameRenderer gameRenderer = minecraft.gameRenderer;
        Camera camera = gameRenderer.getMainCamera();
        float renderDistance = gameRenderer.getRenderDistance();

        FogRenderer.setupColor(camera, partialTick, minecraft.level,
                minecraft.options.getEffectiveRenderDistance(),
                gameRenderer.getDarkenWorldAmount(partialTick));
        FogRenderer.setupNoFog();
        RenderSystem.clear(16640, Minecraft.ON_OSX);
        FogRenderer.setupFog(camera, FogRenderer.FogMode.FOG_SKY, renderDistance, false, partialTick);
        RenderSystem.setShader(GameRenderer::getPositionShader);
        minecraft.levelRenderer.renderSky(poseStack, projectionMatrix, partialTick, camera, false,
                () -> FogRenderer.setupFog(camera, FogRenderer.FogMode.FOG_SKY, renderDistance, false, partialTick));
        FogRenderer.setupNoFog();
    }
}
