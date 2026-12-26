package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeHasteRules;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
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
import com.sekwah.narutoaddon.capabilities.dharma.DharmaWheel;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.entity.ImpurePlayerEntity;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * What a shadow clone borrows from its caster.
 *
 * <p>A clone is a copy of the body, so it should also be a copy of what the body is currently
 * running: an open eye, a tailed cloak, the gates. Three pieces make that true. The <em>look</em> is a
 * periodic tick that paints the caster's eye aura around the clone and hands it the caster's
 * beneficial effects. The <em>body</em> is the guard and the attributes a copy wears - built from the
 * caster's stances, because a copy has one point of health and no pool of its own. The
 * <em>rules</em> are the hit handlers, which ask this class who was really acting - the clone pays for
 * and benefits from the caster's stances rather than being an ordinary mob in a copied skin.</p>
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
        if (attacker instanceof ImpurePlayerEntity revived) {
            return revived.getSnapshotData();
        }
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
        if (ToggleState.isActive(data, TailedCloakAbility.ID)) {
            level.sendParticles(ParticleTypes.FLAME, x, y, z, 3, 0.25d, 0.3d, 0.25d, 0.01d);
        } else if (ToggleState.isActive(data, ChakraCloakAbility.ID)) {
            level.sendParticles(ParticleTypes.ENCHANT, x, y, z, 3, 0.25d, 0.25d, 0.25d, 0.02d);
        } else if (ToggleState.isActive(data, SixPathsModeAbility.ID)) {
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 2, 0.3d, 0.3d, 0.3d, 0.01d);
        }
    }

    /**
     * Hands the caster's beneficial effects to the clone, so a body under the gates, a cloak or a
     * sage's chakra fights the way the caster's does. Harmful effects are left alone: a clone is
     * meant to mirror what the caster has switched on, not to inherit poison.
     */
    private static final String BORROWED_TAG = "narutoaddon:clone_borrowed_effects";

    public static void shareEffects(ShadowCloneEntity clone) {
        Player caster = clone.getOwner();
        if (caster == null) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        ListTag stored = tag.getList(BORROWED_TAG, Tag.TAG_STRING);
        Set<ResourceLocation> borrowed = new HashSet<>();
        for (int i = 0; i < stored.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(stored.getString(i));
            if (id != null) {
                borrowed.add(id);
            }
        }

        Set<ResourceLocation> stillBorrowed = new HashSet<>();
        // Effects the copy borrowed earlier follow the caster both ways: when the caster's stance ends
        // or its amplifier changes (gates -> sage -> nothing), the old bonus must not linger on the
        // clone until its copied duration runs out. Only tracked borrowed effects are cleared here,
        // so a clone's own water breathing, fire resistance or ally buffs are left alone.
        for (ResourceLocation id : borrowed) {
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(id);
            if (effect == null) {
                continue;
            }
            MobEffectInstance casterEffect = caster.getEffect(effect);
            if (casterEffect == null || !casterEffect.getEffect().isBeneficial()) {
                clone.removeEffect(effect);
                continue;
            }
            MobEffectInstance current = clone.getEffect(effect);
            if (current == null || current.getAmplifier() != casterEffect.getAmplifier()) {
                if (current != null) {
                    clone.removeEffect(effect);
                }
                clone.addEffect(new MobEffectInstance(casterEffect));
            } else if (current.getDuration() < casterEffect.getDuration()) {
                clone.addEffect(new MobEffectInstance(casterEffect));
            }
            stillBorrowed.add(id);
        }

        // Hand over effects the caster has that the clone is missing or carries weaker.
        for (MobEffectInstance effect : caster.getActiveEffects()) {
            if (!effect.getEffect().isBeneficial()) {
                continue;
            }
            ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(effect.getEffect());
            if (id == null || stillBorrowed.contains(id)) {
                continue;
            }
            MobEffectInstance current = clone.getEffect(effect.getEffect());
            if (current != null && current.getAmplifier() > effect.getAmplifier()) {
                // The copy has a stronger effect of its own; do not downgrade it to the caster's.
                continue;
            }
            if (current != null && current.getAmplifier() == effect.getAmplifier()) {
                if (current.getDuration() < effect.getDuration()) {
                    clone.addEffect(new MobEffectInstance(effect));
                }
                continue;
            }
            if (current != null) {
                clone.removeEffect(effect.getEffect());
            }
            clone.addEffect(new MobEffectInstance(effect));
            stillBorrowed.add(id);
        }

        if (stillBorrowed.isEmpty()) {
            tag.remove(BORROWED_TAG);
        } else {
            ListTag list = new ListTag();
            for (ResourceLocation id : stillBorrowed) {
                list.add(StringTag.valueOf(id.toString()));
            }
            tag.put(BORROWED_TAG, list);
        }
    }

    /** Records an effect copied at spawn as borrowed from the caster, so the mirror can remove it later. */
    public static void markBorrowed(ShadowCloneEntity clone, MobEffectInstance effect) {
        ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(effect.getEffect());
        if (id == null) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        ListTag stored = tag.getList(BORROWED_TAG, Tag.TAG_STRING);
        for (int i = 0; i < stored.size(); i++) {
            if (id.toString().equals(stored.getString(i))) {
                return;
            }
        }
        ListTag list = stored.copy();
        list.add(StringTag.valueOf(id.toString()));
        tag.put(BORROWED_TAG, list);
    }

    /** Ticks between effect handovers: once a second keeps mode entry/exit close to the caster. */
    public static final int EFFECT_INTERVAL = 20;

    /** Ticks between aura frames, matched to the eye auras drawn around a player. */
    public static final int AURA_INTERVAL = 6;

    // ---------------------------------------------------------------------------------------------
    // The copy's guard: what the caster's defensive stances are worth to a body with one point of
    // health. A clone does not have the caster's pool, so the stances are turned into a small pool of
    // its own that a blow has to eat through before the copy pops.
    // ---------------------------------------------------------------------------------------------

    /** Persistent key of the guard a copy wears while the caster keeps a defensive stance up. */
    public static final String GUARD_TAG = "narutoaddon:clone_guard";

    /** How often the body is recomputed and mended, in ticks. */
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
     * and so on down to the bare chakra shell.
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
     * The eight gates are the one stance whose body is a body: speed, resistance and a hand like a
     * hammer. They were missing from this table, so the loudest shell on the field belonged to the
     * frailest copy. Each open gate is worth its own slice of body, growing with the technique.
     */
    private static final float GATE_GUARD = 2.5f;
    private static final float GATE_GUARD_MASTERY = 1.5f;

    private static final float SAGE_MODE_GUARD = 10.0f;
    private static final float SAGE_MODE_GUARD_MASTERY = 8.0f;
    private static final float CURSE_SEAL_ONE_GUARD = 4.0f;
    private static final float CURSE_SEAL_ONE_GUARD_MASTERY = 4.0f;
    private static final float CURSE_SEAL_TWO_GUARD = 8.0f;
    private static final float CURSE_SEAL_TWO_GUARD_MASTERY = 8.0f;
    /** A flat six points of armour, so a flat six points of body. */
    private static final float OUTER_ARMOR_GUARD = 6.0f;

    /**
     * What the outer shell is worth to a copy's guard. The caster's shell halves a blow and returns
     * the whole of it to the striker; a copy has no hand to return it with and wears a thinner echo
     * of the same shell, so it keeps the softer reduction it was priced at.
     */
    private static final float OUTER_ARMOR_CLONE_MULTIPLIER = 0.8f;

    /** The will lends forty points of life; a copy carries half of that as its body. */
    private static final float OTSUTSUKI_WILL_GUARD = 20.0f;

    /**
     * How much of the second-strongest stance a copy also carries. One stance is the guard; a second
     * one worn over it is worth a share, so a caster who stacks the cloaks the canon stacks gets a
     * tougher copy without turning one clone into a wall of free health.
     */
    private static final float SECOND_STANCE_SHARE = 0.40f;

    /** Share of the guard that mends per beat while the stance stays up. */
    private static final float GUARD_REGEN_SHARE = 0.25f;

    /**
     * How much guard a worn Regeneration is worth per beat, as a share of the guard, per amplifier
     * above zero. The effect used to do nothing for a copy - one point of health has nothing to heal
     * - so the mending is put into the body instead, which is what the guard is.
     */
    private static final float REGENERATION_GUARD_SHARE = 0.35f;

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
                ToggleState.isActive(data, SixPathsModeAbility.ID)
                        || SixPathsModeAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.SIX_PATHS_MODE.get(),
                                SIX_PATHS_GUARD, SIX_PATHS_GUARD_MASTERY) : 0.0f,
                ToggleState.isActive(data, PerfectCloakAbility.ID)
                        || PerfectCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.PERFECT_CLOAK.get(),
                                PERFECT_CLOAK_GUARD, PERFECT_CLOAK_GUARD_MASTERY) : 0.0f,
                ToggleState.isActive(data, TailedCloakAbility.ID)
                        || TailedCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.TAILED_CLOAK.get(),
                                TAILED_CLOAK_GUARD, TAILED_CLOAK_GUARD_MASTERY) : 0.0f,
                ToggleState.isActive(data, DividedCloakAbility.ID)
                        || DividedCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.DIVIDED_CLOAK.get(),
                                DIVIDED_CLOAK_GUARD, DIVIDED_CLOAK_GUARD_MASTERY) : 0.0f,
                ToggleState.isActive(data, ChakraCloakAbility.ID)
                        || ChakraCloakAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.CHAKRA_CLOAK.get(),
                                CHAKRA_CLOAK_GUARD, CHAKRA_CLOAK_GUARD_MASTERY) : 0.0f,
                ToggleState.isActive(data, LightningModeAbility.ID)
                        || LightningModeAbility.isActive(caster)
                        ? masteryGuard(data, NarutoAbilities.LIGHTNING_MODE.get(),
                                LIGHTNING_MODE_GUARD, LIGHTNING_MODE_GUARD_MASTERY) : 0.0f,
                // The gates are counted rather than toggled, so the body they lend grows per gate.
                data != null && data.getGateCount() > 0
                        ? data.getGateCount() * masteryGuard(data, NarutoAbilities.EIGHT_GATES.get(),
                                GATE_GUARD, GATE_GUARD_MASTERY) : 0.0f,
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
     * Brings the copy's body in step with the caster's stances: the guard is mended towards the new
     * maximum while a stance holds and is dropped the moment the caster switches the last one off,
     * while the attributes and the step the copy walks with follow the same stances.
     */
    public static void maintainBody(ShadowCloneEntity clone) {
        refreshGuard(clone);
        INinjaData data = dataOf(clone);
        Player caster = casterOf(clone);
        clone.setMaxUpStep(clone instanceof ImpurePlayerEntity || caster == null
                ? stepHeight(data) : ModeStepAssist.stepHeight(caster, data));
        applyAttributes(clone, data);
        syncEyeCapacity(clone, data);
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
        float mend = max * GUARD_REGEN_SHARE;
        MobEffectInstance regeneration = clone.getEffect(MobEffects.REGENERATION);
        if (regeneration != null) {
            // A copy has one point of health, so Regeneration has nothing to heal. The body it is
            // wearing is the guard, so that is what the mending is put into. The curse seal's price
            // is the same on a copy as on its caster: the flesh does not close properly.
            float factor = 1.0f + regeneration.getAmplifier();
            mend += max * REGENERATION_GUARD_SHARE * factor * healingFactor(clone);
        }
        tag.putFloat(GUARD_TAG, Math.min(max, current + mend));
    }

    /** How much of any mending reaches the body: the curse seals slow it, as they do for a player. */
    private static float healingFactor(ShadowCloneEntity clone) {
        INinjaData data = dataOf(clone);
        if (ToggleState.isActive(data, CurseSealTwoAbility.ID)) {
            return CurseSealTwoAbility.healingFactor(data);
        }
        if (ToggleState.isActive(data, CurseSealOneAbility.ID)) {
            return CurseSealOneAbility.healingFactor(data);
        }
        return 1.0f;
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

    // ---------------------------------------------------------------------------------------------
    // Step assist. A copy is not a player: it does not tap jump, it walks its path. Following a
    // caster over a wall of blocks therefore meant a dozen little hops, and under the great modes -
    // where the caster simply strides up - the copy fell behind. The stances raise its step instead.
    // ---------------------------------------------------------------------------------------------

    /** How high a copy steps right now, read off the caster's stances. Shared with the caster. */
    public static float stepHeight(INinjaData data) {
        return ModeStepAssist.stepHeight(data);
    }

    // ---------------------------------------------------------------------------------------------
    // Attributes: the modes a player wears as an attribute rather than an effect. Effects are shared
    // on the slower beat, but an attribute must be written onto the copy itself.
    // ---------------------------------------------------------------------------------------------

    private static final UUID GATE_ATTACK_ID = UUID.fromString("6f1b2d94-3a7c-4e51-9b0d-c2e84a7f5631");
    private static final UUID MODE_HASTE_ID = UUID.fromString("0e7c5a1d-4b3f-4c62-8d91-6f2a5e3b7c04");
    private static final UUID WILL_ATTACK_ID = UUID.fromString("1c9e4b73-58d2-4a6f-b09e-7d3a5c21f8e4");
    private static final UUID WILL_SPEED_ID = UUID.fromString("8a2d5f61-9c34-4b7e-a1d8-0e6f3c94b275");
    private static final UUID LIGHTNING_SPEED_ID = UUID.fromString("4d7a1e93-6b28-4c05-8f7a-2e9d1b6c3a58");
    private static final UUID FORM_ATTACK_ID = UUID.fromString("2b6d9f14-8e25-4c73-b1a0-5f3c7d9e2a86");

    /** Lightning mode's pace, from half to double at full mastery, in steps. */
    private static final double LIGHTNING_SPEED_MIN = 0.5d;
    private static final double LIGHTNING_SPEED_MAX = 2.0d;
    private static final double LIGHTNING_SPEED_STEP = 0.05d;

    private static void applyAttributes(ShadowCloneEntity clone, INinjaData data) {
        AttributeInstance attack = clone.getAttribute(Attributes.ATTACK_DAMAGE);
        AttributeInstance speed = clone.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeInstance attackSpeed = clone.getAttribute(Attributes.ATTACK_SPEED);
        if (data == null) {
            clearModifier(attack, GATE_ATTACK_ID);
            clearModifier(attack, WILL_ATTACK_ID);
            clearModifier(attack, FORM_ATTACK_ID);
            clearModifier(speed, WILL_SPEED_ID);
            clearModifier(speed, LIGHTNING_SPEED_ID);
            clearModifier(attackSpeed, MODE_HASTE_ID);
            return;
        }
        // The copy inherits the caster's whole summed bonus, not a per-stance copy of it: the
        // same caps and the same skill-tree nodes a player gets, on the clone's four-swing base.
        setModifier(attackSpeed, MODE_HASTE_ID, "narutoaddon:clone_mode_haste",
                ModeHasteRules.attackSpeedBonus(data), AttributeModifier.Operation.ADDITION);
        // Eight gates: a hand like a hammer, the same percentage of base damage the caster's own
        // attribute carries (a MULTIPLY_TOTAL fraction, not a flat sum).
        setModifier(attack, GATE_ATTACK_ID, "narutoaddon:clone_gates",
                EightGatesAbility.meleeDamageFraction(data), AttributeModifier.Operation.MULTIPLY_TOTAL);
        // Otsutsuki will: pace only. Damage now comes from the mode-wide percent in ModePower, which
        // is applied to the clone's blows through its caster; the flat attack points are gone.
        boolean will = ToggleState.isActive(data, OtsutsukiWillAbility.ID);
        setModifier(attack, WILL_ATTACK_ID, "narutoaddon:clone_will_damage",
                0.0d, AttributeModifier.Operation.ADDITION);
        setModifier(speed, WILL_SPEED_ID, "narutoaddon:clone_will_speed",
                will ? OtsutsukiWillAbility.movementSpeedBonus(data) : 0.0d,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        // The Truth-Seeking form is the other auxiliary layer: its damage is the configured percent
        // in ModePower, not a flat sum on the copy's attribute.
        setModifier(attack, FORM_ATTACK_ID, "narutoaddon:clone_gudodama_form",
                0.0d, AttributeModifier.Operation.ADDITION);
        // Lightning mode: the charge in the copy's legs, in the same steps as the caster's.
        double lightning = 0.0d;
        if (ToggleState.isActive(data, LightningModeAbility.ID)) {
            double mastery = Mastery.level(data, NarutoAbilities.LIGHTNING_MODE.get());
            lightning = LIGHTNING_SPEED_MIN + (LIGHTNING_SPEED_MAX - LIGHTNING_SPEED_MIN) * mastery;
            lightning = Math.round(lightning / LIGHTNING_SPEED_STEP) * LIGHTNING_SPEED_STEP;
        }
        setModifier(speed, LIGHTNING_SPEED_ID, "narutoaddon:clone_lightning_speed",
                lightning, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    private static void setModifier(AttributeInstance attribute, UUID id, String name, double amount,
                                    AttributeModifier.Operation operation) {
        if (attribute == null) {
            return;
        }
        AttributeModifier existing = attribute.getModifier(id);
        if (amount <= 0.0d) {
            clearModifier(attribute, id);
            return;
        }
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0e-4d) {
            return;
        }
        if (existing != null) {
            attribute.removeModifier(id);
        }
        attribute.addTransientModifier(new AttributeModifier(id, name, amount, operation));
    }

    private static void clearModifier(AttributeInstance attribute, UUID id) {
        if (attribute != null && attribute.getModifier(id) != null) {
            attribute.removeModifier(id);
        }
    }

    /**
     * The Rinnegan's capacity is part of the body the eye is worn on, so a copy made before the eye
     * was opened grows with it afterwards: the copy's pool follows half of the caster's, never down.
     * Without this the eye's sixty points of chakra only reached copies summoned after it was open,
     * which made the same technique give a different copy depending on the order of two keys.
     */
    private static void syncEyeCapacity(ShadowCloneEntity clone, INinjaData data) {
        Player caster = clone.getOwner();
        if (caster == null || data == null || !RinneganAbility.isActive(data)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(ShadowCloneEntity.MAX_CHAKRA_TAG)) {
            return;
        }
        float target = Math.max(1.0f, data.getMaxChakra() * ShadowCloneEntity.RESOURCE_SHARE);
        float max = tag.getFloat(ShadowCloneEntity.MAX_CHAKRA_TAG);
        if (target <= max + 0.5f) {
            return;
        }
        tag.putFloat(ShadowCloneEntity.MAX_CHAKRA_TAG, target);
        tag.putFloat(ShadowCloneEntity.CHAKRA_TAG,
                Math.min(target, tag.getFloat(ShadowCloneEntity.CHAKRA_TAG) + (target - max)));
    }

    // ---------------------------------------------------------------------------------------------
    // What the caster's modes are worth to a blow the copy takes. All of it is server side, and all of
    // it happens before the guard is spent, so the body the stance lends is what absorbs the hit.
    // ---------------------------------------------------------------------------------------------

    /** Per copy: game time at which the Sharingan can read another blow for it. */
    private static final String READ_TAG = "narutoaddon:clone_sharingan_read";

    /** How long the eye needs between two reads for a copy. Mirrors {@code SharinganEvents}. */
    private static final int READ_COOLDOWN = 100;

    /** Per copy: game time at which the Senrigan can foresee another blow away. */
    private static final String SENRIGAN_READ_TAG = "narutoaddon:clone_senrigan_read";
    private static final int SENRIGAN_READ_COOLDOWN = 160;

    /** Per copy: game time at which Kamui phasing can let another blow pass through. */
    private static final String KAMUI_PHASE_TAG = "narutoaddon:clone_kamui_phase";
    private static final int KAMUI_PHASE_COOLDOWN = 120;

    /** Per attacker: stacks of that attacker's style the copy has been shown. */
    private static final String ADAPT_PREFIX = "narutoaddon:clone_adapt_";
    private static final String ADAPT_TICK_PREFIX = "narutoaddon:clone_adapt_tick_";
    private static final int ADAPT_WINDOW = 40;
    private static final int ADAPT_MAX_STACKS = 5;
    private static final float ADAPT_PER_STACK = 0.03f;

    /** The charge's answer to a body that touched the copy, once a second. */
    private static final String ZAP_TAG = "narutoaddon:clone_zap";
    private static final float ZAP_DAMAGE = 4.0f;
    private static final int ZAP_COOLDOWN = 20;
    private static final double ZAP_RANGE = 4.0d;

    /**
     * Applies everything the caster's modes do to a blow the copy takes, then spends the guard.
     *
     * <p>The order is the player's own: a read first (the eye has already stepped aside), then the
     * learned style, the wheel, the gates' hardening and the outer shell, and only what survives all
     * of that reaches the body - which for a copy is the guard. A blow that empties the guard still
     * goes on to the one point of health behind it.</p>
     */
    public static void mitigateBlow(ShadowCloneEntity clone, LivingHurtEvent event) {
        Player caster = clone.getOwner();
        INinjaData data = dataOf(clone);
        DamageSource source = event.getSource();
        Entity attacker = source.getEntity();
        long now = clone.level().getGameTime();
        CompoundTag tag = clone.getPersistentData();

        // The Sharingan has already read the blow: nothing lands at all. This is the copy's half of
        // the caster's dodge, but a copy has one point of health, so a read that only softened the
        // hit would still pop it.
        if (data != null && attacker != null && attacker != clone
                && SharinganAbility.isActive(data) && tag.getLong(READ_TAG) <= now) {
            float readAmount = event.getAmount();
            tag.putLong(READ_TAG, now + READ_COOLDOWN);
            CloneExtendedArts.rememberSharinganStyle(clone, attacker, now);
            showRead(clone, attacker);
            echoRead(clone, caster, source, readAmount);
            event.setCanceled(true);
            return;
        }

        // The Senrigan sees the blow a moment before it lands: a copy can let one foreseen hit
        // slip off it every eight seconds, with the same read visual as the Sharingan but a longer
        // recovery, so the two eyes feel different rather than being copies of one another.
        if (data != null && attacker != null && attacker != clone
                && SenriganAbility.isActive(data) && tag.getLong(SENRIGAN_READ_TAG) <= now) {
            tag.putLong(SENRIGAN_READ_TAG, now + SENRIGAN_READ_COOLDOWN);
            CloneExtendedArts.markSenriganDeath(clone, attacker, now);
            showRead(clone, attacker);
            event.setCanceled(true);
            return;
        }

        // While the caster wears the Kamui phase, a copy can let one blow pass through it every
        // six seconds: it slips half out of phase instead of popping.
        if (data != null && attacker != null && attacker != clone
                && KamuiPhaseAbility.isActive(data) && tag.getLong(KAMUI_PHASE_TAG) <= now) {
            tag.putLong(KAMUI_PHASE_TAG, now + KAMUI_PHASE_COOLDOWN);
            showPhaseDodge(clone, attacker);
            event.setCanceled(true);
            return;
        }

        // Chakra cloak: one tentacle catches a blow every three seconds for a few points of chakra.
        if (data != null && CloneExtendedArts.tryChakraCloakBlock(clone, data, now)) {
            event.setCanceled(true);
            return;
        }

        // Dharma-eye small form: the shrunken body slips out of the way of some blows.
        if (data != null && CloneExtendedArts.isDharmaSmall(clone, now)
                && clone.getRandom().nextFloat() < 0.15f) {
            CloneExtendedArts.showDharmaDodge(clone);
            event.setCanceled(true);
            return;
        }

        float amount = event.getAmount();
        if (data != null && SharinganAbility.isActive(data) && attacker != null
                && CloneExtendedArts.matchesSharinganStyle(clone, attacker, now)) {
            amount *= 0.90f;
        }
        if (data != null && SharinganAbility.isActive(data) && attacker != null && attacker != clone) {
            amount *= adaptFactor(clone, attacker, now);
        }
        // Tenseigan chakra mode: the copy wears the same reduced incoming damage as its caster.
        if (data != null && TenseiganAbility.isActive(data)) {
            amount *= 0.75f;
        }
        // Otsutsuki Will refuses its share of every blow, and the Dharma Eye shrinks part of it.
        if (data != null && OtsutsukiWillAbility.isActive(data)) {
            amount *= OtsutsukiWillAbility.incomingDamageFactor(data);
        }
        if (data != null && DharmaEyeAbility.isActive(data)) {
            amount *= 0.90f;
        }
        if (data != null && hasDharmaWheel(data)) {
            DharmaWheel.recordHit(clone, source, DharmaEyeAbility.adaptationWindowTicks(data));
            if (DharmaWheel.isAdapted(clone, source)) {
                amount *= 0.5f;
            }
        }
        if (data != null && data.getGateCount() >= 6) {
            amount *= EightGatesAbility.extraDamageFactor(data.getGateCount());
        }
        if (ToggleState.isActive(data, OuterPathArmorAbility.ID)) {
            amount *= OUTER_ARMOR_CLONE_MULTIPLIER;
        }
        // The Truth-Seeking shape swallows its share of the blow before the copy's body does.
        if (data != null && GudodamaFormAbility.isActive(data)) {
            amount *= GudodamaFormAbility.incomingDamageFactor(data);
        }
        if (caster != null && data != null && ToggleState.isActive(data, LightningModeAbility.ID)) {
            answerWithCharge(clone, caster, source, now);
        }

        float guard = guardOf(clone);
        if (guard > 0.0f) {
            float absorbed = Math.min(guard, amount);
            if (absorbed > 0.0f) {
                spendGuard(clone, absorbed);
                amount -= absorbed;
                if (clone.level() instanceof ServerLevel level) {
                    level.sendParticles(ParticleTypes.ENCHANT,
                            clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                            8, 0.3d, 0.35d, 0.3d, 0.02d);
                    level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                            SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.35f, 1.4f);
                }
            }
        }
        event.setAmount(Math.max(0.0f, amount));
    }

    /** @return whether the caster has trained the Wheel of Dharma, so the copy carries one too. */
    private static boolean hasDharmaWheel(INinjaData data) {
        return SkillTree.hasUnlock(data.getSkillData().getUnlocked(), "mechanic:dharma_wheel");
    }

    /** The same hand hitting the same body inside one window is a style the eye has already seen. */
    private static float adaptFactor(ShadowCloneEntity clone, Entity attacker, long now) {
        CompoundTag tag = clone.getPersistentData();
        String id = attacker.getStringUUID();
        String stacksKey = ADAPT_PREFIX + id;
        String tickKey = ADAPT_TICK_PREFIX + id;
        boolean sameWindow = now - tag.getLong(tickKey) <= ADAPT_WINDOW;
        int stacks = sameWindow ? Math.min(ADAPT_MAX_STACKS, tag.getInt(stacksKey) + 1) : 1;
        tag.putInt(stacksKey, stacks);
        tag.putLong(tickKey, now);
        return 1.0f - ADAPT_PER_STACK * stacks;
    }

    /** The lightning mode's answer: whoever lands a bare blow on the copy is shocked back. */
    private static void answerWithCharge(ShadowCloneEntity clone, Player caster, DamageSource source, long now) {
        Entity attacker = source.getEntity();
        if (!(attacker instanceof LivingEntity living) || living == clone) {
            return;
        }
        if (source.getDirectEntity() != living) {
            return;
        }
        if (living.distanceToSqr(clone) > ZAP_RANGE * ZAP_RANGE) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        if (tag.getLong(ZAP_TAG) > now) {
            return;
        }
        tag.putLong(ZAP_TAG, now + ZAP_COOLDOWN);
        KillCredit.creditHelper(clone, living);
        living.hurt(clone.damageSources().magic(),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(dataOf(clone), ZAP_DAMAGE));
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    living.getX(), living.getY() + living.getBbHeight() * 0.6d, living.getZ(),
                    20, 0.3d, 0.4d, 0.3d, 0.1d);
            level.playSound(null, living, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.5f, 1.6f);
        }
    }

    /** Share of the read blow the Sharingan copy throws back at a living melee attacker. */
    private static final float ECHO_SHARE = 0.5f;

    /**
     * Echo of a read blow: a living body that swung into the Sharingan copy takes half of the
     * read blow back with the same damage type. Only real melee blows with a body behind them are
     * answered - an arrow, the caster's own hand and anybody on the caster's side are left alone.
     */
    private static void echoRead(ShadowCloneEntity clone, Player caster, DamageSource source,
                                 float readAmount) {
        if (!(source.getDirectEntity() instanceof LivingEntity attacker) || attacker == clone) {
            return;
        }
        if (source.getEntity() != attacker || !attacker.isAlive()) {
            return;
        }
        if (caster != null && (attacker == caster || Friends.isOwnSide(caster, attacker))) {
            return;
        }
        if (attacker instanceof ShadowCloneEntity other && caster != null && other.isOwnedBy(caster)) {
            return;
        }
        float echo = readAmount * ECHO_SHARE;
        if (echo <= 0.0f) {
            return;
        }
        boolean hit = attacker.hurt(new DamageSource(source.typeHolder(), clone, clone), echo);
        if (hit && clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT,
                    attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.5d,
                    attacker.getZ(), 10, 0.3d, 0.3d, 0.3d, 0.05d);
            level.sendParticles(ParticleTypes.ENCHANT, clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.65d, clone.getZ(),
                    4, 0.3d, 0.3d, 0.3d, 0.02d);
            level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(),
                    SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.6f, 1.2f);
        }
        if (hit) {
            WorkerTrace.event(clone, "EYE_ECHO",
                    "target=" + attacker.getName().getString()
                            + " amount=" + String.format(Locale.ROOT, "%.1f", echo));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The Eight Gates' last gift: a copy that falls with every gate open leaves a short shockwave.
    // ---------------------------------------------------------------------------------------------

    private static final double GATE_SHOCKWAVE_RADIUS = 5.0d;
    private static final float GATE_SHOCKWAVE_DAMAGE = 8.0f;
    private static final float GATE_SHOCKWAVE_DAMAGE_PER_MASTERY = 8.0f;

    /**
     * Called on the server when a copy dies. With all eight gates open on the caster the copy's
     * body is a knot of released chakra, so falling releases a short shockwave around it: nearby
     * enemies are hurt (mastery-scaled) and thrown back, credited to the copy.
     */
    public static void onCloneDeath(ShadowCloneEntity clone, DamageSource source) {
        if (clone == null || clone.level().isClientSide
                || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData data = dataOf(clone);
        if (data == null || data.getGateCount() < EightGatesAbility.MAX_GATES) {
            return;
        }
        Player caster = clone.getOwner();
        float mastery = Mastery.level(data, NarutoAbilities.EIGHT_GATES.get());
        float damage = ChakraScaling.scaleFlat(data,
                GATE_SHOCKWAVE_DAMAGE + GATE_SHOCKWAVE_DAMAGE_PER_MASTERY * mastery);
        double push = Math.min(1.2d, 0.9d + 0.3d * mastery);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(GATE_SHOCKWAVE_RADIUS),
                target -> target != clone && target.isAlive() && !target.isSpectator()
                        && !(target instanceof Player player
                        && (player.isCreative() || player.isSpectator()))
                        && (caster == null || (target != caster
                        && !Friends.isOwnSide(caster, target)))
                        && (!(target instanceof ShadowCloneEntity other)
                        || caster == null || !other.isOwnedBy(caster)));
        for (LivingEntity target : targets) {
            Vec3 away = target.position().subtract(clone.position());
            away = new Vec3(away.x, 0.0d, away.z);
            if (away.lengthSqr() < 1.0e-4d) {
                double angle = clone.getRandom().nextDouble() * Math.PI * 2.0d;
                away = new Vec3(Math.cos(angle), 0.0d, Math.sin(angle));
            } else {
                away = away.normalize();
            }
            KillCredit.creditHelper(clone, target);
            if (target.hurt(clone.damageSources().magic(), damage) && target.isAlive()) {
                target.push(away.x * push, 0.25d, away.z * push);
                target.hurtMarked = true;
            }
        }
        double y = clone.getY() + clone.getBbHeight() * 0.5d;
        level.sendParticles(ParticleTypes.EXPLOSION, clone.getX(), y, clone.getZ(),
                1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, clone.getX(), y, clone.getZ(),
                12, 1.6d, 0.25d, 1.6d, 0.0d);
        level.sendParticles(ParticleTypes.CLOUD, clone.getX(), y, clone.getZ(),
                16, 1.4d, 0.3d, 1.4d, 0.02d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.2f);
        WorkerTrace.event(clone, "GATE_SHOCKWAVE",
                "targets=" + targets.size()
                        + " radius=" + GATE_SHOCKWAVE_RADIUS
                        + " damage=" + String.format(Locale.ROOT, "%.1f", damage));
    }

    /** The little picture of a read: the copy blurs out of the blow's way. */
    private static void showRead(ShadowCloneEntity clone, Entity attacker) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, clone.getX(),
                clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                3, 0.45d, 0.25d, 0.45d, 0.0d);
        level.sendParticles(ParticleTypes.ENCHANT, clone.getX(),
                clone.getY() + clone.getBbHeight() * 0.65d, clone.getZ(),
                8, 0.35d, 0.35d, 0.35d, 0.03d);
        if (attacker != null) {
            level.sendParticles(ParticleTypes.CRIT,
                    (clone.getX() + attacker.getX()) * 0.5d,
                    (clone.getY() + attacker.getY() + attacker.getBbHeight() * 0.5d) * 0.5d,
                    (clone.getZ() + attacker.getZ()) * 0.5d,
                    6, 0.25d, 0.25d, 0.25d, 0.02d);
        }
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** The Kamui phase's dodge: the copy slips out of phase in a swirl of portal smoke. */
    private static void showPhaseDodge(ShadowCloneEntity clone, Entity attacker) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        double y = clone.getY() + clone.getBbHeight() * 0.5d;
        level.sendParticles(ParticleTypes.PORTAL, clone.getX(), y, clone.getZ(),
                12, 0.35d, 0.45d, 0.35d, 0.02d);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, clone.getX(), y, clone.getZ(),
                6, 0.25d, 0.35d, 0.25d, 0.01d);
        if (attacker != null) {
            level.sendParticles(ParticleTypes.SMOKE,
                    (clone.getX() + attacker.getX()) * 0.5d,
                    (clone.getY() + attacker.getY() + attacker.getBbHeight() * 0.5d) * 0.5d,
                    (clone.getZ() + attacker.getZ()) * 0.5d,
                    6, 0.25d, 0.25d, 0.25d, 0.02d);
        }
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.45f, 1.7f);
    }

    /** Whether a damage source came from a body that acts on a caster's behalf. */
    public static boolean isCasterStrike(LivingEntity attacker, LivingEntity victim) {
        return attacker != null && attacker != victim && (attacker instanceof Player
                || attacker instanceof ShadowCloneEntity);
    }
}
