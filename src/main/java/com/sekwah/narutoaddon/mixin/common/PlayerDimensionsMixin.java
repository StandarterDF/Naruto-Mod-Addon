package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.capabilities.size.EntitySize;
import com.sekwah.narutoaddon.util.MorphScale;

import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scales a player's body: the hitbox and the eye height together.
 *
 * <p>In 1.20.1 {@code Player} overrides {@code getDimensions(Pose)} and answers straight from its
 * pose table without calling {@code super}, so a hook on {@code Entity#getDimensions} never runs for
 * a player and the size changed nothing but the saved number. {@code Player} also overrides
 * {@code getStandingEyeHeight} with fixed values (1.62 standing, 1.27 crouching), so scaling the box
 * alone would leave a five-times-tall caster looking out of a normal-sized head - and aiming from
 * the wrong place. Both hooks sit on the overrides that actually decide the body.</p>
 *
 * <p>A mind transfer stacks on top of that: the worn mob's height decides the body the player is
 * drawn and collided with, so a chicken is small and a ghast is huge. The two factors multiply, as
 * a size-shifted ninja can also take a different body. On the client both parts arrive as one
 * combined scale per entity id ({@link MorphScale#combined(Player)} adds nothing there), so the
 * hook works for every player in sight, not only for the local one.</p>
 *
 * <p>The eye climbs with the whole body on every scale, so the first-person camera sits in the
 * head of the drawn model instead of inside the chest. An earlier version flattened the eye to
 * {@code sqrt(scale)} above normal size to make a giant hit mobs at its feet; that fixed the aim
 * by moving the viewpoint into the torso, which is not what the player sees. Reach now grows
 * faster than the eye - {@code EntitySize} adds a {@code (scale - 1) * 2.5} reach modifier, so a
 * five-times body aims from 8.1 blocks and reaches 13 - which keeps those mobs inside the ray
 * without moving the camera. The eye height is
 * also what the server uses for line of sight, projectiles and reach, so both sides aim from the
 * same point.</p>
 */
@Mixin(Player.class)
public class PlayerDimensionsMixin {

    @Inject(method = "getDimensions", at = @At("RETURN"), cancellable = true)
    private void narutoaddon$scalePlayerDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> ci) {
        Player player = (Player) (Object) this;
        float scale = MorphScale.combined(player);
        if (scale != EntitySize.DEFAULT) {
            ci.setReturnValue(ci.getReturnValue().scale(scale));
        }
    }

    @Inject(method = "getStandingEyeHeight", at = @At("RETURN"), cancellable = true)
    private void narutoaddon$scalePlayerEyeHeight(Pose pose, EntityDimensions dimensions,
                                                  CallbackInfoReturnable<Float> ci) {
        Player player = (Player) (Object) this;
        float scale = MorphScale.combined(player);
        if (scale != EntitySize.DEFAULT) {
            // The eye follows the body on every scale, so the camera and the crosshair sit where
            // the drawn head is. Reach grows faster than the eye, which is what keeps mobs at a
            // giant's feet hittable without lowering the viewpoint into the torso.
            ci.setReturnValue(ci.getReturnValue() * scale);
        }
    }
}
