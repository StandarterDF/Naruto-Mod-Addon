package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.AmaterasuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.AsuraMissilesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.BlackRodAbility;
import com.sekwah.narutoaddon.abilities.jutsus.BleedingBladeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraTransferAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ElementalEdgeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.FlameFistAbility;
import com.sekwah.narutoaddon.abilities.jutsus.MountainCollapseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OuterPathChainsAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PalmLanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ShadowGrabAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixtyFourPalmsAbility;
import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.abilities.jutsus.JukenPurgeAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.CloneCombatAI;
import com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator;
import com.sekwah.narutoaddon.entity.ai.CloneTacticalPlanner;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.entity.jutsuprojectile.WaterBulletJutsuEntity;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.weapons.BoneBladeItem;
import com.sekwah.narutoaddon.item.weapons.BoneMultitoolItem;
import com.sekwah.narutoaddon.network.RasenganBroadcast;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Tick-driven part of the adaptive clone kit: stances, bone weapons, thread, shadow hold, Rasengan,
 * water bullets, silence sync, Black Rod, Amaterasu and the Byakugan active arts. Every price is
 * paid from the copy's own chakra/stamina, and every action has a per-copy and squad cooldown.
 */
public final class CloneAdaptiveArts {

    public static final String TAG_FLAME_FIST = "narutoaddon:clone_stance_flame";
    public static final String TAG_WATER_HAND = "narutoaddon:clone_stance_water";
    public static final String TAG_ELEMENTAL_EDGE = "narutoaddon:clone_stance_edge";
    public static final String TAG_BLEEDING_BLADE = "narutoaddon:clone_stance_bleed";

    public static final String TAG_BONE_UNTIL = "narutoaddon:clone_bone_until";
    public static final String TAG_SAVED_WEAPON = "narutoaddon:clone_saved_weapon";

    public static final String TAG_HOLDING_SHADOW = "narutoaddon:clone_holding_shadow";
    public static final String TAG_GRAB_TARGET = "narutoaddon:clone_grab_target";
    public static final String TAG_GRAB_UNTIL = "narutoaddon:clone_grab_until";
    public static final String TAG_FOCUS_TARGET = "narutoaddon:focused_target_uuid";
    public static final String TAG_FOCUS_UNTIL = "narutoaddon:focused_target_until";

    public static final String TAG_THREAD_TARGET = "narutoaddon:clone_thread_target";
    public static final String TAG_THREAD_UNTIL = "narutoaddon:clone_thread_until";

    public static final String TAG_RASENGAN_UNTIL = "narutoaddon:clone_rasengan_until";
    public static final String TAG_RASENGAN_TARGET = "narutoaddon:clone_rasengan_target";

    public static final String TAG_CHAINS_UNTIL = "narutoaddon:clone_chains_until";
    public static final String TAG_CHAINS_TARGETS = "narutoaddon:clone_chains_targets";
    public static final String TAG_TRANSFER_SEAL_UNTIL = "narutoaddon:clone_transfer_seal_until";

    public static final String TAG_CONTROL_IMMUNE_UNTIL = "narutoaddon:clone_control_immune_until";
    public static final String TAG_IZANAGI_LOCK_UNTIL = "narutoaddon:clone_izanagi_lock_until";
    public static final String TAG_SILENCED = "narutoaddon:clone_silenced";

    private static final float FLAME_OPEN_COST = 15.0f;
    private static final float WATER_OPEN_COST = 15.0f;
    private static final float EDGE_OPEN_COST = 5.0f;
    private static final float FLAME_UPKEEP = 0.1f;
    private static final float WATER_UPKEEP = 0.1f;
    private static final float EDGE_UPKEEP = 0.2f;
    private static final float BLEED_UPKEEP = 0.1f;

    private static final int FLAME_TOGGLE_CD = 500;
    private static final int WATER_TOGGLE_CD = 500;
    private static final int EDGE_TOGGLE_CD = 400;
    private static final int BLEED_TOGGLE_CD = 400;

    private static final float BONE_TOOL_COST = 18.0f;
    private static final int BONE_TOOL_CD = 900;
    private static final int BONE_TOOL_SQUAD_CD = 300;
    private static final float CAMELLIA_COST = 15.0f;
    private static final int CAMELLIA_CD = 1200;
    private static final int CAMELLIA_SQUAD_CD = 400;

    private static final float THREAD_PER_TICK = 0.25f;
    private static final int THREAD_DURATION = 40;
    private static final int THREAD_CD = 240;
    private static final int THREAD_SQUAD_CD = 80;

    private static final float GRAB_OPEN_COST = 12.0f;
    private static final float GRAB_PER_TICK = 0.6f;
    private static final int GRAB_DURATION = 80;
    private static final int GRAB_CD = 600;
    private static final int GRAB_SQUAD_CD = 240;

    private static final float RASENGAN_COST = 50.0f;
    private static final int RASENGAN_CHARGE = 20;
    private static final int RASENGAN_CD = 1200;
    private static final int RASENGAN_SQUAD_CD = 500;

    private static final float WATER_BULLET_COST = 15.0f;
    private static final int WATER_BULLET_CD = 700;
    private static final int WATER_BULLET_SQUAD_CD = 160;

    private static final float SILENCE_PER_TICK = 0.2f;

    private static final float BLACK_ROD_COST = 20.0f;
    private static final int BLACK_ROD_CD = 400;
    private static final int BLACK_ROD_SQUAD_CD = 100;

    private static final float AMATERASU_COST = 45.0f;
    private static final int AMATERASU_CD = 1200;
    private static final int AMATERASU_SQUAD_CD = 500;

    private static final float ASURA_COST = 45.0f;
    private static final int ASURA_CD = 400;
    private static final int ASURA_SQUAD_CD = 120;
    private static final double ASURA_RANGE = 24.0d;
    private static final int ASURA_SEEKERS = 3;

    private static final float CHAINS_OPEN_COST = 30.0f;
    private static final float CHAINS_PER_TICK = 0.6f;
    private static final int CHAINS_BASE_DURATION = 80;
    private static final int CHAINS_CD = 500;
    private static final int CHAINS_SQUAD_CD = 160;
    private static final double CHAINS_BASE_RANGE = 16.0d;
    private static final double CHAINS_MAX_RANGE = 20.0d;

    private static final float TRANSFER_SEAL_COST = 12.0f;
    private static final int TRANSFER_SEAL_BASE_DURATION = 200;
    private static final int TRANSFER_SEAL_CD = 600;
    private static final int TRANSFER_SEAL_SQUAD_CD = 200;
    private static final int TRANSFER_SEAL_INTERVAL = 20;
    /** The seal only answers a caster who has fallen below this share of their maximum chakra. */
    private static final float TRANSFER_SEAL_OWNER_LOW_SHARE = 0.25f;

    private static final float PALM_LANCE_COST = 15.0f;
    private static final int PALM_LANCE_CD = 400;
    private static final int PALM_LANCE_SQUAD_CD = 120;
    private static final float PALMS_COST = 12.0f;
    private static final int PALMS_CD = 600;
    private static final int PALMS_SQUAD_CD = 240;
    private static final float COLLAPSE_COST = 22.0f;
    private static final int COLLAPSE_CD = 500;
    private static final int COLLAPSE_SQUAD_CD = 200;
    private static final float PURGE_COST = 18.0f;
    private static final int PURGE_CD = 600;
    private static final int PURGE_SQUAD_CD = 200;

    private CloneAdaptiveArts() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    public static void tick(ShadowCloneEntity clone) {
        if (clone.level().isClientSide || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null || !clone.isAlive()) {
            return;
        }
        long now = level.getGameTime();
        maintainBone(clone, data, now);
        if (clone.isIllusion() || clone.isDecoy()) {
            return;
        }
        if (CloneMindTransfer.tick(clone, owner, data, level, now)) {
            return;
        }
        maintainStances(clone, data, now);
        maintainSilence(clone, owner, data, level, now);
        tickShadowGrab(clone, owner, data, level, now);
        tickThread(clone, data, level, now);
        tickRinneganChains(clone, owner, data, level, now);
        tickTransferSeal(clone, owner, data, level, now);
        tickRasengan(clone, owner, data, level, now);
        CloneEyeTechniques.tickOngoing(clone, owner, data, level, now);
        applyFocusTarget(clone, owner, level, now);
        tryEyeAndPlanActions(clone, owner, data, level, now);
    }

    // ---------------------------------------------------------------------------------------------
    // Bone weapons
    // ---------------------------------------------------------------------------------------------

    private static void maintainBone(ShadowCloneEntity clone, INinjaData data, long now) {
        CompoundTag tag = clone.getPersistentData();
        ItemStack main = clone.getMainHandItem();
        boolean holdingBone = main.getItem() instanceof BoneMultitoolItem
                || main.getItem() instanceof BoneBladeItem;
        if (tag.contains(TAG_BONE_UNTIL)) {
            if (now >= tag.getLong(TAG_BONE_UNTIL) || !holdingBone) {
                restoreSavedWeapon(clone, tag);
                tag.remove(TAG_BONE_UNTIL);
            }
            return;
        }
        if (holdingBone || clone.isMeditating() || data.getGateCount() > 0) {
            return;
        }
        if (CloneTacticalPlanner.tempo(clone) == CloneStyleGenerator.Tempo.SUPPORT) {
            return;
        }
        String weapon = CloneTacticalPlanner.weapon(clone);
        boolean wantCamellia = CloneStyleGenerator.W_CAMELLIA.equals(weapon);
        boolean wantBoneTool = CloneStyleGenerator.W_BONE_TOOL.equals(weapon);
        if (!wantCamellia && !wantBoneTool) {
            return;
        }
        Player owner = clone.getOwner();
        if (wantCamellia) {
            if (!AbilityUnlocks.isUnlocked(data, CamelliaDanceAbility.ID)
                    || !CloneCooldowns.ready(clone, "camellia_dance")
                    || !CloneCooldowns.squadReady(clone, owner, "camellia_dance")
                    || data.getGateCount() > 0
                    || !CloneCooldowns.spendChakra(clone, CAMELLIA_COST)) {
                return;
            }
            saveWeapon(tag, main);
            ItemStack blade = BoneBladeItem.create(Mastery.level(data, CamelliaDanceAbility.ID));
            clone.setItemSlot(EquipmentSlot.MAINHAND, blade);
            tag.putLong(TAG_BONE_UNTIL, now + 200);
            CloneCooldowns.set(clone, "camellia_dance", CAMELLIA_CD);
            CloneCooldowns.setSquad(clone, owner, "camellia_dance", CAMELLIA_SQUAD_CD);
            particles(owner == null ? null : clone, ParticleTypes.CRIT, 12);
            clone.level().playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 0.8f, 1.4f);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=camellia_dance cost=" + CAMELLIA_COST);
            return;
        }
        if (!AbilityUnlocks.isUnlocked(data, id("bone_tools"))
                || !CloneCooldowns.ready(clone, "bone_tools")
                || !CloneCooldowns.squadReady(clone, owner, "bone_tools")
                || !CloneCooldowns.spendChakra(clone, BONE_TOOL_COST)) {
            return;
        }
        float mastery = Mastery.level(data, id("bone_tools"));
        int tier = Math.max(0, Math.min(4, Math.round(mastery * 4.0f)));
        saveWeapon(tag, main);
        ItemStack tool = BoneMultitoolItem.create(tier, BoneMultitoolItem.luckFor(mastery));
        clone.setItemSlot(EquipmentSlot.MAINHAND, tool);
        tag.putLong(TAG_BONE_UNTIL, now + 1200);
        CloneCooldowns.set(clone, "bone_tools", BONE_TOOL_CD);
        CloneCooldowns.setSquad(clone, owner, "bone_tools", BONE_TOOL_SQUAD_CD);
        particles(clone, ParticleTypes.CRIT, 10);
        clone.level().playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 0.7f, 1.1f);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=bone_tools tier=" + tier
                + " cost=" + BONE_TOOL_COST);
    }

    private static void saveWeapon(CompoundTag tag, ItemStack stack) {
        if (stack.isEmpty()) {
            tag.remove(TAG_SAVED_WEAPON);
        } else {
            tag.put(TAG_SAVED_WEAPON, stack.save(new CompoundTag()));
        }
    }

    private static void restoreSavedWeapon(ShadowCloneEntity clone, CompoundTag tag) {
        ItemStack main = clone.getMainHandItem();
        boolean holdingBone = main.getItem() instanceof BoneMultitoolItem
                || main.getItem() instanceof BoneBladeItem;
        if (holdingBone) {
            ItemStack saved = tag.contains(TAG_SAVED_WEAPON)
                    ? ItemStack.of(tag.getCompound(TAG_SAVED_WEAPON)) : ItemStack.EMPTY;
            clone.setItemSlot(EquipmentSlot.MAINHAND, saved);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=bone_restore");
        }
        tag.remove(TAG_SAVED_WEAPON);
    }

    // ---------------------------------------------------------------------------------------------
    // Stances
    // ---------------------------------------------------------------------------------------------

    private static void maintainStances(ShadowCloneEntity clone, INinjaData data, long now) {
        Set<String> desired = CloneTacticalPlanner.desiredStances(clone);
        CompoundTag tag = clone.getPersistentData();
        boolean sword = BladePower.isSword(clone.getMainHandItem())
                || clone.getMainHandItem().getItem() instanceof BoneBladeItem;
        boolean inWater = clone.isInWater() || clone.isUnderWater();
        updateStance(clone, data, tag, desired.contains(CloneStyleGenerator.T_FLAME_FIST),
                TAG_FLAME_FIST, "flame_fist", AbilityUnlocks.isUnlocked(data, FlameFistAbility.ID),
                !inWater, FLAME_OPEN_COST, FLAME_UPKEEP, FLAME_TOGGLE_CD, false, now);
        updateStance(clone, data, tag, desired.contains(CloneStyleGenerator.T_WATER_HAND),
                TAG_WATER_HAND, "water_hand", AbilityUnlocks.isUnlocked(data, WaterHandAbility.ID),
                true, WATER_OPEN_COST, WATER_UPKEEP, WATER_TOGGLE_CD, false, now);
        updateStance(clone, data, tag, desired.contains(CloneStyleGenerator.T_ELEMENTAL_EDGE),
                TAG_ELEMENTAL_EDGE, "elemental_edge",
                AbilityUnlocks.isUnlocked(data, ElementalEdgeAbility.ID)
                        && data.getNatureAffinity() != null && !data.getNatureAffinity().isEmpty(),
                sword, EDGE_OPEN_COST, EDGE_UPKEEP, EDGE_TOGGLE_CD, false, now);
        updateStance(clone, data, tag, desired.contains(CloneStyleGenerator.T_BLEEDING_BLADE),
                TAG_BLEEDING_BLADE, "bleeding_blade",
                AbilityUnlocks.isUnlocked(data, BleedingBladeAbility.ID), sword,
                0.0f, BLEED_UPKEEP, BLEED_TOGGLE_CD, true, now);
    }

    private static void updateStance(ShadowCloneEntity clone, INinjaData data, CompoundTag tag,
                                     boolean wanted, String flag, String id, boolean unlocked,
                                     boolean valid, float openCost, float upkeep, int toggleCd,
                                     boolean stamina, long now) {
        boolean active = tag.getBoolean(flag);
        boolean allowed = wanted && unlocked && valid;
        if (active && !allowed) {
            tag.putBoolean(flag, false);
            CloneCooldowns.set(clone, "toggle_" + id, toggleCd);
            WorkerTrace.event(clone, "CLONE_STANCE", "stance=" + id + " state=off");
            return;
        }
        if (!active && allowed) {
            if (!CloneCooldowns.ready(clone, "toggle_" + id)) {
                return;
            }
            if (openCost > 0.0f && !CloneCooldowns.spendChakra(clone, openCost)) {
                return;
            }
            tag.putBoolean(flag, true);
            CloneCooldowns.set(clone, "toggle_" + id, toggleCd);
            WorkerTrace.event(clone, "CLONE_STANCE", "stance=" + id + " state=on cost=" + openCost);
            return;
        }
        if (active) {
            if (stamina) {
                if (!clone.useCloneStamina(upkeep)) {
                    tag.putBoolean(flag, false);
                }
            } else if (!CloneCooldowns.canPayUpkeep(clone, upkeep)
                    || !clone.useCloneChakra(upkeep)) {
                tag.putBoolean(flag, false);
                WorkerTrace.event(clone, "CLONE_STANCE", "stance=" + id + " state=off reason=reserve");
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Silence
    // ---------------------------------------------------------------------------------------------

    private static void maintainSilence(ShadowCloneEntity clone, Player owner, INinjaData data,
                                        ServerLevel level, long now) {
        CompoundTag tag = clone.getPersistentData();
        boolean ownerSilenced = ToggleStateHelper.isActive(data, "silence");
        boolean nearWarden = !level.getEntitiesOfClass(Warden.class,
                owner.getBoundingBox().inflate(24.0d), Warden::isAlive).isEmpty()
                || !level.getEntitiesOfClass(Warden.class,
                clone.getBoundingBox().inflate(16.0d), Warden::isAlive).isEmpty();
        boolean should = ownerSilenced && nearWarden
                && AbilityUnlocks.isUnlocked(data, id("silence"));
        boolean active = tag.getBoolean(TAG_SILENCED);
        if (should && !active) {
            tag.putBoolean(TAG_SILENCED, true);
            WorkerTrace.event(clone, "SILENCE_SYNC", "state=on");
        } else if (!should && active) {
            tag.putBoolean(TAG_SILENCED, false);
            WorkerTrace.event(clone, "SILENCE_SYNC", "state=off");
        }
        if (tag.getBoolean(TAG_SILENCED)) {
            if (!CloneCooldowns.canPayUpkeep(clone, SILENCE_PER_TICK)
                    || !clone.useCloneChakra(SILENCE_PER_TICK)) {
                tag.putBoolean(TAG_SILENCED, false);
                WorkerTrace.event(clone, "SILENCE_SYNC", "state=off reason=reserve");
            }
        }
    }

    /** Tiny indirection so the planner/arts don't pull the whole ability class for one check. */
    private static final class ToggleStateHelper {
        static boolean isActive(INinjaData data, String path) {
            return com.sekwah.narutoaddon.abilities.ToggleState.isActive(data, id(path));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Shadow hold + squad focus
    // ---------------------------------------------------------------------------------------------

    private static void tickShadowGrab(ShadowCloneEntity clone, Player owner, INinjaData data,
                                       ServerLevel level, long now) {
        CompoundTag tag = clone.getPersistentData();
        if (!tag.getBoolean(TAG_HOLDING_SHADOW)) {
            return;
        }
        LivingEntity target = entityByTag(level, tag, TAG_GRAB_TARGET);
        long until = tag.getLong(TAG_GRAB_UNTIL);
        boolean ok = target instanceof Mob mob && mob.isAlive()
                && clone.distanceToSqr(mob) <= 16.0d * 16.0d && now < until
                && CloneCooldowns.spendChakra(clone, GRAB_PER_TICK);
        if (!ok) {
            stopShadowGrab(clone, owner, level, target, now);
            return;
        }
        Mob mob = (Mob) target;
        clone.getLookControl().setLookAt(mob, 30.0f, 30.0f);
        CompoundTag td = mob.getPersistentData();
        td.putLong(ShadowGrabAbility.UNTIL_TAG, now + 5L);
        td.putString(ShadowGrabAbility.SOURCE_TAG, clone.getStringUUID());
        mob.setNoAi(true);
        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, 6, false, false));
        owner.getPersistentData().putString(TAG_FOCUS_TARGET, mob.getStringUUID());
        owner.getPersistentData().putLong(TAG_FOCUS_UNTIL, now + 35L);
        if (now % 5 == 0 && level.getGameTime() % 5 == 0) {
            Vec3 from = clone.position();
            Vec3 to = mob.position();
            for (int i = 1; i <= 8; i++) {
                Vec3 at = from.add(to.subtract(from).scale(i / 9.0d));
                level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.05d, at.z,
                        1, 0.05d, 0.0d, 0.05d, 0.0d);
            }
        }
    }

    public static void stopShadowGrab(ShadowCloneEntity clone, Player owner, ServerLevel level,
                                      LivingEntity target, long now) {
        CompoundTag tag = clone.getPersistentData();
        tag.putBoolean(TAG_HOLDING_SHADOW, false);
        tag.remove(TAG_GRAB_TARGET);
        tag.remove(TAG_GRAB_UNTIL);
        if (target instanceof Mob mob
                && clone.getStringUUID().equals(mob.getPersistentData()
                .getString(ShadowGrabAbility.SOURCE_TAG))) {
            mob.getPersistentData().remove(ShadowGrabAbility.UNTIL_TAG);
            mob.getPersistentData().remove(ShadowGrabAbility.SOURCE_TAG);
            mob.setNoAi(false);
            mob.getPersistentData().putLong(TAG_CONTROL_IMMUNE_UNTIL, now + 100L);
            mob.getPersistentData().putLong(TAG_FOCUS_UNTIL, 0L);
        }
        if (owner != null && clone.getStringUUID().equals(owner.getPersistentData()
                .getString("narutoaddon:clone_grab_holder"))) {
            owner.getPersistentData().remove("narutoaddon:clone_grab_holder");
            if (now < 0) {
                // reserved
            }
        }
        WorkerTrace.event(clone, "SHADOW_GRAB", "state=off");
    }

    private static void applyFocusTarget(ShadowCloneEntity clone, Player owner, ServerLevel level,
                                         long now) {
        long until = owner.getPersistentData().getLong(TAG_FOCUS_UNTIL);
        if (until <= now) {
            return;
        }
        if (clone.getPersistentData().getBoolean(TAG_HOLDING_SHADOW)) {
            return;
        }
        if (CloneTacticalPlanner.tempo(clone) == CloneStyleGenerator.Tempo.SUPPORT) {
            return;
        }
        String uuid = owner.getPersistentData().getString(TAG_FOCUS_TARGET);
        if (uuid.isEmpty()) {
            return;
        }
        LivingEntity focus = null;
        try {
            var entity = level.getEntity(UUID.fromString(uuid));
            if (entity instanceof LivingEntity living) {
                focus = living;
            }
        } catch (IllegalArgumentException ignored) {
            return;
        }
        if (focus == null || !focus.isAlive() || focus == clone || !clone.canAttack(focus)) {
            return;
        }
        if (clone.distanceToSqr(focus) > 12.0d * 12.0d) {
            return;
        }
        if (clone.getTarget() != focus) {
            clone.setTarget(focus);
            WorkerTrace.event(clone, "FOCUS_TARGET", "target=" + focus.getName().getString());
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Chakra thread
    // ---------------------------------------------------------------------------------------------

    private static void tickThread(ShadowCloneEntity clone, INinjaData data, ServerLevel level,
                                   long now) {
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(TAG_THREAD_TARGET)) {
            return;
        }
        LivingEntity target = entityByTag(level, tag, TAG_THREAD_TARGET);
        long until = tag.getLong(TAG_THREAD_UNTIL);
        boolean ok = target != null && target.isAlive() && now < until
                && clone.distanceToSqr(target) <= 16.0d * 16.0d
                && CloneCooldowns.spendChakra(clone, THREAD_PER_TICK);
        if (!ok) {
            tag.remove(TAG_THREAD_TARGET);
            tag.remove(TAG_THREAD_UNTIL);
            return;
        }
        if (clone.distanceToSqr(target) <= 2.2d * 2.2d) {
            tag.remove(TAG_THREAD_TARGET);
            tag.remove(TAG_THREAD_UNTIL);
            return;
        }
        clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        Vec3 from = clone.getBoundingBox().getCenter();
        Vec3 to = target.getBoundingBox().getCenter();
        Vec3 dir = to.subtract(from);
        if (dir.lengthSqr() > 1.0E-4d) {
            Vec3 pull = dir.normalize().scale(-0.38d);
            target.setDeltaMovement(target.getDeltaMovement().add(pull.x, 0.02d, pull.z));
            target.hurtMarked = true;
        }
        for (int i = 1; i <= 4; i++) {
            Vec3 at = from.add(to.subtract(from).scale(i / 5.0d));
            level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y, at.z,
                    1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Rasengan
    // ---------------------------------------------------------------------------------------------

    private static void tickRasengan(ShadowCloneEntity clone, Player owner, INinjaData data,
                                     ServerLevel level, long now) {
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(TAG_RASENGAN_UNTIL)) {
            return;
        }
        long until = tag.getLong(TAG_RASENGAN_UNTIL);
        LivingEntity target = entityByTag(level, tag, TAG_RASENGAN_TARGET);
        clone.getNavigation().stop();
        Vec3 vel = clone.getDeltaMovement();
        clone.setDeltaMovement(vel.x * 0.3d, Math.min(vel.y, 0.0d), vel.z * 0.3d);
        if (target != null) {
            clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        }
        Vec3 hand = clone.position().add(0.0d, 1.1d, 0.0d);
        level.sendParticles(ParticleTypes.CLOUD, hand.x, hand.y, hand.z,
                2, 0.12d, 0.12d, 0.12d, 0.02d);
        if (now % 5 == 0) {
            level.sendParticles(ParticleTypes.ENCHANT, hand.x, hand.y, hand.z,
                    3, 0.15d, 0.15d, 0.15d, 0.05d);
        }
        if (now < until) {
            // Mirror the clone's 20-tick wind-up onto the player's 60-tick Rasengan curve so the
            // client renderer grows the same model in the copy's hand.
            int elapsed = (int) Math.min(RASENGAN_CHARGE,
                    Math.max(0L, RASENGAN_CHARGE - (until - now) + 1L));
            RasenganBroadcast.tickBody(clone, true, elapsed * 3, 0);
            return;
        }
        tag.remove(TAG_RASENGAN_UNTIL);
        tag.remove(TAG_RASENGAN_TARGET);
        RasenganBroadcast.tickBody(clone, false, 0, 0);
        if (target != null && target.isAlive() && clone.distanceToSqr(target) <= 5.5d * 5.5d
                && clone.hasLineOfSight(target)) {
            float mastery = Mastery.level(data, NarutoAbilities.RASENGAN.get());
            float damage = ChakraScaling.scaleFlat(data, 14.0f + 10.0f * mastery);
            target.hurt(clone.damageSources().magic(), damage);
            Vec3 dir = target.position().subtract(clone.position());
            if (dir.lengthSqr() > 1.0E-4d) {
                dir = dir.normalize();
                target.push(dir.x * 1.2d, 0.35d, dir.z * 1.2d);
                target.hurtMarked = true;
            }
            level.sendParticles(ParticleTypes.EXPLOSION, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.4f);
            KillCredit.creditHelper(clone, target);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=rasengan damage="
                    + String.format(Locale.ROOT, "%.1f", damage));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Plan actions + eye layer
    // ---------------------------------------------------------------------------------------------

    private static void tryEyeAndPlanActions(ShadowCloneEntity clone, Player owner, INinjaData data,
                                             ServerLevel level, long now) {
        LivingEntity target = clone.getTarget();
        if (target == null || !target.isAlive()) {
            target = findEnemy(level, clone, owner, 16.0d);
        }
        if (target == null || Friends.isOwnSide(owner, target)) {
            return;
        }
        clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        if (clone.getPersistentData().contains(TAG_RASENGAN_UNTIL)
                || clone.getPersistentData().getBoolean(TAG_HOLDING_SHADOW)
                || clone.getPersistentData().contains(TAG_THREAD_TARGET)
                || CloneEyeTechniques.isChanneling(clone, now)) {
            return;
        }
        // Eye layer first: it is independent of the generated plan.
        if (CloneEyeTechniques.tryActives(clone, owner, data, level, target, now)) {
            return;
        }
        if (tryRinneganPaths(clone, owner, data, level, target, now)) {
            return;
        }
        if (tryBlackRod(clone, owner, data, level, target, now)) {
            return;
        }
        if (tryAmaterasu(clone, owner, data, level, target, now)) {
            return;
        }
        if (tryByakuganArt(clone, owner, data, level, target, now)) {
            return;
        }
        String action = CloneTacticalPlanner.action(clone);
        if (action.isEmpty()) {
            return;
        }
        switch (action) {
            case CloneStyleGenerator.T_SHADOW_GRAB -> tryShadowGrab(clone, owner, data, target, now);
            case CloneStyleGenerator.T_CHAKRA_THREAD -> tryThread(clone, owner, data, target, now);
            case CloneStyleGenerator.T_WATER_BULLET -> tryWaterBullet(clone, owner, data, level,
                    target, now);
            case CloneStyleGenerator.T_RASENGAN -> tryRasenganStart(clone, owner, data, target, now);
            default -> {
            }
        }
    }

    private static boolean tryShadowGrab(ShadowCloneEntity clone, Player owner, INinjaData data,
                                         LivingEntity target, long now) {
        if (!AbilityUnlocks.isUnlocked(data, ShadowGrabAbility.ID)
                || !(target instanceof Mob mob) || !mob.isAlive()
                || target instanceof Player || mob.getMaxHealth() >= 250.0f
                || clone.distanceToSqr(mob) > 12.0d * 12.0d
                || now < mob.getPersistentData().getLong(TAG_CONTROL_IMMUNE_UNTIL)
                || !CloneCooldowns.ready(clone, "shadow_grab")
                || !CloneCooldowns.squadReady(clone, owner, "shadow_grab")
                || !otherHolderFree(clone, owner)) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, GRAB_OPEN_COST)) {
            return false;
        }
        CompoundTag tag = clone.getPersistentData();
        tag.putBoolean(TAG_HOLDING_SHADOW, true);
        tag.putString(TAG_GRAB_TARGET, mob.getStringUUID());
        tag.putLong(TAG_GRAB_UNTIL, now + GRAB_DURATION);
        owner.getPersistentData().putString("narutoaddon:clone_grab_holder", clone.getStringUUID());
        CloneCooldowns.set(clone, "shadow_grab", GRAB_CD);
        CloneCooldowns.setSquad(clone, owner, "shadow_grab", GRAB_SQUAD_CD);
        mob.getPersistentData().putLong(ShadowGrabAbility.UNTIL_TAG, now + 5L);
        mob.getPersistentData().putString(ShadowGrabAbility.SOURCE_TAG, clone.getStringUUID());
        mob.setNoAi(true);
        WorkerTrace.event(clone, "SHADOW_GRAB", "state=on target=" + mob.getName().getString()
                + " cost=" + GRAB_OPEN_COST);
        return true;
    }

    private static boolean otherHolderFree(ShadowCloneEntity clone, Player owner) {
        String holder = owner.getPersistentData().getString("narutoaddon:clone_grab_holder");
        if (holder.isEmpty() || holder.equals(clone.getStringUUID())) {
            return true;
        }
        return false;
    }

    private static boolean tryThread(ShadowCloneEntity clone, Player owner, INinjaData data,
                                     LivingEntity target, long now) {
        if (!AbilityUnlocks.isUnlocked(data, id("chakra_thread"))
                || !(target instanceof Mob mob) || target instanceof Player || !mob.isAlive()
                || mob.getMaxHealth() > Math.min(60.0f, owner.getMaxHealth() * 1.5f)
                || clone.distanceToSqr(mob) < 36.0d
                || clone.distanceToSqr(mob) > 256.0d
                || !clone.hasLineOfSight(mob)
                || !CloneCooldowns.ready(clone, "thread")
                || !CloneCooldowns.squadReady(clone, owner, "thread")) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, 5.0f)) {
            return false;
        }
        CompoundTag tag = clone.getPersistentData();
        tag.putString(TAG_THREAD_TARGET, mob.getStringUUID());
        tag.putLong(TAG_THREAD_UNTIL, now + THREAD_DURATION);
        CloneCooldowns.set(clone, "thread", THREAD_CD);
        CloneCooldowns.setSquad(clone, owner, "thread", THREAD_SQUAD_CD);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=chakra_thread target="
                + mob.getName().getString());
        return true;
    }

    private static boolean tryWaterBullet(ShadowCloneEntity clone, Player owner, INinjaData data,
                                          ServerLevel level, LivingEntity target, long now) {
        if (!AbilityUnlocks.isUnlocked(data, id("water_bullet"))
                || !CloneCooldowns.ready(clone, "water_bullet")
                || !CloneCooldowns.squadReady(clone, owner, "water_bullet")
                || clone.distanceToSqr(target) < 36.0d
                || clone.distanceToSqr(target) > 196.0d
                || !clone.hasLineOfSight(target)
                || !CloneCombatAI.isShotLineClear(clone, target)) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, WATER_BULLET_COST)) {
            return false;
        }
        float mastery = Mastery.level(data, NarutoAbilities.WATER_BULLET.get());
        Vec3 eye = clone.getEyePosition();
        Vec3 dir = target.getBoundingBox().getCenter().subtract(eye);
        if (dir.lengthSqr() < 1.0E-4d) {
            return false;
        }
        dir = dir.normalize().scale(1.1d);
        WaterBulletJutsuEntity bullet = new WaterBulletJutsuEntity(clone, dir.x, dir.y, dir.z);
        bullet.setMastery(mastery);
        level.addFreshEntity(bullet);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                com.sekwah.narutomod.sounds.NarutoSounds.WATER_BULLET_SHOOT.get(),
                SoundSource.PLAYERS, 0.9f, 1.0f);
        CloneCooldowns.set(clone, "water_bullet", WATER_BULLET_CD);
        CloneCooldowns.setSquad(clone, owner, "water_bullet", WATER_BULLET_SQUAD_CD);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=water_bullet cost=" + WATER_BULLET_COST);
        return true;
    }

    private static boolean tryRasenganStart(ShadowCloneEntity clone, Player owner, INinjaData data,
                                            LivingEntity target, long now) {
        if (!AbilityUnlocks.isUnlocked(data, id("rasengan"))
                || Mastery.level(data, NarutoAbilities.RASENGAN.get()) < 0.75f
                || clone.distanceToSqr(target) > 4.5d * 4.5d
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "rasengan")
                || !CloneCooldowns.squadReady(clone, owner, "rasengan")
                || CloneCooldowns.squadUntil(clone, owner, "rasengan_busy") > now) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, RASENGAN_COST)) {
            return false;
        }
        CompoundTag tag = clone.getPersistentData();
        tag.putLong(TAG_RASENGAN_UNTIL, now + RASENGAN_CHARGE);
        tag.putString(TAG_RASENGAN_TARGET, target.getStringUUID());
        CloneCooldowns.set(clone, "rasengan", RASENGAN_CD);
        CloneCooldowns.setSquad(clone, owner, "rasengan", RASENGAN_SQUAD_CD);
        CloneCooldowns.setSquadUntil(clone, owner, "rasengan_busy", now + RASENGAN_CHARGE);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=rasengan phase=charge cost="
                + RASENGAN_COST);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Rinnegan paths for clones: Asura seekers, Outer Path chains, Chakra Transfer seal
    // ---------------------------------------------------------------------------------------------

    private static boolean tryRinneganPaths(ShadowCloneEntity clone, Player owner, INinjaData data,
                                            ServerLevel level, LivingEntity target, long now) {
        if (!RinneganAbility.isActive(data)) {
            return false;
        }
        if (tryOuterChains(clone, owner, data, level, now)) {
            return true;
        }
        return tryAsuraMissiles(clone, owner, data, level, now);
    }

    private static boolean tryAsuraMissiles(ShadowCloneEntity clone, Player owner, INinjaData data,
                                            ServerLevel level, long now) {
        if (!AbilityUnlocks.isUnlocked(data, AsuraMissilesAbility.ID)
                || !CloneCooldowns.ready(clone, "asura_missiles")
                || !CloneCooldowns.squadReady(clone, owner, "asura_missiles")) {
            return false;
        }
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
                        clone.getBoundingBox().inflate(ASURA_RANGE),
                        e -> isCloneEnemy(clone, owner, e))
                .stream()
                .filter(e -> e.distanceToSqr(clone) <= ASURA_RANGE * ASURA_RANGE)
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(clone)))
                .limit(ASURA_SEEKERS)
                .toList();
        if (targets.isEmpty() || !CloneCooldowns.spendChakra(clone, ASURA_COST)) {
            return false;
        }
        for (LivingEntity victim : targets) {
            AsuraMissilesAbility.fireFromClone(level, clone, owner, victim);
        }
        CloneCooldowns.set(clone, "asura_missiles", ASURA_CD);
        CloneCooldowns.setSquad(clone, owner, "asura_missiles", ASURA_SQUAD_CD);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=asura_missiles targets="
                + targets.size() + " cost=" + ASURA_COST);
        return true;
    }

    private static boolean tryOuterChains(ShadowCloneEntity clone, Player owner, INinjaData data,
                                          ServerLevel level, long now) {
        CompoundTag tag = clone.getPersistentData();
        if (tag.contains(TAG_CHAINS_UNTIL)
                || !AbilityUnlocks.isUnlocked(data, OuterPathChainsAbility.ID)
                || !CloneCooldowns.ready(clone, "outer_chains")
                || !CloneCooldowns.squadReady(clone, owner, "outer_chains")) {
            return false;
        }
        double range = Mastery.scaled(data, OuterPathChainsAbility.ID,
                (float) CHAINS_BASE_RANGE, (float) CHAINS_MAX_RANGE);
        List<LivingEntity> caught = chainTargets(level, clone, owner, range);
        if (caught.isEmpty() || !CloneCooldowns.spendChakra(clone, CHAINS_OPEN_COST)) {
            return false;
        }
        long duration = Mastery.scaledTicks(data, OuterPathChainsAbility.ID, CHAINS_BASE_DURATION);
        tag.putLong(TAG_CHAINS_UNTIL, now + duration);
        writeUuids(tag, TAG_CHAINS_TARGETS, caught.stream().map(LivingEntity::getUUID).toList());
        CloneCooldowns.set(clone, "outer_chains", CHAINS_CD);
        CloneCooldowns.setSquad(clone, owner, "outer_chains", CHAINS_SQUAD_CD);
        for (int i = 0; i < caught.size(); i++) {
            applyChainHold(caught.get(i), now);
            drawEndRodLine(level, clone, caught.get(i), i);
        }
        WorkerTrace.event(clone, "CLONE_TECH", "technique=outer_chains targets="
                + caught.size() + " cost=" + CHAINS_OPEN_COST);
        return true;
    }

    private static void tickRinneganChains(ShadowCloneEntity clone, Player owner, INinjaData data,
                                           ServerLevel level, long now) {
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(TAG_CHAINS_UNTIL)) {
            return;
        }
        boolean stop = !RinneganAbility.isActive(data)
                || now >= tag.getLong(TAG_CHAINS_UNTIL)
                || !CloneCooldowns.spendChakra(clone, CHAINS_PER_TICK);
        if (stop) {
            releaseChains(clone, data, level, tag);
            return;
        }
        List<UUID> caught = readUuids(tag, TAG_CHAINS_TARGETS);
        double range = Mastery.scaled(data, OuterPathChainsAbility.ID,
                (float) CHAINS_BASE_RANGE, (float) CHAINS_MAX_RANGE);
        if (clone.tickCount % 10 == 0) {
            for (LivingEntity late : chainTargets(level, clone, owner, range)) {
                if (!caught.contains(late.getUUID())) {
                    caught.add(late.getUUID());
                }
            }
            writeUuids(tag, TAG_CHAINS_TARGETS, caught);
        }
        int index = 0;
        for (UUID id : caught) {
            if (!(level.getEntity(id) instanceof LivingEntity target) || !target.isAlive()
                    || target.distanceToSqr(clone) > range * range) {
                continue;
            }
            applyChainHold(target, now);
            if (clone.tickCount % 2 == 0) {
                drawEndRodLine(level, clone, target, index);
            }
            index++;
        }
    }

    private static void applyChainHold(LivingEntity target, long now) {
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                OuterPathChainsAbility.HOLD_TICKS, OuterPathChainsAbility.SLOW_AMPLIFIER,
                false, true));
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                OuterPathChainsAbility.HOLD_TICKS, 0, false, true));
        target.getPersistentData().putLong(OuterPathChainsAbility.UNTIL_TAG,
                now + OuterPathChainsAbility.HOLD_TICKS);
    }

    private static void releaseChains(ShadowCloneEntity clone, INinjaData data, ServerLevel level,
                                      CompoundTag tag) {
        List<UUID> caught = readUuids(tag, TAG_CHAINS_TARGETS);
        tag.remove(TAG_CHAINS_UNTIL);
        tag.remove(TAG_CHAINS_TARGETS);
        if (data == null) {
            return;
        }
        int afterTicks = Mastery.scaledTicks(data, OuterPathChainsAbility.ID, 20 * 30);
        for (UUID id : caught) {
            if (level.getEntity(id) instanceof LivingEntity target && target.isAlive()) {
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, afterTicks, 1, false, true));
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, afterTicks, 2, false, true));
            }
        }
        WorkerTrace.event(clone, "CLONE_TECH", "technique=outer_chains_release targets=" + caught.size());
    }

    private static List<LivingEntity> chainTargets(ServerLevel level, ShadowCloneEntity clone,
                                                   Player owner, double range) {
        double rangeSqr = range * range;
        return level.getEntitiesOfClass(LivingEntity.class,
                        clone.getBoundingBox().inflate(range),
                        e -> isCloneEnemy(clone, owner, e) && e.distanceToSqr(clone) <= rangeSqr)
                .stream()
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(clone)))
                .toList();
    }

    private static boolean isCloneEnemy(ShadowCloneEntity clone, Player owner, LivingEntity entity) {
        if (entity == null || entity == clone || entity == owner || !entity.isAlive()
                || entity.isSpectator()) {
            return false;
        }
        if (entity instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        if (entity instanceof ShadowCloneEntity other && other.isOwnedBy(owner)) {
            return false;
        }
        return !Friends.isOwnSide(owner, entity);
    }

    private static void tickTransferSeal(ShadowCloneEntity clone, Player owner, INinjaData data,
                                         ServerLevel level, long now) {
        CompoundTag tag = clone.getPersistentData();
        // The caster's own pool is the only target: the seal is used on the owner, never on
        // bystanders, friends or sister copies, and only while the owner is actually low.
        boolean ownerLowAndNear = RinneganAbility.isActive(data)
                && owner.isAlive() && !owner.isSpectator()
                && owner.level() == level
                && owner.distanceToSqr(clone) <= ChakraTransferAbility.range(data)
                        * ChakraTransferAbility.range(data)
                && data.getChakra() < data.getMaxChakra() * TRANSFER_SEAL_OWNER_LOW_SHARE;
        if (!ownerLowAndNear) {
            tag.remove(TAG_TRANSFER_SEAL_UNTIL);
            return;
        }
        if (!tag.contains(TAG_TRANSFER_SEAL_UNTIL)) {
            if (!AbilityUnlocks.isUnlocked(data, ChakraTransferAbility.ID)
                    || !CloneCooldowns.ready(clone, "chakra_transfer_seal")
                    || !CloneCooldowns.squadReady(clone, owner, "chakra_transfer_seal")) {
                return;
            }
            if (!CloneCooldowns.spendChakra(clone, TRANSFER_SEAL_COST)) {
                return;
            }
            int duration = Mastery.scaledTicks(data, ChakraTransferAbility.ID,
                    TRANSFER_SEAL_BASE_DURATION);
            tag.putLong(TAG_TRANSFER_SEAL_UNTIL, now + duration);
            CloneCooldowns.set(clone, "chakra_transfer_seal", TRANSFER_SEAL_CD);
            CloneCooldowns.setSquad(clone, owner, "chakra_transfer_seal", TRANSFER_SEAL_SQUAD_CD);
            drawEndRodLine(level, clone, owner, 0);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=chakra_transfer_seal target=owner"
                    + " cost=" + TRANSFER_SEAL_COST);
            return;
        }
        if (now >= tag.getLong(TAG_TRANSFER_SEAL_UNTIL)) {
            tag.remove(TAG_TRANSFER_SEAL_UNTIL);
            return;
        }
        if (clone.tickCount % TRANSFER_SEAL_INTERVAL != 0) {
            return;
        }
        float perSecond = ChakraTransferAbility.allyRegenPerSecond(data);
        float room = data.getMaxChakra() - data.getChakra();
        float moved = Math.min(perSecond, room);
        if (moved <= 0.0f) {
            tag.remove(TAG_TRANSFER_SEAL_UNTIL);
            return;
        }
        data.addChakra(moved);
        clone.addCloneChakra(ChakraTransferAbility.CASTER_REGEN_PER_SECOND);
        drawEndRodLine(level, clone, owner, 0);
    }

    private static void drawEndRodLine(ServerLevel level, ShadowCloneEntity from, LivingEntity to,
                                       int index) {
        Vec3 start = new Vec3(from.getX(), from.getY() + from.getBbHeight() * 0.65d, from.getZ());
        Vec3 end = to.position().add(0.0d, to.getBbHeight() * 0.5d, 0.0d);
        Vec3 span = end.subtract(start);
        int points = 8;
        for (int i = 1; i <= points; i++) {
            Vec3 at = start.add(span.scale(i / (double) (points + 1)));
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z,
                    1, 0.01d, 0.01d, 0.01d, 0.0d);
        }
    }

    private static void writeUuids(CompoundTag tag, String key, List<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        tag.put(key, list);
    }

    private static List<UUID> readUuids(CompoundTag tag, String key) {
        List<UUID> out = new ArrayList<>();
        ListTag list = tag.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            try {
                out.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------
    // Rinnegan Black Rod
    // ---------------------------------------------------------------------------------------------

    private static boolean tryBlackRod(ShadowCloneEntity clone, Player owner, INinjaData data,
                                       ServerLevel level, LivingEntity target, long now) {
        if (!RinneganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, BlackRodAbility.ID)
                || !(target instanceof Mob) || target instanceof Player
                || target.getMaxHealth() >= 250.0f
                || clone.distanceToSqr(target) < 36.0d
                || clone.distanceToSqr(target) > 144.0d
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "black_rod")
                || CloneCooldowns.squadUntil(clone, owner, "black_rod") > now) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, BLACK_ROD_COST)) {
            return false;
        }
        float mastery = Mastery.level(data, BlackRodAbility.ID);
        int ticks = (int) (20 * (30 + 30 * mastery));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1, false, true));
        CompoundTag td = target.getPersistentData();
        td.putLong("narutomod:black_rod_drain_until", now + ticks);
        td.putUUID("narutomod:black_rod_drain_caster", owner.getUUID());
        level.sendParticles(ParticleTypes.SQUID_INK, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                14, 0.18d, 0.18d, 0.18d, 0.02d);
        CloneCooldowns.set(clone, "black_rod", BLACK_ROD_CD);
        CloneCooldowns.setSquadUntil(clone, owner, "black_rod", now + Math.max(BLACK_ROD_SQUAD_CD, ticks));
        WorkerTrace.event(clone, "CLONE_TECH", "technique=black_rod target="
                + target.getName().getString() + " ticks=" + ticks);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Sharingan Amaterasu (single target, passive firing on a cooldown)
    // ---------------------------------------------------------------------------------------------

    private static boolean tryAmaterasu(ShadowCloneEntity clone, Player owner, INinjaData data,
                                        ServerLevel level, LivingEntity target, long now) {
        if (!SharinganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, AmaterasuAbility.ID)
                || !AbilityUnlocks.isUnlocked(data, id("fire_breath"))
                || !(target instanceof Mob) || target instanceof Player
                || clone.distanceToSqr(target) > 256.0d
                || !clone.hasLineOfSight(target)
                || !CloneCooldowns.ready(clone, "amaterasu")
                || CloneCooldowns.squadUntil(clone, owner, "amaterasu") > now) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, AMATERASU_COST)) {
            return false;
        }
        int duration = AmaterasuEvents.cloneDurationTicks(owner);
        AmaterasuEvents.igniteForClone(level, target, owner, duration);
        CloneCooldowns.set(clone, "amaterasu", AMATERASU_CD);
        CloneCooldowns.setSquadUntil(clone, owner, "amaterasu", now + AMATERASU_SQUAD_CD);
        WorkerTrace.event(clone, "CLONE_TECH", "technique=amaterasu target="
                + target.getName().getString() + " cost=" + AMATERASU_COST
                + " ticks=" + duration);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Byakugan active arts
    // ---------------------------------------------------------------------------------------------

    private static boolean tryByakuganArt(ShadowCloneEntity clone, Player owner, INinjaData data,
                                          ServerLevel level, LivingEntity target, long now) {
        if (!ByakuganAbility.isActive(data) || !(target instanceof Mob) || target instanceof Player) {
            return false;
        }
        if (AbilityUnlocks.isUnlocked(data, PalmLanceAbility.ID)
                && CloneCooldowns.ready(clone, "palm_lance")
                && CloneCooldowns.squadReady(clone, owner, "palm_lance")
                && clone.distanceToSqr(target) >= 25.0d
                && clone.distanceToSqr(target) <= 144.0d
                && clone.hasLineOfSight(target)
                && CloneCooldowns.spendChakra(clone, PALM_LANCE_COST)) {
            Vec3 behind = target.getLookAngle().scale(-1.2d);
            Vec3 dest = target.position().add(behind);
            if (!level.noCollision(clone, clone.getBoundingBox().move(dest.subtract(clone.position())))) {
                dest = target.position().add(target.position().subtract(clone.position()).normalize().scale(1.2d));
            }
            clone.getNavigation().stop();
            clone.teleportTo(dest.x, target.getY(), dest.z);
            float damage = ChakraScaling.scaleFlat(data, 8.0f);
            KillCredit.creditHelper(clone, target);
            if (target.hurt(clone.damageSources().magic(), damage) && target.isAlive()) {
                Vec3 push = target.position().subtract(clone.position()).normalize();
                target.push(push.x * 0.9d, 0.25d, push.z * 0.9d);
                target.hurtMarked = true;
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, false));
            }
            CloneCooldowns.set(clone, "palm_lance", PALM_LANCE_CD);
            CloneCooldowns.setSquad(clone, owner, "palm_lance", PALM_LANCE_SQUAD_CD);
            particles(clone, ParticleTypes.CLOUD, 8);
            clone.level().playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6f, 1.2f);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=palm_lance cost=" + PALM_LANCE_COST);
            return true;
        }
        if (AbilityUnlocks.isUnlocked(data, SixtyFourPalmsAbility.ID)
                && CloneCooldowns.ready(clone, "sixty_four_palms")
                && CloneCooldowns.squadReady(clone, owner, "sixty_four_palms")
                && clone.distanceToSqr(target) <= 3.5d * 3.5d
                && target.getMaxHealth() < 250.0f
                && now >= target.getPersistentData().getLong(TAG_CONTROL_IMMUNE_UNTIL)
                && CloneCooldowns.spendChakra(clone, PALMS_COST)) {
            float damage = ChakraScaling.scaleFlat(data, 6.0f);
            KillCredit.creditHelper(clone, target);
            target.hurt(clone.damageSources().magic(), damage);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 6, false, false));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 1, false, false));
            target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 80, 1, false, false));
            target.getPersistentData().putLong(TAG_CONTROL_IMMUNE_UNTIL, now + 130L);
            CloneCooldowns.set(clone, "sixty_four_palms", PALMS_CD);
            CloneCooldowns.setSquad(clone, owner, "sixty_four_palms", PALMS_SQUAD_CD);
            particles(clone, ParticleTypes.SWEEP_ATTACK, 10);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=sixty_four_palms cost=" + PALMS_COST);
            return true;
        }
        if (AbilityUnlocks.isUnlocked(data, MountainCollapseAbility.ID)
                && CloneCooldowns.ready(clone, "collapse")
                && CloneCooldowns.squadReady(clone, owner, "collapse")
                && clone.distanceToSqr(target) <= 64.0d
                && clone.hasLineOfSight(target)
                && CloneCooldowns.spendChakra(clone, COLLAPSE_COST)) {
            Vec3 look = clone.getLookAngle().normalize();
            List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class,
                    clone.getBoundingBox().inflate(8.0d),
                    e -> e != clone && e != owner && e.isAlive() && !e.isSpectator()
                            && !Friends.isOwnSide(owner, e)
                            && !(e instanceof ShadowCloneEntity other
                            && other.isOwnedBy(owner))
                            && e.position().subtract(clone.position()).normalize().dot(look) >= 0.35d);
            int hitCount = 0;
            float damage = ChakraScaling.scaleFlat(data, 7.0f);
            for (LivingEntity e : enemies) {
                if (e == target || hitCount < 6) {
                    KillCredit.creditHelper(clone, e);
                    e.hurt(clone.damageSources().magic(), damage);
                    Vec3 push = e.position().subtract(clone.position()).normalize();
                    e.push(push.x * 0.8d, 0.35d, push.z * 0.8d);
                    e.hurtMarked = true;
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, false));
                    hitCount++;
                }
            }
            CloneCooldowns.set(clone, "collapse", COLLAPSE_CD);
            CloneCooldowns.setSquad(clone, owner, "collapse", COLLAPSE_SQUAD_CD);
            particles(clone, ParticleTypes.CLOUD, 12);
            clone.level().playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7f, 0.9f);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=eight_trigrams_collapse hits=" + hitCount);
            return true;
        }
        if (AbilityUnlocks.isUnlocked(data, JukenPurgeAbility.ID)
                && CloneCooldowns.ready(clone, "juken_purge")
                && CloneCooldowns.squadReady(clone, owner, "juken_purge")
                && clone.distanceToSqr(target) <= 16.0d
                && CloneCooldowns.spendChakra(clone, PURGE_COST)) {
            List<MobEffectInstance> effects = new ArrayList<>(target.getActiveEffects());
            for (MobEffectInstance effect : effects) {
                if (!effect.getEffect().isBeneficial()) {
                    continue;
                }
                target.removeEffect(effect.getEffect());
                if (target.getMaxHealth() >= 250.0f) {
                    break;
                }
            }
            KillCredit.creditHelper(clone, target);
            target.hurt(clone.damageSources().magic(), ChakraScaling.scaleFlat(data, 6.0f));
            CloneCooldowns.set(clone, "juken_purge", PURGE_CD);
            CloneCooldowns.setSquad(clone, owner, "juken_purge", PURGE_SQUAD_CD);
            particles(clone, ParticleTypes.ENCHANT, 8);
            WorkerTrace.event(clone, "CLONE_TECH", "technique=juken_purge cost=" + PURGE_COST);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    public static LivingEntity entityByTag(ServerLevel level, CompoundTag tag, String key) {
        String uuid = tag.getString(key);
        if (uuid.isEmpty()) {
            return null;
        }
        try {
            var entity = level.getEntity(UUID.fromString(uuid));
            return entity instanceof LivingEntity living ? living : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static LivingEntity findEnemy(ServerLevel level, ShadowCloneEntity clone, Player owner,
                                         double range) {
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(range),
                e -> e != clone && e != owner && e.isAlive() && !e.isSpectator()
                        && !(e instanceof Player player
                        && (player.isCreative() || player.isSpectator()))
                        && !(e instanceof ShadowCloneEntity other && other.isOwnedBy(owner))
                        && !Friends.isOwnSide(owner, e));
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double d = clone.distanceToSqr(candidate);
            if (d < bestDist) {
                bestDist = d;
                best = candidate;
            }
        }
        return best;
    }

    private static void particles(ShadowCloneEntity clone, net.minecraft.core.particles.ParticleOptions particle, int count) {
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(particle, clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d,
                    clone.getZ(), count, 0.25d, 0.25d, 0.25d, 0.02d);
        }
    }
}
