package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.events.GenjutsuEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides players from a mob whose mind is held by a genjutsu.
 *
 * <p>Vanilla has two separate roads by which a mob looks at a player: the attack goal follows
 * {@code Mob#getTarget}, which the illusion already refuses, and {@link LookAtPlayerGoal} looks for
 * the nearest player on its own, with no target involved. That second road was why a pillager under
 * an illusion still turned its head - and its crossbow - towards the caster while never firing: it
 * had no target, only a stare. A mind that cannot see players must not follow one with its eyes
 * either, so a player-looking goal is skipped while the mob is under the illusion. Goals that look
 * at other mobs are left alone.</p>
 */
@Mixin(LookAtPlayerGoal.class)
public abstract class LookAtPlayerGoalMixin {

    @Shadow
    @Final
    protected Mob mob;

    @Shadow
    @Final
    protected Class<? extends LivingEntity> lookAtType;

    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$hidePlayersUnderGenjutsu(CallbackInfoReturnable<Boolean> cir) {
        if (Player.class == this.lookAtType && GenjutsuEvents.isUnderGenjutsu(this.mob)) {
            cir.setReturnValue(false);
        }
    }
}
