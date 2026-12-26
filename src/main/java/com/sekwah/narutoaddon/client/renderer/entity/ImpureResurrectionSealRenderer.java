package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sekwah.narutoaddon.entity.ImpureResurrectionSealEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws the impure resurrection seal flat on the ground. Over the entity's one-second life the
 * seal spreads from its centre and fades in, then disappears on the tick the summon rises.
 */
public class ImpureResurrectionSealRenderer extends EntityRenderer<ImpureResurrectionSealEntity> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation("narutoaddon", "textures/entity/impure_resurrection_seal.png");

    /** Half the width of the full seal, in blocks. */
    private static final float HALF_SIZE = 1.10f;

    /** Sits just above the ground block surface to avoid z-fighting. */
    private static final float GROUND_OFFSET = 0.02f;

    public ImpureResurrectionSealRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(ImpureResurrectionSealEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        float progress = Mth.clamp((entity.tickCount + partialTicks) / ImpureResurrectionSealEntity.TICKS,
                0.0f, 1.0f);
        // The seal unfolds from the centre outwards while its ink fades in over the first half.
        float eased = 1.0f - (1.0f - progress) * (1.0f - progress);
        float scale = HALF_SIZE * (0.15f + 0.85f * eased);
        float alpha = Mth.clamp(progress * 2.0f, 0.0f, 1.0f);
        if (alpha <= 0.0f) {
            return;
        }

        poseStack.pushPose();
        poseStack.translate(0.0d, GROUND_OFFSET, 0.0d);
        poseStack.scale(scale, 1.0f, scale);
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityTranslucent(TEXTURE));
        PoseStack.Pose pose = poseStack.last();
        // Counter-clockwise seen from above so the quad faces the sky.
        vertex(pose, consumer, -1.0f, 1.0f, 0.0f, 0.0f, alpha);
        vertex(pose, consumer, 1.0f, 1.0f, 1.0f, 0.0f, alpha);
        vertex(pose, consumer, 1.0f, -1.0f, 1.0f, 1.0f, alpha);
        vertex(pose, consumer, -1.0f, -1.0f, 0.0f, 1.0f, alpha);
        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float z,
                               float u, float v, float alpha) {
        consumer.vertex(pose.pose(), x, 0.0f, z)
                .color(1.0f, 1.0f, 1.0f, alpha)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(0xF000F0)
                .normal(0.0f, 1.0f, 0.0f)
                .endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(ImpureResurrectionSealEntity entity) {
        return TEXTURE;
    }
}
