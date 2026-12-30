package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraAdhesionAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.capabilities.size.EntitySize;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.AkimichiPillItem;
import com.sekwah.narutoaddon.item.MilitaryPillItem;
import com.sekwah.narutoaddon.menu.SupplyChestContainer;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The extended behaviour a shadow copy gets from its caster's modes, eyes, weapons and the
 * supply chest. Kept apart from {@link CloneSelfArts} and {@link CloneModes} so the core copy
 * maths stay readable; all of it is server-side and paid from the copy's own pools.
 */
public final class CloneExtendedArts {

    // ---- Shared tags for the eye and mode behaviours ----
    public static final String SHARINGAN_STYLE_UUID_TAG = "narutoaddon:clone_sharingan_style_uuid";
    public static final String SHARINGAN_STYLE_UNTIL_TAG = "narutoaddon:clone_sharingan_style_until";

    public static final String SENRIGAN_MARK_UNTIL_TAG = "narutoaddon:senrigan_deathmark_until";
    public static final String SENRIGAN_MARK_OWNER_TAG = "narutoaddon:senrigan_deathmark_owner";

    public static final String SIZE_TAG = "narutoaddon:clone_dharma_size";
    public static final String SIZE_UNTIL_TAG = "narutoaddon:clone_dharma_size_until";
    public static final String SIZE_CD_TAG = "narutoaddon:clone_dharma_size_cd";
    public static final float SIZE_SMALL = 0.65f;
    public static final float SIZE_LARGE = 1.40f;

    public static final String CHAKRA_TENTACLE_READY_TAG = "narutoaddon:clone_chakra_tentacle_ready";
    public static final String CLOAK_GUARD_READY_TAG = "narutoaddon:clone_perfect_cloak_guard_ready";
    public static final String COURIER_REQUEST_TAG = "narutoaddon:courier_request";
    public static final String COURIER_ITEM_TAG = "narutoaddon:courier_item";
    public static final String MEDICINE_CD_TAG = "narutoaddon:clone_medicine_cd";
    public static final String DISTRESS_CD_TAG = "narutoaddon:clone_distress_cd";
    public static final String SAGE_REST_CD_TAG = "narutoaddon:clone_sage_rest_cd";
    public static final String SIX_PATHS_ART_NEXT_TAG = "narutoaddon:clone_six_paths_art_next";
    public static final String SIX_PATHS_ART_CD_TAG = "narutoaddon:clone_six_paths_art_cd";
    public static final String RINNEGAN_FORCE_CD_TAG = "narutoaddon:clone_rinnegan_force_cd";
    public static final String LIGHTNING_CHAIN_CD_TAG = "narutoaddon:clone_lightning_chain_cd";
    public static final String SAMEHADA_HEAL_CD_TAG = "narutoaddon:clone_samehada_heal_cd";
    public static final String HIRAMEKAREI_BLAST_CD_TAG = "narutoaddon:clone_hiramekarei_blast_cd";
    public static final String PAIRED_CD_TAG = "narutoaddon:clone_paired_cd";
    public static final String TRAVERSAL_NOGRAVITY_TAG = "narutoaddon:clone_traversal_nogravity";

    public static final String MEDIC_UNLOCK = "mechanic:clone_medic";

    private static final int SHARINGAN_STYLE_TICKS = 600;
    private static final int SENRIGAN_MARK_TICKS = 200;
    private static final int CHAKRA_TENTACLE_COOLDOWN = 60;
    private static final float CHAKRA_TENTACLE_COST = 5.0f;
    private static final int PERFECT_GUARD_COOLDOWN = 60;
    private static final float PERFECT_GUARD_COST = 8.0f;
    private static final int SIX_PATHS_ART_INTERVAL = 60;
    private static final float SIX_PATHS_ART_COST = 4.0f;
    private static final int RINNEGAN_FORCE_INTERVAL = 80;
    private static final float RINNEGAN_FORCE_COST = 5.0f;
    private static final int DHARMA_SIZE_CD = 200;
    private static final int DHARMA_SIZE_DURATION = 200;
    private static final float DHARMA_SIZE_COST = 6.0f;
    private static final int LIGHTNING_CHAIN_COOLDOWN = 40;
    private static final float LIGHTNING_CHAIN_COST = 3.0f;
    private static final int SAGE_REST_INTERVAL = 40;
    private static final float SAGE_REST_CHAKRA = 5.0f;
    private static final int MEDIC_INTERVAL = 20;
    private static final float MEDIC_COST = 3.0f;
    private static final int DISTRESS_COOLDOWN = 100;
    private static final int MEDICINE_COOLDOWN = 100;
    private static final int PAIRED_CHECK_INTERVAL = 40;
    private static final int PAIRED_COOLDOWN = 80;
    private static final float PAIRED_COST = 4.0f;
    private static final int FLIGHT_TRAIL_INTERVAL = 8;
    /** Base cruise speed of a clone in flight, in blocks per tick. */
    private static final double FLIGHT_SPEED = 0.34d;
    /** Upper bound for catch-up flight when the caster or a target gets away. */
    private static final double FLIGHT_CATCHUP_SPEED = 1.2d;
    /** Upper bound for combat flight so flanking stays readable rather than teleport-fast. */
    private static final double FLIGHT_COMBAT_SPEED = 0.62d;
    /** Proportional steering gain toward the assigned formation slot. */
    private static final double FLIGHT_STEER_GAIN = 0.35d;
    private static final double FLIGHT_VERTICAL_GAIN = 0.35d;
    /** A grounded escort only takes off once the flying caster is this far away horizontally. */
    private static final double ESCORT_TAKEOFF_DISTANCE = 12.0d;
    /** ... or this far above its head (flying or merely standing on something high). */
    private static final double ESCORT_TAKEOFF_HEIGHT = 6.0d;
    /** A landed fighter only lifts off for a target this far above it, never for a normal jump. */
    private static final double COMBAT_TAKEOFF_HEIGHT = 3.0d;
    private static final double COMBAT_AIRBORNE_HEIGHT = 1.75d;
    /** Number of evenly spread slots around a fight target (the escort cloud is free-form). */
    private static final int FORMATION_SLOTS = 8;
    private static final double ESCORT_RADIUS = 2.6d;
    private static final double ESCORT_RADIUS_SPREAD = 2.2d;
    private static final double ESCORT_HEIGHT_MIN = -1.4d;
    private static final double ESCORT_HEIGHT_SPREAD = 3.0d;
    /** Escort bearings are kept in the side/back sectors, never in the front cone. */
    private static final double ESCORT_SIDE_MIN = Math.toRadians(88.0d);
    private static final double ESCORT_SIDE_SPREAD = Math.toRadians(68.0d);
    private static final double ESCORT_SIDE_SWAY = Math.toRadians(9.0d);
    private static final double ESCORT_FRONT_CLEAR = Math.toRadians(68.0d);
    /** Smooth angular tracking of the slot: gentle normally, a bit quicker when sliding out of view. */
    private static final double ESCORT_TURN_GAIN = 0.08d;
    private static final double ESCORT_TURN_RATE = 0.035d;
    private static final double ESCORT_FRONT_TURN_RATE = 0.07d;
    private static final String ESCORT_ANGLE_TAG = "narutoaddon:clone_escort_angle";
    private static final String ESCORT_TICK_TAG = "narutoaddon:clone_escort_tick";
    private static final String FLIGHT_VEL_X_TAG = "narutoaddon:clone_flight_vel_x";
    private static final String FLIGHT_VEL_Y_TAG = "narutoaddon:clone_flight_vel_y";
    private static final String FLIGHT_VEL_Z_TAG = "narutoaddon:clone_flight_vel_z";
    /** Fraction of the wanted velocity adopted each tick, so starts and turns ease in. */
    private static final double FLIGHT_VELOCITY_BLEND = 0.35d;
    private static final double COMBAT_RING_RADIUS = 2.0d;
    /** Closest another clone's slot may be placed before separation pushes it away. */
    private static final double CLONE_SEPARATION = 1.6d;
    private static final float FLIGHT_COST = 0.2f;
    private static final float CLIMB_COST = 0.1f;

    private CloneExtendedArts() {
    }

    // ---------------------------------------------------------------------------------------------
    // Tick
    // ---------------------------------------------------------------------------------------------

    public static void tick(ShadowCloneEntity clone) {
        if (clone == null || clone.level().isClientSide) {
            return;
        }
        if (clone.isMeditating()) {
            releaseTraversal(clone);
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null) {
            releaseTraversal(clone);
            return;
        }
        CloneEyeTechniques.tickOrbs(clone, owner, data, clone.level().getGameTime());
        int tick = clone.tickCount;
        if (tick % 4 == 0) {
            tickLightningTrail(clone, data);
        }
        if (tick % 10 == 0 && GudodamaFormAbility.isActive(data)
                && clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.7d, clone.getZ(),
                    2, 0.3d, 0.25d, 0.3d, 0.01d);
        }
        tickDharmaSize(clone, owner, data, tick);
        tickTraversal(clone, owner, data);
        boolean enthralled = com.sekwah.narutoaddon.events.GenjutsuEvents.isEnthralledClone(clone);
        if (tick % 20 == 0 && !(clone instanceof com.sekwah.narutoaddon.entity.ImpurePlayerEntity)) {
            if (!enthralled) {
                tickFieldMedic(clone, owner, data);
            }
            tickWorkerDistress(clone, owner);
            tickPotionUse(clone, owner, data);
            tickCourier(clone, owner, data);
        } else if (tick % 20 == 0) {
            if (!enthralled) {
                tickFieldMedic(clone, owner, data);
            }
        }
        if (tick % SAGE_REST_INTERVAL == 0) {
            tickSageRest(clone, owner, data);
        }
        if (tick % SIX_PATHS_ART_INTERVAL == 0) {
            tickSixPathsArt(clone, owner, data);
        }
        if (tick % RINNEGAN_FORCE_INTERVAL == 0) {
            tickRinneganForce(clone, owner, data);
        }
        if (tick % PAIRED_CHECK_INTERVAL == 0) {
            tickPairedArt(clone, owner, data);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Lightning trail + chain state helpers
    // ---------------------------------------------------------------------------------------------

    private static void tickLightningTrail(ShadowCloneEntity clone, INinjaData data) {
        if (!ToggleState.isActive(data, LightningModeAbility.ID)) {
            return;
        }
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 motion = clone.getDeltaMovement();
        if (motion.horizontalDistanceSqr() < 0.002d) {
            return;
        }
        Vec3 behind = clone.position().subtract(motion.normalize().scale(0.35d));
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                behind.x, behind.y + clone.getBbHeight() * 0.45d, behind.z,
                2, 0.15d, 0.2d, 0.15d, 0.02d);
    }

    // ---------------------------------------------------------------------------------------------
    // Sage rest + mini Katsuyu
    // ---------------------------------------------------------------------------------------------

    private static void tickSageRest(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!data.isSageMode()) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = clone.level().getGameTime();
        if (tag.getLong(SAGE_REST_CD_TAG) > now) {
            return;
        }
        if (clone.getTarget() != null || clone.isEngagedInFight()) {
            return;
        }
        tag.putLong(SAGE_REST_CD_TAG, now + SAGE_REST_INTERVAL);
        clone.addCloneChakra(SAGE_REST_CHAKRA);
        clone.heal(1.0f);
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.HEART,
                clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                6, 0.3d, 0.35d, 0.3d, 0.01d);
        boolean healedAlly = false;
        for (LivingEntity ally : level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(8.0d),
                entity -> entity != clone && entity.isAlive() && !entity.isSpectator()
                        && entity instanceof Player player
                        && (player == owner || Friends.isOwnSide(owner, player))
                        && (entity.getHealth() < entity.getMaxHealth()
                        || entity.hasEffect(MobEffects.POISON)
                        || entity.hasEffect(MobEffects.WITHER)))) {
            if (ally.getHealth() < ally.getMaxHealth()) {
                ally.heal(Math.max(0.5f, ally.getMaxHealth() * 0.02f));
                healedAlly = true;
            }
            if (ally.removeEffect(MobEffects.POISON)) {
                healedAlly = true;
            }
            if (ally.removeEffect(MobEffects.WITHER)) {
                healedAlly = true;
            }
            level.sendParticles(ParticleTypes.HEART,
                    ally.getX(), ally.getY() + ally.getBbHeight(), ally.getZ(),
                    3, 0.25d, 0.25d, 0.25d, 0.01d);
        }
        if (healedAlly) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    clone.getX(), clone.getY() + clone.getBbHeight(), clone.getZ(),
                    4, 0.25d, 0.2d, 0.25d, 0.01d);
        }
        WorkerTrace.event(clone, "SAGE_REST",
                "chakra=" + String.format(Locale.ROOT, "%.1f", clone.getCloneChakra())
                        + (healedAlly ? " katsuyu=1" : ""));
    }

    // ---------------------------------------------------------------------------------------------
    // Six Paths orb / rod
    // ---------------------------------------------------------------------------------------------

    private static void tickSixPathsArt(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!(ToggleState.isActive(data, SixPathsModeAbility.ID)
                || SixPathsModeAbility.isActive(owner))) {
            return;
        }
        LivingEntity target = clone.getTarget();
        if (target == null || !target.isAlive() || !isEnemy(clone, owner, target)) {
            return;
        }
        if (clone.distanceToSqr(target) > 12.0d * 12.0d || !clone.hasLineOfSight(target)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = clone.level().getGameTime();
        if (tag.getLong(SIX_PATHS_ART_CD_TAG) > now) {
            return;
        }
        if (!CloneSelfArts.canSpend(clone, SIX_PATHS_ART_COST)
                || !clone.useCloneChakra(SIX_PATHS_ART_COST)) {
            return;
        }
        tag.putLong(SIX_PATHS_ART_CD_TAG, now + SIX_PATHS_ART_INTERVAL);
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        boolean orb = !tag.getBoolean(SIX_PATHS_ART_NEXT_TAG);
        tag.putBoolean(SIX_PATHS_ART_NEXT_TAG, orb);
        float mastery = Mastery.level(data, SixPathsModeAbility.ID);
        if (orb) {
            float damage = ChakraScaling.scaleFlat(data, 5.0f + 3.0f * mastery);
            KillCredit.creditHelper(clone, target);
            target.hurt(clone.damageSources().magic(), damage);
            Vec3 away = target.position().subtract(clone.position());
            away = new Vec3(away.x, 0.0d, away.z);
            if (away.lengthSqr() > 1.0E-4d && target.isAlive()) {
                away = away.normalize().scale(0.4d);
                target.push(away.x, 0.1d, away.z);
                target.hurtMarked = true;
            }
            double midX = (clone.getX() + target.getX()) * 0.5d;
            double midY = (clone.getEyeY() + target.getEyeY()) * 0.5d;
            double midZ = (clone.getZ() + target.getZ()) * 0.5d;
            level.sendParticles(ParticleTypes.SQUID_INK, midX, midY, midZ,
                    10, 0.25d, 0.25d, 0.25d, 0.02d);
            level.sendParticles(ParticleTypes.END_ROD, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    10, 0.3d, 0.3d, 0.3d, 0.03d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.5f, 0.7f);
            WorkerTrace.event(clone, "SIX_PATHS_ORB",
                    "target=" + target.getName().getString()
                            + " damage=" + String.format(Locale.ROOT, "%.1f", damage));
        } else {
            float drain = 10.0f + 10.0f * mastery;
            EnemyChakra.drain(target, drain);
            EnemyChakra.silence(target, 60);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1));
            double midX = (clone.getX() + target.getX()) * 0.5d;
            double midY = (clone.getEyeY() + target.getEyeY()) * 0.5d;
            double midZ = (clone.getZ() + target.getZ()) * 0.5d;
            level.sendParticles(ParticleTypes.SQUID_INK, midX, midY, midZ,
                    8, 0.2d, 0.2d, 0.2d, 0.01d);
            level.sendParticles(ParticleTypes.END_ROD, target.getX(),
                    target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                    6, 0.2d, 0.25d, 0.2d, 0.02d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.6f, 0.8f);
            WorkerTrace.event(clone, "SIX_PATHS_ROD",
                    "target=" + target.getName().getString()
                            + " drain=" + String.format(Locale.ROOT, "%.1f", drain));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Rinnegan mini Universal Force
    // ---------------------------------------------------------------------------------------------

    private static void tickRinneganForce(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!RinneganAbility.isActive(data)) {
            return;
        }
        LivingEntity target = clone.getTarget();
        if (target == null || !target.isAlive() || !isEnemy(clone, owner, target)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = clone.level().getGameTime();
        if (tag.getLong(RINNEGAN_FORCE_CD_TAG) > now) {
            return;
        }
        if (!(clone.level() instanceof ServerLevel level)
                || !CloneSelfArts.canSpend(clone, RINNEGAN_FORCE_COST)) {
            return;
        }
        boolean near = clone.distanceToSqr(target) <= 3.5d * 3.5d;
        if (!near && (clone.distanceToSqr(target) > 12.0d * 12.0d
                || !clone.hasLineOfSight(target))) {
            return;
        }
        if (!clone.useCloneChakra(RINNEGAN_FORCE_COST)) {
            return;
        }
        tag.putLong(RINNEGAN_FORCE_CD_TAG, now + RINNEGAN_FORCE_INTERVAL);
        float strength = Mastery.scaled(data, RinneganAbility.ID, 0.55f, 0.75f);
        if (near) {
            List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class,
                    clone.getBoundingBox().inflate(5.0d),
                    entity -> isEnemy(clone, owner, entity));
            for (LivingEntity enemy : enemies) {
                Vec3 away = enemy.position().subtract(clone.position());
                away = new Vec3(away.x, 0.0d, away.z);
                if (away.lengthSqr() < 1.0E-4d) {
                    double angle = clone.getRandom().nextDouble() * Math.PI * 2.0d;
                    away = new Vec3(Math.cos(angle), 0.0d, Math.sin(angle));
                } else {
                    away = away.normalize();
                }
                enemy.push(away.x * strength, 0.15d, away.z * strength);
                enemy.hurtMarked = true;
            }
            level.sendParticles(ParticleTypes.WITCH, clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    12, 0.5d, 0.4d, 0.5d, 0.02d);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    8, 0.4d, 0.35d, 0.4d, 0.03d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.45f, 0.6f);
            WorkerTrace.event(clone, "RINNEGAN_PUSH",
                    "targets=" + enemies.size() + " cost=" + RINNEGAN_FORCE_COST);
        } else {
            Vec3 toward = clone.position().subtract(target.position());
            toward = new Vec3(toward.x, 0.0d, toward.z);
            if (toward.lengthSqr() < 1.0E-4d) {
                double angle = clone.getRandom().nextDouble() * Math.PI * 2.0d;
                toward = new Vec3(Math.cos(angle), 0.0d, Math.sin(angle));
            } else {
                toward = toward.normalize();
            }
            target.push(toward.x * strength, 0.05d, toward.z * strength);
            target.hurtMarked = true;
            double midX = (clone.getX() + target.getX()) * 0.5d;
            double midY = (clone.getEyeY() + target.getEyeY()) * 0.5d;
            double midZ = (clone.getZ() + target.getZ()) * 0.5d;
            level.sendParticles(ParticleTypes.WITCH, midX, midY, midZ,
                    8, 0.25d, 0.25d, 0.25d, 0.02d);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    8, 0.25d, 0.3d, 0.25d, 0.03d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.45f, 0.9f);
            WorkerTrace.event(clone, "RINNEGAN_PULL",
                    "target=" + target.getName().getString() + " cost=" + RINNEGAN_FORCE_COST);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Dharma eye size shift
    // ---------------------------------------------------------------------------------------------

    private static float ownerScaleFor(Player owner) {
        return Math.max(0.4f, Math.min(5.0f, EntitySize.get(owner)));
    }

    private static float cloneSizeFor(float ownerScale) {
        // A grown caster's copy keeps the caster's own size; otherwise the copy shrinks for mobility.
        return ownerScale > 1.0f ? ownerScale : Math.min(SIZE_SMALL, ownerScale);
    }

    private static void tickDharmaSize(ShadowCloneEntity clone, Player owner, INinjaData data, int tick) {
        CompoundTag tag = clone.getPersistentData();
        long now = clone.level().getGameTime();
        float ownerScale = ownerScaleFor(owner);
        float wanted = cloneSizeFor(ownerScale);
        boolean active = tag.getLong(SIZE_UNTIL_TAG) > now && DharmaEyeAbility.isActive(data);
        if (!active && (tag.contains(SIZE_TAG) || clone.getCloneSizeScale() != 1.0f)) {
            tag.remove(SIZE_TAG);
            tag.remove(SIZE_UNTIL_TAG);
            clone.setCloneSizeScale(1.0f);
        }
        if (active) {
            // Follow the caster's current size while the form holds, including a growth or shrink
            // that happens mid-effect; the copy still never outgrows its caster.
            float current = tag.getFloat(SIZE_TAG);
            if (Math.abs(current - wanted) > 0.001f) {
                tag.putFloat(SIZE_TAG, wanted);
                clone.setCloneSizeScale(wanted);
            }
        }
        if (!DharmaEyeAbility.isActive(data) || tick % 20 != 0) {
            return;
        }
        if (active || tag.getLong(SIZE_CD_TAG) > now) {
            return;
        }
        if (!CloneSelfArts.canSpend(clone, DHARMA_SIZE_COST)
                || !clone.useCloneChakra(DHARMA_SIZE_COST)) {
            return;
        }
        float scale = wanted;
        tag.putFloat(SIZE_TAG, scale);
        tag.putLong(SIZE_UNTIL_TAG, now + DHARMA_SIZE_DURATION);
        tag.putLong(SIZE_CD_TAG, now + DHARMA_SIZE_CD);
        clone.setCloneSizeScale(scale);
        boolean large = scale > 1.0f;
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                    10, 0.3d, 0.4d, 0.3d, 0.02d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.4f, large ? 0.6f : 1.4f);
        }
        WorkerTrace.event(clone, "DHARMA_SIZE", (large ? "mode=large" : "mode=small")
                + " scale=" + String.format(Locale.ROOT, "%.2f", scale)
                + " owner=" + String.format(Locale.ROOT, "%.2f", ownerScale));
    }

    public static boolean isDharmaSmall(ShadowCloneEntity clone, long now) {
        CompoundTag tag = clone.getPersistentData();
        return tag.getLong(SIZE_UNTIL_TAG) > now && tag.getFloat(SIZE_TAG) > 0.0f
                && tag.getFloat(SIZE_TAG) < 1.0f;
    }

    public static boolean isDharmaLarge(ShadowCloneEntity clone, long now) {
        CompoundTag tag = clone.getPersistentData();
        return tag.getLong(SIZE_UNTIL_TAG) > now && tag.getFloat(SIZE_TAG) > 1.0f;
    }

    public static void showDharmaDodge(ShadowCloneEntity clone) {
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    6, 0.25d, 0.25d, 0.25d, 0.01d);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Sharingan copied style and Senrigan death mark
    // ---------------------------------------------------------------------------------------------

    public static void rememberSharinganStyle(ShadowCloneEntity clone, Entity attacker, long now) {
        if (attacker == null) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        tag.putString(SHARINGAN_STYLE_UUID_TAG, attacker.getStringUUID());
        tag.putLong(SHARINGAN_STYLE_UNTIL_TAG, now + SHARINGAN_STYLE_TICKS);
    }

    public static boolean matchesSharinganStyle(ShadowCloneEntity clone, Entity attacker, long now) {
        if (attacker == null) {
            return false;
        }
        CompoundTag tag = clone.getPersistentData();
        return tag.getLong(SHARINGAN_STYLE_UNTIL_TAG) > now
                && tag.getString(SHARINGAN_STYLE_UUID_TAG).equals(attacker.getStringUUID());
    }

    public static void markSenriganDeath(ShadowCloneEntity clone, Entity attacker, long now) {
        if (!(attacker instanceof LivingEntity living) || attacker == clone) {
            return;
        }
        Player owner = clone.getOwner();
        if (owner == null || attacker == owner || Friends.isOwnSide(owner, living)) {
            return;
        }
        CompoundTag tag = living.getPersistentData();
        tag.putLong(SENRIGAN_MARK_UNTIL_TAG, now + SENRIGAN_MARK_TICKS);
        tag.putString(SENRIGAN_MARK_OWNER_TAG, owner.getStringUUID());
        if (living.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD,
                    living.getX(), living.getY() + living.getBbHeight() * 0.6d, living.getZ(),
                    10, 0.25d, 0.3d, 0.25d, 0.02d);
        }
    }

    public static boolean consumeSenriganMark(ShadowCloneEntity clone, LivingEntity target, long now) {
        CompoundTag tag = target.getPersistentData();
        if (tag.getLong(SENRIGAN_MARK_UNTIL_TAG) <= now) {
            return false;
        }
        Player owner = clone.getOwner();
        if (owner == null || !owner.getStringUUID().equals(tag.getString(SENRIGAN_MARK_OWNER_TAG))) {
            return false;
        }
        tag.remove(SENRIGAN_MARK_UNTIL_TAG);
        tag.remove(SENRIGAN_MARK_OWNER_TAG);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Chakra cloak tentacle block
    // ---------------------------------------------------------------------------------------------

    public static boolean tryChakraCloakBlock(ShadowCloneEntity clone, INinjaData data, long now) {
        if (data == null
                || !ToggleState.isActive(data, com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility.ID)) {
            return false;
        }
        CompoundTag tag = clone.getPersistentData();
        if (tag.getLong(CHAKRA_TENTACLE_READY_TAG) > now) {
            return false;
        }
        if (clone.getCloneChakra() < CHAKRA_TENTACLE_COST
                || !clone.useCloneChakra(CHAKRA_TENTACLE_COST)) {
            return false;
        }
        tag.putLong(CHAKRA_TENTACLE_READY_TAG, now + CHAKRA_TENTACLE_COOLDOWN);
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.FLAME,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                    12, 0.4d, 0.5d, 0.4d, 0.02d);
            level.sendParticles(ParticleTypes.ENCHANT,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.7d, clone.getZ(),
                    8, 0.35d, 0.4d, 0.35d, 0.02d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    2, 0.35d, 0.3d, 0.35d, 0.0d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.7f, 1.4f);
        }
        WorkerTrace.event(clone, "CHAKRA_TENTACLE", "cost=" + CHAKRA_TENTACLE_COST);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Perfect cloak guard
    // ---------------------------------------------------------------------------------------------

    public static void tryPerfectCloakGuard(Player owner, net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (owner == null || event.isCanceled() || event.getAmount() <= 0.0f
                || !(owner.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData data = owner.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (data == null || !(PerfectCloakAbility.isActive(owner)
                || ToggleState.isActive(data, PerfectCloakAbility.ID))) {
            return;
        }
        long now = level.getGameTime();
        ShadowCloneEntity guard = null;
        double best = Double.MAX_VALUE;
        for (ShadowCloneEntity clone : level.getEntitiesOfClass(ShadowCloneEntity.class,
                owner.getBoundingBox().inflate(6.0d),
                candidate -> candidate.isAlive() && !candidate.isMeditating()
                        && candidate.isOwnedBy(owner)
                        && candidate.getPersistentData().getLong(CLOAK_GUARD_READY_TAG) <= now
                        && CloneSelfArts.canSpend(candidate, PERFECT_GUARD_COST))) {
            double distance = clone.distanceToSqr(owner);
            if (distance < best) {
                best = distance;
                guard = clone;
            }
        }
        if (guard == null || !guard.useCloneChakra(PERFECT_GUARD_COST)) {
            return;
        }
        guard.getPersistentData().putLong(CLOAK_GUARD_READY_TAG, now + PERFECT_GUARD_COOLDOWN);
        event.setAmount(event.getAmount() * 0.75f);
        Vec3 from = guard.position().add(0.0d, guard.getBbHeight() * 0.6d, 0.0d);
        Vec3 to = owner.position().add(0.0d, owner.getBbHeight() * 0.6d, 0.0d);
        Vec3 span = to.subtract(from);
        for (int i = 1; i <= 4; i++) {
            Vec3 at = from.add(span.scale(i / 5.0d));
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z,
                    2, 0.12d, 0.12d, 0.12d, 0.01d);
        }
        level.sendParticles(ParticleTypes.END_ROD,
                owner.getX(), owner.getY() + owner.getBbHeight() * 0.6d, owner.getZ(),
                8, 0.3d, 0.35d, 0.3d, 0.02d);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.35f, 1.6f);
        WorkerTrace.event(guard, "CLOAK_GUARD", "owner=" + owner.getName().getString()
                + " cost=" + PERFECT_GUARD_COST);
    }

    // ---------------------------------------------------------------------------------------------
    // Field medic, worker distress, courier, medicine
    // ---------------------------------------------------------------------------------------------

    private static void tickFieldMedic(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!SkillTree.hasUnlock(data.getSkillData().getUnlocked(), MEDIC_UNLOCK)) {
            return;
        }
        boolean impure = clone instanceof com.sekwah.narutoaddon.entity.ImpurePlayerEntity;
        if (impure && !CloneCooldowns.ready(clone, "self_field_medic")) {
            return;
        }
        if (!(clone.level() instanceof ServerLevel level)
                || !CloneSelfArts.canSpend(clone, MEDIC_COST)) {
            return;
        }
        boolean helped = false;
        for (Player ally : level.getEntitiesOfClass(Player.class,
                clone.getBoundingBox().inflate(8.0d),
                player -> player.isAlive() && !player.isSpectator()
                        && (player == owner || Friends.isOwnSide(owner, player)))) {
            boolean touched = false;
            if (ally.getHealth() < ally.getMaxHealth()) {
                float heal = Math.min(ally.getMaxHealth() - ally.getHealth(),
                        Math.max(0.5f, ally.getMaxHealth() * 0.02f));
                if (heal > 0.0f) {
                    ally.heal(heal);
                    touched = true;
                }
            }
            touched |= ally.removeEffect(MobEffects.POISON);
            touched |= ally.removeEffect(MobEffects.WITHER);
            touched |= ally.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            touched |= ally.removeEffect(MobEffects.WEAKNESS);
            if (touched) {
                helped = true;
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        ally.getX(), ally.getY() + ally.getBbHeight() * 0.7d, ally.getZ(),
                        5, 0.3d, 0.3d, 0.3d, 0.01d);
            }
        }
        if (helped && CloneSelfArts.canSpend(clone, MEDIC_COST)
                && clone.useCloneChakra(MEDIC_COST)) {
            if (impure) {
                CloneCooldowns.set(clone, "self_field_medic", 80);
            }
            level.sendParticles(ParticleTypes.HEART,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.8d, clone.getZ(),
                    3, 0.25d, 0.25d, 0.25d, 0.01d);
            WorkerTrace.event(clone, "FIELD_MEDIC", "cost=" + MEDIC_COST);
        }
    }

    private static void tickWorkerDistress(ShadowCloneEntity clone, Player owner) {
        if (!clone.isWorker() || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        LivingEntity attacker = clone.getLastHurtByMob();
        if (attacker == null || !attacker.isAlive() || attacker == owner
                || Friends.isOwnSide(owner, attacker)
                || attacker instanceof ShadowCloneEntity
                || (attacker instanceof Player player
                && (player.isCreative() || player.isSpectator()))) {
            return;
        }
        if (clone.tickCount - clone.getLastHurtByMobTimestamp() > 40) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = level.getGameTime();
        if (tag.getLong(DISTRESS_CD_TAG) > now) {
            return;
        }
        tag.putLong(DISTRESS_CD_TAG, now + DISTRESS_COOLDOWN);
        level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
                clone.getX(), clone.getY() + clone.getBbHeight() + 0.3d, clone.getZ(),
                8, 0.15d, 0.3d, 0.15d, 0.01d);
        level.sendParticles(ParticleTypes.SMOKE,
                clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                10, 0.25d, 0.3d, 0.25d, 0.02d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0f, 1.4f);
        List<ShadowCloneEntity> helpers = new ArrayList<>(level.getEntitiesOfClass(
                ShadowCloneEntity.class, clone.getBoundingBox().inflate(16.0d),
                other -> other != clone && other.isAlive() && !other.isWorker()
                        && !other.isMeditating() && other.isOwnedBy(owner)));
        helpers.sort(Comparator.comparingDouble(clone::distanceToSqr));
        int assigned = 0;
        for (ShadowCloneEntity helper : helpers) {
            if (assigned >= 3) {
                break;
            }
            LivingEntity current = helper.getTarget();
            if (current == null || !current.isAlive() || current == attacker) {
                helper.setTarget(attacker);
                assigned++;
            }
        }
        if (owner.isAlive()) {
            owner.displayClientMessage(Component.translatable("message.narutoaddon.worker.call_help",
                    clone.getDisplayName().copy().withStyle(net.minecraft.ChatFormatting.YELLOW),
                    attacker.getDisplayName().copy().withStyle(net.minecraft.ChatFormatting.RED))
                    .withStyle(net.minecraft.ChatFormatting.GOLD), true);
        }
        WorkerTrace.event(clone, "CALL_FOR_HELP",
                "attacker=" + attacker.getName().getString() + " helpers=" + assigned);
    }

    private static void tickCourier(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        if (tag.contains(COURIER_ITEM_TAG)) {
            ItemStack pending = ItemStack.of(tag.getCompound(COURIER_ITEM_TAG));
            if (!pending.isEmpty()) {
                if (clone.distanceToSqr(owner) <= 3.0d * 3.0d) {
                    owner.getInventory().placeItemBackInInventory(pending.copy());
                    tag.remove(COURIER_ITEM_TAG);
                    owner.displayClientMessage(Component.translatable("message.narutoaddon.clone.fetch_done",
                            pending.getHoverName().copy().withStyle(net.minecraft.ChatFormatting.GREEN)), true);
                    level.sendParticles(ParticleTypes.END_ROD,
                            owner.getX(), owner.getY() + owner.getBbHeight() * 0.6d, owner.getZ(),
                            8, 0.25d, 0.3d, 0.25d, 0.02d);
                }
            } else {
                tag.remove(COURIER_ITEM_TAG);
            }
            return;
        }
        if (tag.contains(COURIER_REQUEST_TAG)) {
            ItemStack request = ItemStack.of(tag.getCompound(COURIER_REQUEST_TAG));
            tag.remove(COURIER_REQUEST_TAG);
            if (request.isEmpty()) {
                return;
            }
            SupplyChestContainer chest = data.getSupplyChest();
            int taken = 0;
            ItemStack brought = ItemStack.EMPTY;
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stored = chest.getItem(slot);
                if (stored.isEmpty() || !stored.is(request.getItem())
                        || !Objects.equals(stored.getTag(), request.getTag())) {
                    continue;
                }
                int want = Math.min(stored.getMaxStackSize(), chest.getAmount(slot));
                if (want <= 0) {
                    continue;
                }
                ItemStack extracted = chest.removeItem(slot, want);
                if (!extracted.isEmpty()) {
                    brought = extracted;
                    taken = extracted.getCount();
                    break;
                }
            }
            if (brought.isEmpty()) {
                owner.displayClientMessage(Component.translatable("message.narutoaddon.clone.fetch_empty",
                        request.getHoverName().copy().withStyle(net.minecraft.ChatFormatting.RED)), true);
                return;
            }
            tag.put(COURIER_ITEM_TAG, brought.save(new CompoundTag()));
            level.sendParticles(ParticleTypes.END_ROD,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.7d, clone.getZ(),
                    6, 0.25d, 0.3d, 0.25d, 0.02d);
            WorkerTrace.event(clone, "COURIER_TAKE",
                    "item=" + brought.getItem().toString() + " count=" + taken);
            return;
        }
        // Passive quiver / kunai refill from the supply chest.
        if (clone.tickCount % 20 != 0) {
            return;
        }
        SupplyChestContainer chest = data.getSupplyChest();
        if (chest.isEmpty()) {
            return;
        }
        if (clone.getRangedWeaponHand() != null) {
            int room = 127 - clone.getAmmo().getCount();
            if (room > 0) {
                for (int slot = 0; slot < chest.getContainerSize() && room > 0; slot++) {
                    ItemStack stored = chest.getItem(slot);
                    if (stored.isEmpty() || !(stored.getItem() instanceof net.minecraft.world.item.ArrowItem)
                            && !stored.is(net.minecraft.tags.ItemTags.ARROWS)) {
                        continue;
                    }
                    ItemStack extracted = chest.removeItem(slot, Math.min(room, chest.getAmount(slot)));
                    if (extracted.isEmpty()) {
                        continue;
                    }
                    int moved = clone.addCopiedAmmo(extracted);
                    if (moved < extracted.getCount()) {
                        chest.insert(extracted.copyWithCount(extracted.getCount() - moved));
                    }
                    room -= moved;
                    if (moved > 0) {
                        break;
                    }
                }
            }
        }
        int kunaiCount = clone.getThrowableKunaiCount();
        if (kunaiCount < 8 && (kunaiCount > 0 || clone.getTarget() != null)) {
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stored = chest.getItem(slot);
                if (stored.isEmpty() || !stored.is(com.sekwah.narutoaddon.item.NarutoItems.KUNAI.get())) {
                    continue;
                }
                ItemStack extracted = chest.removeItem(slot, Math.min(32 - kunaiCount, chest.getAmount(slot)));
                if (extracted.isEmpty()) {
                    continue;
                }
                int moved = clone.addCopiedKunai(extracted);
                if (moved < extracted.getCount()) {
                    chest.insert(extracted.copyWithCount(extracted.getCount() - moved));
                }
                if (moved > 0) {
                    break;
                }
            }
        }
    }

    public static void onClonePop(ShadowCloneEntity clone) {
        if (clone == null || clone.level().isClientSide) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(COURIER_ITEM_TAG)) {
            return;
        }
        ItemStack pending = ItemStack.of(tag.getCompound(COURIER_ITEM_TAG));
        tag.remove(COURIER_ITEM_TAG);
        if (pending.isEmpty()) {
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner != null && data != null) {
            SupplyChestContainer chest = data.getSupplyChest();
            ItemStack left = chest.insert(pending);
            if (!left.isEmpty()) {
                clone.spawnAtLocation(left);
            }
            return;
        }
        clone.spawnAtLocation(pending);
    }

    private static void tickPotionUse(ShadowCloneEntity clone, Player owner, INinjaData data) {
        CompoundTag tag = clone.getPersistentData();
        long now = clone.level().getGameTime();
        if (tag.getLong(MEDICINE_CD_TAG) > now) {
            return;
        }
        float guardMax = CloneModes.guardMax(clone);
        boolean low = (clone.getMaxHealth() > 1.0f
                && clone.getHealth() <= clone.getMaxHealth() * 0.5f)
                || (guardMax > 0.0f && CloneModes.guardOf(clone) <= guardMax * 0.35f);
        if (!low) {
            return;
        }
        ItemStack consumed = ItemStack.EMPTY;
        String kind = null;
        var inventory = owner.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof MilitaryPillItem) {
                consumed = stack.copyWithCount(1);
                kind = "military";
            } else if (stack.getItem() instanceof AkimichiPillItem pill) {
                consumed = stack.copyWithCount(1);
                kind = "akimichi_" + pill.getPillType().name().toLowerCase(Locale.ROOT);
            } else if (stack.getItem() instanceof PotionItem) {
                boolean healing = PotionUtils.getMobEffects(stack).stream().anyMatch(effect ->
                        effect.getEffect() == MobEffects.HEAL
                                || effect.getEffect() == MobEffects.REGENERATION
                                || effect.getEffect() == MobEffects.ABSORPTION);
                if (healing) {
                    consumed = stack.copyWithCount(1);
                    kind = "potion";
                }
            }
            if (!consumed.isEmpty()) {
                stack.shrink(1);
                if (stack.isEmpty()) {
                    inventory.setItem(slot, ItemStack.EMPTY);
                }
                inventory.setChanged();
                break;
            }
        }
        if (consumed.isEmpty() || kind == null) {
            return;
        }
        tag.putLong(MEDICINE_CD_TAG, now + MEDICINE_COOLDOWN);
        if (kind.equals("military")) {
            clone.addCloneChakra(MilitaryPillItem.CHAKRA_RESTORED);
            clone.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 0));
            clone.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 600, 0));
            clone.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 160, 0));
        } else if (kind.equals("potion")) {
            for (MobEffectInstance effect : PotionUtils.getMobEffects(consumed)) {
                if (effect.getEffect().isBeneficial()) {
                    clone.addEffect(new MobEffectInstance(effect));
                }
            }
        } else if (consumed.getItem() instanceof AkimichiPillItem pill) {
            int amplifier = switch (pill.getPillType()) {
                case SPINACH -> 1;
                case CURRY -> 2;
                case CHILI -> 4;
            };
            clone.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 400, amplifier));
        }
        clone.heal(clone.getMaxHealth());
        if (guardMax > 0.0f) {
            float healed = Math.min(guardMax, CloneModes.guardOf(clone) + guardMax * 0.25f);
            clone.getPersistentData().putFloat(CloneModes.GUARD_TAG, healed);
        }
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                    8, 0.3d, 0.3d, 0.3d, 0.01d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.6f, 1.0f);
        }
        WorkerTrace.event(clone, "FIELD_MEDICINE",
                "item=" + consumed.getItem().toString() + " kind=" + kind);
    }

    // ---------------------------------------------------------------------------------------------
    // Paired techniques
    // ---------------------------------------------------------------------------------------------

    private static void tickPairedArt(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (clone.isWorker()) {
            return;
        }
        LivingEntity target = clone.getTarget();
        if (target == null || !target.isAlive() || !isEnemy(clone, owner, target)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = clone.level().getGameTime();
        if (tag.getLong(PAIRED_CD_TAG) > now) {
            return;
        }
        if (!(clone.level() instanceof ServerLevel level)
                || clone.distanceToSqr(target) > 8.0d * 8.0d
                || !clone.hasLineOfSight(target)
                || !CloneSelfArts.canSpend(clone, PAIRED_COST)) {
            return;
        }
        ShadowCloneEntity partner = null;
        double best = 4.0d * 4.0d + 1.0E-4d;
        for (ShadowCloneEntity other : level.getEntitiesOfClass(ShadowCloneEntity.class,
                clone.getBoundingBox().inflate(4.0d),
                candidate -> candidate != clone && candidate.isAlive() && !candidate.isWorker()
                        && !candidate.isMeditating() && candidate.isOwnedBy(owner)
                        && candidate.getId() > clone.getId()
                        && candidate.getTarget() == target
                        && candidate.distanceToSqr(target) <= 8.0d * 8.0d
                        && candidate.hasLineOfSight(target)
                        && candidate.getPersistentData().getLong(PAIRED_CD_TAG) <= now
                        && CloneSelfArts.canSpend(candidate, PAIRED_COST))) {
            double distance = clone.distanceToSqr(other);
            if (distance < best) {
                best = distance;
                partner = other;
            }
        }
        if (partner == null || !partner.useCloneChakra(PAIRED_COST)) {
            return;
        }
        if (!clone.useCloneChakra(PAIRED_COST)) {
            partner.addCloneChakra(PAIRED_COST);
            return;
        }
        tag.putLong(PAIRED_CD_TAG, now + PAIRED_COOLDOWN);
        partner.getPersistentData().putLong(PAIRED_CD_TAG, now + PAIRED_COOLDOWN);
        float masterySage = Mastery.level(data, NarutoAbilities.SAGE_MODE.get());
        float masteryLightning = Mastery.level(data, LightningModeAbility.ID);
        boolean sage = data.isSageMode();
        boolean lightning = ToggleState.isActive(data, LightningModeAbility.ID);
        if (sage) {
            float damage = ChakraScaling.scaleFlat(data, 8.0f + 4.0f * masterySage);
            KillCredit.creditHelper(clone, target);
            if (target.hurt(clone.damageSources().magic(), damage) && target.isAlive()) {
                Vec3 away = target.position().subtract(clone.position());
                away = new Vec3(away.x, 0.0d, away.z);
                if (away.lengthSqr() < 1.0E-4d) {
                    away = new Vec3(0.0d, 0.0d, 1.0d);
                } else {
                    away = away.normalize();
                }
                target.push(away.x * 1.1d, 0.2d, away.z * 1.1d);
                target.hurtMarked = true;
            }
            level.sendParticles(ParticleTypes.ENCHANT, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    16, 0.4d, 0.4d, 0.4d, 0.04d);
            level.sendParticles(ParticleTypes.CLOUD, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    10, 0.3d, 0.3d, 0.3d, 0.02d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    2, 0.35d, 0.35d, 0.35d, 0.0d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8f, 1.2f);
            WorkerTrace.event(clone, "PAIRED_RASENGAN",
                    "partner=" + partner.getId()
                            + " damage=" + String.format(Locale.ROOT, "%.1f", damage));
        } else if (lightning) {
            float damage = ChakraScaling.scaleFlat(data, 4.0f + 2.0f * masteryLightning);
            List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
                    target.getBoundingBox().inflate(5.0d),
                    entity -> isEnemy(clone, owner, entity));
            targets.sort(Comparator.comparingDouble(target::distanceToSqr));
            int hit = 0;
            for (LivingEntity extra : targets) {
                if (hit >= 3) {
                    break;
                }
                KillCredit.creditHelper(clone, extra);
                extra.hurt(clone.damageSources().magic(), damage);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        extra.getX(), extra.getY() + extra.getBbHeight() * 0.5d, extra.getZ(),
                        12, 0.3d, 0.3d, 0.3d, 0.05d);
                hit++;
            }
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 0.35f, 1.4f);
            if (hit > 0) {
                WorkerTrace.event(clone, "PAIRED_LIGHTNING", "targets=" + hit
                        + " damage=" + String.format(Locale.ROOT, "%.1f", damage));
            }
        } else {
            float damage = ChakraScaling.scaleFlat(data, 4.0f + 2.0f * masterySage);
            List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
                    target.getBoundingBox().inflate(3.5d),
                    entity -> isEnemy(clone, owner, entity));
            targets.sort(Comparator.comparingDouble(target::distanceToSqr));
            int hit = 0;
            for (LivingEntity extra : targets) {
                if (hit >= 3) {
                    break;
                }
                KillCredit.creditHelper(clone, extra);
                extra.hurt(clone.damageSources().magic(), damage);
                extra.setSecondsOnFire(2);
                hit++;
            }
            level.sendParticles(ParticleTypes.FLAME, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    12, 0.35d, 0.35d, 0.35d, 0.03d);
            level.sendParticles(ParticleTypes.CLOUD, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    10, 0.35d, 0.35d, 0.35d, 0.02d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    2, 0.35d, 0.35d, 0.35d, 0.0d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.4f, 1.4f);
            if (hit > 0) {
                WorkerTrace.event(clone, "PAIRED_BURST", "targets=" + hit);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Flight, wall climbing and ceiling grip
    // ---------------------------------------------------------------------------------------------

    private static void tickTraversal(ShadowCloneEntity clone, Player owner, INinjaData data) {
        if (clone.isWorker() || clone.isMeditating() || clone.isPassenger()
                || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        boolean flightEye = SenriganAbility.isActive(data) || TenseiganAbility.isActive(data)
                || ToggleState.isActive(data, SixPathsModeAbility.ID)
                || SixPathsModeAbility.isActive(owner);
        boolean ownerFlying = owner.getAbilities().flying || owner.isFallFlying();
        boolean currentlyFlying = tag.getBoolean(TRAVERSAL_NOGRAVITY_TAG);
        // Already-airborne copies keep the wings they borrowed so they can glide down to land
        // after the caster's own flight ends.
        boolean flightCapable = flightEye || ownerFlying || currentlyFlying;
        boolean sameLevel = owner.level() == clone.level();
        LivingEntity target = clone.getTarget() != null && clone.getTarget().isAlive()
                ? clone.getTarget() : null;
        boolean combat = target != null;
        Entity anchor = combat ? target : (sameLevel ? owner : null);
        // Grounded clones that neither fly nor climb need no formation maths (and no neighbour
        // scan) every tick; that work starts as soon as flight, a climb or an airborne target asks.
        boolean needsGoal = anchor != null && (combat || flightCapable || currentlyFlying
                || !clone.onGround() || (sameLevel && owner.getY() > clone.getY() + 0.75d));
        Vec3 goal = needsGoal
                ? separateFromClones(clone, owner, formationPoint(clone, anchor, combat))
                : null;
        if (flagFlight(clone, owner, target, goal, level, tag, flightEye, ownerFlying, flightCapable,
                combat, currentlyFlying)) {
            return;
        }
        releaseTraversal(clone);
        if (AbilityUnlocks.isUnlocked(data, ChakraAdhesionAbility.ID)
                && clone.getCloneChakra() > 1.0f) {
            boolean wall = clone.horizontalCollision && ((target != null && target.getY() > clone.getY() + 0.5d)
                    || (target == null && sameLevel && owner.getY() > clone.getY() + 0.75d));
            if (wall) {
                float mastery = Mastery.level(data, NarutoAbilities.CHAKRA_ADHESION.get());
                double climb = 0.18d + 0.12d * mastery;
                if (!clone.useCloneChakra(CLIMB_COST)) {
                    releaseTraversal(clone);
                    return;
                }
                Vec3 motion = clone.getDeltaMovement();
                clone.setDeltaMovement(motion.x, Math.max(motion.y, climb), motion.z);
                clone.fallDistance = 0.0f;
                clone.hurtMarked = true;
                if (clone.tickCount % FLIGHT_TRAIL_INTERVAL == 0) {
                    level.sendParticles(ParticleTypes.END_ROD,
                            clone.getX(), clone.getY() + 0.2d, clone.getZ(),
                            1, 0.12d, 0.12d, 0.12d, 0.005d);
                }
                return;
            }
            BlockPos above = BlockPos.containing(clone.getX(), clone.getBoundingBox().maxY + 0.1d, clone.getZ());
            boolean ceiling = !clone.onGround() && level.getBlockState(above).isSolidRender(level, above)
                    && (target != null || owner.level() == clone.level());
            if (ceiling && goal != null) {
                if (!clone.useCloneChakra(CLIMB_COST)) {
                    releaseTraversal(clone);
                    return;
                }
                if (!tag.getBoolean(TRAVERSAL_NOGRAVITY_TAG)) {
                    clone.setNoGravity(true);
                    tag.putBoolean(TRAVERSAL_NOGRAVITY_TAG, true);
                }
                clone.getNavigation().stop();
                Vec3 flat = goal.subtract(clone.position());
                flat = new Vec3(flat.x, 0.0d, flat.z);
                if (flat.lengthSqr() > 1.0E-4d) {
                    flat = flat.normalize().scale(0.12d);
                }
                clone.setDeltaMovement(flat.x, 0.0d, flat.z);
                clone.hurtMarked = true;
                clone.fallDistance = 0.0f;
                if (clone.tickCount % FLIGHT_TRAIL_INTERVAL == 0) {
                    level.sendParticles(ParticleTypes.END_ROD,
                            clone.getX(), clone.getBoundingBox().maxY, clone.getZ(),
                            1, 0.12d, 0.05d, 0.12d, 0.005d);
                }
                return;
            }
        }
        releaseTraversal(clone);
    }

    /**
     * Decides whether the clone flies this tick and, if it does, steers it to its own formation
     * slot. A grounded escort is not dragged into the air just because the caster is flying: it
     * only takes off when the caster is genuinely far away horizontally or high above it, or for
     * a fight target that is far above / airborne. Once airborne it stays with a flying caster
     * until the caster lands, then glides down to its own ground slot before gravity is handed
     * back, so it never hovers forever nor drops out of the sky.
     *
     * @return true when the tick has been fully handled by flight (or by handing gravity back after
     *     running out of chakra)
     */
    private static boolean flagFlight(ShadowCloneEntity clone, Player owner, LivingEntity target,
                                      Vec3 goal, ServerLevel level, CompoundTag tag, boolean flightEye,
                                      boolean ownerFlying, boolean flightCapable, boolean combat,
                                      boolean currentlyFlying) {
        if (goal == null || !flightCapable) {
            return false;
        }
        boolean mustFly;
        if (combat) {
            double targetGap = target.getY() - clone.getY();
            boolean targetFlying = target instanceof Player player
                    && (player.getAbilities().flying || player.isFallFlying());
            boolean targetHigher = targetGap > COMBAT_TAKEOFF_HEIGHT;
            boolean targetFlyingNear = targetFlying && targetGap > 0.8d;
            boolean targetAirborneHigher = !target.onGround() && targetGap > COMBAT_AIRBORNE_HEIGHT;
            boolean combatTakeoff = targetHigher || targetFlyingNear || targetAirborneHigher;
            // A normal jump (~1.25 blocks) never lifts a grounded fighter; an already-flying one
            // keeps its wings while the target itself stays in the air above it.
            mustFly = currentlyFlying ? (combatTakeoff || targetFlying) : combatTakeoff;
        } else {
            double horizontalToOwner = clone.position().multiply(1.0d, 0.0d, 1.0d)
                    .distanceTo(owner.position().multiply(1.0d, 0.0d, 1.0d));
            // A normal jump is not a call to arms: only a caster who is actually flying or already
            // standing up high can draw a grounded copy upward by the height gap.
            boolean ownerHigh = owner.getY() > clone.getY() + ESCORT_TAKEOFF_HEIGHT
                    && (ownerFlying || owner.onGround());
            boolean ownerFarFlying = ownerFlying && horizontalToOwner > ESCORT_TAKEOFF_DISTANCE;
            // Grounded: only a clear height gap or a flying caster who got far away calls the copy
            // up. A caster hovering a couple of blocks off the ground leaves it walking below.
            mustFly = ownerHigh || ownerFarFlying || (currentlyFlying && ownerFlying);
        }
        if (!mustFly) {
            if (!currentlyFlying) {
                return false;
            }
            // Controlled landing: home to the horizontal slot at the surface below it, then let
            // gravity take over. Releasing in mid-air from a high hover would drop the copy.
            double landY = landingHeight(level, clone, goal, combat ? target : owner);
            if (clone.onGround() || clone.getY() <= landY + 0.08d) {
                return false;
            }
            goal = new Vec3(goal.x, landY, goal.z);
            return applyFormationFlight(clone, level, tag, goal,
                    (combat ? target : owner).getDeltaMovement(), combat);
        }
        if (clone.getCloneChakra() <= 1.0f) {
            return false;
        }
        return applyFormationFlight(clone, level, tag, goal,
                (combat ? target : owner).getDeltaMovement(), combat);
    }

    /**
     * Surface to settle on under a landing slot. Uses the heightmap when the open surface is at
     * or below the clone, so a copy gliding down beside a high structure reaches the ground; in a
     * cave the roof sits above the clone and the anchor's own feet are the safe floor to use.
     */
    private static double landingHeight(ServerLevel level, ShadowCloneEntity clone, Vec3 goal, Entity anchor) {
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(goal.x), Mth.floor(goal.z));
        if (surface > level.getMinBuildHeight() && surface <= clone.getY() + 1.0d) {
            return surface;
        }
        return anchor.getY();
    }

    /** Moves the clone toward {@code goal} with anchor velocity feed-forward and a speed cap. */
    private static boolean applyFormationFlight(ShadowCloneEntity clone, ServerLevel level, CompoundTag tag,
                                                Vec3 goal, Vec3 anchorVelocity, boolean combat) {
        if (!clone.useCloneChakra(FLIGHT_COST)) {
            releaseTraversal(clone);
            return true;
        }
        if (!tag.getBoolean(TRAVERSAL_NOGRAVITY_TAG)) {
            clone.setNoGravity(true);
            tag.putBoolean(TRAVERSAL_NOGRAVITY_TAG, true);
        }
        clone.getNavigation().stop();
        Vec3 pos = clone.position();
        double ex = goal.x - pos.x;
        double ey = goal.y - pos.y;
        double ez = goal.z - pos.z;
        double horizontalError = Math.sqrt(ex * ex + ez * ez);
        double refX = Mth.clamp(anchorVelocity.x, -FLIGHT_CATCHUP_SPEED, FLIGHT_CATCHUP_SPEED);
        double refZ = Mth.clamp(anchorVelocity.z, -FLIGHT_CATCHUP_SPEED, FLIGHT_CATCHUP_SPEED);
        double refY = Mth.clamp(anchorVelocity.y, -0.9d, 0.9d);
        double anchorSpeed = Math.hypot(refX, refZ);
        double maxHorizontal = combat
                ? Math.min(FLIGHT_COMBAT_SPEED,
                        Math.max(FLIGHT_SPEED + horizontalError * 0.08d, anchorSpeed + 0.12d))
                : Math.min(FLIGHT_CATCHUP_SPEED,
                        Math.max(FLIGHT_SPEED + horizontalError * 0.06d, anchorSpeed + 0.12d));
        double vx = refX + ex * FLIGHT_STEER_GAIN;
        double vz = refZ + ez * FLIGHT_STEER_GAIN;
        double speed = Math.hypot(vx, vz);
        if (speed > maxHorizontal && speed > 1.0E-6d) {
            double scale = maxHorizontal / speed;
            vx *= scale;
            vz *= scale;
        }
        double maxVertical = Math.min(1.2d, Math.max(0.35d, Math.abs(refY) + 0.2d));
        double vy = Mth.clamp(refY + ey * FLIGHT_VERTICAL_GAIN, -maxVertical, maxVertical);
        // Blend from last tick's velocity instead of snapping to the new one: starts, stops and
        // sidesteps ease in over a few ticks, which reads as gliding instead of rubber-banding.
        double prevX = tag.getDouble(FLIGHT_VEL_X_TAG);
        double prevY = tag.getDouble(FLIGHT_VEL_Y_TAG);
        double prevZ = tag.getDouble(FLIGHT_VEL_Z_TAG);
        vx = prevX + (vx - prevX) * FLIGHT_VELOCITY_BLEND;
        vy = prevY + (vy - prevY) * FLIGHT_VELOCITY_BLEND;
        vz = prevZ + (vz - prevZ) * FLIGHT_VELOCITY_BLEND;
        tag.putDouble(FLIGHT_VEL_X_TAG, vx);
        tag.putDouble(FLIGHT_VEL_Y_TAG, vy);
        tag.putDouble(FLIGHT_VEL_Z_TAG, vz);
        clone.setDeltaMovement(vx, vy, vz);
        clone.hurtMarked = true;
        clone.fallDistance = 0.0f;
        if (clone.tickCount % FLIGHT_TRAIL_INTERVAL == 0) {
            level.sendParticles(ParticleTypes.END_ROD,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.4d, clone.getZ(),
                    2, 0.18d, 0.2d, 0.18d, 0.01d);
        }
        return true;
    }

    /**
     * The point in the world one clone should hover at relative to {@code anchor}.
     *
     * <p>Escort flight is a loose three-dimensional cloud around the caster's sides and back:
     * every clone owns a lateral side and a bearing in the safe side/back sectors, so nothing
     * hovers in the front cone over the crosshair. That bearing is tracked in world space and
     * eased toward its target angle each tick (quicker only while it has to slide out of the
     * front cone), which makes a turn spread the squad sideways gracefully instead of snapping
     * everyone into place, and turning around never parks them all directly behind the back.
     * Radius and height come from per-clone noise plus slow out-of-phase sine drifts, so each
     * copy bobs, breathes and shifts a little, with some below the caster and some above. A fight
     * target still gets a ring, with random height and radius and a slow weave so flankers do not
     * look frozen.</p>
     */
    private static Vec3 formationPoint(ShadowCloneEntity clone, Entity anchor, boolean combat) {
        int id = clone.getId();
        double tick = clone.tickCount;
        if (combat) {
            int slot = Math.floorMod(id, FORMATION_SLOTS);
            double phase = cloneNoise(clone, 7L) * (Math.PI * 2.0d);
            double angle = (slot / (double) FORMATION_SLOTS) * (Math.PI * 2.0d)
                    + Math.sin(tick * 0.02d + phase) * 0.25d;
            double radius = COMBAT_RING_RADIUS + cloneNoise(clone, 5L) * 0.8d
                    + Math.sin(tick * 0.03d + phase) * 0.2d;
            double vertical = (cloneNoise(clone, 6L) - 0.5d) * 1.0d
                    + Math.sin(tick * 0.05d + phase) * 0.15d;
            double centerY = anchor.getY() + anchor.getBbHeight() * 0.5d
                    - clone.getBbHeight() * 0.5d + vertical;
            return new Vec3(anchor.getX() + Math.cos(angle) * radius, centerY,
                    anchor.getZ() + Math.sin(angle) * radius);
        }
        double angle = anchor instanceof Player player
                ? escortAngle(clone, player)
                : id * 2.399963229728653d;
        double phase = cloneNoise(clone, 2L) * (Math.PI * 2.0d);
        double radius = ESCORT_RADIUS + cloneNoise(clone, 3L) * ESCORT_RADIUS_SPREAD
                + Math.sin(tick * 0.028d + phase * 0.7d) * 0.4d;
        double height = ESCORT_HEIGHT_MIN + cloneNoise(clone, 4L) * ESCORT_HEIGHT_SPREAD
                + Math.sin(tick * 0.055d + phase * 1.3d) * 0.35d;
        return new Vec3(anchor.getX() + Math.cos(angle) * radius,
                anchor.getY() + height,
                anchor.getZ() + Math.sin(angle) * radius);
    }

    /**
     * Current world-space bearing of this clone's escort slot. Sideways changes are spread over
     * several ticks with an eased angular rate instead of following the caster's yaw instantly.
     */
    private static double escortAngle(ShadowCloneEntity clone, Player owner) {
        double desired = desiredEscortAngle(clone, owner);
        if (!(clone.level() instanceof ServerLevel)) {
            return desired;
        }
        CompoundTag tag = clone.getPersistentData();
        if (tag.contains(ESCORT_ANGLE_TAG) && tag.getInt(ESCORT_TICK_TAG) == clone.tickCount) {
            return tag.getDouble(ESCORT_ANGLE_TAG);
        }
        double current;
        if (!tag.contains(ESCORT_ANGLE_TAG)) {
            // First flight: materialise already in the slot instead of swooping across the view.
            current = desired;
        } else {
            current = tag.getDouble(ESCORT_ANGLE_TAG);
            double delta = wrapAngle(desired - current);
            double forward = forwardBearing(owner);
            double relative = Math.abs(wrapAngle(current - forward));
            // Blend angular speed smoothly from the calm cruise turn to the quicker slide when
            // the clone ends up near the look direction.
            double penetration = Mth.clamp((ESCORT_FRONT_CLEAR - relative) / 0.25d, 0.0d, 1.0d);
            penetration = penetration * penetration * (3.0d - 2.0d * penetration);
            double maxStep = ESCORT_TURN_RATE
                    + (ESCORT_FRONT_TURN_RATE - ESCORT_TURN_RATE) * penetration;
            current = wrapAngle(current
                    + Mth.clamp(delta * ESCORT_TURN_GAIN, -maxStep, maxStep));
        }
        tag.putDouble(ESCORT_ANGLE_TAG, current);
        tag.putInt(ESCORT_TICK_TAG, clone.tickCount);
        return current;
    }

    /** Desired world bearing for the clone's own side/back slot, with a gentle lateral sway. */
    private static double desiredEscortAngle(ShadowCloneEntity clone, Player owner) {
        int id = clone.getId();
        double tick = clone.tickCount;
        boolean leftSide = Math.floorMod(id, 2) == 0;
        int band = Math.floorMod(id / 2, 4);
        double phase = cloneNoise(clone, 2L) * (Math.PI * 2.0d);
        double offset = ESCORT_SIDE_MIN + (band / 3.0d) * ESCORT_SIDE_SPREAD
                + (cloneNoise(clone, 1L) - 0.5d) * 0.16d
                + Math.sin(tick * 0.012d + phase) * ESCORT_SIDE_SWAY
                + Math.sin(tick * 0.031d + phase * 1.7d) * 0.05d;
        return wrapAngle(forwardBearing(owner) + (leftSide ? offset : -offset));
    }

    private static double forwardBearing(Entity anchor) {
        return anchor.getYRot() * (Math.PI / 180.0d) + Math.PI * 0.5d;
    }

    private static double wrapAngle(double radians) {
        double wrapped = radians;
        while (wrapped > Math.PI) {
            wrapped -= Math.PI * 2.0d;
        }
        while (wrapped < -Math.PI) {
            wrapped += Math.PI * 2.0d;
        }
        return wrapped;
    }

    /** Stable per-clone pseudo-random number in {@code [0, 1)} derived from its UUID and a salt. */
    private static double cloneNoise(ShadowCloneEntity clone, long salt) {
        long z = clone.getUUID().getMostSignificantBits()
                ^ Long.rotateLeft(clone.getUUID().getLeastSignificantBits(), 27)
                ^ (salt * 0x9E3779B97F4A7C15L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return (z >>> 11) * 0x1.0p-53;
    }

    /** Pushes a candidate slot away from live clones of the same caster so they do not overlap. */
    private static Vec3 separateFromClones(ShadowCloneEntity clone, Player owner, Vec3 target) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return target;
        }
        double pushX = 0.0d;
        double pushZ = 0.0d;
        double limitSqr = CLONE_SEPARATION * CLONE_SEPARATION;
        for (ShadowCloneEntity other : level.getEntitiesOfClass(ShadowCloneEntity.class,
                clone.getBoundingBox().inflate(CLONE_SEPARATION + 1.0d),
                candidate -> candidate != clone && candidate.isAlive() && !candidate.isWorker()
                        && !candidate.isMeditating() && candidate.isOwnedBy(owner))) {
            double dx = target.x - other.getX();
            double dy = target.y - other.getY();
            double dz = target.z - other.getZ();
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr >= limitSqr) {
                continue;
            }
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            if (horizontal < 1.0E-3d) {
                double angle = clone.getId() * 2.399963229728653d;
                dx = Math.cos(angle);
                dz = Math.sin(angle);
            } else {
                dx /= horizontal;
                dz /= horizontal;
            }
            double strength = CLONE_SEPARATION - Math.sqrt(distSqr);
            pushX += dx * strength;
            pushZ += dz * strength;
        }
        if (pushX == 0.0d && pushZ == 0.0d) {
            return target;
        }
        return new Vec3(target.x + pushX, target.y, target.z + pushZ);
    }

    /**
     * Escort slot for a clone around its caster, used by the follow goal's long-range teleport so a
     * flying caster's copies reappear spread around them instead of at one point in the air.
     */
    public static Vec3 escortFormationPoint(ShadowCloneEntity clone, Player owner) {
        return separateFromClones(clone, owner, formationPoint(clone, owner, false));
    }

    /** Forgets the smoothed flight velocity so a teleport starts an easy acceleration from rest. */
    public static void resetFlightVelocity(ShadowCloneEntity clone) {
        CompoundTag tag = clone.getPersistentData();
        tag.remove(FLIGHT_VEL_X_TAG);
        tag.remove(FLIGHT_VEL_Y_TAG);
        tag.remove(FLIGHT_VEL_Z_TAG);
    }

    /** Marks an airborne teleported copy as already in flight, so it holds its slot instead of falling. */
    public static void beginTraversalFlight(ShadowCloneEntity clone) {
        if (clone == null || clone.level().isClientSide) {
            return;
        }
        clone.setNoGravity(true);
        clone.getPersistentData().putBoolean(TRAVERSAL_NOGRAVITY_TAG, true);
        resetFlightVelocity(clone);
    }

    /** Ends traversal flight at once, used when a long-range recall sets the copy down on the ground. */
    public static void stopTraversalFlight(ShadowCloneEntity clone) {
        if (clone == null || clone.level().isClientSide) {
            return;
        }
        releaseTraversal(clone);
    }

    private static void releaseTraversal(ShadowCloneEntity clone) {
        CompoundTag tag = clone.getPersistentData();
        if (tag.getBoolean(TRAVERSAL_NOGRAVITY_TAG)) {
            tag.remove(TRAVERSAL_NOGRAVITY_TAG);
            clone.setNoGravity(false);
            resetFlightVelocity(clone);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Death: Gudodama companion burst
    // ---------------------------------------------------------------------------------------------

    public static void onCloneDeath(ShadowCloneEntity clone, net.minecraft.world.damagesource.DamageSource source) {
        if (clone == null || clone.level().isClientSide
                || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null || !GudodamaFormAbility.isActive(data)) {
            return;
        }
        Player owner = clone.getOwner();
        float mastery = Mastery.level(data, GudodamaFormAbility.ID);
        float damage = ChakraScaling.scaleFlat(data, 5.0f + 5.0f * mastery);
        int struck = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                clone.getBoundingBox().inflate(4.0d),
                entity -> isEnemy(clone, owner, entity))) {
            KillCredit.creditHelper(clone, target);
            if (target.hurt(clone.damageSources().magic(), damage) && target.isAlive()) {
                Vec3 away = target.position().subtract(clone.position());
                away = new Vec3(away.x, 0.0d, away.z);
                if (away.lengthSqr() < 1.0E-4d) {
                    away = new Vec3(0.0d, 0.0d, 1.0d);
                } else {
                    away = away.normalize();
                }
                target.push(away.x * 0.7d, 0.2d, away.z * 0.7d);
                target.hurtMarked = true;
            }
            struck++;
        }
        level.sendParticles(ParticleTypes.EXPLOSION,
                clone.getX(), clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.sendParticles(ParticleTypes.SQUID_INK,
                clone.getX(), clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                16, 1.0d, 0.5d, 1.0d, 0.03d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.65f, 1.3f);
        WorkerTrace.event(clone, "GUDODAMA_BURST",
                "targets=" + struck + " damage=" + String.format(Locale.ROOT, "%.1f", damage));
    }

    // ---------------------------------------------------------------------------------------------
    // Shared helper
    // ---------------------------------------------------------------------------------------------

    /** A living body on the other side from the copy's caster, or false for friends and the caster. */
    public static boolean isEnemy(ShadowCloneEntity clone, Player owner, LivingEntity candidate) {
        if (candidate == null || candidate == clone || candidate == owner
                || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (owner != null && Friends.isOwnSide(owner, candidate)) {
            return false;
        }
        return !(candidate instanceof ShadowCloneEntity other
                && owner != null && other.isOwnedBy(owner));
    }

    // ---------------------------------------------------------------------------------------------
    // Event-driven helpers
    // ---------------------------------------------------------------------------------------------

}
