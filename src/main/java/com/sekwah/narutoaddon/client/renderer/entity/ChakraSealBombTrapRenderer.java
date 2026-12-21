package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sekwah.narutoaddon.entity.ChakraSealBombTrapEntity;
import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Draws the armed seal lying on the ground with a slow turn, tinting the higher tiers. */
public class ChakraSealBombTrapRenderer extends EntityRenderer<ChakraSealBombTrapEntity> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation("narutoaddon", "textures/items/chakra_seal.png");

    public ChakraSealBombTrapRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(ChakraSealBombTrapEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ItemStack stack;
        if (entity.tier() == 2) {
            stack = new ItemStack(NarutoItems.COMPRESSED_CHAKRA_SEAL_2.get());
        } else if (entity.tier() == 1) {
            stack = new ItemStack(NarutoItems.COMPRESSED_CHAKRA_SEAL_1.get());
        } else {
            stack = new ItemStack(NarutoItems.CHAKRA_SEAL.get());
        }
        poseStack.pushPose();
        poseStack.translate(0.0d, 0.06d, 0.0d);
        poseStack.mulPose(Axis.YP.rotationDegrees((entity.tickCount + partialTicks) * 2.0f));
        if (entity.isTriggered()) {
            float pulse = 0.25f + 0.25f * (float) Math.sin((entity.tickCount + partialTicks) * 1.7d);
            poseStack.scale(1.0f + pulse, 1.0f, 1.0f + pulse);
        }
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.GROUND,
                packedLight, OverlayTexture.NO_OVERLAY, poseStack, buffer, entity.level(), entity.getId());
        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(ChakraSealBombTrapEntity entity) {
        return TEXTURE;
    }
}
