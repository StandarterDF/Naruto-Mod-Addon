package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Ten Finger Drilling Bullets: a stream of bone shards flicked out of the fingertips.
 *
 * <p>The Kaguya do not throw things, they grow them. A knuckle of bone pushed out of a finger and
 * sent on its way is quick, hard to see and cheap - which is what makes it a suppression technique
 * rather than a duel one. The first shards leave slowly, about one a second; the longer the seal is
 * held the faster the hand learns the rhythm, up to a burst of several a second. Every shard is paid
 * for on its own, so the stream is limited by the caster's pool rather than by a cooldown: a novice
 * gets a short burst, a master with a deep reserve can keep the line open.</p>
 *
 * <p>The shards are not entities: they travel less than a bowshot and would be dodged if they could
 * be seen coming, so each shot is resolved the moment it is fired. Each shard flies strictly along
 * the caster's line of sight until it meets the first block or body, so aiming is precise. The trail
 * is drawn afterwards: shards leave a small ring across the aim line and all converge on the point
 * of the crosshair, so the stream reads as a minigun and what the target sees is where the bone went.</p>
 *
 * <p>The stream fires faster than before: the first shard leaves after half a second and the rhythm
 * bottoms out at one shard every three ticks. Damage grows slowly with mastery, from 3.0 at no
 * mastery up to 5.85 at full mastery, and every shard costs a noticeable share of chakra, so the
 * minigun is paid for in bursts rather than held forever.</p>
 *
 * <p>Two things make the stream actually land. The shard clears the victim's hurt cooldown before it
 * bites, otherwise the body's half-second invulnerability would swallow every shot after the first
 * and a five-shard burst would deal one shard's damage. And the blow carries the caster as its
 * attacker, so the open modes scale it like any other technique instead of treating it as anonymous
 * magic. The hit is not a shove: the victim's own motion is restored after the hurt call, so a
 * stream does not pin a mob out of melee reach.</p>
 */
public class BoneBulletsAbility extends Ability implements Ability.Channeled {

    /** A stream of bone leaving a hand is about as loud as a bowstring. */
    @Override
    public int noiseRadius() {
        return 12;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "bone_bullets");

    /** How far each shard carries along the line of sight. */
    private static final double RANGE = 24.0d;

    /** One shard does not kill, but the stream adds up. */
    private static final float DAMAGE = 3.0f;

    /** A shard grows harder with the caster's command of the technique (3.0 at zero, 5.85 at max). */
    private static final float MASTERY_DAMAGE_BONUS = 3.0f;

    /** Chakra paid for every shard, before mastery. */
    private static final float SHOT_COST = 11.0f;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** Ticks between the first shots, and the fastest the hand ever gets. */
    private static final int START_INTERVAL = 10;
    private static final int MIN_INTERVAL = 3;

    /** How many ticks it takes to reach the fastest rhythm. */
    private static final int ACCELERATION_TICKS = 60;

    /** Where the next shot of the current stream is due. */
    private static final String NEXT_SHOT_TAG = "narutomod:bone_bullets_next";

    /** How many motes are drawn along a shard's flight, and how many burst where it lands. */
    private static final int LINE_POINTS = 10;
    private static final int IMPACT_PARTICLES = 6;

    /**
     * The muzzle ring: shards leave a small circle around the aim line rather than one point, and
     * every one of them still ends exactly on the line of sight. That is what makes the stream read
     * as a minigun - a visible spray from the hand that converges on the crosshair - instead of a
     * single thin line of motes.
     */
    private static final double MUZZLE_DISTANCE = 0.9d;
    /**
     * Wide enough that the ring is plainly visible in first person - the shards have to read as a
     * spread spray that converges, not as one line with a few motes of jitter.
     */
    private static final double MUZZLE_RADIUS = 0.5d;

    /** How far along the aim line a muzzle point may sit, so the ring reads as a short cone. */
    private static final double MUZZLE_DEPTH = 0.4d;

    /**
     * Mastery earned per shard that actually leaves the hand, in cast-equivalents: ten shards make one
     * cast. It used to be paid only when a shard found a body, so a caster practising against a wall
     * or a moving target saw the bar stay at zero while the stream worked; the practice is the stream
     * itself, and the shard is the work.
     */
    private static final float SHARD_CREDIT = 0.1f;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // Each shard pays for itself in handleChannelling; this only ends the stream when the pool
        // can no longer afford the next one. A tap is allowed and fires a single shard.
        float cost = this.masteryCost(ninjaData, SHOT_COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (chargeAmount < 0) {
            // A tap is a single shard: the minimum activation path never reaches handleChannelling.
            ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        }
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (ticksChanneled == 0) {
            player.getPersistentData().putInt(NEXT_SHOT_TAG, 0);
        }
        int next = player.getPersistentData().getInt(NEXT_SHOT_TAG);
        if (ticksChanneled < next) {
            return;
        }
        float cost = this.masteryCost(ninjaData, SHOT_COST);
        if (ninjaData.getChakra() < cost) {
            return;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        fireShard(player, ninjaData, level, this.damageFor(ninjaData));
        player.getPersistentData().putInt(NEXT_SHOT_TAG, ticksChanneled + intervalAt(ticksChanneled));
    }

    /** The rhythm: one shard every half second at first, down to one every three ticks once the hand is warm. */
    private static int intervalAt(int ticksChanneled) {
        float progress = Math.min(1.0f, ticksChanneled / (float) ACCELERATION_TICKS);
        return Math.round(START_INTERVAL - (START_INTERVAL - MIN_INTERVAL) * progress);
    }

    /** A shard grows harder with the caster's command of the technique. */
    private float damageFor(INinjaData ninjaData) {
        return DAMAGE + MASTERY_DAMAGE_BONUS * this.masteryLevel(ninjaData);
    }

    /** Fires one shard at the first body on the line of sight, or draws it into the air. */
    private void fireShard(Player player, INinjaData ninjaData, ServerLevel level, float damage) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f).normalize();
        // Where the line of sight itself stops: the first block, or the end of the shard's reach.
        Vec3 aimEnd = eye.add(look.scale(RANGE));
        BlockHitResult blockHit = level.clip(new ClipContext(eye, aimEnd,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (blockHit.getType() != HitResult.Type.MISS) {
            aimEnd = blockHit.getLocation();
        }
        Shot shot = struck(player, level, eye, aimEnd);
        LivingEntity target = shot.target();
        // The shard passes through the body's surface, not its centre: the body is only what the
        // line of sight ran into. Trails therefore converge on the crosshair from the muzzle ring.
        drawShard(level, muzzle(player, look), shot.point());
        // Every shard that leaves the hand is practice, hit or miss.
        this.recordMasteryCredit(player, ninjaData, SHARD_CREDIT);

        if (target != null) {
            // Magic: a shard that grew inside the body is not armour's business, and it breaks no
            // block. The source is the same magic type, but it now names the caster, so the open
            // modes scale the blow and the kill belongs to the player.
            com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
            // A stream fires faster than the body's half-second hurt cooldown. Without clearing it,
            // every shard after the first inside the same window was silently dropped, which is why
            // the technique landed about one shot in five.
            target.invulnerableTime = 0;
            // Suppression, not a shove: the game's hurt path throws the victim back along the
            // caster's vector, and at several shards a second a mob could never close to melee.
            // Its own motion is put back after the blow, the same way a cutting wave does.
            Vec3 momentum = target.getDeltaMovement();
            target.hurt(shardSource(player),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData, damage));
            target.setDeltaMovement(momentum);
            Vec3 impact = centreOf(target);
            level.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z,
                    IMPACT_PARTICLES, 0.15d, 0.15d, 0.15d, 0.02d);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.5f, 1.6f);
    }

    /** One shot: the first body the line of sight meets, and the exact point it meets it at. */
    private record Shot(@Nullable LivingEntity target, Vec3 point) {
    }

    /**
     * The first body on the line of sight, and where the shard crosses it. With no body the point is
     * the end of the line of sight - the block it stopped on, or the open air.
     */
    private static Shot struck(Player caster, ServerLevel level, Vec3 eye, Vec3 end) {
        LivingEntity best = null;
        Vec3 bestPoint = end;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                caster.getBoundingBox().inflate(RANGE), t -> canStrike(caster, t))) {
            AABB box = target.getBoundingBox().inflate(0.25d);
            Optional<Vec3> hit = box.clip(eye, end);
            if (hit.isEmpty()) {
                continue;
            }
            double distance = eye.distanceToSqr(hit.get());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = target;
                bestPoint = hit.get();
            }
        }
        return new Shot(best, bestPoint);
    }

    /**
     * Where this shard leaves the hand: a random point on a small circle across the aim line, so the
     * stream sprays from a ring instead of a single point yet still converges on the crosshair.
     */
    private static Vec3 muzzle(Player player, Vec3 look) {
        double depth = MUZZLE_DISTANCE + MUZZLE_DEPTH * player.getRandom().nextDouble();
        Vec3 centre = player.getEyePosition().add(look.scale(depth));
        Vec3 helper = Math.abs(look.y) > 0.99d ? new Vec3(0.0d, 0.0d, 1.0d) : new Vec3(0.0d, 1.0d, 0.0d);
        Vec3 side = look.cross(helper).normalize();
        Vec3 up = side.cross(look).normalize();
        double angle = player.getRandom().nextDouble() * Math.PI * 2.0d;
        double radius = MUZZLE_RADIUS * Math.sqrt(player.getRandom().nextDouble());
        return centre
                .add(side.scale(Math.cos(angle) * radius))
                .add(up.scale(Math.sin(angle) * radius));
    }

    /** Anything alive but the caster, their allies, and the untouchable, and only through open air. */
    private static boolean canStrike(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        if (Friends.isOwnSide(caster, target)) {
            return false;
        }
        return caster.hasLineOfSight(target);
    }

    /** Draws one shard's flight from the hand to wherever it ended. */
    private static void drawShard(ServerLevel level, Vec3 hand, Vec3 end) {
        Vec3 span = end.subtract(hand);
        for (int i = 1; i <= LINE_POINTS; i++) {
            Vec3 at = hand.add(span.scale(i / (double) (LINE_POINTS + 1)));
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
    }

    /** A tap fires one shard; a hold is the stream. */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (ticksActive < 0 && player.level() instanceof ServerLevel level) {
            fireShard(player, ninjaData, level, this.damageFor(ninjaData));
        }
    }

    private static Vec3 centreOf(LivingEntity entity) {
        return entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
    }

    /**
     * The shard's blow: magic, so armour does not blunt it, but with the caster named as the
     * attacker. {@code damageSources().magic()} on its own carries no entity, so every mode hook that
     * looks for an attacker skipped the shard and the modes never made the stream hit harder.
     * Naming the caster only - not the body as the direct entity - keeps it magic and keeps a raised
     * shield from treating the shot as a melee blow.
     */
    private static DamageSource shardSource(Player player) {
        return new DamageSource(player.damageSources().magic().typeHolder(), null, player);
    }
}
