package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ComboGroup;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.IllusoryDoubleAbility;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.SubstitutionLogEntity;
import com.sekwah.narutoaddon.entity.ai.MobStyleGenerator;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChakraOrbEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.FireballJutsuEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.RasenshurikenJutsuEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TailedBallEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.WaterBulletJutsuEntity;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sharingan copy-paste for mobs: a Sharingan mob that sees a player cast a technique (or is hit by
 * that technique's projectile) remembers it for a short while and can throw it back.
 *
 * <p>Only techniques a mob can reproduce are remembered at all. A technique whose context mode is
 * one the mob lacks (Tenseigan, Rinnegan, Dharma eye, a cloak, ...) is never stored, so a Sharingan
 * mob can never answer a Tenseigan orb with one of its own. Techniques that need no mode are always
 * eligible; Sharingan arts need the mob's own Sharingan to be open, and gate arts need the mob to
 * have gates.</p>
 *
 * <p>Memory and per-technique cooldowns live in the mob's persistent data, so they survive a chunk
 * unload like every other {@link MobArts} timer. The actual cast is dispatched from
 * {@link MobArts#chooseAndCast} through {@link #tryCastCopied}.</p>
 */
public final class MobCopyArts {

    public static final String TAG_LEARNED = "narutoaddon:mob_learned_techniques";

    /** How long a copied technique stays in memory. */
    private static final int MEMORY_TICKS = 600;
    /** At most this many copied techniques are kept; the oldest is dropped first. */
    private static final int MAX_LEARNED = 5;
    /** Minimum time between two copied casts by the same mob. */
    private static final int GLOBAL_CAST_CD = 60;
    /** Cooldown of one copied technique after the mob sends it back. */
    private static final int COPIED_CAST_CD = 160;
    private static final double OBSERVE_RADIUS = 24.0d;
    private static final double OBSERVE_RADIUS_SQR = OBSERVE_RADIUS * OBSERVE_RADIUS;

    private static final String COPIED_CD_PREFIX = "narutoaddon:mob_copied_cd_";

    /** Every technique this module knows how to reproduce with mob code. */
    private static final Set<String> SUPPORTED = Set.of(
            "fireball", "water_bullet", "rasengan", "rasenshuriken", "shuriken_shadow",
            "flame_wave", "water_wave", "fire_breath", "water_breath", "wind_breath",
            "earth_breath", "wood_breath",
            "genjutsu", "player_genjutsu", "kurai", "suggestion", "chakra_trail",
            "illusory_double", "shadow_clone", "multi_shadow_clone", "substitution", "henge",
            "chakra_shield", "chakra_dash",
            "amaterasu", "kagutsuchi", "tsukuyomi", "kotoamatsukami",
            "susanoo", "susanoo_kagutsuchi", "kamui",
            "shadow_grab", "kirin");

    private static final Map<String, Float> COSTS = Map.ofEntries(
            Map.entry("fireball", 20.0f),
            Map.entry("water_bullet", 15.0f),
            Map.entry("rasengan", 25.0f),
            Map.entry("rasenshuriken", 40.0f),
            Map.entry("shuriken_shadow", 30.0f),
            Map.entry("flame_wave", 15.0f),
            Map.entry("water_wave", 15.0f),
            Map.entry("fire_breath", 20.0f),
            Map.entry("water_breath", 20.0f),
            Map.entry("wind_breath", 20.0f),
            Map.entry("earth_breath", 20.0f),
            Map.entry("wood_breath", 20.0f),
            Map.entry("genjutsu", 35.0f),
            Map.entry("player_genjutsu", 40.0f),
            Map.entry("kurai", 12.0f),
            Map.entry("suggestion", 10.0f),
            Map.entry("chakra_trail", 10.0f),
            Map.entry("illusory_double", 25.0f),
            Map.entry("shadow_clone", 40.0f),
            Map.entry("multi_shadow_clone", 60.0f),
            Map.entry("substitution", 20.0f),
            Map.entry("henge", 30.0f),
            Map.entry("chakra_shield", 25.0f),
            Map.entry("chakra_dash", 8.0f),
            Map.entry("amaterasu", 45.0f),
            Map.entry("kagutsuchi", 30.0f),
            Map.entry("tsukuyomi", 35.0f),
            Map.entry("kotoamatsukami", 40.0f),
            Map.entry("susanoo", 40.0f),
            Map.entry("susanoo_kagutsuchi", 55.0f),
            Map.entry("kamui", 30.0f),
            Map.entry("shadow_grab", 20.0f),
            Map.entry("kirin", 60.0f));

    private MobCopyArts() {
    }

    // ---------------------------------------------------------------------------------------------
    // Observation: the player has just cast something a Sharingan can read
    // ---------------------------------------------------------------------------------------------

    /**
     * Called after a player's ability body has run. Every living Sharingan mob in sight of the
     * caster copies the technique if it can reproduce it.
     */
    public static void onPlayerCast(Player caster, Ability ability) {
        if (caster == null || caster.level().isClientSide || ability == null) {
            return;
        }
        // A stance is not a technique aimed at a body: only one-shot and held casts are copied.
        if (ability.activationType() == Ability.ActivationType.TOGGLE) {
            return;
        }
        ResourceLocation id = NarutoAbilities.idOf(ability);
        if (id == null) {
            return;
        }
        String path = id.getPath();
        if (!SUPPORTED.contains(path)) {
            return;
        }
        long now = caster.level().getGameTime();
        AABB box = caster.getBoundingBox().inflate(OBSERVE_RADIUS);
        for (Mob mob : caster.level().getEntitiesOfClass(Mob.class, box)) {
            if (!isSharinganObserver(mob) || mob.distanceToSqr(caster) > OBSERVE_RADIUS_SQR
                    || !mob.hasLineOfSight(caster)) {
                continue;
            }
            MobArts.ensureStyle(mob);
            if (!canLearn(mob, path, now)) {
                continue;
            }
            teach(mob, path, now);
        }
    }

    /**
     * Called when a player-owned projectile lands on a styled mob: the impact itself teaches the
     * technique even if the cast happened outside the observation radius or behind a wall.
     */
    public static void onPlayerProjectileHit(Mob victim, LivingEntity shooter, Entity direct,
                                             DamageSource source, long now) {
        if (victim == null || victim.level().isClientSide || !(shooter instanceof Player)
                || direct == null || !isSharinganObserver(victim)) {
            return;
        }
        MobArts.ensureStyle(victim);
        String path = projectileTechnique(direct, source);
        if (path == null || !SUPPORTED.contains(path) || !canLearn(victim, path, now)) {
            return;
        }
        teach(victim, path, now);
    }

    private static String projectileTechnique(Entity direct, DamageSource source) {
        if (direct instanceof FireballJutsuEntity) {
            return "fireball";
        }
        if (direct instanceof WaterBulletJutsuEntity) {
            return "water_bullet";
        }
        if (direct instanceof RasenshurikenJutsuEntity) {
            return "rasenshuriken";
        }
        if (direct instanceof TailedBallEntity) {
            return "tailed_ball";
        }
        if (direct instanceof ChakraOrbEntity orb) {
            return orb.getStyle() == 1 ? "orb_shot" : "gudodama_launch";
        }
        return TechniqueDamage.pathForDamageSource(source);
    }

    private static boolean isSharinganObserver(Mob mob) {
        if (mob == null || !mob.isAlive() || mob.isSpectator() || !NarutoConfig.mobJutsuEnabled) {
            return false;
        }
        if (MobArts.isMobClone(mob) || MobArts.isHengeDisguise(mob)) {
            return false;
        }
        return MobArts.isSharinganEye(mob);
    }

    /**
     * @return true when the mob may keep this technique: its Sharingan can open and every context
     *         mode the technique needs is one the mob actually has.
     */
    private static boolean canLearn(Mob mob, String path, long now) {
        if (!MobArts.openEyeForCopy(mob, now)) {
            return false;
        }
        ResourceLocation required = ComboGroup.requiredFor(new ResourceLocation("narutoaddon", path));
        return modeAvailable(mob, required);
    }

    private static boolean modeAvailable(Mob mob, ResourceLocation required) {
        if (required == null) {
            return true;
        }
        return switch (required.getPath()) {
            case "sharingan" -> MobArts.isSharinganEye(mob);
            case "byakugan" -> MobArts.isByakuganEye(mob);
            case "eight_gates" -> mob.getPersistentData().getInt(MobArts.TAG_GATES_LEVEL) > 0;
            // Susanoo and its flame stage belong to the Mangekyo; the base Sharingan never gets them.
            case "susanoo" -> MobArts.isMangekyoEye(mob)
                    && MobArts.hasMove(mob, MobStyleGenerator.SUSANOO);
            default -> false;
        };
    }

    private static void teach(Mob mob, String path, long now) {
        CompoundTag data = mob.getPersistentData();
        CompoundTag learned = data.getCompound(TAG_LEARNED);
        prune(learned, now);
        boolean fresh = !learned.contains(path);
        if (fresh && learned.size() >= MAX_LEARNED) {
            String oldest = null;
            long oldestExpiry = Long.MAX_VALUE;
            for (String key : learned.getAllKeys()) {
                long expiry = learned.getLong(key);
                if (expiry < oldestExpiry) {
                    oldestExpiry = expiry;
                    oldest = key;
                }
            }
            if (oldest != null) {
                learned.remove(oldest);
            }
        }
        learned.putLong(path, now + MEMORY_TICKS);
        data.put(TAG_LEARNED, learned);
        if (fresh && mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                    mob.getY() + mob.getBbHeight() * 0.7d, mob.getZ(),
                    14, 0.4d, 0.4d, 0.4d, 0.02d);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.45f, 1.35f);
        }
    }

    private static void prune(CompoundTag learned, long now) {
        List<String> expired = new ArrayList<>();
        for (String key : learned.getAllKeys()) {
            if (learned.getLong(key) <= now) {
                expired.add(key);
            }
        }
        for (String key : expired) {
            learned.remove(key);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Casting back
    // ---------------------------------------------------------------------------------------------

    /**
     * Tries to answer with one remembered technique. Called from {@code MobArts#chooseAndCast}
     * before the ordinary style actions, so a copied answer is prompt.
     */
    public static boolean tryCastCopied(Mob mob, ServerLevel level, LivingEntity target, long now,
                                        double distance, boolean los) {
        if (target == null || !target.isAlive() || !MobArts.isSharinganEye(mob)) {
            return false;
        }
        CompoundTag data = mob.getPersistentData();
        CompoundTag learned = data.getCompound(TAG_LEARNED);
        if (learned.isEmpty()) {
            return false;
        }
        prune(learned, now);
        if (learned.isEmpty()) {
            data.put(TAG_LEARNED, learned);
            return false;
        }
        if (!MobArts.ready(mob, "copied_cast", now)) {
            data.put(TAG_LEARNED, learned);
            return false;
        }
        List<String> paths = new ArrayList<>(learned.getAllKeys());
        paths.sort(Comparator.comparingLong((String p) -> learned.getLong(p)).reversed());
        for (String path : paths) {
            if (!SUPPORTED.contains(path) || !MobArts.ready(mob, COPIED_CD_PREFIX + path, now)) {
                continue;
            }
            if (!modeActiveNow(mob, path, now)) {
                continue;
            }
            if (!cast(mob, level, target, now, path, distance, los)) {
                continue;
            }
            MobArts.setCooldown(mob, COPIED_CD_PREFIX + path, now, COPIED_CAST_CD);
            MobArts.setCooldown(mob, "copied_cast", now, GLOBAL_CAST_CD);
            data.put(TAG_LEARNED, learned);
            level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                    mob.getY() + mob.getBbHeight() * 0.75d, mob.getZ(),
                    12, 0.35d, 0.35d, 0.35d, 0.02d);
            return true;
        }
        data.put(TAG_LEARNED, learned);
        return false;
    }

    private static boolean modeActiveNow(Mob mob, String path, long now) {
        ResourceLocation required = ComboGroup.requiredFor(new ResourceLocation("narutoaddon", path));
        if (required == null) {
            return true;
        }
        return switch (required.getPath()) {
            case "sharingan" -> MobArts.isSharinganEye(mob) && MobArts.eyeOpen(mob, now);
            case "eight_gates" -> MobArts.active(mob, MobStyleGenerator.EIGHT_GATES, now);
            case "susanoo" -> MobArts.isMangekyoEye(mob)
                    && MobArts.eyeOpen(mob, now)
                    && MobArts.hasMove(mob, MobStyleGenerator.SUSANOO);
            default -> false;
        };
    }

    private static boolean cast(Mob mob, ServerLevel level, LivingEntity target, long now,
                                String path, double distance, boolean los) {
        float cost = COSTS.getOrDefault(path, 20.0f);
        switch (path) {
            case "fireball": {
                if (!MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.faceToward(mob, target);
                Vec3 dir = aimDirection(mob, target);
                FireballJutsuEntity ball = new FireballJutsuEntity(mob, dir.x, dir.y, dir.z);
                ball.setMastery(0.25f);
                level.addFreshEntity(ball);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f);
                return true;
            }
            case "water_bullet": {
                if (distance < 3.0d || !los || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.faceToward(mob, target);
                MobArts.castWaterBullet(mob, level, target);
                return true;
            }
            case "rasengan": {
                if (distance > 4.0d || !los || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.faceToward(mob, target);
                float damage = 10.0f;
                target.hurt(mob.damageSources().mobAttack(mob), damage * 0.6f);
                if (target.isAlive()) {
                    target.invulnerableTime = 0;
                    target.hurt(mob.damageSources().magic(), damage * 0.4f);
                }
                Vec3 push = target.position().subtract(mob.position());
                if (push.lengthSqr() > 1.0E-4d) {
                    push = push.normalize().scale(1.4d);
                    target.setDeltaMovement(push.x, 0.55d, push.z);
                    target.hurtMarked = true;
                }
                level.sendParticles(ParticleTypes.ENCHANT, target.getX(),
                        target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                        18, 0.4d, 0.4d, 0.4d, 0.06d);
                level.sendParticles(ParticleTypes.CLOUD, mob.getX(),
                        mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                        12, 0.3d, 0.3d, 0.3d, 0.04d);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0f, 1.0f);
                return true;
            }
            case "rasenshuriken": {
                if (!MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.faceToward(mob, target);
                RasenshurikenJutsuEntity disc = new RasenshurikenJutsuEntity(mob, 0.85d);
                disc.setPower(0.85f);
                disc.setMastery(0.25f);
                level.addFreshEntity(disc);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.15f);
                return true;
            }
            case "shuriken_shadow": {
                if (distance < 3.0d || !los || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.faceToward(mob, target);
                MobArts.castShadowShuriken(mob, level, target, now);
                return true;
            }
            case "flame_wave":
            case "water_wave": {
                if (distance < 2.0d || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.faceToward(mob, target);
                int kind = "flame_wave".equals(path)
                        ? TravellingArcEntity.KIND_FIRE : TravellingArcEntity.KIND_WATER;
                TravellingArcEntity arc = new TravellingArcEntity(level, mob, 9.0d,
                        Math.cos(Math.toRadians(15.0d)), 9.0f, kind, false, 0, 0.0f);
                level.addFreshEntity(arc);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        kind == TravellingArcEntity.KIND_FIRE
                                ? SoundEvents.BLAZE_SHOOT : SoundEvents.PLAYER_SPLASH,
                        SoundSource.PLAYERS, 1.0f, 1.0f);
                return true;
            }
            case "fire_breath":
            case "water_breath":
            case "wind_breath":
            case "earth_breath":
            case "wood_breath": {
                if (distance > 9.0d || !los || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.faceToward(mob, target);
                int kind = switch (path) {
                    case "fire_breath" -> TravellingArcEntity.KIND_FIRE;
                    case "water_breath" -> TravellingArcEntity.KIND_WATER;
                    default -> TravellingArcEntity.KIND_CUT;
                };
                float magic = kind == TravellingArcEntity.KIND_CUT ? 0.3f : 0.0f;
                TravellingArcEntity arc = new TravellingArcEntity(level, mob, 8.0d,
                        Math.cos(Math.toRadians(32.0d)), 8.0f, kind, false, 0, magic);
                level.addFreshEntity(arc);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        kind == TravellingArcEntity.KIND_FIRE
                                ? SoundEvents.BLAZE_SHOOT : SoundEvents.PLAYER_SPLASH,
                        SoundSource.PLAYERS, 0.9f, 1.0f);
                return true;
            }
            case "genjutsu": {
                if (distance > 16.0d || !los || !NarutoConfig.genjutsuOnPlayers
                        || !MobArts.mayIllude(target) || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.castGenjutsu(mob, level, target);
                return true;
            }
            case "player_genjutsu": {
                if (!(target instanceof Player player) || distance > 12.0d || !los
                        || !NarutoConfig.genjutsuOnPlayers || !MobArts.mayIllude(player)
                        || GenjutsuEvents.isUnderGenjutsu(player) || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.castPlayerGenjutsu(mob, level, player);
                return true;
            }
            case "kurai": {
                if (distance > 12.0d || !los || !MobArts.mayIllude(target)
                        || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.markMental(target, now);
                if (!(target instanceof Player player)
                        || GenjutsuEvents.playerFallsForIllusion(player)) {
                    target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, true));
                    target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, true));
                    target.getPersistentData().putLong("narutomod:kurai_until", now + 80L);
                }
                level.sendParticles(ParticleTypes.WITCH, target.getX(),
                        target.getY() + target.getBbHeight() * 0.8d, target.getZ(),
                        20, 0.4d, 0.6d, 0.4d, 0.02d);
                return true;
            }
            case "suggestion": {
                if (distance > 12.0d || !los || !MobArts.mayIllude(target)
                        || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.markMental(target, now);
                if (target instanceof Mob other) {
                    other.setTarget(null);
                } else if (target instanceof Player player
                        && GenjutsuEvents.playerFallsForIllusion(player)) {
                    player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, true));
                    player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, false, true));
                }
                level.sendParticles(ParticleTypes.WITCH, target.getX(),
                        target.getY() + target.getBbHeight() * 0.8d, target.getZ(),
                        12, 0.4d, 0.5d, 0.4d, 0.02d);
                return true;
            }
            case "chakra_trail": {
                if (distance > 16.0d || !los || !MobArts.pay(mob, cost)) {
                    return false;
                }
                mob.getPersistentData().putString(MobArts.TAG_TRAIL_TARGET, target.getStringUUID());
                mob.getPersistentData().putLong(MobArts.TAG_TRAIL_UNTIL, now + 200L);
                level.sendParticles(ParticleTypes.ENCHANT, target.getX(),
                        target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                        16, 0.4d, 0.5d, 0.4d, 0.02d);
                return true;
            }
            case "amaterasu": {
                if (distance > 16.0d || !los || !MobArts.mayIllude(target)
                        || !MobArts.heavySlotAvailable(mob, now) || !MobArts.pay(mob, cost)) {
                    return false;
                }
                return MobArts.queueStrongCast(mob, target, "amaterasu", now);
            }
            case "tsukuyomi": {
                if (distance > 12.0d || !los || !MobArts.mayIllude(target)
                        || !MobArts.heavySlotAvailable(mob, now) || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.markMental(target, now);
                return MobArts.queueStrongCast(mob, target, "tsukuyomi", now);
            }
            case "kotoamatsukami": {
                if (distance > 10.0d || !los || !MobArts.mayIllude(target)
                        || !MobArts.heavySlotAvailable(mob, now) || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.markMental(target, now);
                return MobArts.queueStrongCast(mob, target, "kotoamatsukami", now);
            }
            case "kagutsuchi": {
                if (distance > 12.0d || !MobArts.heavySlotAvailable(mob, now)
                        || !MobArts.pay(mob, cost)) {
                    return false;
                }
                return MobArts.queueStrongCast(mob, target, "kagutsuchi", now);
            }
            case "susanoo": {
                if (MobArts.active(mob, MobStyleGenerator.SUSANOO, now)
                        || !MobArts.heavySlotAvailable(mob, now) || !MobArts.pay(mob, cost)) {
                    return false;
                }
                return MobArts.queueStrongCast(mob, target, "susanoo", now);
            }
            case "susanoo_kagutsuchi": {
                if (!MobArts.heavySlotAvailable(mob, now) || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.castSusanoo(mob, level, now);
                MobArts.castKagutsuchi(mob, level, now);
                return true;
            }
            case "kamui": {
                if (distance > 16.0d || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.castKamui(mob, level, target, now);
                return true;
            }
            case "illusory_double": {
                if (!NarutoConfig.sharinganEnabled || !MobArts.pay(mob, cost)) {
                    return false;
                }
                spawnIllusoryDouble(mob, level, target, now);
                return true;
            }
            case "shadow_clone": {
                if (!MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.spawnClones(mob, level, 1, now);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.2f);
                return true;
            }
            case "multi_shadow_clone": {
                if (!MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.spawnClones(mob, level, 2 + mob.getRandom().nextInt(2), now);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 1.1f);
                return true;
            }
            case "substitution": {
                Vec3 spot = MobArts.findSubstitutionSpot(mob, target, level);
                if (spot == null || !MobArts.pay(mob, cost)) {
                    return false;
                }
                Vec3 origin = mob.position();
                SubstitutionLogEntity log = new SubstitutionLogEntity(level);
                log.setPos(origin.x, origin.y + 1.0d, origin.z);
                level.addFreshEntity(log);
                mob.getNavigation().stop();
                mob.teleportTo(spot.x, spot.y, spot.z);
                mob.fallDistance = 0.0f;
                BossSaveCleanse.cleanseBoss(mob);
                mob.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 10, 0, false, false));
                level.sendParticles(ParticleTypes.CLOUD, origin.x,
                        origin.y + mob.getBbHeight() * 0.5d, origin.z,
                        60, 0.5d, 0.7d, 0.5d, 0.0d);
                level.playSound(null, origin.x, origin.y, origin.z,
                        SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.4f);
                return true;
            }
            case "henge": {
                if (!(target instanceof Player) || !NarutoConfig.hengeEnabled
                        || !MobArts.pay(mob, cost)) {
                    return false;
                }
                return MobArts.startHenge(mob, level, now);
            }
            case "chakra_shield": {
                if (mob.getPersistentData().getFloat(MobArts.TAG_SHIELD_POINTS) > 0.0f
                        || !MobArts.pay(mob, cost)) {
                    return false;
                }
                MobArts.activateChakraShield(mob, level, now);
                return true;
            }
            case "chakra_dash": {
                if (distance < 4.0d || !MobArts.pay(mob, cost)) {
                    return false;
                }
                return MobArts.castChakraDash(mob, level, target);
            }
            case "shadow_grab": {
                if (distance > 16.0d || !los || !MobArts.pay(mob, cost)) {
                    return false;
                }
                return MobArts.beginShadowHold(mob, level, target);
            }
            case "kirin": {
                if (!level.isThundering() || !MobArts.pay(mob, cost)) {
                    return false;
                }
                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
                if (bolt == null) {
                    return false;
                }
                bolt.moveTo(target.getX(), target.getY(), target.getZ());
                bolt.setVisualOnly(true);
                level.addFreshEntity(bolt);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(),
                        target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                        30, 0.6d, 1.2d, 0.6d, 0.1d);
                target.hurt(mob.damageSources().lightningBolt(), 20.0f);
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.0f, 1.0f);
                return true;
            }
            default:
                return false;
        }
    }

    private static Vec3 aimDirection(Mob mob, LivingEntity target) {
        Vec3 eye = mob.getEyePosition();
        Vec3 dir = target.getBoundingBox().getCenter().subtract(eye);
        if (dir.lengthSqr() < 1.0E-4d) {
            dir = mob.getViewVector(1.0f);
        }
        return dir.normalize();
    }

    private static void spawnIllusoryDouble(Mob mob, ServerLevel level, LivingEntity target, long now) {
        ResourceLocation typeKey = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        if (typeKey == null) {
            return;
        }
        CompoundTag saved = new CompoundTag();
        mob.saveWithoutId(saved);
        saved.putString("id", typeKey.toString());
        Vec3 look = mob.getLookAngle();
        double horizontal = Math.sqrt(look.x * look.x + look.z * look.z);
        double dx = horizontal < 0.001d ? 0.0d : look.x / horizontal;
        double dz = horizontal < 0.001d ? 1.0d : look.z / horizontal;
        Vec3 spot = mob.position();
        for (double offset : new double[] {1.6d, 0.8d, 0.0d}) {
            Vec3 candidate = mob.position().add(dx * offset, 0.0d, dz * offset);
            if (level.noCollision(mob, mob.getBoundingBox().move(candidate.subtract(mob.position())))) {
                spot = candidate;
                break;
            }
        }
        Mob phantom = MobArts.spawnCloneFromSaved(level, saved, spot, mob.getUUID(), now + 200L);
        if (phantom == null) {
            return;
        }
        CompoundTag data = phantom.getPersistentData();
        data.putBoolean(IllusoryDoubleAbility.MARK_TAG, true);
        data.putLong(IllusoryDoubleAbility.UNTIL_TAG, now + 200L);
        data.remove(MobArts.TAG_CLONE_EXPLOSIVE);
        data.remove(MobArts.TAG_CLONE_TOTEM);
        data.remove(MobArts.TAG_CLONE_SMOKE);
        data.remove(MobArts.TAG_CLONE_CHAKRA);
        data.remove(MobArts.TAG_CLONE_CAMELLIA);
        phantom.setHealth(1.0f);
        if (target != null && MobArts.isValidCloneTarget(phantom, target)) {
            phantom.setTarget(target);
        }
        level.sendParticles(ParticleTypes.CLOUD, phantom.getX(),
                phantom.getY() + phantom.getBbHeight() * 0.5d, phantom.getZ(),
                28, 0.45d, 0.55d, 0.45d, 0.02d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.7f, 1.2f);
    }
}
