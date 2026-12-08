package com.sekwah.narutoaddon.client.renderer;

import com.sekwah.narutoaddon.block.SkyBlockEntity;
import com.sekwah.narutoaddon.client.sky.SkyBlockSky;
import com.sekwah.narutoaddon.world.DharmaCells;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Draws the sky of the Dharma cube as one box, from a single anchor block.
 *
 * <p>The room used to hold a block entity for <b>every</b> shell block - about fourteen thousand of
 * them - because each face needed a picture. Every one of those was queued for drawing every frame
 * and asked the world for six neighbouring states, which is a frame drop by construction, and the
 * entities themselves were a large, permanent heap cost in a dimension the save keeps around. The
 * shell is one flat surface per side, so five quads cover the whole room: the anchor entity lives at
 * the middle of the ceiling, is drawn off-screen (not culled with its chunk), and paints the five
 * inner faces in one pass. Every other sky block entity - including the ones already saved in older
 * worlds - returns immediately.</p>
 */
public class SkyBlockRenderer implements BlockEntityRenderer<SkyBlockEntity> {

    public SkyBlockRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public boolean shouldRenderOffScreen(SkyBlockEntity blockEntity) {
        // The room is one object, not one object per block: it has to be drawn even when the chunk
        // holding the anchor is culled, or a wall would vanish as the camera turns.
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public boolean shouldRender(SkyBlockEntity blockEntity, Vec3 cameraPos) {
        // The anchor paints the whole room, so it is relevant whenever any part of the room is.
        return isAnchor(blockEntity.getBlockPos())
                && Vec3.atCenterOf(blockEntity.getBlockPos()).closerThan(cameraPos, 192.0d);
    }

    @Override
    public void render(SkyBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        Level level = blockEntity.getLevel();
        if (level == null) {
            return;
        }
        BlockPos anchor = blockEntity.getBlockPos();
        if (!isAnchor(anchor)) {
            return;
        }
        RenderType renderType = SkyBlockSky.renderType();
        if (renderType == null) {
            // The shader has not loaded yet: fall back to the vanilla end portal so the wall is
            // never an invisible hole.
            renderType = RenderType.endPortal();
        }
        int cellX = Math.floorDiv(anchor.getX(), DharmaCells.CELL_SIZE);
        int cellZ = Math.floorDiv(anchor.getZ(), DharmaCells.CELL_SIZE);
        int originX = cellX * DharmaCells.CELL_SIZE;
        int originZ = cellZ * DharmaCells.CELL_SIZE;

        // Local coordinates: the block entity pose has already moved the block's corner to the
        // origin, so everything is expressed relative to the anchor.
        float west = originX + 1 - anchor.getX();
        float east = originX + DharmaCells.ROOM - 1 - anchor.getX();
        float north = originZ + 1 - anchor.getZ();
        float south = originZ + DharmaCells.ROOM - 1 - anchor.getZ();
        float floor = DharmaCells.FLOOR_Y + 1 - anchor.getY();
        float ceiling = DharmaCells.CEIL_Y - anchor.getY();

        Matrix4f pose = poseStack.last().pose();
        VertexConsumer consumer = buffers.getBuffer(renderType);
        // Ceiling (looking up).
        quad(consumer, pose, west, ceiling, north, east, ceiling, north, east, ceiling, south, west, ceiling, south);
        // West and east walls.
        quad(consumer, pose, west, floor, north, west, floor, south, west, ceiling, south, west, ceiling, north);
        quad(consumer, pose, east, floor, south, east, floor, north, east, ceiling, north, east, ceiling, south);
        // North and south walls.
        quad(consumer, pose, west, floor, north, east, floor, north, east, ceiling, north, west, ceiling, north);
        quad(consumer, pose, east, floor, south, west, floor, south, west, ceiling, south, east, ceiling, south);
        SkyBlockSky.request();
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4) {
        consumer.vertex(pose, x1, y1, z1).endVertex();
        consumer.vertex(pose, x2, y2, z2).endVertex();
        consumer.vertex(pose, x3, y3, z3).endVertex();
        consumer.vertex(pose, x4, y4, z4).endVertex();
    }

    /** @return whether this block is the one anchor of a room, at the middle of its ceiling. */
    private static boolean isAnchor(BlockPos pos) {
        return DharmaCells.isSkyAnchor(pos);
    }
}
