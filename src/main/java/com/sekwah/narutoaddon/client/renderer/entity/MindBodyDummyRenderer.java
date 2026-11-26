package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.entity.MindBodyDummyEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * The body left behind by a mind transfer, drawn as the caster: their own skin when the client knows
 * it, the default one otherwise. It stands where the mind left it, and a blow on it throws the mind
 * back home (see the manager), so it reads as the caster's body rather than as a mob.
 */
public class MindBodyDummyRenderer extends MobRenderer<MindBodyDummyEntity, PlayerModel<MindBodyDummyEntity>> {

    private final PlayerModel<MindBodyDummyEntity> wideModel;
    private final PlayerModel<MindBodyDummyEntity> slimModel;

    public MindBodyDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        this.wideModel = this.model;
        this.slimModel = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    @Override
    public void render(MindBodyDummyEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        this.model = isSlim(entity) ? this.slimModel : this.wideModel;
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(MindBodyDummyEntity entity) {
        UUID owner = entity.getOwnerUUID().orElse(null);
        if (owner != null && Minecraft.getInstance().getConnection() != null) {
            PlayerInfo info = Minecraft.getInstance().getConnection().getPlayerInfo(owner);
            if (info != null) {
                return info.getSkinLocation();
            }
        }
        return DefaultPlayerSkin.getDefaultSkin(skinId(entity));
    }

    private boolean isSlim(MindBodyDummyEntity entity) {
        UUID owner = entity.getOwnerUUID().orElse(null);
        if (owner != null && Minecraft.getInstance().getConnection() != null) {
            PlayerInfo info = Minecraft.getInstance().getConnection().getPlayerInfo(owner);
            if (info != null) {
                return "slim".equals(info.getModelName());
            }
        }
        return "slim".equals(DefaultPlayerSkin.getSkinModelName(skinId(entity)));
    }

    private static UUID skinId(MindBodyDummyEntity entity) {
        return entity.getOwnerUUID().orElse(entity.getUUID());
    }
}
