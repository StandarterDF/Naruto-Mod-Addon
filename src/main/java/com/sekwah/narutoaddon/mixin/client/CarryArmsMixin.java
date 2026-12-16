package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.ClientBeastCarry;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bends both arms of a carrier around the beast they are holding.
 *
 * <p>The body is drawn in front of the chest by {@code BeastCarryRenderEvents}; without this the
 * player's arms would keep hanging by their sides and the beast would look like it is floating.
 * The angle is Carry On's: arms raised forward, elbows opened a little by the width of the load.
 * The injection runs at the end of {@code PlayerModel.setupAnim}, after the sprinting pose, so it
 * wins over the ordinary arm swing while the stance is up.</p>
 */
@Mixin(PlayerModel.class)
public class CarryArmsMixin {

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("RETURN"))
    private void narutoaddon$holdCarriedBeast(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                              float ageInTicks, float netHeadYaw, float headPitch,
                                              CallbackInfo ci) {
        if (!(entity instanceof Player player)) {
            return;
        }
        if (limbSwing == 0.0f && limbSwingAmount == 0.0f && ageInTicks == 0.0f
                && netHeadYaw == 0.0f && headPitch == 0.0f) {
            // The first-person hand model is set up with a zeroed pose; bending it there makes the
            // arm in front of the camera jump around. PlayerModelMixin uses the same zero-pose
            // heuristic, minus limbSwingAmount.
            return;
        }
        if (player.isVisuallySwimming() || player.isFallFlying()) {
            return;
        }
        Entity beast = ClientBeastCarry.carried(player.getId());
        if (beast == null) {
            return;
        }

        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        boolean sneaking = !player.getAbilities().flying && (player.isShiftKeyDown() || player.isCrouching());
        float raise = 1.0f + (sneaking ? 0.2f : 0.0f) + 0.3f;
        float spread = Mth.clamp((beast.getBbWidth() - 1.0f) / 1.5f, -0.12f, 0.2f);

        // The sprinting pose moves the arm parts as well as rotating them; if it ran this frame the
        // pivots would be somewhere else and the hold would shake. Put both arms back where the
        // model definition has them, then bend them around the load.
        model.rightArm.resetPose();
        model.leftArm.resetPose();
        model.rightArm.xRot = -raise;
        model.rightArm.yRot = spread;
        model.rightArm.zRot = -0.05f;
        model.leftArm.xRot = -raise;
        model.leftArm.yRot = -spread;
        model.leftArm.zRot = 0.05f;
    }
}
