package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaGuardAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OuterPathArmorAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.NinjaData;
import com.sekwah.narutoaddon.entity.ImpurePlayerEntity;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Mode control for an impure player summon.
 *
 * <p>The revived body keeps the snapshot of the player that was killed: its tree, mastery, scrolls
 * and abilities decide which modes it can enter. Two layers drive those modes. First, whatever the
 * living caster is wearing at the moment is mirrored onto the summon, so the servant follows the
 * owner's stance switches. Second, when the owner is not wearing a mode (or the summon does not
 * have the owner's mode), the summon enters the modes, gates and sage state its captured self had
 * unlocked, on its own, once it is in a fight. Every activation still goes through the summon's
 * own cooldown, exactly like a clone's arts, even though its chakra is endless.</p>
 */
public final class ImpurePlayerModes {

    /** Mutable per-entity state; not saved because it is rebuilt from the snapshot and owner. */
    public static final class State {
        public final Set<ResourceLocation> autoModes = new HashSet<>();
        public int autoGates;
        public boolean autoSage;
        public long autoHoldUntil;
    }

    /** How long an auto-entered mode lingers after the summon's last fight tick. */
    private static final int AUTO_HOLD_TICKS = 80;

    /** Fallback cooldown for a mode whose ability does not declare one of its own. */
    private static final int DEFAULT_MODE_COOLDOWN = 100;

    private static final String COOLDOWN_PREFIX = "mode:";

    /** Eyes are mutually exclusive; the order is the fallback preference when auto-entering one. */
    private static final List<ResourceLocation> EYES = List.of(
            TenseiganAbility.ID,
            RinneganAbility.ID,
            DharmaEyeAbility.ID,
            SenriganAbility.ID,
            SharinganAbility.ID,
            ByakuganAbility.ID);

    /** Body modes that can be worn together, or at least that the captured player could wear. */
    private static final List<ResourceLocation> MODES = List.of(
            SixPathsModeAbility.ID,
            PerfectCloakAbility.ID,
            TailedCloakAbility.ID,
            DividedCloakAbility.ID,
            ChakraCloakAbility.ID,
            LightningModeAbility.ID,
            CurseSealTwoAbility.ID,
            CurseSealOneAbility.ID,
            SusanooKagutsuchiAbility.ID,
            SusanooAbility.ID,
            OtsutsukiWillAbility.ID,
            OuterPathArmorAbility.ID,
            GudodamaFormAbility.ID,
            GudodamaGuardAbility.ID,
            KamuiPhaseAbility.ID);

    private static final List<ResourceLocation> ALL_TOGGLES = combine();

    private ImpurePlayerModes() {
    }

    private static List<ResourceLocation> combine() {
        List<ResourceLocation> all = new ArrayList<>(EYES.size() + MODES.size());
        all.addAll(EYES);
        all.addAll(MODES);
        return List.copyOf(all);
    }

    /** Resets the state after a snapshot is loaded; modes start off until mirrored or entered in a fight. */
    public static void reset(State state) {
        if (state == null) {
            return;
        }
        state.autoModes.clear();
        state.autoGates = 0;
        state.autoSage = false;
        state.autoHoldUntil = 0L;
    }

    /**
     * Brings the snapshot's clean state in line with the owner's active modes and the summon's own
     * unlocked modes. Called every few ticks on the server.
     */
    public static void update(ImpurePlayerEntity entity, NinjaData data, State state) {
        if (entity == null || data == null || state == null || entity.level().isClientSide) {
            return;
        }
        long now = entity.level().getGameTime();
        Player caster = entity.getOwner();
        INinjaData ownerData = caster == null ? null
                : caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);

        Set<ResourceLocation> mirrored = new HashSet<>();
        int mirroredGates = 0;
        boolean mirroredSage = false;
        if (ownerData != null) {
            for (ResourceLocation id : ALL_TOGGLES) {
                if (ToggleState.isActive(ownerData, id) && AbilityUnlocks.isUnlocked(data, id)) {
                    mirrored.add(id);
                }
            }
            if (ownerData.getGateCount() > 0
                    && AbilityUnlocks.isUnlocked(data, NarutoAbilities.EIGHT_GATES.getId())) {
                mirroredGates = Math.min(EightGatesAbility.MAX_GATES, ownerData.getGateCount());
            }
            mirroredSage = ownerData.isSageMode()
                    && AbilityUnlocks.isUnlocked(data, SageModeAbility.ID);
        }

        LivingEntity target = entity.getTarget();
        boolean inCombat = target != null && target.isAlive();
        if (inCombat) {
            state.autoHoldUntil = now + AUTO_HOLD_TICKS;
        }
        boolean holdAuto = now <= state.autoHoldUntil;

        if (holdAuto) {
            enterAutoModes(entity, data, state, mirrored, mirroredGates, mirroredSage);
        } else {
            state.autoModes.clear();
            state.autoGates = 0;
            state.autoSage = false;
        }

        Set<ResourceLocation> desired = new HashSet<>(mirrored);
        desired.addAll(state.autoModes);
        keepOneEye(desired, mirrored);

        int gates = mirroredGates > 0 ? mirroredGates : state.autoGates;
        boolean sage = mirroredSage || state.autoSage;

        Set<ResourceLocation> current = data.getToggleAbilityData().getAbilitiesHashSet();
        if (!current.equals(desired)) {
            current.clear();
            current.addAll(desired);
        }
        if (data.getGateCount() != gates) {
            data.setGateCount(gates);
        }
        if (data.isSageMode() != sage) {
            data.setSageMode(sage);
        }
    }

    private static void enterAutoModes(ImpurePlayerEntity entity, NinjaData data, State state,
                                       Set<ResourceLocation> mirrored, int mirroredGates,
                                       boolean mirroredSage) {
        // One eye at a time: if the caster is wearing one, that one wins; otherwise the strongest
        // eye in the captured build is entered once its cooldown is ready.
        boolean mirroredEye = hasEye(mirrored);
        boolean autoEye = hasEye(state.autoModes);
        if (!mirroredEye && !autoEye) {
            for (ResourceLocation eye : EYES) {
                if (AbilityUnlocks.isUnlocked(data, eye) && ready(entity, eye)) {
                    state.autoModes.add(eye);
                    markUsed(entity, eye);
                    break;
                }
            }
        }
        if (mirroredEye) {
            state.autoModes.removeIf(ImpurePlayerModes::isEye);
        }

        for (ResourceLocation id : MODES) {
            if (mirrored.contains(id) || state.autoModes.contains(id)) {
                continue;
            }
            if (AbilityUnlocks.isUnlocked(data, id) && ready(entity, id)) {
                state.autoModes.add(id);
                markUsed(entity, id);
            }
        }

        ResourceLocation eightGatesId = NarutoAbilities.EIGHT_GATES.getId();
        if (mirroredGates == 0 && state.autoGates == 0
                && AbilityUnlocks.isUnlocked(data, eightGatesId)
                && ready(entity, eightGatesId)) {
            int max = EightGatesAbility.maxGates(data);
            if (max > 0) {
                state.autoGates = Math.min(EightGatesAbility.MAX_GATES, max);
                markUsed(entity, eightGatesId);
            }
        }
        if (!mirroredSage && !state.autoSage
                && AbilityUnlocks.isUnlocked(data, SageModeAbility.ID)
                && ready(entity, SageModeAbility.ID)) {
            state.autoSage = true;
            markUsed(entity, SageModeAbility.ID);
        }
    }

    private static void keepOneEye(Set<ResourceLocation> desired, Set<ResourceLocation> mirrored) {
        ResourceLocation keep = null;
        for (ResourceLocation eye : EYES) {
            if (mirrored.contains(eye)) {
                keep = eye;
                break;
            }
        }
        if (keep == null) {
            for (ResourceLocation eye : EYES) {
                if (desired.contains(eye)) {
                    keep = eye;
                    break;
                }
            }
        }
        ResourceLocation finalKeep = keep;
        desired.removeIf(id -> isEye(id) && !id.equals(finalKeep));
    }

    private static boolean hasEye(Set<ResourceLocation> ids) {
        for (ResourceLocation id : ids) {
            if (isEye(id)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEye(ResourceLocation id) {
        return EYES.contains(id);
    }

    private static boolean ready(ShadowCloneEntity entity, ResourceLocation id) {
        return CloneCooldowns.ready(entity, COOLDOWN_PREFIX + id.getPath());
    }

    private static void markUsed(ShadowCloneEntity entity, ResourceLocation id) {
        int cooldown = DEFAULT_MODE_COOLDOWN;
        Ability ability = NarutoAbilities.byId(id);
        if (ability instanceof Ability.Cooldown timed && timed.getCooldown() > 0) {
            cooldown = timed.getCooldown();
        }
        CloneCooldowns.set(entity, COOLDOWN_PREFIX + id.getPath(), cooldown);
    }

    /**
     * Applies the short-lived potion boons the active modes stand for, the same way the player's
     * mode upkeep does. Refresh is short so switching a mode off ends it within a second or two.
     */
    public static void applyEffects(LivingEntity entity, @Nullable INinjaData raw) {
        if (entity == null || raw == null || entity.level().isClientSide) {
            return;
        }
        INinjaData data = raw;
        int duration = 35;
        if (ToggleState.isActive(data, ChakraCloakAbility.ID)) {
            keep(entity, MobEffects.MOVEMENT_SPEED, 1, duration);
            keep(entity, MobEffects.DAMAGE_RESISTANCE, 0, duration);
            keep(entity, MobEffects.REGENERATION, 0, duration);
        }
        if (ToggleState.isActive(data, TailedCloakAbility.ID)) {
            keep(entity, MobEffects.MOVEMENT_SPEED, 1, duration);
            keep(entity, MobEffects.JUMP, 0, duration);
        }
        if (ToggleState.isActive(data, PerfectCloakAbility.ID)) {
            keep(entity, MobEffects.MOVEMENT_SPEED, 1, duration);
            keep(entity, MobEffects.DAMAGE_RESISTANCE, 2, duration);
            keep(entity, MobEffects.JUMP, 1, duration);
            keep(entity, MobEffects.REGENERATION, 1, duration);
        }
        if (ToggleState.isActive(data, DividedCloakAbility.ID)) {
            keep(entity, MobEffects.REGENERATION, 0, duration);
        }
        if (ToggleState.isActive(data, CurseSealOneAbility.ID)) {
            keep(entity, MobEffects.MOVEMENT_SPEED, 0, duration);
            keep(entity, MobEffects.DAMAGE_RESISTANCE, 0, duration);
        }
        if (ToggleState.isActive(data, CurseSealTwoAbility.ID)) {
            keep(entity, MobEffects.MOVEMENT_SPEED, 1, duration);
            keep(entity, MobEffects.JUMP, 1, duration);
        }
        if (ToggleState.isActive(data, OtsutsukiWillAbility.ID)) {
            keep(entity, MobEffects.REGENERATION, 0, duration);
        }
        if (data.isSageMode()) {
            float mastery = Mastery.level(data, NarutoAbilities.SAGE_MODE.get());
            keep(entity, MobEffects.MOVEMENT_SPEED, mastery >= 0.5f ? 1 : 0, duration);
            keep(entity, MobEffects.DAMAGE_RESISTANCE, 0, duration);
            keep(entity, MobEffects.JUMP, 0, duration);
        }
        int gates = data.getGateCount();
        if (gates > 0) {
            keep(entity, MobEffects.MOVEMENT_SPEED, Math.max(0, gates - 1), duration);
            keep(entity, MobEffects.JUMP, Math.min(3, gates - 1), duration);
            keep(entity, MobEffects.DAMAGE_RESISTANCE, Math.min(3, gates - 1), duration);
        }
    }

    private static void keep(LivingEntity entity, MobEffect effect, int amplifier, int duration) {
        MobEffectInstance current = entity.getEffect(effect);
        if (current != null && current.getAmplifier() >= amplifier
                && current.getDuration() > duration / 2) {
            return;
        }
        entity.addEffect(new MobEffectInstance(effect, duration, amplifier, false, false, true));
    }
}
