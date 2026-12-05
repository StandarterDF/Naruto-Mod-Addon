package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.ClientSizeData;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Pulls the third-person camera back for a grown caster.
 *
 * <p>The vanilla third-person distance is a flat four blocks. That is fine for a normal body, but a
 * five-times-tall one fills the whole screen from four blocks away, and the camera ends up inside the
 * caster's own silhouette. The distance therefore grows by half of the extra body: four blocks at
 * normal size, twelve at five times. A pure square root (about nine blocks at five times) was not
 * enough after the eye height became linear: the viewpoint sits at 8.1 blocks, and nine blocks of
 * distance crops everything below the giant's knees at a 70-degree field of view. The returned
 * distance still goes through vanilla's block clipping, so the camera does not pass through walls
 * either.</p>
 */
@Mixin(Camera.class)
public class CameraSizeMixin {

    @ModifyVariable(method = "getMaxZoom", at = @At("HEAD"), argsOnly = true)
    private double narutoaddon$scaleThirdPersonDistance(double distance) {
        Entity entity = ((Camera) (Object) this).getEntity();
        if (!(entity instanceof Player player) || player != net.minecraft.client.Minecraft.getInstance().player) {
            return distance;
        }
        float scale = ClientSizeData.get();
        if (scale <= 1.0f) {
            // Only ever pull back: a shrunken body is already small, and moving the camera closer
            // would just push it into the model.
            return distance;
        }
        // Half of the extra body: 4 blocks at 1x, 12 at 5x. That fits a giant whose eye is 8.1
        // blocks up without pushing the camera twenty blocks away as a fully proportional pull
        // back would. The sqrt curve used before the eye became linear cropped the legs.
        return distance * (1.0d + (scale - 1.0d) * 0.5d);
    }
}
