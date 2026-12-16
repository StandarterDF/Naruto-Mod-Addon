package com.sekwah.narutoaddon.client.renderer.entity;

import com.sekwah.narutoaddon.client.model.entity.SubstitutionLogModel;
import com.sekwah.narutoaddon.entity.DeathmarkLogEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the Senrigan deathmark log with the log model; the darker particles in the entity and its
 * separate registry type tell it apart from the chakra marker log.
 */
public class DeathmarkLogRenderer extends MobRenderer<DeathmarkLogEntity, SubstitutionLogModel<DeathmarkLogEntity>> {

    public DeathmarkLogRenderer(EntityRendererProvider.Context context) {
        super(context, new SubstitutionLogModel<>(context.bakeLayer(SubstitutionLogModel.LAYER_LOCATION)), 0.3f);
        this.shadowRadius = 0.3f;
    }

    @Override
    public ResourceLocation getTextureLocation(DeathmarkLogEntity entity) {
        return SubstitutionLogRenderer.SUBSTITUTION_LOG;
    }
}
