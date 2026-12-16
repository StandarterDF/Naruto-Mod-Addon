package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganEvasionAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Projectile evasion of the eyes.
 *
 * <p>Senrigan evasion is a stance that lets everything pass; the Sharingan version is a read of the
 * incoming shot with a chance to slip it. Both work here, at the point where a projectile decides
 * whether it registers a hit at all, so nothing downstream ever sees the body as wounded. Senrigan
 * evasion charges its {@code hitCost} in chakra on each pass; when the caster cannot pay, the stance
 * is removed silently.</p>
 */
@Mixin(Projectile.class)
public abstract class ProjectileCanHitMixin {

    private static final String EVADED_TAG = "narutomod:senriganEvaded";

    /** Marks the moment the Sharingan dodge fired, so its particles are not repeated within the 10-tick window. */
    private static final String DODGE_TAG = "narutomod:sharinganDodged";

    /** Cached dodge decision for this projectile: player id in the high half, result in the low bit. */
    private static final String DODGE_ROLL_TAG = "narutomod:sharinganDodgeRoll";

    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
    private void narutomod$eyePassThrough(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (!(target instanceof Player player)) {
            return;
        }
        Projectile self = (Projectile) (Object) this;
        if (self.getOwner() == player) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (SenriganEvasionAbility.isActive(ninjaData) && SenriganAbility.isActive(ninjaData)) {
                float cost = SenriganEvasionAbility.hitCost(ninjaData);
                if (ninjaData.getChakra() < cost) {
                    if (!player.level().isClientSide) {
                        ninjaData.getToggleAbilityData().removeAbilityEndedSilently(player, ninjaData,
                                NarutoAbilities.SENRIGAN_EVASION.get());
                    }
                    return;
                }
                // Charge once per projectile per 20 ticks, on the server only.
                CompoundTag data = self.getPersistentData();
                long mark = data.getLong(EVADED_TAG);
                int storedPlayer = (int) (mark >> 32);
                int expiry = (int) (mark & 0xFFFFFFFFL);
                boolean alreadyPaid = storedPlayer == player.getId() && self.tickCount < expiry;
                if (!alreadyPaid && !player.level().isClientSide) {
                    ninjaData.useChakra(cost, 10);
                    data.putLong(EVADED_TAG, ((long) player.getId() << 32) | (self.tickCount + 20L));
                }
                cir.setReturnValue(false);
                return;
            }
            // Sharingan: a chance to read the shot and let it pass. The decision is deterministic
            // from the IDs, so the client and the server agree and the arrow does not bounce. It is
            // rolled once per projectile and then cached, because this method runs many times a
            // tick and a fresh generator on each call is pure garbage.
            CompoundTag rollData = self.getPersistentData();
            long roll = rollData.getLong(DODGE_ROLL_TAG);
            boolean decided = (int) (roll >> 32) == player.getId();
            boolean dodge = decided ? (roll & 1L) != 0L
                    : SharinganAbility.dodgesProjectile(player, ninjaData, self);
            if (!decided) {
                rollData.putLong(DODGE_ROLL_TAG,
                        ((long) player.getId() << 32) | (dodge ? 1L : 0L));
            }
            if (dodge) {
                cir.setReturnValue(false);
                announceDodge(player, self);
            }
        });
    }

    private static void announceDodge(Player player, Projectile projectile) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = projectile.getPersistentData();
        long mark = data.getLong(DODGE_TAG);
        int storedPlayer = (int) (mark >> 32);
        int expiry = (int) (mark & 0xFFFFFFFFL);
        if (storedPlayer == player.getId() && projectile.tickCount < expiry) {
            return;
        }
        data.putLong(DODGE_TAG, ((long) player.getId() << 32) | (projectile.tickCount + 10L));
        level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                player.getX(), player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                3, 0.3d, 0.3d, 0.3d, 0.0d);
        level.sendParticles(ParticleTypes.CRIT,
                player.getX(), player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                6, 0.25d, 0.25d, 0.25d, 0.02d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5f, 1.6f);
    }
}
