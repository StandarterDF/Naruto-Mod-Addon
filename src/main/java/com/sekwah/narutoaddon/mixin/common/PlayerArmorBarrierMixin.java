package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.events.NarutoArmorEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a chakra-barrier set from wearing down on the hit the barrier already paid for.
 *
 * <p>Vanilla wears armour inside {@code getDamageAfterArmorAbsorb}, which runs after the
 * {@code LivingHurtEvent} where the barrier takes its share. The barrier has therefore already paid
 * chakra for that blow, and charging durability as well would bill the caster twice: the point of the
 * enchantment is that the chakra takes the hit instead of the gear.</p>
 *
 * <p>The hook sits on {@code Player#hurtArmor} rather than on the {@code LivingEntity} version: the
 * player overrides it without calling {@code super}, so an inject on the base method would never run
 * for a player. The marker lives in {@code NarutoArmorEvents} and is stamped with the game time of the
 * blow, so a hit that bypassed armour cannot leave a stale skip behind for a later, unrelated hit.</p>
 */
@Mixin(Player.class)
public abstract class PlayerArmorBarrierMixin {

    @Inject(method = "hurtArmor", at = @At("HEAD"), cancellable = true)
    private void narutoaddon$spareBarrierPaidArmor(DamageSource source, float amount, CallbackInfo ci) {
        if (NarutoArmorEvents.consumeArmorSkip((Player) (Object) this)) {
            ci.cancel();
        }
    }
}
