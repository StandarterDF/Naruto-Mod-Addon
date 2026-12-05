package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.ClientPhasing;
import com.sekwah.narutoaddon.client.ClientSenriganFreecam;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lets a phasing caster see the world the way a spectator inside a block does.
 *
 * <p>{@code LevelRenderer#renderLevel} hands {@code setupRender} a "spectator" flag. The only thing
 * that flag does there is drop the visibility-graph culling when the camera is inside a solid block:
 * {@code if (spectator && blockState.isSolidRender(...)) smartCull = false}. That is why a spectator
 * flying through stone still sees the cave behind it.</p>
 *
 * <p>A phasing body is not a spectator, so with the flag false the level renderer kept treating the
 * camera as a normal player standing in a wall: the precomputed set of visible chunks stopped at the
 * wall and the caster saw holes, black gaps and popping chunks while moving inside geometry. The
 * stance is broadcast to the owner too ({@code network/PhasingBroadcast}), and while it is up the
 * same culling rule is applied. Only the culling branch reads this argument, so nothing else about
 * the frame changes.</p>
 *
 * <p>{@code renderLevel} calls {@code isSpectator()} twice - once for the flag handed to
 * {@code setupRender} and once when deciding whether to draw the local body. The first one is the
 * argument and is the only one redirected ({@code ordinal = 0}); the second must stay truthful, or
 * the third-person body would stop being rendered.</p>
 *
 * <p>The same flag serves the Senrigan's wanderer gaze ({@code ClientSenriganFreecam}): the flying
 * eye is a camera with no body at all, and when it slides into a dungeon wall the culling stops
 * there exactly as it did for a phasing body, which is why the freecam used to show holes and black
 * gaps inside buildings.</p>
 */
@Mixin(LevelRenderer.class)
public class PhasingLevelRenderMixin {

    @Redirect(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z",
                    ordinal = 0),
            /* Cosmetic only: if another mod already redirects this call, mixin skips ours and a
               mandatory check would fail the whole client init. Degrading the culling is acceptable,
               crashing a modpack is not. */
            require = 0)
    private boolean narutoaddon$phaseCullsLikeSpectator(LocalPlayer player) {
        return player.isSpectator() || ClientPhasing.isLocalPlayerPhasing()
                || ClientSenriganFreecam.isActive();
    }
}
