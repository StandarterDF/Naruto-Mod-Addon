package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * What a shadow clone borrows from its caster.
 *
 * <p>A clone is a copy of the body, so it should also be a copy of what the body is currently
 * running: an open eye, a tailed cloak, the gates. Two pieces make that true. The <em>look</em> is a
 * periodic tick that paints the caster's eye aura around the clone and hands it the caster's
 * beneficial effects. The <em>rules</em> are the hit handlers, which ask this class who was really
 * acting - the clone pays for and benefits from the caster's stances rather than being an ordinary
 * mob in a copied skin.</p>
 *
 * <p>Only server-side callers should use this: {@link ShadowCloneEntity#getOwner()} resolves through
 * the player list and is null on the client.</p>
 */
public final class CloneModes {

    private CloneModes() {
    }

    /**
     * @return the player behind a blow: the player themselves, or the caster of the clone that
     *     struck. Null for anything else, including a clone whose caster has logged out.
     */
    public static Player casterOf(Entity attacker) {
        if (attacker instanceof Player player) {
            return player;
        }
        if (attacker instanceof ShadowCloneEntity clone) {
            return clone.getOwner();
        }
        return null;
    }

    /** @return the ninja data of whoever is really acting, or null when there is no such player. */
    public static INinjaData dataOf(Entity attacker) {
        Player caster = casterOf(attacker);
        return caster == null ? null
                : caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
    }

    /**
     * Paints the caster's open eye around the clone. Called often (a few ticks apart) because this
     * is the visual half; the effects are handed over on the slower {@link #shareEffects} beat.
     */
    public static void shareAura(ShadowCloneEntity clone) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData data = dataOf(clone);
        if (data == null) {
            return;
        }
        double x = clone.getX();
        double y = clone.getY() + clone.getBbHeight() * 0.9d;
        double z = clone.getZ();
        if (ByakuganAbility.isActive(data)) {
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 2, 0.2d, 0.05d, 0.2d, 0.005d);
        } else if (SharinganAbility.isActive(data)) {
            level.sendParticles(ParticleTypes.CRIT, x, y, z, 2, 0.18d, 0.08d, 0.18d, 0.01d);
        } else if (RinneganAbility.isActive(data)) {
            level.sendParticles(ParticleTypes.WITCH, x, y, z, 3, 0.3d, 0.15d, 0.3d, 0.01d);
            level.sendParticles(ParticleTypes.ENCHANT, x, y, z, 2, 0.25d, 0.1d, 0.25d, 0.02d);
        } else if (DharmaEyeAbility.isActive(data)) {
            level.sendParticles(ParticleTypes.ENCHANT, x, y, z, 3, 0.15d, 0.05d, 0.15d, 0.01d);
        } else if (TenseiganAbility.isActive(data)) {
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 2, 0.4d, 0.5d, 0.4d, 0.01d);
        } else if (SenriganAbility.isActive(data)) {
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 1, 0.16d, 0.06d, 0.16d, 0.005d);
        }

        // A cloak has no aura of its own while it burns quietly, so the copy is given one.
        Player caster = casterOf(clone);
        if (caster != null) {
            if (ToggleState.isActive(data, TailedCloakAbility.ID)) {
                level.sendParticles(ParticleTypes.FLAME, x, y, z, 3, 0.25d, 0.3d, 0.25d, 0.01d);
            } else if (ToggleState.isActive(data, ChakraCloakAbility.ID)) {
                level.sendParticles(ParticleTypes.ENCHANT, x, y, z, 3, 0.25d, 0.25d, 0.25d, 0.02d);
            } else if (SixPathsModeAbility.isActive(caster)) {
                level.sendParticles(ParticleTypes.END_ROD, x, y, z, 2, 0.3d, 0.3d, 0.3d, 0.01d);
            }
        }
    }

    /**
     * Hands the caster's beneficial effects to the clone, so a body under the gates, a cloak or a
     * sage's chakra fights the way the caster's does. Harmful effects are left alone: a clone is
     * meant to mirror what the caster has switched on, not to inherit poison.
     */
    public static void shareEffects(ShadowCloneEntity clone) {
        Player caster = clone.getOwner();
        if (caster == null) {
            return;
        }
        for (MobEffectInstance effect : caster.getActiveEffects()) {
            if (!effect.getEffect().isBeneficial()) {
                continue;
            }
            MobEffectInstance current = clone.getEffect(effect.getEffect());
            if (current != null && current.getAmplifier() >= effect.getAmplifier()) {
                continue;
            }
            clone.addEffect(new MobEffectInstance(effect));
        }
    }

    /** Ticks between effect handovers: cheap enough to keep up, slow enough not to spam the clone. */
    public static final int EFFECT_INTERVAL = 40;

    /** Ticks between aura frames, matched to the eye auras drawn around a player. */
    public static final int AURA_INTERVAL = 6;

    /** Whether a damage source came from a body that acts on a caster's behalf. */
    public static boolean isCasterStrike(LivingEntity attacker, LivingEntity victim) {
        return attacker != null && attacker != victim && (attacker instanceof Player
                || attacker instanceof ShadowCloneEntity);
    }
}
