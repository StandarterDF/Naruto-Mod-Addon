package com.sekwah.narutoaddon.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiTravelAbility;
import com.sekwah.narutoaddon.client.ClientKamuiTravelMarkers;
import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiTravelMarkersPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws the visible Kamui travel markers the way the Senrigan draws its structure markers: a small
 * camera-facing diamond pinned a fixed distance from the eye in the marker's direction, so it stays
 * visible through terrain and at any real distance (even a thousand blocks away), with the name and
 * distance shown once the crosshair is on it. Each marker gets its own stable colour from its id.
 * Hidden markers are skipped entirely.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class KamuiTravelMarkerRenderer {

    private KamuiTravelMarkerRenderer() {
    }

    /** Markers are drawn at this distance from the eye, in the direction of the real marker. */
    private static final double RENDER_DISTANCE = 15.0d;

    /** Text scale at that distance, matching the Senrigan structure label. */
    private static final float TEXT_SCALE = 0.05f;

    /** Dot product at which the crosshair is considered to be on the marker. */
    private static final float DOT_FOCUS = 0.965f;

    /** Half-extent of the resting diamond, in blocks at {@link #RENDER_DISTANCE}. */
    private static final float CORE_SIZE = 0.11f;

    private static final int FULL_BRIGHT = 0xF000F0;

    /** Behind the hover text: black at 160/255, as a plate rather than a shadow. */
    private static final int TEXT_BACKDROP = 0xA0000000;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        if (!mc.level.dimension().equals(KamuiTravelAbility.TRAVEL_DIMENSION)) {
            return;
        }
        List<ClientboundKamuiTravelMarkersPacket.Entry> markers = ClientKamuiTravelMarkers.markers();
        if (markers.isEmpty()) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        float partial = event.getPartialTick();
        Vec3 eyePos = mc.player.getEyePosition(partial);
        Vector3f fwd = camera.getLookVector();
        Vec3 look = new Vec3(fwd.x(), fwd.y(), fwd.z());
        if (look.lengthSqr() > 0) {
            look = look.normalize();
        }
        ClientboundKamuiTravelMarkersPacket.Entry focused = findFocused(markers, eyePos, look);
        int focusedIndex = focused == null ? -1 : markers.indexOf(focused);

        PoseStack pose = new PoseStack();
        pose.mulPoseMatrix(event.getPoseStack().last().pose());

        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();

        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder builder = tesselator.getBuilder();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            boolean begun = false;
            try {
                for (ClientboundKamuiTravelMarkersPacket.Entry marker : markers) {
                    if (marker == null || !marker.visible()) {
                        continue;
                    }
                    Vec3 markerPos = new Vec3(marker.x(), marker.y() + 0.5d, marker.z());
                    Vec3 to = markerPos.subtract(eyePos);
                    double realDist = to.length();
                    if (realDist < 1.0d) {
                        continue;
                    }
                    if (!begun) {
                        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                        begun = true;
                    }
                    Vec3 dir = to.scale(1.0d / realDist);
                    Vec3 renderPos = eyePos.add(dir.scale(RENDER_DISTANCE));
                    boolean isFocused = marker == focused;
                    int rgb = ClientKamuiTravelMarkers.markerColor(marker.id());
                    float r = ((rgb >> 16) & 0xFF) / 255f;
                    float g = ((rgb >> 8) & 0xFF) / 255f;
                    float b = (rgb & 0xFF) / 255f;

                    pose.pushPose();
                    pose.translate((float) (renderPos.x - cam.x), (float) (renderPos.y - cam.y),
                            (float) (renderPos.z - cam.z));
                    pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                    Matrix4f matrix = pose.last().pose();

                    float grow = isFocused ? 1.3f : 1.0f;
                    float core = CORE_SIZE * grow;
                    float halo = core * 1.55f;
                    if (isFocused) {
                        float frame = core * 2.1f;
                        diamond(builder, matrix, frame, r, g, b, 0.55f);
                    }
                    diamond(builder, matrix, halo, r, g, b, isFocused ? 0.75f : 0.5f);
                    diamond(builder, matrix, core,
                            r * 0.7f + 0.3f, g * 0.7f + 0.3f, b * 0.7f + 0.3f,
                            isFocused ? 0.95f : 0.65f);
                    pose.popPose();
                }
                if (begun) {
                    BufferUploader.drawWithShader(builder.end());
                }
            } finally {
                if (builder.building()) {
                    builder.endOrDiscardIfEmpty();
                }
            }

            // Name + distance appear only while the crosshair is on a marker, as with the Senrigan.
            if (focused != null) {
                Vec3 markerPos = new Vec3(focused.x(), focused.y() + 0.5d, focused.z());
                Vec3 to = markerPos.subtract(eyePos);
                double realDist = to.length();
                if (realDist >= 1.0d) {
                    Vec3 dir = to.scale(1.0d / realDist);
                    Vec3 renderPos = eyePos.add(dir.scale(RENDER_DISTANCE));
                    int rgb = ClientKamuiTravelMarkers.markerColor(focused.id());
                    int nameColor = 0xFFFFFFFF;
                    int distColor = 0xFF000000 | rgb;

                    pose.pushPose();
                    pose.translate((float) (renderPos.x - cam.x), (float) (renderPos.y - cam.y),
                            (float) (renderPos.z - cam.z));
                    pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                    pose.scale(-TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE);
                    Matrix4f matrix = pose.last().pose();

                    String name = focused.name() == null || focused.name().isEmpty()
                            ? Component.translatable("naruto.gui.kamui.markers.marker", focusedIndex + 1).getString()
                            : focused.name();
                    String dist = Component.translatable("naruto.gui.kamui.friends.distance",
                            Math.round(realDist)).getString();
                    Font font = mc.font;
                    float nameWidth = font.width(name);
                    float distWidth = font.width(dist);
                    float halfWidth = Math.max(nameWidth, distWidth) / 2f;
                    float nameY = -31f;
                    float distY = -20f;
                    float boxLeft = -halfWidth - 4f;
                    float boxRight = halfWidth + 4f;
                    float boxTop = nameY - 4f;
                    float boxBottom = distY + font.lineHeight + 4f;

                    BufferBuilder box = tesselator.getBuilder();
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                    box.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                    float a = (TEXT_BACKDROP >> 24 & 0xFF) / 255f;
                    box.vertex(matrix, boxLeft, boxTop, 0f).color(0f, 0f, 0f, a).endVertex();
                    box.vertex(matrix, boxLeft, boxBottom, 0f).color(0f, 0f, 0f, a).endVertex();
                    box.vertex(matrix, boxRight, boxBottom, 0f).color(0f, 0f, 0f, a).endVertex();
                    box.vertex(matrix, boxRight, boxTop, 0f).color(0f, 0f, 0f, a).endVertex();
                    BufferUploader.drawWithShader(box.end());

                    MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
                    font.drawInBatch(name, -nameWidth / 2f, nameY, nameColor, false,
                            matrix, buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);
                    font.drawInBatch(dist, -distWidth / 2f, distY, distColor, false,
                            matrix, buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);
                    buffer.endBatch();
                    pose.popPose();
                }
            }

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** The visible marker the crosshair is on, if any. Highest dot product wins. */
    private static ClientboundKamuiTravelMarkersPacket.Entry findFocused(
            List<ClientboundKamuiTravelMarkersPacket.Entry> markers, Vec3 eyePos, Vec3 look) {
        ClientboundKamuiTravelMarkersPacket.Entry best = null;
        double bestDot = DOT_FOCUS;
        double bestDist = Double.MAX_VALUE;
        for (ClientboundKamuiTravelMarkersPacket.Entry marker : markers) {
            if (marker == null || !marker.visible()) {
                continue;
            }
            Vec3 to = new Vec3(marker.x(), marker.y() + 0.5d, marker.z()).subtract(eyePos);
            double dist = to.length();
            if (dist < 1.0d) {
                continue;
            }
            double dot = look.dot(to.scale(1.0d / dist));
            if (dot > bestDot + 1.0e-6d || (Math.abs(dot - bestDot) <= 1.0e-6d && dist < bestDist)) {
                best = marker;
                bestDot = dot;
                bestDist = dist;
            }
        }
        return best;
    }

    /** One flat diamond facing the camera. */
    private static void diamond(BufferBuilder builder, Matrix4f matrix, float radius,
                                float r, float g, float b, float a) {
        builder.vertex(matrix, 0f, radius, 0f).color(r, g, b, a).endVertex();
        builder.vertex(matrix, radius, 0f, 0f).color(r, g, b, a).endVertex();
        builder.vertex(matrix, 0f, -radius, 0f).color(r, g, b, a).endVertex();
        builder.vertex(matrix, -radius, 0f, 0f).color(r, g, b, a).endVertex();
    }
}
