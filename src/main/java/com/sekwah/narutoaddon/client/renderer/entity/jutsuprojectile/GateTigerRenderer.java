package com.sekwah.narutoaddon.client.renderer.entity.jutsuprojectile;

import com.sekwah.narutoaddon.entity.jutsuprojectile.GateTigerEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * The Daytime Tiger is drawn by its server-side air trail and burst particles, so the entity
 * renderer itself stays empty apart from the texture lookup the renderer contract requires.
 */
public class GateTigerRenderer extends EntityRenderer<GateTigerEntity> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation("narutoaddon", "textures/entity/gate_tiger.png");

    public GateTigerRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(GateTigerEntity entity) {
        return TEXTURE;
    }
}
