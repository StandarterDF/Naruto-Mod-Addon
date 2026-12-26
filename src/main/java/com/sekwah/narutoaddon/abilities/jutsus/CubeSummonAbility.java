package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.DharmaCubeEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Dharma: calls a black cube down onto whatever the caster is looking at.
 *
 * <p>An instant cast, not a hold: the cube is a single heavy technique, and making the caster keep
 * the keys down for it only produced "I pressed it and nothing happened".</p>
 *
 * <p>The target is a real ray cast, not a fixed point in front of the caster: the ray runs from the
 * eyes along the crosshair, stops at the first hostile body or the first block it meets, and the
 * cube is born in the caster's hands, grows in the air and flies there. A beam of dark particles is
 * drawn from the eyes to that spot so the caster sees where the cube is going before it lands.</p>
 */
public class CubeSummonAbility extends Ability implements Ability.Cooldown {

    /** A cube dropping is heard across the field. */
    @Override
    public int noiseRadius() {
        return 24;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "cube_summon");

    private static final float COST = 60.0f;
    private static final int COOLDOWN = 200;

    /** How far the targeting ray reaches, in blocks. */
    private static final double RANGE = 40.0d;

    /** Base full-hit damage; mastery raises it to fifty-two. */
    private static final float DAMAGE = 26.0f;
    private static final float DAMAGE_MAX = 52.0f;

    /** Share of the target's max health the cube takes; the percent part is capped by ScalingDamage.PERCENT_CAP. */
    private static final float SHARE_BASE = 0.07f;
    private static final float SHARE_MAX = 0.10f;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        // Summoning the cube is a real spend on the eye: mid share to Dharma Eye (60).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "dharma_eye"), 2.0f);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float finalSize = Math.round(Mastery.scaled(ninjaData, this,
                DharmaCubeEntity.MIN_SIZE, DharmaCubeEntity.MAX_SIZE));
        finalSize = Mth.clamp(finalSize, DharmaCubeEntity.MIN_SIZE, DharmaCubeEntity.MAX_SIZE);
        Aim aim = aim(level, player, finalSize);
        drawBeam(level, player.getEyePosition(), aim.beamPoint());
        float damage = Mastery.scaled(ninjaData, this, DAMAGE, DAMAGE_MAX);
        float share = Mastery.scaled(ninjaData, this, SHARE_BASE, SHARE_MAX);
        DharmaCubeEntity cube = new DharmaCubeEntity(player, level, aim.center(), aim.target(),
                finalSize, damage, share);
        level.addFreshEntity(cube);
        level.playSound(null, player, net.minecraft.sounds.SoundEvents.EVOKER_CAST_SPELL,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.9f, 0.8f);
    }

    /**
     * Casts the targeting ray and works out where the cube has to fly.
     *
     * <p>An enemy under the crosshair is hit first, then a block; when the ray reaches into open
     * air the ground under its far end is used, so a cast at the horizon still lands somewhere
     * instead of dropping a cube into the void.</p>
     */
    private static Aim aim(ServerLevel level, Player player, float finalSize) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);

        Entity looked = Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity le
                && le.isAlive() && !le.isSpectator() && !Friends.isOwnSide(player, le));
        if (looked instanceof LivingEntity target) {
            Vec3 center = target.getBoundingBox().getCenter();
            return new Aim(center, target, center);
        }

        BlockHitResult hit = Targeting.lookedAtBlock(player, RANGE);
        if (hit != null) {
            // The cube flies to the aimed column and lands on the first surface under it, so a
            // wall, ceiling or cave wall hit still drops onto the floor below that point.
            BlockPos landing = hit.getBlockPos().relative(hit.getDirection());
            double x = landing.getX() + 0.5d;
            double z = landing.getZ() + 0.5d;
            Vec3 from = new Vec3(x, landing.getY() + 0.5d, z);
            Vec3 down = new Vec3(x, level.getMinBuildHeight(), z);
            BlockHitResult floor = level.clip(new ClipContext(from, down,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            double baseY = landing.getY();
            if (floor.getType() == HitResult.Type.BLOCK) {
                baseY = floor.getLocation().y;
            } else {
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        Mth.floor(x), Mth.floor(z));
                if (ground > level.getMinBuildHeight()) {
                    baseY = ground;
                }
            }
            Vec3 center = new Vec3(x, baseY + finalSize * 0.5d, z);
            return new Aim(center, null, hit.getLocation());
        }

        Vec3 reach = eye.add(look.scale(RANGE));
        int x = Mth.floor(reach.x);
        int z = Mth.floor(reach.z);
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        // An unloaded column answers with the bottom of the world; keep the ray's own height there.
        double baseY = ground <= level.getMinBuildHeight() ? reach.y : ground;
        Vec3 center = new Vec3(x + 0.5d, baseY + finalSize * 0.5d, z + 0.5d);
        return new Aim(center, null, reach);
    }

    /**
     * Draws the aim beam: a line of dark, sinking motes from the caster's eyes to the landing spot,
     * plus a flare there. Without it the technique was a silent hit with nothing to watch.
     */
    private static void drawBeam(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 1.0E-4d) {
            return;
        }
        Vec3 step = span.scale(1.0d / length);
        // Keep the first stretch clear, or the start of the beam is a bright blob on the camera.
        double start = Math.min(2.0d, length * 0.5d);
        int points = Math.max(1, (int) ((length - start) * 1.5d));
        DustParticleOptions mote = new DustParticleOptions(new Vector3f(0.55f, 0.34f, 1.0f), 0.90f);
        for (int i = 0; i <= points; i++) {
            Vec3 point = from.add(step.scale(start + (length - start) * i / points));
            level.sendParticles(mote, point.x, point.y, point.z, 1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        level.sendParticles(ParticleTypes.SQUID_INK, to.x, to.y, to.z, 10, 0.4d, 0.4d, 0.4d, 0.02d);
    }

    /**
     * Where the cube appears and what the beam points at.
     *
     * @param center    the point the cube flies to and breaks on
     * @param target    the living body it homes on, or null for a fixed point
     * @param beamPoint the spot on the surface or body the aiming beam ends at
     */
    private record Aim(Vec3 center, @Nullable Entity target, Vec3 beamPoint) {
    }
}
