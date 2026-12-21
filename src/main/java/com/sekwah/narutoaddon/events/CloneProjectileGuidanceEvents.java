package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.mixin.common.AbstractArrowAccessor;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
 * The open eye steering a copy's own projectiles toward what the copy is fighting.
 *
 * <p>The Sharingan already corrects some of its caster's arrows (see {@code SharinganPassiveEvents}).
 * A copy that borrowed the eye does the same with its own arrows, bolts, tridents and kunai, and a
 * Senrigan copy steers them harder and more often: the chance and strength are rolled once when
 * the projectile enters the world, and the steering respects walls exactly like the caster's. A
 * guided shot only ever turns toward the copy's current target and only while a clean line exists,
 * so it cannot be used to shoot through terrain or chase friends.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CloneProjectileGuidanceEvents {

    private static final String GUIDED_TAG = "narutoaddon:cloneGuided";
    private static final String TARGET_TAG = "narutoaddon:cloneGuidedTarget";
    private static final String UNTIL_TAG = "narutoaddon:cloneGuidedUntil";
    private static final String STEER_TAG = "narutoaddon:cloneGuidedSteer";
    private static final String PREV_DIST_TAG = "narutoaddon:cloneGuidedPrevDist";

    /** How long one corrected shot keeps steering, in ticks. */
    private static final int GUIDANCE_TICKS = 60;

    /** Sharingan turns a tenth to about a third of a copy's shots lightly. */
    private static final double SHARINGAN_STEER = 0.35d;

    /** Senrigan turns more shots much harder. */
    private static final double SENRIGAN_STEER = 0.55d;
    private static final float SENRIGAN_CHANCE_START = 0.60f;
    private static final float SENRIGAN_CHANCE_MAX = 0.90f;

    private static final Map<ResourceKey<Level>, Set<UUID>> GUIDED = new HashMap<>();

    private CloneProjectileGuidanceEvents() {
    }

    private static Set<UUID> guidedFor(ServerLevel level) {
        return GUIDED.computeIfAbsent(level.dimension(), key -> new HashSet<>());
    }

    private static boolean isValidTarget(ShadowCloneEntity clone, LivingEntity target) {
        if (target == null || target == clone || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        Player caster = clone.getOwner();
        if (caster == null || target == caster) {
            return false;
        }
        if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (Friends.isOwnSide(caster, target)) {
            return false;
        }
        return !(target instanceof ShadowCloneEntity other && other.isOwnedBy(caster));
    }

    @SubscribeEvent
    public static void onProjectileJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()) {
            return;
        }
        if (!(event.getEntity() instanceof AbstractArrow arrow) || arrow.tickCount > 1) {
            return;
        }
        if (!(arrow.getOwner() instanceof ShadowCloneEntity clone) || !clone.isAlive()) {
            return;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null) {
            return;
        }
        boolean sharingan = SharinganAbility.isActive(data);
        boolean senrigan = SenriganAbility.isActive(data);
        if (!sharingan && !senrigan) {
            return;
        }
        LivingEntity target = clone.getTarget();
        if (!isValidTarget(clone, target)) {
            return;
        }
        float chance = senrigan
                ? Mastery.scaled(data, SenriganAbility.ID, SENRIGAN_CHANCE_START, SENRIGAN_CHANCE_MAX)
                : SharinganAbility.arrowGuidanceChance(data);
        if (chance <= 0.0f || clone.getRandom().nextFloat() >= chance) {
            return;
        }
        CompoundTag tag = arrow.getPersistentData();
        tag.putBoolean(GUIDED_TAG, true);
        tag.putInt(TARGET_TAG, target.getId());
        tag.putLong(UNTIL_TAG, level.getGameTime() + GUIDANCE_TICKS);
        tag.putDouble(STEER_TAG, senrigan ? SENRIGAN_STEER : SHARINGAN_STEER);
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
            if (!(arrow.getOwner() instanceof ShadowCloneEntity clone) || !clone.isAlive()) {
                iterator.remove();
                continue;
            }
            INinjaData data = CloneModes.dataOf(clone);
            if (data == null
                    || !(SharinganAbility.isActive(data) || SenriganAbility.isActive(data))
                    || level.getGameTime() > arrow.getPersistentData().getLong(UNTIL_TAG)) {
                iterator.remove();
                continue;
            }
            Entity targetEntity = level.getEntity(arrow.getPersistentData().getInt(TARGET_TAG));
            if (!(targetEntity instanceof LivingEntity target) || !isValidTarget(clone, target)) {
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
            CompoundTag dataTag = arrow.getPersistentData();
            double previous = dataTag.getDouble(PREV_DIST_TAG);
            dataTag.putDouble(PREV_DIST_TAG, distance);
            if (motion.dot(aim) <= 0.0d && previous > 0.0d && distance >= previous) {
                iterator.remove();
                continue;
            }
            BlockHitResult blocked = level.clip(new ClipContext(arrow.position(),
                    target.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow));
            if (blocked.getType() != HitResult.Type.MISS) {
                iterator.remove();
                continue;
            }
            double steer = Math.max(0.1d, Math.min(0.9d, dataTag.getDouble(STEER_TAG)));
            Vec3 steered = motion.normalize().lerp(aim.normalize(), steer).normalize().scale(speed);
            arrow.setDeltaMovement(steered);
        }
        if (guided.isEmpty()) {
            GUIDED.remove(level.dimension());
        }
    }
}
