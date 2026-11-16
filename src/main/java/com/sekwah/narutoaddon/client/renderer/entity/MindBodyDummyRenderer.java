package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.authlib.GameProfile;
import com.sekwah.narutoaddon.entity.MindBodyDummyEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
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

    public MindBodyDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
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
        return DefaultPlayerSkin.getDefaultSkin(owner);
    }
}
