package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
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
 * class is lost, because the caster is still a {@link Player} entity. Three of those traits are
 * movement rules rather than attributes, and each lives in a different place:</p>
 *
 * <ul>
 *   <li><b>Wall crawl</b> - {@code Spider#onClimbable}. Answering it makes
 *       {@code LivingEntity#travel} press the body up the wall and {@code handleOnClimbable} clamp
 *       the descent, the whole vanilla spider behaviour.</li>
 *   <li><b>Walking on lava</b> - {@code Strider#canStandOnFluid}. The collision context uses it to
 *       give the fluid a standable surface, so this is all a strider body needs.</li>
 *   <li><b>No fall damage</b> - the {@code #minecraft:fall_damage_immune} entity-type tag, read by
 *       {@code calculateFallDamage}. Returning 0 keeps the damage and the landing sound away.</li>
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
