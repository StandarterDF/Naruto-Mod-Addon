package com.sekwah.narutoaddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.s2c.SyncSenriganStructuresPacket;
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

@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganStructureOverlay {

    /**
     * Every marker is drawn at this distance from the eye, in the direction of its structure. The
     * world-space size then stays the same on screen whether the structure is twenty blocks away or
     * four hundred, and the text is readable at the same size everywhere.
     */
    private static final double RENDER_DISTANCE = 15.0d;

    /** Text scale at that distance: about three times the old label, so it reads at a glance. */
    private static final float TEXT_SCALE = 0.05f;

    /** Dot product at which the crosshair is considered to be on the marker. */
    private static final float DOT_FOCUS = 0.965f;

    /** Half-extent of the resting diamond, in blocks at {@link #RENDER_DISTANCE}. */
    private static final float CORE_SIZE = 0.11f;

    private static final int FULL_BRIGHT = 0xF000F0;

    /** Behind the hover text: black at 160/255, as a plate rather than a shadow. */
    private static final int TEXT_BACKDROP = 0xA0000000;

    private SenriganStructureOverlay() {
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        INinjaData ninjaData = mc.player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !SenriganAbility.isActive(ninjaData)) {
            ClientSenriganStructures.clear();
            return;
        }
        if (!com.sekwah.narutoaddon.client.senrigan.SenriganVisionSettings.get().showsStructures()) {
            return;
        }
        List<SyncSenriganStructuresPacket.StructureInfo> markers = ClientSenriganStructures.structures();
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
        // Only one marker may be "under the crosshair" at a time: two overlapping labels are noise,
        // and the eye can only read one structure at once. The most centred marker wins, the nearer
        // one breaks a tie.
        SyncSenriganStructuresPacket.StructureInfo focusedMarker = findFocused(markers, eyePos, look);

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

            // The Tesselator builder is shared, so a batch must never be left open. It is therefore
            // opened lazily on the first marker that is actually drawn: an eager begin paired with a
            // conditional end left it building whenever every marker was skipped, and the next frame
            // died with "IllegalStateException: Already building!".
            boolean begun = false;
            try {
                for (SyncSenriganStructuresPacket.StructureInfo info : markers) {
                    Vec3 structurePos = Vec3.atCenterOf(info.pos());
                    Vec3 to = structurePos.subtract(eyePos);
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
                    boolean focused = info == focusedMarker;

                    pose.pushPose();
                    pose.translate((float) (renderPos.x - cam.x), (float) (renderPos.y - cam.y),
                            (float) (renderPos.z - cam.z));
                    pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                    Matrix4f matrix = pose.last().pose();

                    float grow = focused ? 1.3f : 1.0f;
                    float core = CORE_SIZE * grow;
                    float halo = core * 1.55f;

                    // The capture frame only appears once the crosshair is on the marker: a thin outer
                    // diamond that reads as a target lock, not as a second marker.
                    if (focused) {
                        float frame = core * 2.1f;
                        diamond(builder, matrix, frame, 1f, 0.85f, 0.3f, 0.55f);
                    }
                    // Gold halo, then the pale core. The resting marker is dim on purpose: it is a
                    // landmark, not a target, and must not fight the creature markers.
                    diamond(builder, matrix, halo, 1f, 0.85f, 0.3f, focused ? 0.75f : 0.5f);
                    diamond(builder, matrix, core, 0.75f, 0.9f, 1f, focused ? 0.9f : 0.5f);

                    // Thin vertical beam, so a distant marker still has a direction to it.
                    float h = 0.75f;
                    float w = 0.022f;
                    float beamTopAlpha = focused ? 0.5f : 0.25f;
                    builder.vertex(matrix, -w, h, 0f).color(0.75f, 0.9f, 1f, 0f).endVertex();
                    builder.vertex(matrix, w, h, 0f).color(0.75f, 0.9f, 1f, 0f).endVertex();
                    builder.vertex(matrix, w, 0f, 0f).color(0.75f, 0.9f, 1f, beamTopAlpha).endVertex();
                    builder.vertex(matrix, -w, 0f, 0f).color(0.75f, 0.9f, 1f, beamTopAlpha).endVertex();

                    builder.vertex(matrix, -w, 0f, 0f).color(0.75f, 0.9f, 1f, beamTopAlpha).endVertex();
                    builder.vertex(matrix, w, 0f, 0f).color(0.75f, 0.9f, 1f, beamTopAlpha).endVertex();
                    builder.vertex(matrix, w, -h, 0f).color(0.75f, 0.9f, 1f, 0f).endVertex();
                    builder.vertex(matrix, -w, -h, 0f).color(0.75f, 0.9f, 1f, 0f).endVertex();

                    pose.popPose();
                }
                if (begun) {
                    BufferUploader.drawWithShader(builder.end());
                }
            } finally {
                // An exception between begin() and end() would otherwise leave the shared Tesselator
                // mid-batch and crash the next frame, so the batch is closed on every path. On the
                // normal path it is already closed and this is a no-op; on the failure path the
                // partial batch is dropped instead of drawn.
                if (builder.building()) {
                    builder.endOrDiscardIfEmpty();
                }
            }

            // Text is only drawn when the crosshair is actually on a marker. Without focus the
            // marker stays a wordless diamond, exactly like the creature markers.
            MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
            Font font = mc.font;
            boolean anyText = false;
            for (SyncSenriganStructuresPacket.StructureInfo info : markers) {
                Vec3 structurePos = Vec3.atCenterOf(info.pos());
                Vec3 to = structurePos.subtract(eyePos);
                double realDist = to.length();
                if (realDist < 1.0d) {
                    continue;
                }
                if (info != focusedMarker) {
                    continue;
                }
                Vec3 dir = to.scale(1.0d / realDist);
                Vec3 renderPos = eyePos.add(dir.scale(RENDER_DISTANCE));

                pose.pushPose();
                pose.translate((float) (renderPos.x - cam.x), (float) (renderPos.y - cam.y),
                        (float) (renderPos.z - cam.z));
                pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                pose.scale(-TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE);
                Matrix4f matrix = pose.last().pose();

                String name = ClientStructureNames.of(info.structureId()).getString();
                String dist = Component.translatable("jutsu.senrigan.pulse.distance",
                        Math.round(realDist)).getString();
                float nameWidth = font.width(name);
                float distWidth = font.width(dist);
                float halfWidth = Math.max(nameWidth, distWidth) / 2f;

                // Both lines sit above the diamond, clear of the crosshair and the bright core.
                float nameY = -31f;
                float distY = -20f;
                float boxLeft = -halfWidth - 4f;
                float boxRight = halfWidth + 4f;
                float boxTop = nameY - 4f;
                float boxBottom = distY + font.lineHeight + 4f;

                builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                float a = (TEXT_BACKDROP >> 24 & 0xFF) / 255f;
                builder.vertex(matrix, boxLeft, boxTop, 0f).color(0f, 0f, 0f, a).endVertex();
                builder.vertex(matrix, boxLeft, boxBottom, 0f).color(0f, 0f, 0f, a).endVertex();
                builder.vertex(matrix, boxRight, boxBottom, 0f).color(0f, 0f, 0f, a).endVertex();
                builder.vertex(matrix, boxRight, boxTop, 0f).color(0f, 0f, 0f, a).endVertex();
                BufferUploader.drawWithShader(builder.end());

                font.drawInBatch(name, -nameWidth / 2f, nameY, 0xFFFFFFFF, false,
                        matrix, buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);
                font.drawInBatch(dist, -distWidth / 2f, distY, 0xFFFFD700, false,
                        matrix, buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);

                pose.popPose();
                anyText = true;
            }
            if (anyText) {
                buffer.endBatch();
            }

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
        } finally {
            RenderSystem.lineWidth(1.0f);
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

    /**
     * The one marker the crosshair is on, if any. Highest dot product wins; an exact tie goes to the
     * nearer structure. Returns null when nothing is within {@link #DOT_FOCUS}.
     */
    private static SyncSenriganStructuresPacket.StructureInfo findFocused(
            List<SyncSenriganStructuresPacket.StructureInfo> markers, Vec3 eyePos, Vec3 look) {
        SyncSenriganStructuresPacket.StructureInfo best = null;
        double bestDot = DOT_FOCUS;
        double bestDist = Double.MAX_VALUE;
        for (SyncSenriganStructuresPacket.StructureInfo info : markers) {
            Vec3 to = Vec3.atCenterOf(info.pos()).subtract(eyePos);
            double dist = to.length();
            if (dist < 1.0d) {
                continue;
            }
            double dot = look.dot(to.scale(1.0d / dist));
            if (dot > bestDot + 1.0e-6d
                    || (Math.abs(dot - bestDot) <= 1.0e-6d && dist < bestDist)) {
                best = info;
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
