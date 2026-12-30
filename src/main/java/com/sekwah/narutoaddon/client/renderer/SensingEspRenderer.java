package com.sekwah.narutoaddon.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sekwah.narutoaddon.client.ClientEnemyChakra;
import com.sekwah.narutoaddon.client.ClientMobHengeData;
import com.sekwah.narutoaddon.client.ClientSensingData;
import com.sekwah.narutoaddon.compat.EpicFightCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws what the chakra sense is feeling out, in the world and through walls.
 *
 * <p>The ordinary sense is a cloud of dim motes on the creature's own model, never the creature
 * itself: the body is the Byakugan's business, and handing it to a sense that costs a fraction of a
 * chakra point per tick made the technique a better wallhack than the eye. What mastery buys here is
 * which kinds of creature are felt at all and how much of the shape the motes trace - more of them,
 * still faint. The Byakugan is not staged - it is a way of seeing, not a roll against mastery - so it
 * takes a separate path in here and does draw the body, as chakra.</p>
 *
 * <p>The silhouette is tested per pixel against the depth buffer the level pass left behind: the
 * visible pass uses {@code GL_LEQUAL} and lays a dim coloured veil over creatures in plain sight,
 * while the two hidden passes use {@code GL_GREATER} and reach only pixels whose depth already
 * belongs to something closer than the creature, painting the hidden part as a bright solid chams
 * body with a glowing additive rim on top. A body halfway around a corner therefore shows its
 * visible half as a faint tint while the hidden half burns through the wall, and a body in the
 * open reads as a faint tint rather than a full chakra picture.</p>
 *
 * <p>This draws at {@code AFTER_LEVEL}, the very end of the level pass. The depth buffer is never
 * wiped: the depth test is simply disabled for the sense draws ({@code uploadDepthFree}, with the
 * depth mask off), so the bodies show through the terrain while the buffer itself stays intact for
 * the translucent and weather passes that still use it. The eye reads the level's depth as is. The
 * event pose stack there is the projection rather than the view, so the view is captured earlier
 * from {@code AFTER_PARTICLES} (which is handed the level pose stack) and reused; with that view and
 * the modelview pinned to identity vertices are placed at {@code world - camera}, exactly like the
 * vanilla world pass does.</p>
 */
public final class SensingEspRenderer {

    private SensingEspRenderer() {
    }

    /** A ceiling on how many creatures are drawn as particle shells at once, nearest first. */
    private static final int MAX_SHELLS = 24;

    /** A ceiling on the motes one shell may spend, even for a creature with a lot of model parts. */
    private static final int MAX_MOTES_PER_ENTITY = 120;

    /** A ceiling on how many chakra silhouettes the eye draws at once, nearest first. */
    private static final int MAX_SILHOUETTES = 16;

    /** How many floats one captured model may spend; a hard stop for a renderer gone wild. */
    private static final int MAX_CAPTURE_FLOATS = 60_000;

    /**
     * Clip-space pull towards the camera for every silhouette vertex. It makes the visible pass win
     * depth equality at the creature's own surface and the occluded pass fail there, without
     * pulling hidden geometry through a wall that is more than a hair in front of it.
     */
    private static final float DEPTH_BIAS = 4.0e-6f;

    /** Visible-body overlay: a dim coloured veil, several times fainter than hidden chams. */
    private static final float VISIBLE_FILL = 0.12f;
    private static final float VISIBLE_ALPHA = 0.45f;

    /** Solid chams fill of the hidden body: opaque enough to read over bright sky and dark stone. */
    private static final float CHAMS_FILL = 0.72f;

    /** Alpha of the solid hidden-body pass; the distance fade already sits in the vertex alpha. */
    private static final float CHAMS_ALPHA = 1.0f;

    /** Interior fill and alpha of the additive glow laid over the solid hidden body. */
    private static final float GLOW_FILL = 0.14f;
    private static final float GLOW_ALPHA = 0.40f;

    /** Every chakra-sense mote is white: the sense reports a body, not what kind of creature it is. */
    private static final float[] MOTE_WHITE = {1f, 1f, 1f};

    /** For how many ticks a line-of-sight answer is trusted. Walls move slowly. */
    private static final int SIGHT_TICKS = 4;

    /**
     * The camera's view rotation, lifted from the pose stack of the world pass. The stage that hands
     * out the view is not the one where the depth buffer can be cleared, and the view does not change
     * between them in a frame, so it is captured early and used at the end.
     */
    private static final Matrix4f VIEW = new Matrix4f();
    private static boolean hasView;

    /** Greater than zero while a renderer is being captured into a vertex sink. */
    private static int captureDepth;

    /** The last line-of-sight answer per entity, so a wall check is not run every frame. */
    private static final Map<Integer, SightSample> SIGHT = new HashMap<>();

    /** Cached local-space captured shapes, refreshed at most once per game tick per entity. */
    private static final Map<Integer, ShapeCacheEntry> SHAPE_CACHE = new HashMap<>();
    private static int shapeFrameStamp;

    private static final float[] COLOUR_BLUE = {0.35f, 0.70f, 1.0f};
    private static final float[] COLOUR_RED = {1.0f, 0.22f, 0.24f};
    private static final float[] COLOUR_GREEN = {0.30f, 1.0f, 0.42f};

    /**
     * Shader drawn for the chakra silhouettes: a rim-lit, slowly flowing body instead of flat
     * additive quads. Null when the shader failed to load; the eye then falls back to the old
     * vanilla position-colour pass so it never disappears because of a shader problem.
     */
    private static ShaderInstance bodyShader;

    /**
     * Same body shader, but with a normal alpha blend in its JSON so the solid chams pass blends
     * over the wall instead of adding to it. Minecraft applies a shader's own JSON blend on every
     * draw, which would otherwise overwrite the blend set for the pass.
     */
    private static ShaderInstance bodySolidShader;

    /**
     * Scratch depth target for the chakra shell: nearest shell depth per pixel, so a creature that
     * is in plain sight cannot chams its own far leg or inner model layer through the near one.
     */
    private static TextureTarget ownDepthTarget;
    private static int ownDepthWidth = -1;
    private static int ownDepthHeight = -1;

    /** Limits how many times a failing pass may explain itself in the log. */
    private static final int MAX_COMPLAINTS = 5;
    private static int complaints;

    private static void complain(String message) {
        if (complaints < MAX_COMPLAINTS) {
            complaints++;
            LoggerFactory.getLogger("narutoaddon").warn(message);
        }
    }

    /** The view captured this frame, for the other after-level renderers (the ore sense). */
    public static Matrix4f viewMatrix() {
        return VIEW;
    }

    public static boolean hasView() {
        return hasView;
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            ShaderInstance instance = new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("narutoaddon", "byakugan_body"),
                    DefaultVertexFormat.POSITION_COLOR_NORMAL);
            event.registerShader(instance, loaded -> {
                if (bodyShader != null && bodyShader != loaded) {
                    bodyShader.close();
                }
                bodyShader = loaded;
            });
            ShaderInstance solid = new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("narutoaddon", "byakugan_body_solid"),
                    DefaultVertexFormat.POSITION_COLOR_NORMAL);
            event.registerShader(solid, loaded -> {
                if (bodySolidShader != null && bodySolidShader != loaded) {
                    bodySolidShader.close();
                }
                bodySolidShader = loaded;
            });
        } catch (IOException exception) {
            LoggerFactory.getLogger("narutoaddon").error("Could not load the byakugan body shader", exception);
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void renderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            // AFTER_PARTICLES is dispatched with the level pose stack, which at that point is the
            // camera view rotation and nothing else. AFTER_LEVEL, by contrast, gets the projection.
            VIEW.set(event.getPoseStack().last().pose());
            hasView = true;
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !hasView) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        float fade = ClientSensingData.getFade();
        if (fade <= 0f) {
            if (!SHAPE_CACHE.isEmpty()) {
                SHAPE_CACHE.clear();
            }
            return;
        }
        Map<LivingEntity, Float> sensed = ClientSensingData.sensed();
        if (sensed.isEmpty()) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        float partial = event.getPartialTick();
        PoseStack pose = new PoseStack();
        pose.mulPoseMatrix(VIEW);

        List<Map.Entry<LivingEntity, Float>> entries = new ArrayList<>(sensed.entrySet());
        // Nearest first: if there are more creatures than the model budget allows, the ones the
        // caster is most likely to care about are the ones that get a body.
        entries.sort(Comparator.comparingDouble(entry -> entry.getKey().distanceToSqr(cam)));

        // With the modelview pinned to identity the pose stack carries the whole transform itself:
        // vertex = view * (world - camera), then projection.
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        // The silhouette capture runs arbitrary third-party entity renderers (see captureShape), and
        // those are free to change the shader colour. The world shaders keep their ColorModulator
        // uniform between draws, so a colour left at zero here would paint the next frame's terrain
        // black. Put back what this pass found.
        final float[] colour = RenderSystem.getShaderColor().clone();
        ShaderInstance shaderBefore = RenderSystem.getShader();
        Frustum frustum = event.getFrustum();
        try {
            if (ClientSensingData.isByakugan()) {
                drawEye(mc, pose, camera, cam, partial, fade, entries, frustum);
            } else {
                drawShells(mc, pose, camera, cam, partial, fade, entries);
            }
        } finally {
            RenderSystem.setShaderColor(colour[0], colour[1], colour[2], colour[3]);
            if (shaderBefore != null) {
                RenderSystem.setShader(() -> shaderBefore);
            }
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /**
     * A captured renderer must contribute only its model, not its name tag. The event is result-based,
     * so DENY is the cancellable equivalent here.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderNameTag(RenderNameTagEvent event) {
        if (captureDepth > 0) {
            event.setResult(Event.Result.DENY);
        }
    }

    // ---------------------------------------------------------------------------------------
    // The Byakugan: chakra silhouettes, depth-cued and clipped per pixel by the wall in front.
    // ---------------------------------------------------------------------------------------

    /**
     * Draws the hidden part of every body inside the eye's bubble as chakra; visible parts are left
     * to the ordinary level pass.
     *
     * <p>Alpha follows distance so the picture carries depth: a creature at the edge of the bubble
     * is a ghost, one just behind the wall is bright. The depth buffer decides per pixel which part
     * of the body is in plain sight and which part is behind cover, so a half-hidden creature glows
     * only where the wall hides it and looks completely normal where it does not.</p>
     */
    private static void drawEye(Minecraft mc, PoseStack pose, Camera camera, Vec3 cam, float partial,
                                float fade, List<Map.Entry<LivingEntity, Float>> entries, Frustum frustum) {
        Matrix4f matrix = pose.last().pose();
        Vector3f left = camera.getLeftVector();
        Vector3f upVector = camera.getUpVector();
        Vec3 right = new Vec3(-left.x(), -left.y(), -left.z());
        Vec3 up = new Vec3(upVector.x(), upVector.y(), upVector.z());
        long time = mc.level.getGameTime();
        float maxDistance = Math.max(1f, ClientSensingData.getRadius());
        int frameStamp = ++shapeFrameStamp;

        List<Body> bodies = new ArrayList<>();
        for (Map.Entry<LivingEntity, Float> entry : entries) {
            LivingEntity entity = entry.getKey();
            if (entity.isRemoved() || entity == mc.player) {
                continue;
            }
            if (bodies.size() >= MAX_SILHOUETTES) {
                break;
            }
            Vec3 position = renderPosition(entity, partial);
            Vec3 origin = position.subtract(cam);
            Vec3 centre = origin.add(0d, entity.getBbHeight() * 0.55d, 0d);
            double distance = centre.length();
            if (distance < 0.01d) {
                continue;
            }
            // A body whose hidden reserve was drained dry carries no chakra picture at all: it is
            // simply a body in the world, invisible through walls. Any reserve left scales the
            // brightness of the veil, chams and aura, so drained bodies fade out as they are struck.
            float reserve = ClientEnemyChakra.ratio(entity);
            if (reserve <= 0.001f) {
                continue;
            }
            // Skip bodies the camera cannot see at all: capturing a model runs its whole renderer
            // into a CPU sink, so anything behind the camera or off-screen is wasted work.
            AABB worldBox = entity.getBoundingBox().move(position.x - entity.getX(),
                    position.y - entity.getY(), position.z - entity.getZ());
            double auraRadius = Math.max(entity.getBbWidth(), 0.5d) * 1.5d + 0.25d;
            if (frustum != null && !frustum.isVisible(worldBox.inflate(auraRadius + 0.5d))) {
                continue;
            }
            // The brief's depth cue: bright behind the next wall, a ghost near the rim of the bubble.
            // The floor is high enough that a hidden body near the rim still reads as chams.
            float alpha = Mth.clamp(1f - (float) distance / maxDistance, 0.30f, 0.90f) * fade * reserve;
            float[] rgb = chakraColour(entity);
            // Every body is captured: the visible pass puts its rim over the lit creature, the
            // occluded pass shows the rest through the wall. The capture is local-space and cached
            // for the tick; the body's camera-relative position is added when the shape is emitted.
            ShapeCapture shape = cachedShape(mc, entity, partial, time, frameStamp);
            // Ray occlusion is kept only for the shader-pack fallback, which cannot rely on the
            // pack's depth buffer and keeps the old hidden-only silhouette path.
            float hidden = occlusion(mc, entity, cam);
            boolean visible = hidden <= 0.001f;
            AABB box = shape == null ? worldBox.move(-cam.x, -cam.y, -cam.z) : null;
            float pulse = entity instanceof Player || entity.getMaxHealth() >= 100f
                    ? 0.8f + 0.2f * Mth.sin(time * 0.2f) : 1f;
            bodies.add(new Body(entity, rgb, alpha, pulse, visible, shape, box, centre, origin));
        }
        if (!SHAPE_CACHE.isEmpty()) {
            SHAPE_CACHE.entrySet().removeIf(entry -> entry.getValue().stamp != frameStamp);
        }
        if (bodies.isEmpty()) {
            return;
        }

        drawAuras(bodies, matrix, right, up, time);
        drawSilhouettes(mc, bodies, matrix, time, cam.y, time / 20f);
    }

    /**
     * Returns the body's silhouette captured in entity-local space, refreshing it at most once per
     * game tick. Animations and pose change tick by tick, while the same capture serves every frame
     * of that tick and is only translated to the entity's interpolated position at emit time.
     */
    private static ShapeCapture cachedShape(Minecraft mc, LivingEntity entity, float partial, long tick,
                                            int frameStamp) {
        int id = entity.getId();
        ShapeCacheEntry entry = SHAPE_CACHE.get(id);
        if (entry != null && entry.owner == entity && entry.tick == tick) {
            entry.stamp = frameStamp;
            return entry.shape;
        }
        ShapeCapture shape = captureShape(mc, entity, partial);
        SHAPE_CACHE.put(id, new ShapeCacheEntry(entity, shape, tick, frameStamp));
        return shape;
    }

    /** Soft additive halo around a body that has something in front of it. */
    private static void drawAuras(List<Body> bodies, Matrix4f matrix, Vec3 right, Vec3 up, long time) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;
        try {
            for (Body body : bodies) {
                if (body.visible) {
                    // A body in plain sight is left exactly as the world pass drew it.
                    continue;
                }
                float pulse = body.pulse * (0.9f + 0.1f * Mth.sin(time * 0.12f + body.entity.getId()));
                double radius = Math.max(body.entity.getBbWidth(), 0.5d) * 1.5d + 0.25d;
                emitGlow(builder, matrix, body.centre, right, up, radius, body.rgb,
                        body.alpha * 0.10f * pulse);
                any = true;
            }
            if (any) {
                uploadAdditive(builder);
            } else {
                builder.endOrDiscardIfEmpty();
            }
        } finally {
            if (builder.building()) {
                builder.endOrDiscardIfEmpty();
            }
        }
    }

    /** One draw mode of the chakra shell: dim overlay, solid hidden chams, or its additive glow. */
    private enum ShellPass {
        VISIBLE, SOLID, GLOW
    }

    /** The chakra body itself: dim visible veil, bright hidden chams and glow, or legacy fallback. */
    private static void drawSilhouettes(Minecraft mc, List<Body> bodies, Matrix4f matrix, long time,
                                        double cameraY, float timeSeconds) {
        boolean custom = bodyShader != null && bodySolidShader != null
                && !ShaderCompat.shadersActive() && !ShaderCompat.renderingShadowPass();
        if (custom) {
            RenderTarget main = mc.getMainRenderTarget();
            TextureTarget ownDepth = ownDepthTarget(main.width, main.height);
            if (ownDepth != null) {
                // First record the nearest shell depth per pixel in a scratch target (the main
                // depth buffer holds the wall in hidden pixels and the creature itself in visible
                // ones, so it cannot answer "is this fragment the nearest part of this creature").
                // The three colour passes then keep only that nearest layer, so a creature never
                // chams its own far leg or inner layer through its near one, and only pixels where
                // the wall is closer than the shell turn bright.
                boolean ready;
                try {
                    ready = ownershipClear(ownDepth);
                    if (ready) {
                        drawOwnDepthPrepass(ownDepth, bodies, matrix, cameraY, timeSeconds);
                    }
                } finally {
                    // Creating/resizing the scratch target leaves framebuffer 0 bound; the main
                    // target must be restored on every path before any further world drawing.
                    main.bindWrite(true);
                }
                if (!ready) {
                    // The scratch target never became the bound framebuffer, so it was not cleared
                    // and cannot hold shell depth. Draw the old flat silhouette instead of risking
                    // a draw (or a clear) into whatever target really is bound.
                    drawShapesLegacy(bodies, matrix, time);
                    return;
                }
                drawShapesCustom(bodies, matrix, cameraY, timeSeconds, ShellPass.VISIBLE, ownDepth);
                drawShapesCustom(bodies, matrix, cameraY, timeSeconds, ShellPass.SOLID, ownDepth);
                drawShapesCustom(bodies, matrix, cameraY, timeSeconds, ShellPass.GLOW, ownDepth);
                return;
            }
        }
        drawShapesLegacy(bodies, matrix, time);
    }

    /**
     * Clears and binds the scratch shell-depth target: transparent colour and depth one.
     *
     * <p>The bind is verified before anything is cleared. Under Oculus, {@code GlStateManager}'s
     * framebuffer bind can be swallowed when the mixin's shadow of the binding believes it is
     * already in place; a swallowed bind followed by this clear wipes whatever framebuffer is really
     * bound - and at {@code AFTER_LEVEL} that is the main one, i.e. the finished world turns black
     * while the HUD keeps drawing. The caller falls back to the plain silhouette when the bind did
     * not take, so a broken bind costs an effect, never the frame.</p>
     *
     * @return whether the scratch target is bound and was cleared.
     */
    private static boolean ownershipClear(TextureTarget ownDepth) {
        ownDepth.bindWrite(true);
        int bound = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (bound != ownDepth.frameBufferId) {
            complain("Chakra shell: scratch target bind did not take (wanted " + ownDepth.frameBufferId
                    + ", bound " + bound + "); falling back to the flat silhouette");
            return false;
        }
        // RenderSystem.clearColor is process-wide state, not per-target: the frame clear at the top
        // of the next frame (Minecraft#runTick) reads it, so leaving black behind here paints that
        // clear black. Save and put it back instead of trusting somebody else to overwrite it.
        final float[] prevClear = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, prevClear);
        RenderSystem.clearColor(0f, 0f, 0f, 0f);
        RenderSystem.clearDepth(1.0d);
        try {
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        } finally {
            RenderSystem.clearColor(prevClear[0], prevClear[1], prevClear[2], prevClear[3]);
        }
        return true;
    }

    /** Creates or resizes the scratch shell-depth target to match the main framebuffer. */
    private static TextureTarget ownDepthTarget(int width, int height) {
        if (width <= 0 || height <= 0) {
            return null;
        }
        if (ownDepthTarget == null || ownDepthWidth != width || ownDepthHeight != height) {
            if (ownDepthTarget != null) {
                ownDepthTarget.destroyBuffers();
            }
            ownDepthTarget = new TextureTarget(width, height, true, false);
            ownDepthTarget.setClearColor(0f, 0f, 0f, 0f);
            ownDepthWidth = width;
            ownDepthHeight = height;
        }
        return ownDepthTarget;
    }

    private static void drawOwnDepthPrepass(TextureTarget ownDepth, List<Body> bodies, Matrix4f viewMatrix,
                                            double cameraY, float timeSeconds) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        boolean any = false;
        try {
            for (Body body : bodies) {
                if (body.shape != null) {
                    any |= emitShapeCustom(builder, body.shape, body.rgb, 1f, body.origin);
                } else if (body.box != null) {
                    any |= emitBoxCustom(builder, body.box, body.rgb, 1f);
                }
            }
            if (!any) {
                builder.endOrDiscardIfEmpty();
                return;
            }
            ShaderInstance shader = bodyShader;
            applyShellUniforms(shader, viewMatrix, timeSeconds, cameraY, CHAMS_FILL, 0f,
                    ownDepth.width, ownDepth.height);
            shader.setSampler("OwnDepth", null);
            ShaderInstance previousShader = RenderSystem.getShader();
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(GL11.GL_LESS);
            RenderSystem.enableCull();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.setShader(() -> shader);
            try {
                BufferUploader.drawWithShader(builder.end());
            } finally {
                if (previousShader != null) {
                    RenderSystem.setShader(() -> previousShader);
                }
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.depthFunc(GL11.GL_LEQUAL);
            }
        } finally {
            if (builder.building()) {
                builder.endOrDiscardIfEmpty();
            }
        }
    }

    /** Uploads the uniforms shared by the shell depth prepass and the three colour passes. */
    private static void applyShellUniforms(ShaderInstance shader, Matrix4f viewMatrix, float timeSeconds,
                                           double cameraY, float fill, float mode, int viewportWidth,
                                           int viewportHeight) {
        var view = shader.getUniform("ViewMat");
        if (view != null) {
            view.set(viewMatrix);
        }
        var timeUniform = shader.getUniform("Time");
        if (timeUniform != null) {
            timeUniform.set(timeSeconds);
        }
        var cameraUniform = shader.getUniform("CameraY");
        if (cameraUniform != null) {
            cameraUniform.set((float) cameraY);
        }
        var fillUniform = shader.getUniform("Fill");
        if (fillUniform != null) {
            fillUniform.set(fill);
        }
        var biasUniform = shader.getUniform("DepthBias");
        if (biasUniform != null) {
            biasUniform.set(DEPTH_BIAS);
        }
        var modeUniform = shader.getUniform("Mode");
        if (modeUniform != null) {
            modeUniform.set(mode);
        }
        var viewportUniform = shader.getUniform("Viewport");
        if (viewportUniform != null) {
            viewportUniform.set((float) viewportWidth, (float) viewportHeight);
        }
    }

    /**
     * Draws the model through the {@code byakugan_body} shader against the depth buffer in one of
     * three passes.
     *
     * <p>All passes leave the depth buffer untouched and cull back faces. The visible pass uses
     * {@code GL_LEQUAL} to lay a dim coloured veil over the lit creature, so a mob in plain sight
     * reads as a faint tint next to a body behind stone. The two hidden passes use
     * {@code GL_GREATER}, so they only reach pixels where the level already put something closer -
     * a wall, a ridge, another body - and together paint the hidden part as a solid chams body plus
     * an additive glow. Because the split is per pixel, a creature around a corner shows individual
     * body parts bright and others dim at the exact edge of the wall. {@code DEPTH_BIAS} pulls the
     * shell a hair towards the camera so equality at the creature's own surface always lands in the
     * visible pass. The fragment shader also samples the scratch shell-depth target and keeps only
     * the nearest shell layer, so the creature's own far parts - the far leg, an inner model layer
     * under clothes or a hat - never count as hidden behind the wall.</p>
     */
    private static void drawShapesCustom(List<Body> bodies, Matrix4f viewMatrix, double cameraY,
                                         float timeSeconds, ShellPass pass, TextureTarget ownDepth) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        boolean any = false;
        try {
            float alphaScale = switch (pass) {
                case VISIBLE -> VISIBLE_ALPHA;
                case SOLID -> CHAMS_ALPHA;
                case GLOW -> GLOW_ALPHA;
            };
            for (Body body : bodies) {
                float alpha = body.alpha * alphaScale;
                if (alpha <= 0.001f) {
                    continue;
                }
                if (body.shape != null) {
                    any |= emitShapeCustom(builder, body.shape, body.rgb, alpha, body.origin);
                } else if (body.box != null) {
                    any |= emitBoxCustom(builder, body.box, body.rgb, alpha);
                }
            }
            if (!any) {
                builder.endOrDiscardIfEmpty();
                return;
            }
            // The solid pass needs a normal alpha blend over the wall; the additive JSON blend is
            // applied by Minecraft on every draw and would otherwise turn it into pure light.
            ShaderInstance shader = pass == ShellPass.SOLID ? bodySolidShader : bodyShader;
            float fill = switch (pass) {
                case VISIBLE -> VISIBLE_FILL;
                case SOLID -> CHAMS_FILL;
                case GLOW -> GLOW_FILL;
            };
            applyShellUniforms(shader, viewMatrix, timeSeconds, cameraY, fill, 1f,
                    ownDepth.width, ownDepth.height);
            shader.setSampler("OwnDepth", ownDepth.getDepthTextureId());
            ShaderInstance previousShader = RenderSystem.getShader();
            beginShellPass(pass);
            RenderSystem.setShader(() -> shader);
            try {
                BufferUploader.drawWithShader(builder.end());
            } finally {
                if (previousShader != null) {
                    RenderSystem.setShader(() -> previousShader);
                }
                endShellPass();
            }
        } finally {
            if (builder.building()) {
                builder.endOrDiscardIfEmpty();
            }
        }
    }

    /** Depth-tested state for one chakra-shell pass. */
    private static void beginShellPass(ShellPass pass) {
        RenderSystem.enableBlend();
        if (pass == ShellPass.SOLID) {
            // Normal alpha blend: the solid hidden chams body stays readable even on a bright sky.
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        } else {
            // Additive: the visible veil and the hidden glow are light, not paint.
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.depthFunc(pass == ShellPass.VISIBLE ? GL11.GL_LEQUAL : GL11.GL_GREATER);
        RenderSystem.enableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static void endShellPass() {
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    /** Old flat additive silhouette, kept as the fallback under an active shader pack or load error. */
    private static void drawShapesLegacy(List<Body> bodies, Matrix4f matrix, long time) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;
        try {
            for (Body body : bodies) {
                if (body.visible) {
                    continue;
                }
                float alpha = body.alpha * 0.34f;
                if (body.shape != null) {
                    any |= emitShape(builder, matrix, body.shape, body.rgb, alpha, time,
                            (float) body.entity.getY(), body.origin);
                } else if (body.box != null) {
                    any |= emitBox(builder, matrix, body.box, body.rgb, body.alpha * 0.14f);
                }
            }
            if (any) {
                uploadAdditive(builder);
            } else {
                builder.endOrDiscardIfEmpty();
            }
        } finally {
            if (builder.building()) {
                builder.endOrDiscardIfEmpty();
            }
        }
    }

    /**
     * Emits a captured model for the body shader. Position stays camera-relative world space;
     * the shader applies the view matrix itself so it can also keep the flow attached to world
     * height. The normal is the geometric face normal, robust even for renderers that skip normals.
     */
    private static boolean emitShapeCustom(BufferBuilder builder, ShapeCapture shape, float[] rgb,
                                           float alpha, Vec3 origin) {
        float[] data = shape.data();
        float[] normals = shape.normals();
        float ox = (float) origin.x;
        float oy = (float) origin.y;
        float oz = (float) origin.z;
        int quads = shape.size() / 4;
        for (int quad = 0; quad < quads; quad++) {
            int base = quad * 12;
            int nbase = quad * 3;
            float nx = normals[nbase];
            float ny = normals[nbase + 1];
            float nz = normals[nbase + 2];
            for (int corner = 0; corner < 4; corner++) {
                int i = base + corner * 3;
                builder.vertex(data[i] + ox, data[i + 1] + oy, data[i + 2] + oz)
                        .color(rgb[0], rgb[1], rgb[2], alpha)
                        .normal(nx, ny, nz)
                        .endVertex();
            }
        }
        return quads > 0;
    }

    private static boolean emitBoxCustom(BufferBuilder builder, AABB box, float[] rgb, float alpha) {
        float x0 = (float) box.minX, y0 = (float) box.minY, z0 = (float) box.minZ;
        float x1 = (float) box.maxX, y1 = (float) box.maxY, z1 = (float) box.maxZ;
        quadNormal(builder, rgb, alpha, -1f, 0f, 0f,
                x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quadNormal(builder, rgb, alpha, 1f, 0f, 0f,
                x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        quadNormal(builder, rgb, alpha, 0f, -1f, 0f,
                x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quadNormal(builder, rgb, alpha, 0f, 1f, 0f,
                x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quadNormal(builder, rgb, alpha, 0f, 0f, -1f,
                x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        quadNormal(builder, rgb, alpha, 0f, 0f, 1f,
                x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        return true;
    }

    private static void quadNormal(BufferBuilder builder, float[] rgb, float alpha,
                                   float nx, float ny, float nz,
                                   float ax, float ay, float az, float bx, float by, float bz,
                                   float cx, float cy, float cz, float dx, float dy, float dz) {
        builder.vertex(ax, ay, az).color(rgb[0], rgb[1], rgb[2], alpha).normal(nx, ny, nz).endVertex();
        builder.vertex(bx, by, bz).color(rgb[0], rgb[1], rgb[2], alpha).normal(nx, ny, nz).endVertex();
        builder.vertex(cx, cy, cz).color(rgb[0], rgb[1], rgb[2], alpha).normal(nx, ny, nz).endVertex();
        builder.vertex(dx, dy, dz).color(rgb[0], rgb[1], rgb[2], alpha).normal(nx, ny, nz).endVertex();
    }

    /**
     * Emits a captured model as additive flat quads. Texture, light and normal were dropped by the
     * capture, so what is left is the shape of the chakra and nothing of the creature's skin.
     */
    private static boolean emitShape(BufferBuilder builder, Matrix4f matrix, ShapeCapture shape,
                                     float[] rgb, float alpha, long time, float originY, Vec3 origin) {
        float[] data = shape.data();
        int quads = shape.size() / 4;
        float ox = (float) origin.x;
        float oy = (float) origin.y;
        float oz = (float) origin.z;
        for (int quad = 0; quad < quads; quad++) {
            for (int corner = 0; corner < 4; corner++) {
                int i = (quad * 4 + corner) * 3;
                float x = data[i];
                float y = data[i + 1];
                float z = data[i + 2];
                // A slow shimmer travelling up the body: the chakra is flowing, not a decal. The
                // phase is taken from the body height, so the band stays on the body when the
                // camera moves instead of sliding through it.
                float shimmer = 0.78f + 0.22f * Mth.sin(time * 0.12f + (originY + y) * 1.8f);
                builder.vertex(matrix, x + ox, y + oy, z + oz)
                        .color(rgb[0] * shimmer, rgb[1] * shimmer, rgb[2] * shimmer, alpha)
                        .endVertex();
            }
        }
        return quads > 0;
    }

    /** A plain box, used only when a creature's renderer refused to be captured outside its pass. */
    private static boolean emitBox(BufferBuilder builder, Matrix4f matrix, AABB box,
                                   float[] rgb, float alpha) {
        float x0 = (float) box.minX, y0 = (float) box.minY, z0 = (float) box.minZ;
        float x1 = (float) box.maxX, y1 = (float) box.maxY, z1 = (float) box.maxZ;
        quad(builder, matrix, rgb, alpha, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(builder, matrix, rgb, alpha, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        quad(builder, matrix, rgb, alpha, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(builder, matrix, rgb, alpha, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(builder, matrix, rgb, alpha, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        quad(builder, matrix, rgb, alpha, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        return true;
    }

    private static void quad(BufferBuilder builder, Matrix4f matrix, float[] rgb, float alpha,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        builder.vertex(matrix, ax, ay, az).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
        builder.vertex(matrix, bx, by, bz).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
        builder.vertex(matrix, cx, cy, cz).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
        builder.vertex(matrix, dx, dy, dz).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
    }

    /**
     * A radial glow built from triangles: one bright centre and a transparent rim. Drawn additively,
     * so overlapping halos simply add up instead of banding.
     */
    private static void emitGlow(BufferBuilder builder, Matrix4f matrix, Vec3 centre, Vec3 right, Vec3 up,
                                 double radius, float[] rgb, float alpha) {
        final int segments = 12;
        double cx = centre.x;
        double cy = centre.y;
        double cz = centre.z;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2d * i / segments;
            double a1 = Math.PI * 2d * (i + 1) / segments;
            builder.vertex(matrix, (float) cx, (float) cy, (float) cz)
                    .color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
            double x0 = cx + (right.x * Math.cos(a0) + up.x * Math.sin(a0)) * radius;
            double y0 = cy + (right.y * Math.cos(a0) + up.y * Math.sin(a0)) * radius;
            double z0 = cz + (right.z * Math.cos(a0) + up.z * Math.sin(a0)) * radius;
            builder.vertex(matrix, (float) x0, (float) y0, (float) z0)
                    .color(rgb[0], rgb[1], rgb[2], 0f).endVertex();
            double x1 = cx + (right.x * Math.cos(a1) + up.x * Math.sin(a1)) * radius;
            double y1 = cy + (right.y * Math.cos(a1) + up.y * Math.sin(a1)) * radius;
            double z1 = cz + (right.z * Math.cos(a1) + up.z * Math.sin(a1)) * radius;
            builder.vertex(matrix, (float) x1, (float) y1, (float) z1)
                    .color(rgb[0], rgb[1], rgb[2], 0f).endVertex();
        }
    }

    /** Chakra colours by kind: green for peaceful, red for hostile, blue for people and bosses. */
    private static float[] chakraColour(LivingEntity entity) {
        if (entity instanceof Player) {
            return COLOUR_BLUE;
        }
        if (isHostile(entity)) {
            return COLOUR_RED;
        }
        if (entity.getMaxHealth() >= 100f) {
            return COLOUR_BLUE;
        }
        return COLOUR_GREEN;
    }

    /** A henge disguise is still the hostile body behind it, so the eye must paint it red. */
    private static boolean isHostile(LivingEntity entity) {
        String originalType = ClientMobHengeData.originalType(entity.getId());
        if (!originalType.isEmpty()) {
            return EntityType.byString(originalType)
                    .map(type -> type.getCategory() == MobCategory.MONSTER)
                    .orElse(entity instanceof Enemy);
        }
        return entity instanceof Enemy;
    }

    /**
     * How much of the body is hidden behind blocks, from 0 (fully in plain sight) to 1 (fully
     * blocked). Three rays - feet, chest and head - are sampled instead of one chest ray. The
     * shader path no longer uses this: per-pixel depth decides which part is hidden. It stays for
     * the shader-pack fallback, which cannot rely on the pack's depth buffer. The answer is cached
     * for a few ticks because walls do not move every frame.
     */
    private static float occlusion(Minecraft mc, LivingEntity entity, Vec3 cam) {
        long now = mc.level.getGameTime();
        SightSample cached = SIGHT.get(entity.getId());
        if (cached != null && now - cached.tick < SIGHT_TICKS) {
            return cached.hidden;
        }
        double x = entity.getX();
        double z = entity.getZ();
        double y = entity.getY();
        double height = entity.getBbHeight();
        int blocked = 0;
        for (double part : new double[]{0.18d, 0.55d, 0.88d}) {
            Vec3 target = new Vec3(x, y + height * part, z);
            boolean hit = mc.level.clip(new ClipContext(cam, target, ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE, mc.player)).getType() != HitResult.Type.MISS;
            if (hit) {
                blocked++;
            }
        }
        float hidden = blocked / 3f;
        if (SIGHT.size() > 256) {
            SIGHT.clear();
        }
        SIGHT.put(entity.getId(), new SightSample(hidden, now));
        return hidden;
    }

    private static void beginAdditive() {
        RenderSystem.enableBlend();
        // Additive: the chakra is light, not paint, so it adds to whatever is behind it.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
    }

    private static void endAdditive() {
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static void uploadAdditive(BufferBuilder builder) {
        beginAdditive();
        try {
            BufferUploader.drawWithShader(builder.end());
        } finally {
            endAdditive();
        }
    }

    private static void uploadDepthFree(BufferBuilder builder) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            BufferUploader.drawWithShader(builder.end());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
    }

    /** One creature prepared for the eye pass: colour, depth fade and captured silhouette. */
    private static final class Body {

        final LivingEntity entity;
        final float[] rgb;
        final float alpha;
        final float pulse;
        /** Ray-based visibility, used only by the legacy shader-pack fallback. */
        final boolean visible;
        final ShapeCapture shape;
        final AABB box;
        final Vec3 centre;
        /** Camera-relative interpolated render position of the entity; shapes are stored local to it. */
        final Vec3 origin;

        Body(LivingEntity entity, float[] rgb, float alpha, float pulse, boolean visible,
             ShapeCapture shape, AABB box, Vec3 centre, Vec3 origin) {
            this.entity = entity;
            this.rgb = rgb;
            this.alpha = alpha;
            this.pulse = pulse;
            this.visible = visible;
            this.shape = shape;
            this.box = box;
            this.centre = centre;
            this.origin = origin;
        }
    }

    /** Cached local-space silhouette of one entity for one game tick. */
    private static final class ShapeCacheEntry {

        final LivingEntity owner;
        final ShapeCapture shape;
        final long tick;
        int stamp;

        ShapeCacheEntry(LivingEntity owner, ShapeCapture shape, long tick, int stamp) {
            this.owner = owner;
            this.shape = shape;
            this.tick = tick;
            this.stamp = stamp;
        }
    }

    /** A cached line-of-sight answer, valid for {@link #SIGHT_TICKS} ticks. */
    private static final class SightSample {

        final float hidden;
        final long tick;

        SightSample(float hidden, long tick) {
            this.hidden = hidden;
            this.tick = tick;
        }
    }

    // ---------------------------------------------------------------------------------------
    // The ordinary chakra sense: staged motes and, at full resolve, the creature's own body.
    // ---------------------------------------------------------------------------------------

    /**
     * Draws the dim motes that stand in for a creature the sense has felt.
     *
     * <p>The motes are placed on the creature's own model, not on its bounding box: the renderer is
     * run once into a vertex sink and the positions it would have drawn are collected, so the shell
     * traces the actual shape - head, legs, held sword and all. A beginner sees only a share of them
     * and a master sees more, which is what makes a creature's shape resolve with training, but the
     * share is capped well below the whole: the sense stays a faint shimmer of chakra. Every mote
     * is the same white, so the sense tells a body is there without telling what kind of creature
     * it is - identifying it is left to the shape and to the Byakugan.</p>
     *
     * <p>While the sense is dissolving the shell is drawn the same way, just dimmer, so the picture
     * comes apart as specks rather than blinking out.</p>
     */
    private static void drawShells(Minecraft mc, PoseStack pose, Camera camera, Vec3 cam, float partial,
                                   float fade, List<Map.Entry<LivingEntity, Float>> entries) {
        Matrix4f matrix = pose.last().pose();
        Vector3f left = camera.getLeftVector();
        Vector3f upVector = camera.getUpVector();
        Vec3 right = new Vec3(-left.x(), -left.y(), -left.z());
        Vec3 up = new Vec3(upVector.x(), upVector.y(), upVector.z());
        long time = mc.level.getGameTime();

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;
        int shells = 0;
        try {
            for (Map.Entry<LivingEntity, Float> entry : entries) {
                LivingEntity entity = entry.getKey();
                float intensity = entry.getValue();
                if (entity.isRemoved()) {
                    continue;
                }
                if (shells++ >= MAX_SHELLS) {
                    break;
                }
                // Even the faintest first reading keeps a handful of motes on the creature, so a new
                // sense never looks broken; past that the share of the model drawn follows the intensity.
                float density = Math.max(intensity, 0.15f);
                // Faint on purpose: the sense is a shimmer of chakra through the wall, not a light.
                float alpha = fade * (0.10f + 0.30f * density);
                // Same white for every creature, so the colour never gives the mob's kind away.
                float[] rgb = MOTE_WHITE;
                double distance = Math.sqrt(entity.distanceToSqr(cam));
                // Motes grow with distance so a creature a few chunks away still reads as a speck
                // instead of a single pixel.
                double size = 0.02d + distance * 0.004d;
                RandomSource random = RandomSource.create(entity.getId() * 341873128712L + time / 4L);

                List<Vec3> shape = shapePoints(mc, entity, partial, cam);
                if (shape.isEmpty()) {
                    // Nothing could be captured - an invisible creature, or a renderer that refuses to
                    // run outside its usual pass. Fall back to the old box outline rather than nothing.
                    AABB box = interpolatedBox(entity, partial);
                    int count = 6 + (int) (density * 30f);
                    for (int i = 0; i < count; i++) {
                        Vec3 point = surfacePoint(box, random);
                        emitMote(builder, matrix, point.x - cam.x, point.y - cam.y, point.z - cam.z,
                                right, up, size, rgb[0], rgb[1], rgb[2], alpha);
                        any = true;
                    }
                    continue;
                }

                // The points already sit on the model's surface, deduplicated down to its corners. Only
                // a share is drawn at low intensity; as the sense settles the share climbs, so a trained
                // sensor feels more of the shape - still as motes, never as the creature.
                int stride = Math.max(1, shape.size() / MAX_MOTES_PER_ENTITY);
                for (int i = random.nextInt(stride); i < shape.size(); i += stride) {
                    if (random.nextFloat() > density) {
                        continue;
                    }
                    Vec3 point = shape.get(i);
                    emitMote(builder, matrix, point.x, point.y, point.z,
                            right, up, size, rgb[0], rgb[1], rgb[2], alpha);
                    any = true;
                }
            }
            if (any) {
                uploadDepthFree(builder);
            } else {
                builder.endOrDiscardIfEmpty();
            }
        } finally {
            if (builder.building()) {
                builder.endOrDiscardIfEmpty();
            }
        }
    }

    /**
     * Runs the creature's own renderer into a vertex sink and collects the camera-relative
     * positions it would have drawn. This is the only way to get the real model shape without
     * reimplementing every renderer: the sink sees exactly what the model emits, after all of the
     * entity, pose and animation transforms.
     */
    @SuppressWarnings("unchecked")
    private static List<Vec3> shapePoints(Minecraft mc, LivingEntity entity, float partial, Vec3 cam) {
        EntityRenderer<LivingEntity> renderer =
                (EntityRenderer<LivingEntity>) mc.getEntityRenderDispatcher().getRenderer(entity);
        PointCapture capture = new PointCapture();
        PoseStack pose = new PoseStack();
        // A fresh identity pose, translated only to the entity's camera-relative place: the recorded
        // points are then camera-relative world positions, ready for the view matrix above.
        translateForRender(pose, renderer, entity, partial, cam);
        float yaw = renderYaw(entity, partial);
        captureDepth++;
        // A third-party renderer may set the shader colour (hurt flash, alpha fade) and then throw;
        // the world shaders keep their ColorModulator uniform between draws, so a colour left at zero
        // would paint the terrain black from then on. Restore the capture's surroundings.
        final float[] colour = RenderSystem.getShaderColor().clone();
        ShaderInstance shaderBefore = RenderSystem.getShader();
        // Epic Fight's compute-shader mesh path draws straight to GL instead of into our sink;
        // keep it on the CPU path while the renderer is being captured (see EpicFightCompat).
        boolean computeShader = EpicFightCompat.suspendComputeShader();
        try {
            renderer.render(entity, yaw, partial, pose, capture.source(), LightTexture.FULL_BRIGHT);
        } catch (RuntimeException exception) {
            // A third-party renderer is not required to like being invoked outside the usual entity
            // pass; the shell simply falls back to the box for that creature.
            complain("Chakra shell: " + renderer.getClass().getName()
                    + " threw while being captured (" + exception + "), using its box instead");
            return List.of();
        } finally {
            EpicFightCompat.restoreComputeShader(computeShader);
            RenderSystem.setShaderColor(colour[0], colour[1], colour[2], colour[3]);
            if (shaderBefore != null) {
                RenderSystem.setShader(() -> shaderBefore);
            }
            captureDepth--;
        }
        return capture.points();
    }

    /**
     * Runs the creature's renderer into a raw vertex sink, keeping the model's quads in order.
     *
     * <p>Unlike {@link PointCapture} this keeps duplicates: the quads are meant to be filled, not
     * sampled, and dropping repeated corners would break the faces apart. Texture, colour and light
     * are ignored on purpose - the eye draws chakra, not the creature's skin.</p>
     */
    @SuppressWarnings("unchecked")
    private static ShapeCapture captureShape(Minecraft mc, LivingEntity entity, float partial) {
        EntityRenderer<LivingEntity> renderer =
                (EntityRenderer<LivingEntity>) mc.getEntityRenderDispatcher().getRenderer(entity);
        ShapeCapture capture = new ShapeCapture();
        PoseStack pose = new PoseStack();
        translateForRenderLocal(pose, renderer, entity, partial);
        float yaw = renderYaw(entity, partial);
        captureDepth++;
        // Same guard as shapePoints: the captured renderer owns the shader colour while it runs.
        final float[] colour = RenderSystem.getShaderColor().clone();
        ShaderInstance shaderBefore = RenderSystem.getShader();
        // Epic Fight's compute-shader mesh path draws straight to GL instead of into our sink; with
        // it off the patched renderer writes its mesh into the capture buffer, so nothing leaks into
        // the world frame and the silhouette follows the creature.
        boolean computeShader = EpicFightCompat.suspendComputeShader();
        try {
            renderer.render(entity, yaw, partial, pose, capture.source(), LightTexture.FULL_BRIGHT);
        } catch (RuntimeException exception) {
            // The shell falls back to the box for this creature.
            complain("Chakra shell: " + renderer.getClass().getName()
                    + " threw while being captured (" + exception + "), using its box instead");
            return null;
        } finally {
            EpicFightCompat.restoreComputeShader(computeShader);
            RenderSystem.setShaderColor(colour[0], colour[1], colour[2], colour[3]);
            if (shaderBefore != null) {
                RenderSystem.setShader(() -> shaderBefore);
            }
            captureDepth--;
        }
        capture.finish();
        return capture.size() >= 4 ? capture : null;
    }

    /**
     * Places the renderer at the entity origin in local space: only the renderer's own offset
     * (crouching, sleeping entities) stays in the captured geometry. The world position minus the
     * camera is added when the cached shape is emitted, so the capture stays valid while the body
     * or the camera moves within the tick.
     */
    private static void translateForRenderLocal(PoseStack pose, EntityRenderer<LivingEntity> renderer,
                                                LivingEntity entity, float partial) {
        Vec3 offset = renderer.getRenderOffset(entity, partial);
        pose.translate(offset.x, offset.y, offset.z);
    }

    /**
     * Places a capture pose exactly where the world pass placed the entity this frame: the same
     * linearly interpolated position from {@code xOld}, the renderer's own render offset
     * (crouching players, sleeping entities) and the world pass's {@link #renderYaw} yaw. Without
     * this the shell would drift off the lit model while a mob moves, turns or crouches, and the
     * depth tests would classify the displaced parts as hidden.
     */
    private static void translateForRender(PoseStack pose, EntityRenderer<LivingEntity> renderer,
                                           LivingEntity entity, float partial, Vec3 cam) {
        Vec3 position = renderPosition(entity, partial);
        Vec3 offset = renderer.getRenderOffset(entity, partial);
        pose.translate(position.x - cam.x + offset.x, position.y - cam.y + offset.y,
                position.z - cam.z + offset.z);
    }

    /** Linear interpolation used by the level's entity pass ({@code xOld} to current position). */
    private static Vec3 renderPosition(LivingEntity entity, float partial) {
        return new Vec3(Mth.lerp(partial, entity.xOld, entity.getX()),
                Mth.lerp(partial, entity.yOld, entity.getY()),
                Mth.lerp(partial, entity.zOld, entity.getZ()));
    }

    /** Yaw the level pass hands to the entity renderer; rotLerp would take the short way round 180. */
    private static float renderYaw(LivingEntity entity, float partial) {
        return Mth.lerp(partial, entity.yRotO, entity.getYRot());
    }

    private static AABB interpolatedBox(LivingEntity entity, float partial) {
        Vec3 p = renderPosition(entity, partial);
        return entity.getBoundingBox().move(p.x - entity.getX(), p.y - entity.getY(), p.z - entity.getZ());
    }

    /** A random point on one of the six faces of the box, so the motes trace an outline, not a fog. */
    private static Vec3 surfacePoint(AABB box, RandomSource random) {
        double u = random.nextDouble();
        double v = random.nextDouble();
        return switch (random.nextInt(6)) {
            case 0 -> new Vec3(box.minX, Mth.lerp(u, box.minY, box.maxY), Mth.lerp(v, box.minZ, box.maxZ));
            case 1 -> new Vec3(box.maxX, Mth.lerp(u, box.minY, box.maxY), Mth.lerp(v, box.minZ, box.maxZ));
            case 2 -> new Vec3(Mth.lerp(u, box.minX, box.maxX), box.minY, Mth.lerp(v, box.minZ, box.maxZ));
            case 3 -> new Vec3(Mth.lerp(u, box.minX, box.maxX), box.maxY, Mth.lerp(v, box.minZ, box.maxZ));
            case 4 -> new Vec3(Mth.lerp(u, box.minX, box.maxX), Mth.lerp(v, box.minY, box.maxY), box.minZ);
            default -> new Vec3(Mth.lerp(u, box.minX, box.maxX), Mth.lerp(v, box.minY, box.maxY), box.maxZ);
        };
    }

    /** Emits one camera-facing quad: the mote is a billboard, not a flat sheet. */
    private static void emitMote(BufferBuilder builder, Matrix4f matrix, double x, double y, double z,
                                 Vec3 right, Vec3 up, double size, float r, float g, float b, float a) {
        builder.vertex(matrix, (float) (x - (right.x + up.x) * size), (float) (y - (right.y + up.y) * size),
                (float) (z - (right.z + up.z) * size)).color(r, g, b, a).endVertex();
        builder.vertex(matrix, (float) (x + (right.x - up.x) * size), (float) (y + (right.y - up.y) * size),
                (float) (z + (right.z - up.z) * size)).color(r, g, b, a).endVertex();
        builder.vertex(matrix, (float) (x + (right.x + up.x) * size), (float) (y + (right.y + up.y) * size),
                (float) (z + (right.z + up.z) * size)).color(r, g, b, a).endVertex();
        builder.vertex(matrix, (float) (x - (right.x - up.x) * size), (float) (y - (right.y - up.y) * size),
                (float) (z - (right.z - up.z) * size)).color(r, g, b, a).endVertex();
    }

    /**
     * A vertex consumer that keeps only where it was asked to draw, deduplicated to the model's
     * corners. Everything else - colour, texture, normal, light - is irrelevant to a particle shell.
     */
    private static final class PointCapture implements VertexConsumer {

        private final List<Vec3> points = new ArrayList<>();
        private final Set<Vec3> unique = new HashSet<>();
        private final Vector3f scratch = new Vector3f();

        MultiBufferSource source() {
            return type -> this;
        }

        List<Vec3> points() {
            return this.points;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            add(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer vertex(Matrix4f matrix, float x, float y, float z) {
            matrix.transformPosition(x, y, z, this.scratch);
            add(this.scratch.x(), this.scratch.y(), this.scratch.z());
            return this;
        }

        private void add(double x, double y, double z) {
            // A cube repeats each corner once per face; rounding to a hundredth of a block folds
            // those copies (and parts that happen to overlap) into one point.
            Vec3 point = new Vec3(Math.round(x * 100d) / 100d,
                    Math.round(y * 100d) / 100d, Math.round(z * 100d) / 100d);
            if (this.unique.add(point)) {
                this.points.add(point);
            }
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }

    /**
     * A vertex consumer that keeps the model's faces in order and drops everything else. Unlike
     * {@link PointCapture} the raw vertex stream keeps repeated corners, because a face needs all
     * four of them.
     *
     * <p>Everything is normalized to quads: vanilla entity renderers emit quads, while Epic Fight's
     * CPU mesh path (used while the compute path is suspended during capture) emits triangles. A
     * triangle is stored as a quad with its last corner repeated, which keeps the original winding
     * and leaves a zero-area second half; line and other non-surface primitives are ignored. The
     * shell emitters therefore only ever see the four-vertex faces they expect.</p>
     */
    private static final class ShapeCapture implements VertexConsumer {

        private float[] data = new float[3072];
        private float[] normals = new float[0];
        private int count;
        private final Vector3f scratch = new Vector3f();
        /** Corners of the primitive currently being assembled, up to four (twelve floats). */
        private final float[] pending = new float[12];
        private int pendingVertices;
        /** Primitive shape requested by the latest {@code RenderType}; vanilla entities use quads. */
        private VertexFormat.Mode mode = VertexFormat.Mode.QUADS;

        MultiBufferSource source() {
            return type -> {
                VertexFormat.Mode requested = type.mode();
                if (requested != this.mode) {
                    // A renderer may mix render types in one capture (Epic Fight's triangles for
                    // the body, vanilla quads for a held item); start the new primitive shape clean.
                    this.mode = requested;
                    this.pendingVertices = 0;
                }
                return this;
            };
        }

        float[] data() {
            return this.data;
        }

        /** @return how many vertices were captured, always a multiple of four. */
        int size() {
            return this.count / 3;
        }

        float[] normals() {
            return this.normals;
        }

        /**
         * Precomputes one geometric face normal per quad. Called once when the capture is taken;
         * the visible, solid and glow passes reuse the normals instead of rebuilding them per draw.
         */
        void finish() {
            int quads = this.count / 12;
            if (this.normals.length < quads * 3) {
                this.normals = new float[quads * 3];
            }
            float[] data = this.data;
            float[] normals = this.normals;
            for (int quad = 0; quad < quads; quad++) {
                int base = quad * 12;
                int nbase = quad * 3;
                float x0 = data[base], y0 = data[base + 1], z0 = data[base + 2];
                float x1 = data[base + 3], y1 = data[base + 4], z1 = data[base + 5];
                float x2 = data[base + 6], y2 = data[base + 7], z2 = data[base + 8];
                float x3 = data[base + 9], y3 = data[base + 10], z3 = data[base + 11];
                float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
                float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
                float nx = ay * bz - az * by;
                float ny = az * bx - ax * bz;
                float nz = ax * by - ay * bx;
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len < 1.0e-6f) {
                    // Degenerate quad (a strip or two coincident corners): fall back to the next corner.
                    ax = x3 - x0;
                    ay = y3 - y0;
                    az = z3 - z0;
                    nx = ay * bz - az * by;
                    ny = az * bx - ax * bz;
                    nz = ax * by - ay * bx;
                    len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (len < 1.0e-6f) {
                        nx = 0f;
                        ny = 1f;
                        nz = 0f;
                        len = 1f;
                    }
                }
                normals[nbase] = nx / len;
                normals[nbase + 1] = ny / len;
                normals[nbase + 2] = nz / len;
            }
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            add((float) x, (float) y, (float) z);
            return this;
        }

        @Override
        public VertexConsumer vertex(Matrix4f matrix, float x, float y, float z) {
            matrix.transformPosition(x, y, z, this.scratch);
            add(this.scratch.x(), this.scratch.y(), this.scratch.z());
            return this;
        }

        private void add(float x, float y, float z) {
            int primitive = switch (this.mode) {
                case TRIANGLES -> 3;
                case QUADS -> 4;
                default -> 0;
            };
            if (primitive == 0) {
                return;
            }
            int offset = this.pendingVertices * 3;
            this.pending[offset] = x;
            this.pending[offset + 1] = y;
            this.pending[offset + 2] = z;
            if (++this.pendingVertices < primitive) {
                return;
            }
            this.pendingVertices = 0;
            if (this.count + 12 > this.data.length) {
                if (this.data.length >= MAX_CAPTURE_FLOATS) {
                    return;
                }
                this.data = Arrays.copyOf(this.data, Math.min(this.data.length * 2, MAX_CAPTURE_FLOATS));
            }
            int last = primitive == 3 ? 6 : 9;
            writeVertex(0);
            writeVertex(3);
            writeVertex(6);
            writeVertex(last);
        }

        private void writeVertex(int offset) {
            this.data[this.count++] = this.pending[offset];
            this.data[this.count++] = this.pending[offset + 1];
            this.data[this.count++] = this.pending[offset + 2];
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }
}
