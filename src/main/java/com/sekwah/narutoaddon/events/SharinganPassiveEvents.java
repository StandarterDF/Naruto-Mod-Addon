package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.mixin.common.AbstractArrowAccessor;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Sharingan's read of a fight, spent on arrows.
 *
 * <p>The Senrigan can pull any projectile onto a target, through walls. The Sharingan is narrower:
 * one arrow in three (at best) is corrected on its way, and only while the eye can actually see the
 * target - the arrow stops being pulled the moment a wall gets between them, and it is never given
 * {@code noPhysics}, so it still sticks into that wall like any other arrow.</p>
 *
 * <p>The chance is rolled once, when the arrow leaves the bow. Rolling it per tick would turn a
 * ten-to-thirty-five-per-cent trick into a certainty within half a second.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SharinganPassiveEvents {

    private static final String GUIDED_TAG = "narutoaddon:sharinganGuided";
    private static final String TARGET_TAG = "narutoaddon:sharinganGuidedTarget";
    private static final String UNTIL_TAG = "narutoaddon:sharinganGuidedUntil";
    private static final String PREV_DIST_TAG = "narutoaddon:sharinganGuidedPrevDist";

    /** How far the eye can pick a body out of the world to correct an arrow onto. */
    private static final double RANGE = 32.0d;

    /** How long one corrected arrow keeps steering, in ticks. */
    private static final int GUIDANCE_TICKS = 60;

    /** How strongly the arrow is turned toward the target each tick, 0..1. */
    private static final double STEER = 0.35d;

    private static final Map<ResourceKey<Level>, Set<UUID>> GUIDED = new HashMap<>();

    private SharinganPassiveEvents() {
    }

    private static Set<UUID> guidedFor(ServerLevel level) {
        return GUIDED.computeIfAbsent(level.dimension(), key -> new HashSet<>());
    }

    /**
     * A body this eye is allowed to correct an arrow onto: not the caster, not their friends, their
     * clones or their pets, and not a spectator or a creative player.
     */
    private static boolean isValidTarget(Player player, Entity entity) {
        if (!(entity instanceof LivingEntity living) || living == player) {
            return false;
        }
        if (!living.isAlive() || !living.isPickable()) {
            return false;
        }
        if (living instanceof Player other && (other.isSpectator() || other.isCreative())) {
            return false;
        }
        if (Friends.areFriends(player, living)) {
            return false;
        }
        if (living instanceof ShadowCloneEntity clone && clone.isOwnedBy(player)) {
            return false;
        }
        return !(living instanceof TamableAnimal tame && player.getUUID().equals(tame.getOwnerUUID()));
    }

    @SubscribeEvent
    public static void onArrowSpawn(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (event.loadedFromDisk()) {
            return;
        }
        if (!(event.getEntity() instanceof AbstractArrow arrow) || arrow.tickCount > 1) {
            return;
        }
        if (!(arrow.getOwner() instanceof Player player)) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !NarutoConfig.sharinganEnabled || !SharinganAbility.isActive(ninjaData)) {
            return;
        }
        float chance = SharinganAbility.arrowGuidanceChance(ninjaData);
        if (chance <= 0.0f || player.getRandom().nextFloat() >= chance) {
            return;
        }
        Entity found = Targeting.softTarget(player, RANGE, 20.0d, entity -> isValidTarget(player, entity));
        if (!(found instanceof LivingEntity target)) {
            return;
        }
        arrow.getPersistentData().putBoolean(GUIDED_TAG, true);
        arrow.getPersistentData().putInt(TARGET_TAG, target.getId());
        arrow.getPersistentData().putLong(UNTIL_TAG, level.getGameTime() + GUIDANCE_TICKS);
        guidedFor(level).add(arrow.getUUID());
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        Set<UUID> guided = guidedFor(level);
        if (guided.isEmpty()) {
            GUIDED.remove(level.dimension());
            return;
        }
        Iterator<UUID> iterator = guided.iterator();
        while (iterator.hasNext()) {
            UUID uuid = iterator.next();
            Entity entity = level.getEntity(uuid);
            if (!(entity instanceof AbstractArrow arrow) || arrow.isRemoved()
                    || ((AbstractArrowAccessor) arrow).naruto$isInGround()) {
                iterator.remove();
                continue;
            }
            if (!(arrow.getOwner() instanceof Player player)) {
                iterator.remove();
                continue;
            }
            INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
            if (ninjaData == null || !SharinganAbility.isActive(ninjaData)
                    || level.getGameTime() > arrow.getPersistentData().getLong(UNTIL_TAG)) {
                iterator.remove();
                continue;
            }
            Entity targetEntity = level.getEntity(arrow.getPersistentData().getInt(TARGET_TAG));
            if (!(targetEntity instanceof LivingEntity target) || !target.isAlive() || !target.isPickable()) {
                iterator.remove();
                continue;
            }
            Vec3 aim = target.getBoundingBox().getCenter().subtract(arrow.position());
            double distance = aim.length();
            if (distance < 1.5d) {
                continue;
            }
            Vec3 motion = arrow.getDeltaMovement();
            double speed = motion.length();
            if (speed < 0.05d) {
                iterator.remove();
                continue;
            }
            net.minecraft.nbt.CompoundTag data = arrow.getPersistentData();
            double previous = data.getDouble(PREV_DIST_TAG);
            data.putDouble(PREV_DIST_TAG, distance);
            // Once the shot has gone past the body, pulling it back would make the arrow circle the
            // target for the rest of its lifetime. A correction only ever turns a shot that is still
            // closing in.
            if (motion.dot(aim) <= 0.0d && previous > 0.0d && distance >= previous) {
                iterator.remove();
                continue;
            }
            // Straight to the target only if the shot would still be able to see it. This is the
            // "not through walls" half: a plate between the arrow and the body ends the correction.
            BlockHitResult blocked = level.clip(new ClipContext(arrow.position(),
                    target.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow));
            if (blocked.getType() != HitResult.Type.MISS) {
                iterator.remove();
                continue;
            }
            Vec3 steer = motion.normalize().lerp(aim.normalize(), STEER).normalize().scale(speed);
            arrow.setDeltaMovement(steer);
        }
        if (guided.isEmpty()) {
            GUIDED.remove(level.dimension());
        }
    }
}
