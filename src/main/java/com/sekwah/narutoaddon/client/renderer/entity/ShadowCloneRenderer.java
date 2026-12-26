package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.properties.Property;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sekwah.narutoaddon.client.model.entity.MeditatingCloneModel;
import com.sekwah.narutoaddon.entity.ImpurePlayerEntity;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Locale;
import java.util.UUID;

/**
 * Renders a shadow clone with its caster's skin, armour and held item.
 *
 * <p>Uses the vanilla player model layers directly, so no custom model or textures are needed.</p>
 */
public class ShadowCloneRenderer extends LivingEntityRenderer<ShadowCloneEntity, PlayerModel<ShadowCloneEntity>> {

    private final PlayerModel<ShadowCloneEntity> wideModel;
    private final PlayerModel<ShadowCloneEntity> slimModel;

    /**
     * How far a meditating clone is lowered so its folded legs rest on the ground instead of
     * hovering at hip height.
     */
    private static final float MEDITATING_SINK = 0.55f;

    /**
     * How far a clone is a candidate for its countdown tag, in blocks.
     */
    private static final double NAME_RANGE = 32.0d;

    /**
     * Inside this distance the tag does not have to be exactly under the crosshair: a copy standing
     * right beside the viewer is being looked at in every sense that matters, and requiring the cone
     * there only made the tag flicker.
     */
    private static final double CLOSE_RANGE = 4.0d;

    /**
     * Half-angle of the cone that counts as "looking at it": {@code cos} of about 10 degrees. The
     * bounding box of a player is wide enough that a straight-on stare reads comfortably inside it.
     */
    private static final double LOOK_COS = 0.985d;

    public ShadowCloneRenderer(EntityRendererProvider.Context context) {
        super(context, new MeditatingCloneModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        this.wideModel = this.model;
        this.slimModel = new MeditatingCloneModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);

        HumanoidModel<ShadowCloneEntity> innerArmor =
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
        HumanoidModel<ShadowCloneEntity> outerArmor =
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        this.addLayer(new CloneArmorLayer(this, innerArmor, outerArmor, context));
        this.addLayer(new CloneItemInHandLayer(this, context.getItemInHandRenderer()));
        // The caster's stance, worn by the copy as well. Same shell as a real player gets, read from
        // the code the server synced onto the clone (see CloneModeAuraLayer for why it is synced).
        this.addLayer(new CloneModeAuraLayer(this));
    }

    @Override
    public void render(ShadowCloneEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        // The caster's skin decides which of the two vanilla player meshes fits.
        this.model = this.isSlim(entity) ? this.slimModel : this.wideModel;
        // Vanilla player poses (raising a shield, drawing a bow) are picked from the item the entity
        // is using, exactly like PlayerRenderer#setModelProperties does for real players.
        this.model.rightArmPose = getArmPose(entity, InteractionHand.MAIN_HAND);
        this.model.leftArmPose = getArmPose(entity, InteractionHand.OFF_HAND);
        this.drawFishingLine(entity, partialTicks, poseStack, bufferSource);
        super.render(entity, entityYaw, partialTicks, poseStack, bufferSource, packedLight);
    }

    /**
     * The black line a player's rod draws, not a trail of water particles: from the rod tip to the
     * bobber block the server synced. Drawn in the entity's local space before the model, so it
     * follows the world position without fighting the body rotation.
     */
    private void drawFishingLine(ShadowCloneEntity entity, float partialTicks, PoseStack poseStack,
                                 MultiBufferSource bufferSource) {
        BlockPos water = entity.getFishingPos();
        boolean fishing = entity.isFishingCast()
                || (entity.isWorker() && entity.getMainHandItem().getItem()
                        instanceof net.minecraft.world.item.FishingRodItem);
        if (!fishing || water.equals(BlockPos.ZERO)) {
            return;
        }
        Vec3 start = new Vec3(0.0d, entity.getEyeHeight() - 0.20d, 0.0d)
                .add(entity.getViewVector(partialTicks).scale(0.45d));
        Vec3 renderPos = new Vec3(
                Mth.lerp(partialTicks, entity.xOld, entity.getX()),
                Mth.lerp(partialTicks, entity.yOld, entity.getY()),
                Mth.lerp(partialTicks, entity.zOld, entity.getZ()));
        Vec3 end = Vec3.atCenterOf(water).add(0.0d, 0.35d, 0.0d).subtract(renderPos);
        Vec3 normal = end.subtract(start).normalize();
        VertexConsumer line = bufferSource.getBuffer(RenderType.lines());
        Matrix4f matrix = poseStack.last().pose();
        line.vertex(matrix, (float) start.x, (float) start.y, (float) start.z)
                .color(0.0f, 0.0f, 0.0f, 1.0f)
                .normal((float) normal.x, (float) normal.y, (float) normal.z)
                .endVertex();
        line.vertex(matrix, (float) end.x, (float) end.y, (float) end.z)
                .color(0.0f, 0.0f, 0.0f, 1.0f)
                .normal((float) normal.x, (float) normal.y, (float) normal.z)
                .endVertex();
    }

    private static HumanoidModel.ArmPose getArmPose(ShadowCloneEntity entity, InteractionHand hand) {
        ItemStack stack = entity.getItemInHand(hand);
        if (stack.isEmpty()) {
            return HumanoidModel.ArmPose.EMPTY;
        }
        if (entity.getUsedItemHand() == hand && entity.getUseItemRemainingTicks() > 0) {
            UseAnim animation = stack.getUseAnimation();
            if (animation == UseAnim.BLOCK) {
                return HumanoidModel.ArmPose.BLOCK;
            }
            if (animation == UseAnim.BOW) {
                return HumanoidModel.ArmPose.BOW_AND_ARROW;
            }
            if (animation == UseAnim.SPEAR) {
                return HumanoidModel.ArmPose.THROW_SPEAR;
            }
            if (animation == UseAnim.CROSSBOW) {
                return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
            }
        }
        if (stack.is(Items.CROSSBOW) && CrossbowItem.isCharged(stack)) {
            return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }
        return HumanoidModel.ArmPose.ITEM;
    }

    /**
     * Sits a meditating clone down, otherwise the folded legs would float at standing hip height.
     */
    @Override
    protected void setupRotations(ShadowCloneEntity entity, PoseStack poseStack, float ageInTicks,
                                  float rotationYaw, float partialTicks) {
        super.setupRotations(entity, poseStack, ageInTicks, rotationYaw, partialTicks);
        if (entity.isMeditating()) {
            poseStack.translate(0.0f, -MEDITATING_SINK, 0.0f);
        }
    }

    @Override
    protected void scale(ShadowCloneEntity entity, PoseStack poseStack, float partialTick) {
        float scale = entity.getCloneSizeScale();
        if (entity.isChibi()) {
            scale *= ShadowCloneEntity.CHIBI_SCALE;
        }
        if (scale != 1.0f) {
            poseStack.scale(scale, scale, scale);
        }
    }

    /**
     * Client tick the tag winner was last computed for; the scan runs once per tick, not per frame.
     */
    private static long tagScanTime = Long.MIN_VALUE;

    /**
     * Level the last scan belonged to, so a dimension change with a repeated game time rescans.
     */
    private static Object tagScanLevel;

    /**
     * Entity id of the single clone allowed to show its countdown tag right now, or -1.
     */
    private static int tagWinnerId = -1;

    /**
     * Clones are meant to be indistinguishable from their caster, so a name tag floating over them
     * would defeat the point of the technique - unless the caster is actually looking at the copy.
     * Then the tag is shown with the time it has left, which is the one thing a clone's owner needs
     * to know: how long a meditation pair has, or how soon a summoned body will pop.
     *
     * <p>Only one copy - the nearest one under the crosshair or beside the viewer - gets the tag.
     * Deciding that per entity meant a ray cast and a text batch for every copy in a crowd; picking
     * one winner once per client tick keeps the readout while capping the cost of a large squad.</p>
     */
    @Override
    protected boolean shouldShowName(ShadowCloneEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return false;
        }
        long gameTime = mc.level.getGameTime();
        if (tagScanTime != gameTime || tagScanLevel != mc.level) {
            tagScanTime = gameTime;
            tagScanLevel = mc.level;
            tagWinnerId = findLookedAtClone(mc, player);
        }
        return tagWinnerId == entity.getId();
    }

    /**
     * Rewrites the tag on its way to the screen: the caster's name is kept and the countdown is added
     * beside it, read from the synced lifetime (see {@code ShadowCloneEntity#getLifetimeLeftTicks}).
     */
    @Override
    protected void renderNameTag(ShadowCloneEntity entity, Component component, PoseStack poseStack,
                                 MultiBufferSource bufferSource, int packedLight) {
        super.renderNameTag(entity, countdownName(entity, component), poseStack, bufferSource, packedLight);
    }

    /** @return the usual name with the time left, as {@code m:ss}. */
    private static Component countdownName(ShadowCloneEntity entity, Component name) {
        if (entity instanceof ImpurePlayerEntity) {
            return name;
        }
        int seconds = Math.max(0, (entity.getLifetimeLeftTicks() + 19) / 20);
        String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        return Component.translatable("entity.narutoaddon.clone.countdown", name, time);
    }

    /**
     * The copy the viewer is looking at right now, or -1.
     *
     * <p>Not {@code crosshairPickEntity}: that only reaches melee range, while a meditating pair is
     * usually watched from a few blocks away. A cone around the view vector and a line of sight test
     * do the same job at a useful distance, and keep the tags off every clone on the field. When
     * several copies pass the test, the nearest one wins.</p>
     */
    private static int findLookedAtClone(Minecraft mc, LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 view = player.getViewVector(1.0f);
        double maxSqr = NAME_RANGE * NAME_RANGE;
        ShadowCloneEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity candidate : mc.level.entitiesForRendering()) {
            if (!(candidate instanceof ShadowCloneEntity clone) || !clone.isAlive() || clone.isRemoved()) {
                continue;
            }
            double distanceSqr = clone.distanceToSqr(eye);
            if (distanceSqr > maxSqr || distanceSqr >= bestDistance) {
                continue;
            }
            boolean inView;
            if (distanceSqr <= CLOSE_RANGE * CLOSE_RANGE) {
                inView = true;
            } else {
                Vec3 toEntity = clone.getBoundingBox().getCenter().subtract(eye);
                if (toEntity.lengthSqr() < 1.0e-4d) {
                    inView = true;
                } else {
                    inView = view.dot(toEntity.normalize()) >= LOOK_COS;
                }
            }
            if (!inView) {
                continue;
            }
            // The tag is read by every player who can see the copy, not only by its caster: the data
            // it reads is synced on the entity, and this check is per viewer.
            if (player.hasLineOfSight(clone)) {
                bestDistance = distanceSqr;
                best = clone;
            }
        }
        return best == null ? -1 : best.getId();
    }

    /**
     * Armour layer that respects the clone distance budget. A copy in a large squad loses its armour
     * layer once it is far enough away that the pieces are only a couple of pixels tall.
     */
    private static final class CloneArmorLayer
            extends HumanoidArmorLayer<ShadowCloneEntity, PlayerModel<ShadowCloneEntity>, HumanoidModel<ShadowCloneEntity>> {

        private CloneArmorLayer(ShadowCloneRenderer renderer, HumanoidModel<ShadowCloneEntity> innerModel,
                                HumanoidModel<ShadowCloneEntity> outerModel, EntityRendererProvider.Context context) {
            super(renderer, innerModel, outerModel, context.getModelManager());
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                           ShadowCloneEntity clone, float limbSwing, float limbSwingAmount, float partialTick,
                           float ageInTicks, float netHeadYaw, float headPitch) {
            if (!CloneRenderLod.showArmor(clone)) {
                return;
            }
            super.render(poseStack, buffer, packedLight, clone, limbSwing, limbSwingAmount, partialTick,
                    ageInTicks, netHeadYaw, headPitch);
        }
    }

    /**
     * Item-in-hand layer with the same distance budget: item models are the heaviest layer per clone,
     * and a held blade is indistinguishable from a tiny smudge in a far-away squad.
     */
    private static final class CloneItemInHandLayer
            extends ItemInHandLayer<ShadowCloneEntity, PlayerModel<ShadowCloneEntity>> {

        private CloneItemInHandLayer(RenderLayerParent<ShadowCloneEntity, PlayerModel<ShadowCloneEntity>> renderer,
                                     ItemInHandRenderer itemInHandRenderer) {
            super(renderer, itemInHandRenderer);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                           ShadowCloneEntity clone, float limbSwing, float limbSwingAmount, float partialTick,
                           float ageInTicks, float netHeadYaw, float headPitch) {
            if (!CloneRenderLod.showItems(clone)) {
                return;
            }
            super.render(poseStack, buffer, packedLight, clone, limbSwing, limbSwingAmount, partialTick,
                    ageInTicks, netHeadYaw, headPitch);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(ShadowCloneEntity entity) {
        if (entity instanceof ImpurePlayerEntity revived) {
            return this.getRevivedTexture(revived);
        }
        AbstractClientPlayer owner = this.getClientOwner(entity);
        return owner != null
                ? owner.getSkinTextureLocation()
                : DefaultPlayerSkin.getDefaultSkin(entity.getUUID());
    }

    private boolean isSlim(ShadowCloneEntity entity) {
        return "slim".equals(this.getSkinModelName(entity));
    }

    /**
     * The model the caster's skin needs, falling back to the default skin the clone would get
     * when its caster is not around (offline or in another dimension).
     */
    private String getSkinModelName(ShadowCloneEntity entity) {
        if (entity instanceof ImpurePlayerEntity revived) {
            return this.getRevivedSkinModelName(revived);
        }
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        UUID owner = entity.getOwnerUUID().orElse(null);
        if (connection != null && owner != null) {
            PlayerInfo playerInfo = connection.getPlayerInfo(owner);
            if (playerInfo != null) {
                return playerInfo.getModelName();
            }
        }
        return DefaultPlayerSkin.getSkinModelName(entity.getUUID());
    }

    private UUID revivedIdentity(ImpurePlayerEntity revived) {
        return revived.getCapturedUUID().orElse(revived.getUUID());
    }

    private GameProfile revivedProfile(ImpurePlayerEntity revived) {
        GameProfile profile = new GameProfile(this.revivedIdentity(revived), revived.getCapturedName());
        String textures = revived.getSkinTextures();
        if (textures != null && !textures.isEmpty()) {
            profile.getProperties().put("textures", new Property("textures", textures));
        }
        return profile;
    }

    private ResourceLocation getRevivedTexture(ImpurePlayerEntity revived) {
        UUID id = this.revivedIdentity(revived);
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            PlayerInfo info = connection.getPlayerInfo(id);
            if (info != null && info.isSkinLoaded()) {
                return info.getSkinLocation();
            }
        }
        String textures = revived.getSkinTextures();
        if (textures != null && !textures.isEmpty()) {
            return Minecraft.getInstance().getSkinManager()
                    .getInsecureSkinLocation(this.revivedProfile(revived));
        }
        return DefaultPlayerSkin.getDefaultSkin(id);
    }

    private String getRevivedSkinModelName(ImpurePlayerEntity revived) {
        UUID id = this.revivedIdentity(revived);
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            PlayerInfo info = connection.getPlayerInfo(id);
            if (info != null) {
                return info.getModelName();
            }
        }
        String textures = revived.getSkinTextures();
        if (textures != null && !textures.isEmpty()) {
            MinecraftProfileTexture texture = Minecraft.getInstance().getSkinManager()
                    .getInsecureSkinInformation(this.revivedProfile(revived))
                    .get(MinecraftProfileTexture.Type.SKIN);
            if (texture != null) {
                String model = texture.getMetadata("model");
                if (model != null) {
                    return model;
                }
            }
        }
        return DefaultPlayerSkin.getSkinModelName(id);
    }

    /**
     * Clones always spawn right next to their caster, so on the client the caster is normally
     * loaded and their own skin can be used directly instead of going through the skin manager.
     */
    private AbstractClientPlayer getClientOwner(ShadowCloneEntity entity) {
        ClientLevel level = Minecraft.getInstance().level;
        UUID owner = entity.getOwnerUUID().orElse(null);
        if (level == null || owner == null) {
            return null;
        }
        for (AbstractClientPlayer player : level.players()) {
            if (player.getUUID().equals(owner)) {
                return player;
            }
        }
        return null;
    }
}
