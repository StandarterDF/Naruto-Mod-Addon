package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OuterPathArmorAbility;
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

    /**
     * Guards bought by the other defensive stances, at no mastery and the growth each earns with
     * mastery. A copy has one point of health, so this guard <em>is</em> its body: the numbers are
     * what a stance is worth to a body with no pool of its own, and they follow the same ladder the
     * stances themselves do - Six Paths above the settled cloak, the settled cloak above the tail,
     * and so on down to the bare chakra shell. They used to be flat and led by nothing (a Six Paths
     * copy carried 20 while a Susanoo copy carried 120), which made the strongest mode the frailest
     * clone on the field.
     */
    private static final float SIX_PATHS_GUARD = 26.0f;
    private static final float SIX_PATHS_GUARD_MASTERY = 26.0f;
    private static final float PERFECT_CLOAK_GUARD = 22.0f;
    private static final float PERFECT_CLOAK_GUARD_MASTERY = 18.0f;
    private static final float TAILED_CLOAK_GUARD = 15.0f;
    private static final float TAILED_CLOAK_GUARD_MASTERY = 13.0f;
    private static final float DIVIDED_CLOAK_GUARD = 8.0f;
    private static final float DIVIDED_CLOAK_GUARD_MASTERY = 8.0f;
    private static final float CHAKRA_CLOAK_GUARD = 6.0f;
    private static final float CHAKRA_CLOAK_GUARD_MASTERY = 6.0f;
    private static final float LIGHTNING_MODE_GUARD = 5.0f;
    private static final float LIGHTNING_MODE_GUARD_MASTERY = 5.0f;

    /**
     * Guards for the stances that defend the body without being one of the big cloaks. Sage mode is a
     * flag rather than a toggle, which is why it was left out of this table for so long: a sage's copy
     * fought with the shared potion effects and nothing else, so the one mode whose whole point is a
     * body made stronger gave its clones no body at all. The seals and the rattling handful of
     * defensive stances that follow were missing for the same reason - the table only knew the modes
     * of the body bus.
     */
    private static final float SAGE_MODE_GUARD = 10.0f;
    private static final float SAGE_MODE_GUARD_MASTERY = 8.0f;
    private static final float CURSE_SEAL_ONE_GUARD = 4.0f;
    private static final float CURSE_SEAL_ONE_GUARD_MASTERY = 4.0f;
    private static final float CURSE_SEAL_TWO_GUARD = 8.0f;
    private static final float CURSE_SEAL_TWO_GUARD_MASTERY = 8.0f;
    /** A flat six points of armour, so a flat six points of body. */
    private static final float OUTER_ARMOR_GUARD = 6.0f;
    /** The will lends twenty points of life; a copy carries half of that as its body. */
    private static final float OTSUTSUKI_WILL_GUARD = 10.0f;

    /**
     * How much of the second-strongest stance a copy also carries. One stance is the guard; a second
     * one worn over it is worth a share, so a caster who stacks the cloaks the canon stacks gets a
     * tougher copy without turning one clone into a wall of free health.
     */
    private static final float SECOND_STANCE_SHARE = 0.40f;

    /** Share of the guard that mends per beat while the stance stays up. */
    private static final float GUARD_REGEN_SHARE = 0.25f;

    /**
     * How much guard the caster's stances are worth to a copy right now.
     *
     * <p>Every stance the caster is wearing is priced, the two strongest are kept, and the rest are
     * ignored: the guard is a body, not a sum of every toggle a player ever learned. Both numbers
     * grow with the stance's own mastery, so a practised caster's copy is tougher than a fresh one's,
     * and the ladder of the modes is the ladder of the copies.</p>
     */
    public static float guardMax(ShadowCloneEntity clone) {
        Player caster = clone.getOwner();
        if (caster == null) {
            return 0.0f;
        }
        INinjaData data = dataOf(clone);
        float[] guards = {
                // Susanoo is the one stance that is nothing but defence, so its copy carries the
                // thickest echo of all - but still an echo, not the shell itself.
                data != null && SusanooAbility.isActive(data)
                        ? SusanooAbility.shieldMax(data) * SUSANOO_SHARE : 0.0f,
                SixPathsModeAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.SIX_PATHS_MODE.get(),
                                SIX_PATHS_GUARD, SIX_PATHS_GUARD_MASTERY) : 0.0f,
                PerfectCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.PERFECT_CLOAK.get(),
                                PERFECT_CLOAK_GUARD, PERFECT_CLOAK_GUARD_MASTERY) : 0.0f,
                TailedCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.TAILED_CLOAK.get(),
                                TAILED_CLOAK_GUARD, TAILED_CLOAK_GUARD_MASTERY) : 0.0f,
                DividedCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.DIVIDED_CLOAK.get(),
                                DIVIDED_CLOAK_GUARD, DIVIDED_CLOAK_GUARD_MASTERY) : 0.0f,
                ChakraCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.CHAKRA_CLOAK.get(),
                                CHAKRA_CLOAK_GUARD, CHAKRA_CLOAK_GUARD_MASTERY) : 0.0f,
                LightningModeAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.LIGHTNING_MODE.get(),
                                LIGHTNING_MODE_GUARD, LIGHTNING_MODE_GUARD_MASTERY) : 0.0f,
                // Sage mode is a flag on the caster rather than a stance in the sets, so it is read
                // from the ninja data the copy already resolves.
                data != null && data.isSageMode()
                        ? masteryGuard(data, NarutoAbilities.SAGE_MODE.get(),
                                SAGE_MODE_GUARD, SAGE_MODE_GUARD_MASTERY) : 0.0f,
                ToggleState.isActive(data, CurseSealOneAbility.ID)
                        ? masteryGuard(data, NarutoAbilities.CURSE_SEAL_ONE.get(),
                                CURSE_SEAL_ONE_GUARD, CURSE_SEAL_ONE_GUARD_MASTERY) : 0.0f,
                // The second stage is built on the first, so both are worn at once: this is the same
                // best-plus-a-share rule every other stacked pair goes through.
                ToggleState.isActive(data, CurseSealTwoAbility.ID)
                        ? masteryGuard(data, NarutoAbilities.CURSE_SEAL_TWO.get(),
                                CURSE_SEAL_TWO_GUARD, CURSE_SEAL_TWO_GUARD_MASTERY) : 0.0f,
                ToggleState.isActive(data, OuterPathArmorAbility.ID) ? OUTER_ARMOR_GUARD : 0.0f,
                ToggleState.isActive(data, OtsutsukiWillAbility.ID) ? OTSUTSUKI_WILL_GUARD : 0.0f,
        };
        float best = 0.0f;
        float second = 0.0f;
        for (float guard : guards) {
            if (guard > best) {
                second = best;
                best = guard;
            } else if (guard > second) {
                second = guard;
            }
        }
        return best + second * SECOND_STANCE_SHARE;
    }

    /** A stance's guard at this caster's mastery, or the plain value when the data is missing. */
    private static float masteryGuard(INinjaData data, Ability stance, float base, float growth) {
        if (data == null) {
            return base;
        }
        return base + growth * Mastery.level(data, stance);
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
