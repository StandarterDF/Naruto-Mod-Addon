package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.abilities.utility.WaterWalkAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The passive movement traits of a worn body, granted to the player wearing it.
 *
 * <p>Mind transfer copies attributes, gear, flight, water breathing, fire immunity and the body's
 * right-click trick (see {@code MindBodyAbilities}). Everything else a mob does by virtue of its
 * class is lost, because the caster is still a {@link Player} entity. Four of those traits are not
 * attributes, and each lives in a different place:</p>
 *
 * <ul>
 *   <li><b>Wall crawl</b> - {@code Spider#onClimbable}. Answering it makes
 *       {@code LivingEntity#travel} press the body up the wall and {@code handleOnClimbable} clamp
 *       the descent, the whole vanilla spider behaviour.</li>
 *   <li><b>Walking on lava</b> - {@code Strider#canStandOnFluid}. The collision context uses it to
 *       give the fluid a standable surface, so this is all a strider body needs.</li>
 *   <li><b>No fall damage</b> - this mixin cancels {@code calculateFallDamage} at HEAD with 0, which
 *       keeps the damage and the landing sound away. The vanilla {@code #minecraft:fall_damage_immune}
 *       tag is a separate check inside the same method.</li>
 *   <li><b>What the body is</b> - {@code getMobType}, which the rest of vanilla reads for smite and
 *       bane of arthropods, for an undead body's poison immunity and inverted healing, and for an
 *       illager body in an evoker's wololo. This one is answered on the server only; the client
 *       never decides damage or effect eligibility.</li>
 * </ul>
 *
 * <p>This half runs on the logical server. The client predicts its own movement through the same
 * methods, so the client-side counterpart is {@code mixin/client/MobBodyTraitsClientMixin}.</p>
 */
@Mixin(LivingEntity.class)
public abstract class MobBodyTraitsMixin {

    @Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$climbWornSpiderBody(CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (!player.horizontalCollision) {
            return;
        }
        if (!MindTransferManager.wearsWallClimber(player)) {
            return;
        }
        cir.setReturnValue(true);
    }

    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$walkOnLavaInStriderBody(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        if (!fluid.is(FluidTags.LAVA)) {
            return;
        }
        if (!((Object) this instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (MindTransferManager.wearsLavaWalker(player)) {
            cir.setReturnValue(true);
        }
    }

    /**
     * Water Walking holds the caster on lava only while the water hand is worn as well.
     *
     * <p>Lava is the one surface the water stance could not fake with movement alone: the vanilla
     * lava branch of {@code travel} is slow and pulls the body down, so pinning the height every
     * tick read as wading. Giving the fluid a standable top - the same hook a strider uses - lets
     * the ordinary walking code do the work. Water itself keeps the stance's own surface logic, so
     * its feel does not change.</p>
     *
     * <p>The pair is deliberate: the water hand is a passive film over arm and boots, and Water
     * Walking is what actually puts the feet on a surface. Neither alone may answer yes for lava;
     * Water Walking by itself remains a water-only stance.</p>
     */
    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$walkOnLavaWithWaterWalking(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        if (!fluid.is(FluidTags.LAVA)) {
            return;
        }
        if (!((Object) this instanceof Player player) || player.level().isClientSide) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (WaterWalkAbility.isActive(data) && WaterHandAbility.isActive(data)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "calculateFallDamage", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$softLandingInFallSafeBody(float distance, float multiplier,
                                                       CallbackInfoReturnable<Integer> cir) {
        if (!((Object) this instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (MindTransferManager.wearsFallSafeBody(player)) {
            cir.setReturnValue(0);
        }
    }

    /**
     * The goat body's softer fall: {@code Goat#calculateFallDamage} subtracts 10 from the vanilla
     * result. The vanilla method never goes below zero in practice, but the subtraction is clamped
     * here so a short fall cannot hand the body negative damage.
     */
    @Inject(method = "calculateFallDamage", at = @At("RETURN"))
    private void narutoaddon$goatSofterFall(float distance, float multiplier,
                                            CallbackInfoReturnable<Integer> cir) {
        if (!((Object) this instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (MindTransferManager.wearsGoatBody(player)) {
            cir.setReturnValue(Math.max(0, cir.getReturnValue() - 10));
        }
    }

    @Inject(method = "getMobType", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$wornBodyMobType(CallbackInfoReturnable<net.minecraft.world.entity.MobType> cir) {
        if (!((Object) this instanceof Player player) || player.level().isClientSide) {
            return;
        }
        net.minecraft.world.entity.MobType type = MindTransferManager.mobTypeOf(player);
        if (type != net.minecraft.world.entity.MobType.UNDEFINED) {
            cir.setReturnValue(type);
        }
    }
}
