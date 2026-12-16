package com.sekwah.narutoaddon.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sekwah.narutoaddon.client.ClientOreSenseData;
import com.sekwah.narutoaddon.network.s2c.ClientboundOreSensePacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws the boxes of an ore sense pulse, through the rock.
 *
 * <p>It borrows the same view matrix the chakra sense captured at {@code AFTER_PARTICLES}, and draws
 * after the level for the same reason: that is late enough that the boxes sit over the terrain
 * instead of being hidden by it. Each mark is a wireframe cube on its block: the ore pulse is drawn
 * in one bright colour and the Byakugan vein in its own blue, so the two senses stay distinguishable;
 * telling one ore from another by colour is exactly what the caster has to do themselves. The whole
 * picture fades out over the last second of the pulse in
 * {@link ClientOreSenseData}, so the boxes dissolve rather than blink off.</p>
 *
 * <p>The boxes are drawn with the depth test off, not with the depth buffer cleared. A shader pack
 * owns that buffer and composes the frame from its own depth state, so a clear from a mod is not
 * reliable: with a pack the ore boxes disappeared. Leaving the buffer intact and skipping the test
 * shows the ore through stone in vanilla and in a shader pack alike.</p>
 */
public final class OreSenseRenderer {

    /**
     * One colour for every ore in a pulse. It is close to white rather than black or a material
     * shade because the boxes are drawn over the darkest rock, where a dim outline vanishes; the
     * caster is meant to see where the vein is, not what it is.
     */
    private static final float[] ORE = {1.0f, 0.96f, 0.88f};

    /** The Byakugan sonar vein keeps its own colour so the two senses stay distinguishable. */
    private static final float[] VEIN = {0.35f, 0.85f, 1.0f};

    private OreSenseRenderer() {
    }

    public static void renderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !SensingEspRenderer.hasView()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        float alpha = ClientOreSenseData.alpha();
        float veinAlpha = ClientOreSenseData.veinAlpha();
        List<ClientboundOreSensePacket.Marker> markers = ClientOreSenseData.markers();
        List<BlockPos> veins = ClientOreSenseData.veinPositions();
        if ((alpha <= 0f || markers.isEmpty()) && (veinAlpha <= 0f || veins.isEmpty())) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        Matrix4f view = SensingEspRenderer.viewMatrix();

        var modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        boolean startedHere = false;
        try {
            // The boxes are meant to be seen through walls, so the depth test is skipped. The depth
            // buffer itself is left intact: a shader pack still composes the frame from it.
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.lineWidth(2.0f);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            builder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            startedHere = true;
            for (ClientboundOreSensePacket.Marker marker : markers) {
                BlockPos pos = marker.pos();
                cube(builder, view,
                        pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z,
                        ORE[0], ORE[1], ORE[2], alpha);
            }
            if (veinAlpha > 0f) {
                for (BlockPos pos : veins) {
                    cube(builder, view,
                            pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z,
                            VEIN[0], VEIN[1], VEIN[2], veinAlpha);
                }
            }
            BufferUploader.drawWithShader(builder.end());
        } finally {
            if (startedHere && builder.building()) {
                builder.endOrDiscardIfEmpty();
            }
            RenderSystem.lineWidth(1.0f);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** The twelve edges of one block-sized box. */
    private static void cube(BufferBuilder builder, Matrix4f matrix,
                             double x, double y, double z, float r, float g, float b, float a) {
        double x1 = x + 1.0d;
        double y1 = y + 1.0d;
        double z1 = z + 1.0d;

        // Bottom and top rings.
        line(builder, matrix, x, y, z, x1, y, z, r, g, b, a);
        line(builder, matrix, x1, y, z, x1, y, z1, r, g, b, a);
        line(builder, matrix, x1, y, z1, x, y, z1, r, g, b, a);
        line(builder, matrix, x, y, z1, x, y, z, r, g, b, a);
        line(builder, matrix, x, y1, z, x1, y1, z, r, g, b, a);
        line(builder, matrix, x1, y1, z, x1, y1, z1, r, g, b, a);
        line(builder, matrix, x1, y1, z1, x, y1, z1, r, g, b, a);
        line(builder, matrix, x, y1, z1, x, y1, z, r, g, b, a);

        // The four uprights.
        line(builder, matrix, x, y, z, x, y1, z, r, g, b, a);
        line(builder, matrix, x1, y, z, x1, y1, z, r, g, b, a);
        line(builder, matrix, x1, y, z1, x1, y1, z1, r, g, b, a);
        line(builder, matrix, x, y, z1, x, y1, z1, r, g, b, a);
    }

    private static void line(BufferBuilder builder, Matrix4f matrix,
                             double x1, double y1, double z1, double x2, double y2, double z2,
                             float r, float g, float b, float a) {
        builder.vertex(matrix, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
        builder.vertex(matrix, (float) x2, (float) y2, (float) z2).color(r, g, b, a).endVertex();
    }
}
