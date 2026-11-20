package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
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
        // The look itself: the server decides which shell the clone wears and the synced code is
        // drawn by CloneModeAuraLayer. Recomputed on this beat so a stance switched on or off after
        // the summon follows the caster, the same way the particles below do.
        clone.setAuraCode(ModeAura.codeOf(data));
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

    // ---------------------------------------------------------------------------------------------
    // The copy's guard: what the caster's defensive stances are worth to a body with one point of
    // health. A clone does not have the caster's pool, so the stances are turned into a small pool of
    // its own that a blow has to eat through before the copy pops.
    // ---------------------------------------------------------------------------------------------

    /** Persistent key of the guard a copy wears while the caster keeps a defensive stance up. */
    public static final String GUARD_TAG = "narutoaddon:clone_guard";

    /** How often the guard is recomputed and mended, in ticks. */
    public static final int GUARD_INTERVAL = 20;

    /**
     * Share of the caster's Susanoo shell a copy carries. The ribs are the caster's construct, so the
     * copy gets a thinner echo of the same shell: enough to eat a clean blow instead of popping on
     * the first one, not enough to make a clone as tough as the body it was copied from.
     */
    private static final float SUSANOO_SHARE = 0.75f;

    /** Guards bought by the other defensive stances, taken as a maximum rather than a sum. */
    private static final float SIX_PATHS_GUARD = 20.0f;
    private static final float PERFECT_CLOAK_GUARD = 14.0f;
    private static final float TAILED_CLOAK_GUARD = 10.0f;
    private static final float DIVIDED_CLOAK_GUARD = 6.0f;
    private static final float CHAKRA_CLOAK_GUARD = 4.0f;
    private static final float LIGHTNING_MODE_GUARD = 4.0f;

    /** Share of the guard that mends per beat while the stance stays up. */
    private static final float GUARD_REGEN_SHARE = 0.25f;

    /**
     * How much guard the caster's stances are worth to a copy right now. The strongest stance wins:
     * stacking every cloak a caster owns would turn one clone into a wall.
     */
    public static float guardMax(ShadowCloneEntity clone) {
        Player caster = clone.getOwner();
        if (caster == null) {
            return 0.0f;
        }
        INinjaData data = dataOf(clone);
        float guard = 0.0f;
        if (data != null && SusanooAbility.isActive(data)) {
            guard = Math.max(guard, SusanooAbility.shieldMax(data) * SUSANOO_SHARE);
        }
        if (SixPathsModeAbility.isActive(caster)) {
            guard = Math.max(guard, SIX_PATHS_GUARD);
        }
        if (PerfectCloakAbility.isActive(caster)) {
            guard = Math.max(guard, PERFECT_CLOAK_GUARD);
        }
        if (TailedCloakAbility.isActive(caster)) {
            guard = Math.max(guard, TAILED_CLOAK_GUARD);
        }
        if (DividedCloakAbility.isActive(caster)) {
            guard = Math.max(guard, DIVIDED_CLOAK_GUARD);
        }
        if (ChakraCloakAbility.isActive(caster)) {
            guard = Math.max(guard, CHAKRA_CLOAK_GUARD);
        }
        if (LightningModeAbility.isActive(caster)) {
            guard = Math.max(guard, LIGHTNING_MODE_GUARD);
        }
        return guard;
    }

    /**
     * Brings the copy's guard in step with the caster's stances: it mends towards the new maximum
     * while a stance holds, and is dropped the moment the caster switches the last one off. Chakra
     * that is no longer being shaped cannot protect a copy.
     */
    public static void refreshGuard(ShadowCloneEntity clone) {
        float max = guardMax(clone);
        CompoundTag tag = clone.getPersistentData();
        if (max <= 0.0f) {
            tag.remove(GUARD_TAG);
            return;
        }
        // A copy that has just been wrapped in the stance comes up whole; one that is already
        // wearing it mends a quarter of its guard per beat.
        float current = tag.contains(GUARD_TAG) ? Math.min(tag.getFloat(GUARD_TAG), max) : max;
        tag.putFloat(GUARD_TAG, Math.min(max, current + max * GUARD_REGEN_SHARE));
    }

    /** @return the guard the copy has left right now. */
    public static float guardOf(ShadowCloneEntity clone) {
        return clone.getPersistentData().getFloat(GUARD_TAG);
    }

    /** Spends part of the copy's guard after it has eaten a blow. */
    public static void spendGuard(ShadowCloneEntity clone, float amount) {
        CompoundTag tag = clone.getPersistentData();
        float left = Math.max(0.0f, tag.getFloat(GUARD_TAG) - amount);
        if (left <= 0.0f) {
            tag.remove(GUARD_TAG);
        } else {
            tag.putFloat(GUARD_TAG, left);
        }
    }

    /** Whether a damage source came from a body that acts on a caster's behalf. */
    public static boolean isCasterStrike(LivingEntity attacker, LivingEntity victim) {
        return attacker != null && attacker != victim && (attacker instanceof Player
                || attacker instanceof ShadowCloneEntity);
    }
}
