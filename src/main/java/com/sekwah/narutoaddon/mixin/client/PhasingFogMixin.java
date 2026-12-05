package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.ClientPhasing;
import com.sekwah.narutoaddon.client.ClientSenriganFreecam;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Keeps a phasing caster from being blinded by the fluid they walked into.
 *
 * <p>Vanilla shortens lava and powder-snow fog for a spectator only
 * ({@code FogRenderer#setupFog}, {@code if (entity.isSpectator())}), because a spectator can be
 * inside those blocks. A phasing body has the same problem but is not a spectator: walking through
 * lava left the screen filled with the one-to-three-block lava fog, so the world was gone even
 * though the damage was refused.</p>
 *
 * <p>Only the blinding fluids are dropped: water fog stays, since it also tells the caster how deep
 * they are, and the underwater overlay itself is handled by
 * {@code PhasingScreenEffectMixin}.</p>
 *
 * <p>The wanderer gaze ({@code ClientSenriganFreecam}) gets the same treatment: its camera can be
 * flown into lava or powder snow while the body is nowhere near, and a one-block pocket of lava fog
 * would black out the dungeon the eye was sent to look at.</p>
 */
@Mixin(FogRenderer.class)
public class PhasingFogMixin {

    /**
     * The fluid is read once at the top of {@code setupFog} and drives the whole branch chain, so
     * neutralising it here is enough and leaves the water branch intact.
     */
    @Redirect(method = "setupFog",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;getFluidInCamera()Lnet/minecraft/world/level/material/FogType;"),
            /* Cosmetic only: if another mod already redirects this call, mixin skips ours and a
               mandatory check would fail the whole client init. Degrading the fog is acceptable,
               crashing a modpack is not. */
            require = 0)
    private static FogType narutoaddon$phaseIgnoresBlindingFluids(Camera camera) {
        FogType fluid = camera.getFluidInCamera();
        if ((ClientPhasing.isLocalPlayerPhasing() || ClientSenriganFreecam.isActive())
                && (fluid == FogType.LAVA || fluid == FogType.POWDER_SNOW)) {
            return FogType.NONE;
        }
        return fluid;
    }
}
