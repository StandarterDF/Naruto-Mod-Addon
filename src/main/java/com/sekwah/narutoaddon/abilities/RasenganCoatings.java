package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.jutsus.FlameFistAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The shared coating table for the Rasengan and the Rasenshuriken.
 *
 * <p>A coating is an active stance or mode worn while the sphere is built. The bonuses are additive
 * on the flat part of the hit, while every status is applied to every body the technique touches.
 * The tailed coating's share of the target's maximum health is the only percentage piece and is
 * handled by the caller so the Rasenshuriken can keep it on the direct target alone.</p>
 */
public final class RasenganCoatings {

    public static final float FIRE_FLAT = 0.25f;
    public static final float WATER_FLAT = 0.15f;
    public static final float AMATERASU_FLAT = 0.25f;
    public static final float TAILED_FLAT = 0.50f;

    public static final float FIRE_EXTRA_PER_TICK = 0.15f;
    public static final float WATER_EXTRA_PER_TICK = 0.15f;
    public static final float AMATERASU_EXTRA_PER_TICK = 0.25f;
    public static final float TAILED_EXTRA_PER_TICK = 0.30f;

    public static final float TAILED_SHARE = 0.03f;

    /** Burn length of the fire coating, in seconds. */
    public static final int FIRE_BURN_SECONDS = 6;

    /** Duration of the water coating's choking brand, in ticks. */
    public static final int WATER_CHOKE_TICKS = 6 * 20;

    /** Water damage per second while the choke lasts. */
    public static final float WATER_CHOKE_DPS = 1.5f;

    public static final String WATER_CHOKE_UNTIL_TAG = "narutomod:rasengan_water_choke_until";
    public static final String WATER_CHOKE_SOURCE_TAG = "narutomod:rasengan_water_choke_source";

    private RasenganCoatings() {
    }

    /** @return the coating bits active for this caster's stances and modes right now. */
    public static int coatingFlags(INinjaData ninjaData) {
        if (ninjaData == null) {
            return 0;
        }
        int flags = 0;
        if (FlameFistAbility.isActive(ninjaData)) {
            flags |= ModeSynergyRules.EMPOWER_FIRE;
        }
        if (WaterHandAbility.isActive(ninjaData)) {
            flags |= ModeSynergyRules.EMPOWER_WATER;
        }
        if (SusanooKagutsuchiAbility.isActive(ninjaData)) {
            flags |= ModeSynergyRules.EMPOWER_AMATERASU;
        }
        int cloak = ModeSynergyRules.cloakStage(ninjaData);
        if (cloak >= 2) {
            flags |= ModeSynergyRules.EMPOWER_TAILED;
        }
        return flags;
    }

    /** @return the additive flat-damage multiplier carried by these coating bits. */
    public static float flatMultiplier(int flags) {
        float multiplier = 1.0f;
        if ((flags & ModeSynergyRules.EMPOWER_FIRE) != 0) {
            multiplier += FIRE_FLAT;
        }
        if ((flags & ModeSynergyRules.EMPOWER_WATER) != 0) {
            multiplier += WATER_FLAT;
        }
        if ((flags & ModeSynergyRules.EMPOWER_AMATERASU) != 0) {
            multiplier += AMATERASU_FLAT;
        }
        if ((flags & ModeSynergyRules.EMPOWER_TAILED) != 0) {
            multiplier += TAILED_FLAT;
        }
        return multiplier;
    }

    /** @return the extra chakra burned per held tick for these coating bits. */
    public static float extraUpkeepPerTick(int flags) {
        float extra = 0.0f;
        if ((flags & ModeSynergyRules.EMPOWER_FIRE) != 0) {
            extra += FIRE_EXTRA_PER_TICK;
        }
        if ((flags & ModeSynergyRules.EMPOWER_WATER) != 0) {
            extra += WATER_EXTRA_PER_TICK;
        }
        if ((flags & ModeSynergyRules.EMPOWER_AMATERASU) != 0) {
            extra += AMATERASU_EXTRA_PER_TICK;
        }
        if ((flags & ModeSynergyRules.EMPOWER_TAILED) != 0) {
            extra += TAILED_EXTRA_PER_TICK;
        }
        return extra;
    }

    /** @return whether any coating bit (not the Sage/Six Paths bits) is set. */
    public static boolean hasCoating(int flags) {
        int mask = ModeSynergyRules.EMPOWER_FIRE | ModeSynergyRules.EMPOWER_WATER
                | ModeSynergyRules.EMPOWER_AMATERASU | ModeSynergyRules.EMPOWER_TAILED;
        return (flags & mask) != 0;
    }

    /** Puts every coating status on a body the technique hurt. Server side only. */
    public static void applyStatuses(ServerLevel level, LivingEntity target, Player caster, int flags) {
        if (level == null || target == null || !target.isAlive()) {
            return;
        }
        if ((flags & ModeSynergyRules.EMPOWER_FIRE) != 0) {
            target.setSecondsOnFire(FIRE_BURN_SECONDS);
        }
        if ((flags & ModeSynergyRules.EMPOWER_WATER) != 0) {
            applyWaterChoke(level, target, caster);
        }
        if ((flags & ModeSynergyRules.EMPOWER_AMATERASU) != 0 && caster != null) {
            if (!AmaterasuEvents.isBurning(target)) {
                AmaterasuEvents.ignite(level, target, caster);
            }
        }
    }

    /**
     * Paints the active coatings around a point: embers for fire, water droplets for the water
     * hand, black flame motes for Kagutsuchi and a red-orange glow for the tailed cloaks.
     */
    public static void emitCoatingParticles(ServerLevel level, net.minecraft.world.phys.Vec3 pos,
                                            int flags, int count) {
        if (level == null || pos == null || !hasCoating(flags) || count <= 0) {
            return;
        }
        if ((flags & ModeSynergyRules.EMPOWER_FIRE) != 0) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                    pos.x, pos.y, pos.z, count, 0.22d, 0.22d, 0.22d, 0.02d);
        }
        if ((flags & ModeSynergyRules.EMPOWER_WATER) != 0) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH,
                    pos.x, pos.y, pos.z, count, 0.25d, 0.25d, 0.25d, 0.05d);
        }
        if ((flags & ModeSynergyRules.EMPOWER_AMATERASU) != 0) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME,
                    pos.x, pos.y, pos.z, count, 0.22d, 0.22d, 0.22d, 0.02d);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK,
                    pos.x, pos.y, pos.z, Math.max(1, count / 2), 0.18d, 0.18d, 0.18d, 0.0d);
        }
        if ((flags & ModeSynergyRules.EMPOWER_TAILED) != 0) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                    pos.x, pos.y, pos.z, count, 0.35d, 0.35d, 0.35d, 0.05d);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA,
                    pos.x, pos.y, pos.z, Math.max(1, count / 3), 0.3d, 0.3d, 0.3d, 0.0d);
        }
    }

    /** Mixes the coatings into a single RGB tint for the spinning disc. */
    public static float[] tint(int flags) {
        float r = 1.0f;
        float g = 1.0f;
        float b = 1.0f;
        if ((flags & ModeSynergyRules.EMPOWER_FIRE) != 0) {
            r *= 1.0f;
            g *= 0.55f;
            b *= 0.25f;
        }
        if ((flags & ModeSynergyRules.EMPOWER_WATER) != 0) {
            r *= 0.35f;
            g *= 0.65f;
            b *= 1.0f;
        }
        if ((flags & ModeSynergyRules.EMPOWER_AMATERASU) != 0) {
            r *= 0.45f;
            g *= 0.15f;
            b *= 0.55f;
        }
        if ((flags & ModeSynergyRules.EMPOWER_TAILED) != 0) {
            r *= 1.0f;
            g *= 0.45f;
            b *= 0.2f;
        }
        return new float[]{Math.max(0.2f, r), Math.max(0.2f, g), Math.max(0.2f, b)};
    }

    /** Brands a body with the water coating's choking water for six seconds. */
    public static void applyWaterChoke(ServerLevel level, LivingEntity target, Player caster) {
        target.getPersistentData().putLong(WATER_CHOKE_UNTIL_TAG,
                level.getGameTime() + WATER_CHOKE_TICKS);
        if (caster != null) {
            target.getPersistentData().putString(WATER_CHOKE_SOURCE_TAG, caster.getStringUUID());
        } else {
            target.getPersistentData().remove(WATER_CHOKE_SOURCE_TAG);
        }
        // Start the drowning read the moment the water lands; the upkeep hook keeps the air down
        // and pays the water damage once a second while the brand lasts.
        target.setAirSupply(0);
    }
}
