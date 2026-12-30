package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.KillCredit;
import com.sekwah.narutoaddon.util.ScalingDamage;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Morning Peacock: the single-target finisher of the gates.
 *
 * <p>The caster closes the gap in one burst and lands eight flaming palms on the aimed body before
 * the first blow has finished landing. Everything on the target's line is no longer caught: the
 * flurry is aimed at one body, with only a small share of fire splashing onto neighbours within a
 * couple of blocks. With no target the caster simply dashes forward, which keeps the key useful
 * for closing distance.</p>
 */
public class GatePeacockAbility extends Ability implements Ability.Cooldown {

    /** Eight palms landing at once carry a long way. */
    @Override
    public int noiseRadius() {
        return 20;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "gate_peacock");

    /** How many of the inner gates have to be open before the arms can move this fast. */
    private static final int GATES_REQUIRED = 3;

    /** How far away the aimed body may be, and how far a dash without a target carries. */
    private static final double RANGE = 18.0d;
    private static final double DASH_DISTANCE = 8.0d;
    private static final double STOP_DISTANCE = 1.6d;
    private static final float COST = 35.0f;
    private static final int STAMINA_REGEN_DELAY = 20;
    private static final int COOLDOWN = 240;

    /** Eight palms: physical 3.0 + magic 3.0 per hit, scaled by mastery and open gates. */
    private static final int HITS = 8;
    private static final float PHYSICAL_PER_HIT = 3.0f;
    private static final float MAGIC_PER_HIT = 3.0f;

    /** Share of the target's max health, split across the eight palms and scaled by gates/mastery. */
    private static final float SHARE_PER_SCALE = 0.045f;

    /** Fire that spills onto bodies packed next to the aimed target. */
    private static final double SPLASH_RADIUS = 2.0d;
    private static final float SPLASH_FRACTION = 0.30f;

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
        if (ninjaData.getGateCount() < GATES_REQUIRED) {
            player.displayClientMessage(Component.translatable("jutsu.fail.gate_peacock.gates",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        float scale = EightGatesAbility.techniqueScale(ninjaData);
        LivingEntity target = findTarget(player);
        if (target == null) {
            dashForward(level, player);
            return;
        }

        dashToTarget(level, player, target);
        strike(level, player, ninjaData, target, scale);
    }

    /** @return the living body under the caster's gaze inside range, or null. */
    private static LivingEntity findTarget(Player player) {
        Entity aimed = Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity);
        if (aimed instanceof LivingEntity living && canStrike(player, living)) {
            return living;
        }
        return null;
    }

    /** Steps most of the way to the target, stopping a body-width short so the flurry stays in reach. */
    private static void dashToTarget(ServerLevel level, Player player, LivingEntity target) {
        Vec3 from = player.position();
        Vec3 to = target.position();
        double dx = from.x - to.x;
        double dz = from.z - to.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal < 0.01d) {
            Vec3 look = player.getLookAngle();
            dx = -look.x;
            dz = -look.z;
            horizontal = Math.sqrt(dx * dx + dz * dz);
        }
        if (horizontal < 0.01d) {
            return;
        }
        double step = Math.min(horizontal, STOP_DISTANCE);
        Vec3 destination = new Vec3(to.x + dx / horizontal * step, to.y, to.z + dz / horizontal * step);
        tryTeleport(level, player, destination);
    }

    /** A short dash along the look direction, stopped by solid blocks. */
    private static void dashForward(ServerLevel level, Player player) {
        Vec3 start = player.position();
        Vec3 look = player.getLookAngle();
        Vec3 horizontal = new Vec3(look.x, 0.0d, look.z);
        if (horizontal.lengthSqr() < 0.0001d) {
            horizontal = look;
        }
        horizontal = horizontal.normalize();
        Vec3 desired = start.add(horizontal.scale(DASH_DISTANCE));

        BlockHitResult clip = level.clip(new ClipContext(
                player.getEyePosition(),
                player.getEyePosition().add(horizontal.scale(DASH_DISTANCE + 1.0d)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (clip.getType() == HitResult.Type.BLOCK) {
            desired = new Vec3(clip.getLocation().x, start.y, clip.getLocation().z)
                    .add(horizontal.scale(-0.5d));
        }
        tryTeleport(level, player, desired);
    }

    /** Moves only into free space; an unsafe dash leaves the caster where they were. */
    private static void tryTeleport(ServerLevel level, Player player, Vec3 destination) {
        Vec3 delta = destination.subtract(player.position());
        if (delta.lengthSqr() < 0.0001d) {
            return;
        }
        AABB box = player.getBoundingBox().move(delta);
        if (!level.noCollision(player, box) || !level.noCollision(player, box.deflate(0.01d))) {
            return;
        }
        player.teleportTo(destination.x, destination.y, destination.z);
        player.fallDistance = 0.0f;
    }

    /** Lands the eight-palm flurry on one body and spills fire onto its neighbours. */
    private static void strike(ServerLevel level, Player player, INinjaData ninjaData,
                               LivingEntity target, float scale) {
        float flatPerHit = PHYSICAL_PER_HIT * scale;
        float magicPerHit = MAGIC_PER_HIT * scale;
        float sharePerHit = SHARE_PER_SCALE * scale / HITS;

        for (int hit = 0; hit < HITS && target.isAlive(); hit++) {
            KillCredit.credit(player, target);
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().playerAttack(player),
                    ScalingDamage.percentPlusFlat(target,
                            ChakraScaling.scaleFlat(ninjaData, flatPerHit), sharePerHit));
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().magic(),
                    ChakraScaling.scaleFlat(ninjaData, magicPerHit));

            Vec3 at = target.position().add(0.0d, target.getBbHeight() * 0.6d, 0.0d);
            level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z,
                    4, 0.25d, 0.25d, 0.25d, 0.02d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z,
                    1, 0.1d, 0.1d, 0.1d, 0.0d);
        }

        Vec3 centre = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
        float splashFlat = ChakraScaling.scaleFlat(ninjaData,
                (PHYSICAL_PER_HIT + MAGIC_PER_HIT) * HITS * scale * SPLASH_FRACTION);
        float splashShare = SHARE_PER_SCALE * scale * SPLASH_FRACTION;
        AABB area = target.getBoundingBox().inflate(SPLASH_RADIUS);
        List<LivingEntity> caught = level.getEntitiesOfClass(LivingEntity.class, area,
                other -> other != target && canStrike(player, other));
        for (LivingEntity other : caught) {
            if (other.position().add(0.0d, other.getBbHeight() * 0.5d, 0.0d)
                    .distanceToSqr(centre) > SPLASH_RADIUS * SPLASH_RADIUS) {
                continue;
            }
            KillCredit.credit(player, other);
            other.invulnerableTime = 0;
            other.hurt(player.damageSources().magic(),
                    ScalingDamage.percentOrFlat(other, splashFlat, splashShare));
            level.sendParticles(ParticleTypes.FLAME, other.getX(),
                    other.getY() + other.getBbHeight() * 0.6d, other.getZ(),
                    6, 0.3d, 0.3d, 0.3d, 0.03d);
        }

        Vec3 chest = player.position().add(0.0d, player.getBbHeight() * 0.6d, 0.0d);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, chest.x, chest.y, chest.z,
                6, 0.4d, 0.4d, 0.4d, 0.0d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.6f);
    }

    /** Anything alive is fair game except the caster, their allies and the untouchable. */
    private static boolean canStrike(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(caster, target);
    }
}
