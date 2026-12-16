package com.sekwah.narutoaddon.client.renderer;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.ClientRevealData;
import com.sekwah.narutoaddon.network.s2c.ClientboundRevealPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws what the Senrigan pulse found behind the stone: veins, voids, water, lava, mechanisms
 * and containers, clustered so a vein reads as one glow instead of a stack of boxes.
 *
 * <p>Same staging as the other after-level passes: the view rotation is captured from
 * {@link SensingEspRenderer} (lifted at {@code AFTER_PARTICLES}), the modelview stack is pinned
 * to identity, and vertices are placed at {@code world - camera}. The depth test stays off so
 * the picture reads as seeing through the wall. The blend is additive: the veins are light, not
 * paint, so overlaps add up instead of banding.</p>
 *
 * <p>Only faces on the outside of a cluster are emitted; a solid vein draws its shell, not its
 * insides. Corner brackets mark the cluster an eye is actually looking at, brightened towards
 * white so the focused vein pops without losing its kind colour.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientRevealRenderer {

    private ClientRevealRenderer() {
    }

    private static List<ClientboundRevealPacket.Marker> cachedMarkers = List.of();
    private static List<XrayClusterer.Cluster> cachedClusters = List.of();
    private static Map<Long, Byte> cachedKinds = Map.of();
    private static final Matrix4f LAST_VIEW = new Matrix4f();
    private static final Matrix4f LAST_PROJECTION = new Matrix4f();
    private static Vec3 lastCamera = Vec3.ZERO;
    private static boolean hasProjection;

    /** The clusters drawn this frame; empty when there is no picture. */
    public static List<XrayClusterer.Cluster> cachedClusters() {
        return cachedClusters;
    }

    /** Whether a world frame has been seen yet, so the HUD has matrices to project with. */
    public static boolean hasProjection() {
        return hasProjection;
    }

    /** The projection of the last world frame. Frame state: read it, do not mutate it. */
    public static Matrix4f projectionMatrix() {
        return LAST_PROJECTION;
    }

    /** The view rotation of the last world frame. Frame state: read it, do not mutate it. */
    public static Matrix4f viewMatrix() {
        return LAST_VIEW;
    }

    /** The camera position of the last world frame. */
    public static Vec3 cameraPosition() {
        return lastCamera;
    }

    /**
     * Forgets the cached picture and the frame state that positioned it. Called when the body or
     * the world it was drawn in is gone, so clusters from another level cannot leak into this one.
     */
    public static void reset() {
        cachedMarkers = List.of();
        cachedClusters = List.of();
        cachedKinds = Map.of();
        lastCamera = Vec3.ZERO;
        hasProjection = false;
    }

    /** Ticks the client-side picture down once per frame-worth of client time. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        INinjaData ninjaData = mc.player == null ? null
                : mc.player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData != null && !SenriganAbility.isActive(ninjaData)) {
            ClientRevealData.clear();
            reset();
            return;
        }
        ClientRevealData.tick();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !SensingEspRenderer.hasView()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        INinjaData ninjaData = mc.player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !SenriganAbility.isActive(ninjaData)) {
            ClientRevealData.clear();
            reset();
            return;
        }
        float fade = ClientRevealData.alpha();
        if (fade <= 0f) {
            // The pulse is over: drop the vein lists so a long session does not hold the last
            // picture's blocks and container stacks until the next cast.
            if (!cachedClusters.isEmpty()) {
                cachedMarkers = List.of();
                cachedClusters = List.of();
                cachedKinds = Map.of();
            }
            return;
        }
        List<ClientboundRevealPacket.Marker> markers = ClientRevealData.markers();
        if (markers != cachedMarkers) {
            cachedMarkers = markers;
            cachedClusters = XrayClusterer.cluster(markers, oreGroups(mc, markers));
            cachedKinds = XrayClusterer.kindsByPos(markers);
        }
        LAST_VIEW.set(SensingEspRenderer.viewMatrix());
        LAST_PROJECTION.set(event.getProjectionMatrix());
        lastCamera = event.getCamera().getPosition();
        hasProjection = true;
        if (cachedClusters.isEmpty()) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        Vec3 eye = mc.player.getEyePosition(event.getPartialTick());
        Vec3 look = mc.player.getViewVector(event.getPartialTick()).normalize();

        var modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        boolean startedHere = false;
        try {
            // Depth test off rather than a depth clear: the veins must be seen through walls, and
            // clearing the pack's depth buffer breaks its composite (see the ore pulse note).
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            startedHere = true;
            for (XrayClusterer.Cluster cluster : cachedClusters) {
                if (cluster == null || cluster.blocks().isEmpty()) {
                    continue;
                }
                Vec3 to = cluster.center().subtract(eye);
                double dist = to.length();
                if (dist < 0.05d) {
                    continue;
                }
                Vec3 dir = to.scale(1.0d / dist);
                float dot = (float) look.dot(dir);
                if (dot < -0.05f) {
                    continue;
                }
                float focus = Mth.clamp((dot - 0.72f) / (0.96f - 0.72f), 0f, 1f);
                focus = focus * focus * (3f - 2f * focus);
                float pulse = 0.85f + 0.15f * Mth.sin(mc.level.getGameTime() * 0.15f
                        + (float) cluster.center().x * 0.7f + (float) cluster.center().z * 0.3f);
                float fillAlpha = (0.020f + 0.18f * focus) * fade * pulse;
                float[] rgb = colourOf(cluster.kind());
                for (BlockPos pos : cluster.blocks()) {
                    double x0 = pos.getX() - cam.x;
                    double y0 = pos.getY() - cam.y;
                    double z0 = pos.getZ() - cam.z;
                    double x1 = x0 + 1.0d;
                    double y1 = y0 + 1.0d;
                    double z1 = z0 + 1.0d;
                    for (Direction direction : Direction.values()) {
                        if (XrayClusterer.sameKind(cachedKinds, pos, direction)) {
                            continue;
                        }
                        emitFace(builder, LAST_VIEW, x0, y0, z0, x1, y1, z1,
                                direction, rgb[0], rgb[1], rgb[2], fillAlpha);
                    }
                }
                if (focus > 0.10f) {
                    // A quarter of the way to white: the focused vein should pop, not burn out.
                    float br = rgb[0] * 0.75f + 0.25f;
                    float bg = rgb[1] * 0.75f + 0.25f;
                    float bb = rgb[2] * 0.75f + 0.25f;
                    float bracketAlpha = (0.18f + 0.62f * focus) * fade * pulse;
                    emitBrackets(builder, LAST_VIEW, cluster.bounds(), cam, br, bg, bb, bracketAlpha);
                }
            }
            // Empty pictures are released inside the uploader, so an all-culled frame costs nothing.
            BufferUploader.drawWithShader(builder.end());
        } finally {
            if (startedHere && builder.building()) {
                builder.endOrDiscardIfEmpty();
            }
            // Restore the shared GL state even if a vertex emit or the upload throws: leaving
            // additive blending or a disabled depth test on would wash out the rest of the frame.
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /**
     * Gives every "other ore" block its real block id as a cluster group, so different modded ores
     * that touch are not merged into one vein. Vanilla ores keep their dedicated kind bytes.
     */
    private static Map<Long, Long> oreGroups(Minecraft mc, List<ClientboundRevealPacket.Marker> markers) {
        if (mc.level == null) {
            return Map.of();
        }
        Map<Long, Long> groups = new HashMap<>();
        for (ClientboundRevealPacket.Marker marker : markers) {
            if (marker.kind() != ClientboundRevealPacket.KIND_ORE_OTHER) {
                continue;
            }
            BlockState state = mc.level.getBlockState(marker.pos());
            if (state.isAir()) {
                continue;
            }
            int blockId = BuiltInRegistries.BLOCK.getId(state.getBlock());
            groups.put(marker.pos().asLong(),
                    ((long) marker.kind() << 32) ^ (blockId & 0xffffffffL));
        }
        return groups;
    }

    private static void emitFace(BufferBuilder builder, Matrix4f view,
                                 double x0, double y0, double z0,
                                 double x1, double y1, double z1,
                                 Direction direction, float r, float g, float b, float a) {
        switch (direction) {
            case DOWN -> {
                builder.vertex(view, (float) x0, (float) y0, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x0, (float) y0, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y0, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y0, (float) z0).color(r, g, b, a).endVertex();
            }
            case UP -> {
                builder.vertex(view, (float) x0, (float) y1, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y1, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x0, (float) y1, (float) z1).color(r, g, b, a).endVertex();
            }
            case NORTH -> {
                builder.vertex(view, (float) x0, (float) y0, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y0, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y1, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x0, (float) y1, (float) z0).color(r, g, b, a).endVertex();
            }
            case SOUTH -> {
                builder.vertex(view, (float) x0, (float) y0, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x0, (float) y1, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y0, (float) z1).color(r, g, b, a).endVertex();
            }
            case WEST -> {
                builder.vertex(view, (float) x0, (float) y0, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x0, (float) y1, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x0, (float) y1, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x0, (float) y0, (float) z1).color(r, g, b, a).endVertex();
            }
            case EAST -> {
                builder.vertex(view, (float) x1, (float) y0, (float) z0).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y0, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
                builder.vertex(view, (float) x1, (float) y1, (float) z0).color(r, g, b, a).endVertex();
            }
        }
    }

    /**
     * The eight corners of the cluster bounds, each with three short arms reaching back into the
     * box. Every arm is a camera-facing ribbon so it keeps its width from any angle.
     */
    private static boolean emitBrackets(BufferBuilder builder, Matrix4f view, AABB bounds, Vec3 cam,
                                        float r, float g, float b, float a) {
        double minSize = Math.min(bounds.getXsize(), Math.min(bounds.getYsize(), bounds.getZsize()));
        double len = Math.min(0.32d, 0.28d * minSize);
        len = Math.max(len, 0.08d);
        double[] xs = {bounds.minX - cam.x, bounds.maxX - cam.x};
        double[] ys = {bounds.minY - cam.y, bounds.maxY - cam.y};
        double[] zs = {bounds.minZ - cam.z, bounds.maxZ - cam.z};
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                for (int iz = 0; iz < 2; iz++) {
                    Vec3 corner = new Vec3(xs[ix], ys[iy], zs[iz]);
                    double inX = ix == 0 ? 1.0d : -1.0d;
                    double inY = iy == 0 ? 1.0d : -1.0d;
                    double inZ = iz == 0 ? 1.0d : -1.0d;
                    emitRibbon(builder, view, corner, corner.add(inX * len, 0d, 0d), r, g, b, a);
                    emitRibbon(builder, view, corner, corner.add(0d, inY * len, 0d), r, g, b, a);
                    emitRibbon(builder, view, corner, corner.add(0d, 0d, inZ * len), r, g, b, a);
                }
            }
        }
        return true;
    }

    /** One camera-facing ribbon between two camera-relative points. */
    private static void emitRibbon(BufferBuilder builder, Matrix4f view, Vec3 a, Vec3 b,
                                   float r, float g, float bl, float al) {
        Vec3 seg = b.subtract(a);
        if (seg.lengthSqr() < 1.0e-12d) {
            return;
        }
        Vec3 viewDir = a.lengthSqr() < 1.0e-8d ? new Vec3(0d, 1d, 0d) : a.scale(-1.0d).normalize();
        Vec3 side = seg.cross(viewDir);
        if (side.lengthSqr() < 1.0e-6d) {
            side = mostPerpendicular(viewDir);
        }
        if (side.lengthSqr() < 1.0e-6d) {
            side = new Vec3(1d, 0d, 0d);
        } else {
            side = side.normalize().scale(0.022d);
        }
        Vec3 a0 = a.subtract(side);
        Vec3 b0 = b.subtract(side);
        Vec3 b1 = b.add(side);
        Vec3 a1 = a.add(side);
        builder.vertex(view, (float) a0.x, (float) a0.y, (float) a0.z).color(r, g, bl, al).endVertex();
        builder.vertex(view, (float) b0.x, (float) b0.y, (float) b0.z).color(r, g, bl, al).endVertex();
        builder.vertex(view, (float) b1.x, (float) b1.y, (float) b1.z).color(r, g, bl, al).endVertex();
        builder.vertex(view, (float) a1.x, (float) a1.y, (float) a1.z).color(r, g, bl, al).endVertex();
    }

    /** The world axis most perpendicular to the view, used when a segment is edge-on. */
    private static Vec3 mostPerpendicular(Vec3 viewDir) {
        Vec3 best = new Vec3(1d, 0d, 0d);
        double bestLength = -1.0d;
        Vec3[] axes = {new Vec3(1d, 0d, 0d), new Vec3(0d, 1d, 0d), new Vec3(0d, 0d, 1d)};
        for (Vec3 axis : axes) {
            double length = axis.cross(viewDir).lengthSqr();
            if (length > bestLength) {
                bestLength = length;
                best = axis;
            }
        }
        return best.cross(viewDir);
    }

    /** The kind colour the HUD accent reuses; a fresh array every call, safe to keep. */
    public static float[] kindColour(byte kind) {
        return colourOf(kind);
    }

    private static float[] colourOf(byte kind) {
        return switch (kind) {
            case ClientboundRevealPacket.KIND_VOID -> new float[]{0.72f, 0.82f, 1.00f};
            case ClientboundRevealPacket.KIND_WATER -> new float[]{0.30f, 0.65f, 1.00f};
            case ClientboundRevealPacket.KIND_LAVA -> new float[]{1.00f, 0.38f, 0.12f};
            case ClientboundRevealPacket.KIND_MECHANISM -> new float[]{0.55f, 1.00f, 0.45f};
            case ClientboundRevealPacket.KIND_CONTAINER -> new float[]{1.00f, 0.72f, 0.25f};
            case ClientboundRevealPacket.KIND_PAPER_BOMB -> new float[]{1.00f, 0.30f, 0.24f};
            case ClientboundRevealPacket.KIND_ORE_COAL -> new float[]{0.45f, 0.45f, 0.45f};
            case ClientboundRevealPacket.KIND_ORE_IRON -> new float[]{216f / 255f, 175f / 255f, 147f / 255f};
            case ClientboundRevealPacket.KIND_ORE_COPPER -> new float[]{224f / 255f, 127f / 255f, 79f / 255f};
            case ClientboundRevealPacket.KIND_ORE_GOLD -> new float[]{252f / 255f, 238f / 255f, 75f / 255f};
            case ClientboundRevealPacket.KIND_ORE_REDSTONE -> new float[]{255f / 255f, 47f / 255f, 47f / 255f};
            case ClientboundRevealPacket.KIND_ORE_LAPIS -> new float[]{47f / 255f, 91f / 255f, 255f / 255f};
            case ClientboundRevealPacket.KIND_ORE_DIAMOND -> new float[]{74f / 255f, 240f / 255f, 224f / 255f};
            case ClientboundRevealPacket.KIND_ORE_EMERALD -> new float[]{47f / 255f, 224f / 255f, 90f / 255f};
            case ClientboundRevealPacket.KIND_ORE_QUARTZ -> new float[]{242f / 255f, 230f / 255f, 216f / 255f};
            case ClientboundRevealPacket.KIND_ORE_DEBRIS -> new float[]{138f / 255f, 90f / 255f, 60f / 255f};
            case ClientboundRevealPacket.KIND_ORE_OTHER -> new float[]{176f / 255f, 140f / 255f, 255f / 255f};
            default -> new float[]{0.72f, 0.82f, 1.00f};
        };
    }
}
