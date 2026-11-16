package com.sekwah.narutoaddon.client.renderer.entity;

import com.sekwah.narutoaddon.entity.jutsuprojectile.MindTransferProjectileEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * The thrown mind is drawn entirely by the particles it leaves: a thin violet trace and the odd
 * pale spark. There is no model to render, only the empty box the dispatcher needs.
 */
public class MindTransferProjectileRenderer extends EntityRenderer<MindTransferProjectileEntity> {

    public MindTransferProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(MindTransferProjectileEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
