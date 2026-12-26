package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.anims.PlayerAnimHandler;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client-side tweaks to the player model rendering.
 *
 * <p>The constructor forces {@link RenderType#entityTranslucent} for the player model layers, and two
 * injections hook {@code PlayerModel.setupAnim}: {@code setupAnimPre} runs
 * {@code PlayerAnimHandler.preSprintingAnim} before the vanilla pose, and {@code setupAnim} runs
 * {@code PlayerAnimHandler.sprintingAnim} and copies the hat from the head after it. The second
 * injection skips the zeroed pose frame, which is how {@code PlayerRenderer.renderHand} sets up the
 * first-person hand model.</p>
 */
@Mixin(PlayerModel.class)
public class PlayerModelMixin<T extends LivingEntity> extends HumanoidModel<T> {

    public PlayerModelMixin(ModelPart p_170677_) {
        super(p_170677_, RenderType::entityTranslucent);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At(value = "HEAD"))
    public void setupAnimPre(T player, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        PlayerAnimHandler.preSprintingAnim(player, (PlayerModel) (Object) this);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/model/HumanoidModel;setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"))
    public void setupAnim(T player, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if(limbSwing == 0 && ageInTicks == 0 && netHeadYaw == 0 && headPitch == 0) {
            // All-zero pose: the first-person hand model is set up this way by
            // PlayerRenderer.renderHand; skip it.
            return;
        }
        PlayerAnimHandler.sprintingAnim(player, (PlayerModel) (Object) this, ageInTicks);
        this.hat.copyFrom(this.head);
    }
}