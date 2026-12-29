package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.abilities.mindtransfer.MindBodyAbilities;
import com.sekwah.narutoaddon.abilities.utility.WaterWalkAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.ClientMorphData;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The client half of the worn body's movement traits
 * (see {@code mixin/common/MobBodyTraitsMixin}).
 *
 * <p>The client predicts the local player's movement on its own, so the wall crawl, the lava
 * surface and the soft landing have to be answered here as well or the body would be dragged back
 * to the server's position every tick and would play landing sounds for damage it never took. The
 * worn body is read from the morph view, which the server sends to the caster directly and to
 * everyone who can see them.</p>
 */
@Mixin(LivingEntity.class)
public abstract class MobBodyTraitsClientMixin {

    @Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$climbWornSpiderBodyClient(CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof Player player) || !player.level().isClientSide) {
            return;
        }
        if (!player.horizontalCollision) {
            return;
        }
        if (!MindBodyAbilities.climbsWalls(ClientMorphData.type(player.getId()))) {
            return;
        }
        cir.setReturnValue(true);
    }

    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$walkOnLavaInStriderBodyClient(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        if (!fluid.is(FluidTags.LAVA)) {
            return;
        }
        if (!((Object) this instanceof Player player) || !player.level().isClientSide) {
            return;
        }
        if (MindBodyAbilities.walksOnLava(ClientMorphData.type(player.getId()))) {
            cir.setReturnValue(true);
        }
    }

    /**
     * The client half of Water Walking on lava (see {@code MobBodyTraitsMixin}).
     *
     * <p>The local player predicts their own move, so the standable top has to be answered here as
     * well; otherwise the client slides through the lava while the server holds the body up and the
     * two positions fight every tick.</p>
     */
    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$walkOnLavaWithWaterWalkingClient(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        if (!fluid.is(FluidTags.LAVA)) {
            return;
        }
        if (!((Object) this instanceof Player player) || !player.level().isClientSide) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (WaterWalkAbility.isActive(data) && WaterHandAbility.isActive(data)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "calculateFallDamage", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$softLandingInFallSafeBodyClient(float distance, float multiplier,
                                                             CallbackInfoReturnable<Integer> cir) {
        if (!((Object) this instanceof Player player) || !player.level().isClientSide) {
            return;
        }
        if (MindBodyAbilities.fallsSafely(ClientMorphData.type(player.getId()))) {
            cir.setReturnValue(0);
        }
    }

    /** The client half of the goat's softer fall (see {@code MobBodyTraitsMixin}). */
    @Inject(method = "calculateFallDamage", at = @At("RETURN"))
    private void narutoaddon$goatSofterFallClient(float distance, float multiplier,
                                                  CallbackInfoReturnable<Integer> cir) {
        if (!((Object) this instanceof Player player) || !player.level().isClientSide) {
            return;
        }
        if (MindBodyAbilities.goatBody(ClientMorphData.type(player.getId()))) {
            cir.setReturnValue(Math.max(0, cir.getReturnValue() - 10));
        }
    }
}
