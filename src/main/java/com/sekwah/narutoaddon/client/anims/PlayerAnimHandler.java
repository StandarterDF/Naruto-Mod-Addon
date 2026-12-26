package com.sekwah.narutoaddon.client.anims;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.ClientRasenganStates;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public class PlayerAnimHandler {

    /**
     * Cleans up parts that may be left over
     * @param entity
     * @param playerModel
     * @param <T>
     */
    public static <T extends LivingEntity> void preSprintingAnim(Entity entity, PlayerModel playerModel) {
        playerModel.head.setPos(0F, 0F, 0F);
        playerModel.body.setPos(0F, 0F, 0F);
    }

    public static <T extends LivingEntity> void sprintingAnim(Entity entity, PlayerModel playerModel) {
        sprintingAnim(entity, playerModel, 0.0f);
    }

    public static <T extends LivingEntity> void sprintingAnim(Entity entity, PlayerModel playerModel,
                                                               float ageInTicks) {
        boolean holdingRasengan = ClientRasenganStates.isActive(entity.getId());
        entity.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent((ninjaData -> {
            if(!ninjaData.isNinjaModeEnabled()) {
                return;
            }
            var channeledAbility = ninjaData.getCurrentlyChanneledAbility();
            if (channeledAbility != null && channeledAbility.equals(NarutoAbilities.CHAKRA_CHARGE.getId())) {
                playerModel.rightArm.setRotation(-1.375616F, -0.5948606F, 0F);
                playerModel.leftArm.setRotation(-1.375616F, 0.5948606F, 0F);
            }
            if(!holdingRasengan && entity.isSprinting() && !entity.isVisuallySwimming() && !entity.isCrouching()) {
                playerModel.rightArm.setRotation(1.412787F, 0F, 0F);
                playerModel.rightArm.setPos(-5F, 3.933333F, -3F - 2F);

                playerModel.leftArm.setRotation(1.412787F, 0F, 0F);
                playerModel.leftArm.setPos(5F, 3.266667F, -3F - 2F);

                playerModel.head.xRot = 0F;
                playerModel.head.setPos(0F, 3.133333F - 1F, -5F - 1F);

                playerModel.body.setRotation(0.5435722F, 0F, 0F);
                playerModel.body.setPos(0F, 3F - 1F, -3.5F - 2F);
            }
        }));
        if (holdingRasengan) {
            poseRasenganArm(playerModel, entity, ageInTicks);
        }
    }

    /**
     * Holds the right arm out with the Rasengan resting in the palm. The arm unfolds from a bent
     * pose to a straight forward reach over the first few ticks of the channel, then breathes
     * slightly with the sphere instead of freezing as a statue.
     */
    private static void poseRasenganArm(PlayerModel playerModel, Entity entity, float ageInTicks) {
        ClientRasenganStates.State state = ClientRasenganStates.get(entity.getId());
        float chargeTicks = state == null ? 12.0f : state.chargeTicks();
        float partial = Mth.clamp(ageInTicks - entity.tickCount, 0.0f, 1.0f);
        float reach = Mth.clamp((chargeTicks + partial + 1.0f) / 12.0f, 0.0f, 1.0f);
        reach = reach * reach * (3.0f - 2.0f * reach);

        float sway = Mth.sin(ageInTicks * 0.12f) * 0.022f;
        playerModel.rightArm.xRot = Mth.lerp(reach, -0.75f, -1.48f) + sway;
        playerModel.rightArm.yRot = Mth.lerp(reach, -0.05f, -0.16f);
        playerModel.rightArm.zRot = Mth.lerp(reach, -0.10f, 0.05f);
        playerModel.leftArm.xRot = -0.20f;
        playerModel.leftArm.yRot = 0.18f;
        playerModel.leftArm.zRot = -0.08f - sway * 0.5f;
    }
}
