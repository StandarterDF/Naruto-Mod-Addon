package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.ClientPhasing;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Skips the water and fire screen overlays for a phasing body.
 *
 * <p>{@code ScreenEffectRenderer#renderScreenEffect} draws those overlays for everybody except a
 * spectator. The block overlay is already skipped for a phasing body because vanilla also checks
 * {@code !player.noPhysics}, but water and fire are not: phasing through a lake painted the whole
 * screen blue, and walking through fire painted it orange, while the damage itself is refused.</p>
 */
@Mixin(ScreenEffectRenderer.class)
public class PhasingScreenEffectMixin {

    @Redirect(method = "renderScreenEffect",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"),
            /* Cosmetic only: if another mod already redirects this call, mixin skips ours and a
               mandatory check would fail the whole client init. Degrading the overlay is acceptable,
               crashing a modpack is not. */
            require = 0)
    private static boolean narutoaddon$phaseSkipsFluidOverlays(LocalPlayer player) {
        return player.isSpectator() || ClientPhasing.isPhasing(player.getId());
    }
}
