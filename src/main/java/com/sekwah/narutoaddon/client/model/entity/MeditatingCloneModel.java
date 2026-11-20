package com.sekwah.narutoaddon.client.model.entity;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.item.FishingRodItem;

/**
 * The vanilla player model with one extra pose: sitting down to meditate.
 *
 * <p>Vanilla never sits a player model down, so the legs are folded across and the hands brought
 * together in front of the chest here, once the normal walking animation has been applied. The
 * sleeves and trouser layers of the slim model are copied over afterwards, otherwise they would be
 * left standing while the limbs beneath them fold up.</p>
 */
public class MeditatingCloneModel extends PlayerModel<ShadowCloneEntity> {

    /** Legs folded out flat, which together with the renderer's shift reads as cross legged. */
    private static final float LEG_PITCH = -1.45f;
    private static final float LEG_ROLL = 0.6f;

    /** Arms down and inwards, hands meeting in a seal. */
    private static final float ARM_PITCH = -0.9f;
    private static final float ARM_ROLL = 0.3f;
    private static final float ARM_YAW = 0.4f;

    public MeditatingCloneModel(ModelPart root, boolean slim) {
        super(root, slim);
    }

    @Override
    public void setupAnim(ShadowCloneEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
        boolean fishing = !entity.isMeditating() && (entity.isFishingCast()
                || (entity.isWorker() && entity.getMainHandItem().getItem() instanceof FishingRodItem));
        if (fishing) {
            // A fishing rod has no vanilla use pose, so a worker used to stand with the rod down.
            // The right arm reaches forward, the left steadies the line, and a slow sway plus a
            // short yank every few seconds makes the cast read as an action rather than a statue.
            float sway = Mth.sin(ageInTicks * 0.22f);
            float yank = ((entity.tickCount % 120) / 120.0f);
            yank = yank < 0.12f ? Mth.sin(yank / 0.12f * (float) Math.PI) : 0.0f;
            this.rightArm.xRot = -1.15f + sway * 0.07f - yank * 0.45f;
            this.rightArm.yRot = -0.18f;
            this.rightArm.zRot = 0.0f;
            this.leftArm.xRot = -0.72f - sway * 0.04f - yank * 0.20f;
            this.leftArm.yRot = 0.28f;
            this.leftArm.zRot = 0.0f;
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightSleeve.copyFrom(this.rightArm);
            return;
        }
        if (entity.isWorker() && (entity.isWorkSwing() || entity.swinging) && !entity.isMeditating()) {
            // A worker's tool swing: a slow, smooth overhead hack while the job is taking blocks.
            // ageInTicks includes the partial tick, so the arm interpolates between frames instead
            // of stepping once per game tick.
            float swing = Mth.sin(ageInTicks * 0.30f);
            this.rightArm.xRot = -1.10f - (swing * 0.5f + 0.5f) * 1.15f;
            this.rightArm.yRot = -0.08f;
            this.rightArm.zRot = 0.0f;
            this.leftArm.xRot = -0.25f + (swing * 0.5f + 0.5f) * 0.15f;
            this.leftArm.yRot = 0.10f;
            this.leftArm.zRot = 0.0f;
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightSleeve.copyFrom(this.rightArm);
            return;
        }
        if (!entity.isMeditating()) {
            return;
        }

        this.rightLeg.xRot = LEG_PITCH;
        this.rightLeg.zRot = -LEG_ROLL;
        this.leftLeg.xRot = LEG_PITCH;
        this.leftLeg.zRot = LEG_ROLL;

        this.rightArm.xRot = ARM_PITCH;
        this.rightArm.zRot = ARM_ROLL;
        this.rightArm.yRot = ARM_YAW;
        this.leftArm.xRot = ARM_PITCH;
        this.leftArm.zRot = -ARM_ROLL;
        this.leftArm.yRot = -ARM_YAW;

        // The slim model draws its sleeves and trousers as separate parts that copy their limb.
        this.leftPants.copyFrom(this.leftLeg);
        this.rightPants.copyFrom(this.rightLeg);
        this.leftSleeve.copyFrom(this.leftArm);
        this.rightSleeve.copyFrom(this.rightArm);
    }
}
