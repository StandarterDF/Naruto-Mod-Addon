package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Drops particles that would be drawn right on top of the camera.
 *
 * <p>Every body mode announces itself with a few particles around the wearer, and those particles
 * are spawned at the body - not outside it. In first person several of them land within half a
 * block of the eye and cover the middle of the screen, which makes the mode unpleasant to play
 * with. The same thing happens to any effect that is aimed at the caster's own chest.
 *
 * <p>The filter is per viewer and lives on the client: other players still see the aura exactly as
 * before, and this only removes particles this screen could not show at a readable size anyway.
 * The radius is deliberately small (0.6 blocks), so a hand-held technique, a block being broken or
 * a burning mob a step away is untouched; third person is untouched too, because the camera sits
 * behind the body and the aura particles are a few blocks away from it.</p>
 */
@Mixin(ParticleEngine.class)
public class NearCameraParticleMixin {

    /** How close to the camera a particle may spawn before this viewer stops drawing it. */
    private static final double NEAR_CAMERA_RADIUS_SQR = 0.6d * 0.6d;

    @Inject(method = "add(Lnet/minecraft/client/particle/Particle;)V", at = @At("HEAD"),
            cancellable = true)
    private void narutoaddon$skipNearCamera(Particle particle, CallbackInfo ci) {
        if (!NarutoConfig.hideNearCameraParticles) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) {
            return;
        }
        Vec3 position = particle.getPos();
        if (position.distanceToSqr(camera.getPosition()) < NEAR_CAMERA_RADIUS_SQR) {
            ci.cancel();
        }
    }
}
