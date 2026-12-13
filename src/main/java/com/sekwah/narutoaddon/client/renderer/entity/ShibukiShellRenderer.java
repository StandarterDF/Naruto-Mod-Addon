package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.entity.projectile.ShibukiBulletEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * The blast shell draws no model: it used to wear a fire charge, which read as a fireball, and the
 * art is a sealed charge rather than a thrown flame. The smoke trail and the half-second bursts are
 * its picture; this renderer exists only because the dispatcher insists on one.
 */
public class ShibukiShellRenderer extends EntityRenderer<ShibukiBulletEntity> {

    public ShibukiShellRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(ShibukiBulletEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        // Nothing: see the class comment.
    }

    @Override
    public ResourceLocation getTextureLocation(ShibukiBulletEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
