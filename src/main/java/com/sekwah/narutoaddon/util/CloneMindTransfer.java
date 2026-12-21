package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.GenjutsuJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.MindTransferAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Rare clone class: a shadow copy born with the Yamanaka mind-transfer gift.
 *
 * <p>Such a copy can freeze its own body and move its mind into a nearby mob it could have been
 * placed under genjutsu by its caster. While the mind is away the body stands still; any blow on
 * the frozen body, the end of the timer, or the loss of the worn body throws the mind back and the
 * class simply stops working until its cooldown passes.</p>
 */
public final class CloneMindTransfer {

    /** Rare class identifier stored on the copy. */
    public static final String CLASS_TAG = "narutoaddon:clone_rare_class";
    public static final String CLASS_YAMANAKA = "yamanaka";

    /** Whether this copy has already rolled its rare class; absent on clones from older saves. */
    public static final String ROLLED_TAG = "narutoaddon:clone_rare_class_rolled";

    /** How rarely a fighting copy is born with this class. */
    public static final float RARE_CHANCE = 0.01f;

    /** Active possession: worn mob's UUID and the game time the mind returns on its own. */
    public static final String POSSESS_MOB_TAG = "narutoaddon:clone_possess_mob";
    public static final String POSSESS_UNTIL_TAG = "narutoaddon:clone_possess_until";

    /** Mark on the worn mob, holding its possessor's UUID. */
    public static final String POSSESSED_BY_TAG = "narutoaddon:possessed_by_clone";

    private static final float COST = 35.0f;
    private static final int COOLDOWN = 600;
    private static final double SEARCH_RANGE = 16.0d;
    private static final double CONTROL_RANGE = 16.0d;
    private static final int RETARGET_INTERVAL = 5;

    private CloneMindTransfer() {
    }

    /** Rolls the rare class once per copy, lazily on its first server tick. */
    public static void ensureRolled(ShadowCloneEntity clone) {
        CompoundTag tag = clone.getPersistentData();
        if (tag.getBoolean(ROLLED_TAG)) {
            return;
        }
        tag.putBoolean(ROLLED_TAG, true);
        if (clone.getRandom().nextFloat() < RARE_CHANCE) {
            tag.putString(CLASS_TAG, CLASS_YAMANAKA);
            WorkerTrace.event(clone, "RARE_CLASS", "class=yamanaka");
        }
    }

    public static boolean hasMindClass(ShadowCloneEntity clone) {
        return CLASS_YAMANAKA.equals(clone.getPersistentData().getString(CLASS_TAG));
    }

    public static boolean isPossessing(ShadowCloneEntity clone) {
        return clone != null
                && !clone.level().isClientSide
                && clone.getPersistentData().contains(POSSESS_MOB_TAG);
    }

    /**
     * @return true while the mind is away from the frozen body, so the clone's normal arts pause.
     */
    public static boolean tick(ShadowCloneEntity clone, Player owner, INinjaData data,
                               ServerLevel level, long now) {
        ensureRolled(clone);
        CompoundTag tag = clone.getPersistentData();
        if (tag.contains(POSSESS_MOB_TAG)) {
            tickPossession(clone, owner, level, tag, now);
            return tag.contains(POSSESS_MOB_TAG);
        }
        if (!hasMindClass(clone)
                || !AbilityUnlocks.isUnlocked(data, MindTransferAbility.ID)
                || !CloneCooldowns.ready(clone, "mind_transfer")
                || isBusy(tag)) {
            return false;
        }
        Mob target = findTarget(level, clone, owner, data);
        if (target == null) {
            return false;
        }
        if (!CloneCooldowns.spendChakra(clone, COST)) {
            return false;
        }
        startPossession(clone, owner, data, level, target, tag, now);
        return true;
    }

    private static boolean isBusy(CompoundTag tag) {
        return tag.contains(CloneAdaptiveArts.TAG_RASENGAN_UNTIL)
                || tag.getBoolean(CloneAdaptiveArts.TAG_HOLDING_SHADOW)
                || tag.contains(CloneAdaptiveArts.TAG_THREAD_TARGET)
                || tag.contains(CloneAdaptiveArts.TAG_CHAINS_UNTIL);
    }

    private static Mob findTarget(ServerLevel level, ShadowCloneEntity clone, Player owner,
                                  INinjaData data) {
        LivingEntity current = clone.getTarget();
        if (current instanceof Mob mob && mob.distanceToSqr(clone) <= SEARCH_RANGE * SEARCH_RANGE
                && canPossess(owner, data, mob)) {
            return mob;
        }
        List<Mob> candidates = level.getEntitiesOfClass(Mob.class,
                clone.getBoundingBox().inflate(SEARCH_RANGE),
                mob -> canPossess(owner, data, mob)
                        && mob.distanceToSqr(clone) <= SEARCH_RANGE * SEARCH_RANGE);
        return candidates.stream()
                .min(Comparator.comparingDouble(mob -> mob.distanceToSqr(clone)))
                .orElse(null);
    }

    /**
     * Same target rules as the caster's genjutsu: a mob, not an ally or own pet, not a dragon,
     * and not one whose maximum health is above the genjutsu reach.
     */
    private static boolean canPossess(Player owner, INinjaData data, Mob mob) {
        if (mob == null || !mob.isAlive() || mob.isRemoved() || mob.isSpectator()) {
            return false;
        }
        if (mob instanceof ShadowCloneEntity || mob instanceof EnderDragon) {
            return false;
        }
        if (Friends.isOwnSide(owner, mob)) {
            return false;
        }
        if (mob instanceof OwnableEntity ownable && owner.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        if (mob.getPersistentData().contains(POSSESSED_BY_TAG)) {
            return false;
        }
        if (mob.getPersistentData().getLong("narutomod:kai_immunity_until")
                > mob.level().getGameTime()) {
            return false;
        }
        GenjutsuJutsuAbility genjutsu = NarutoAbilities.GENJUTSU.get();
        return genjutsu.canHold(owner, mob, data);
    }

    private static void startPossession(ShadowCloneEntity clone, Player owner, INinjaData data,
                                        ServerLevel level, Mob target, CompoundTag tag, long now) {
        long duration = controlTicks(target, data);
        tag.putString(POSSESS_MOB_TAG, target.getStringUUID());
        tag.putLong(POSSESS_UNTIL_TAG, now + duration);

        target.getPersistentData().putString(POSSESSED_BY_TAG, clone.getStringUUID());
        forceTarget(target, null);

        // The copy freezes where it stands while the mind is in the mob.
        clone.getNavigation().stop();
        clone.setDeltaMovement(Vec3.ZERO);
        clone.setTarget(null);
        clone.setNoAi(true);

        CloneCooldowns.set(clone, "mind_transfer", COOLDOWN);
        drawTransfer(level, clone, target);
        level.sendParticles(ParticleTypes.CLOUD, clone.getX(),
                clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                16, 0.3d, 0.4d, 0.3d, 0.02d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.8f);
        WorkerTrace.event(clone, "MIND_TRANSFER", "state=start target="
                + target.getName().getString() + " ticks=" + duration + " cost=" + COST);
    }

    /** Same resistance curve as the player's Yamanaka transfer, scaled by the caster's mastery. */
    private static int controlTicks(Mob target, INinjaData data) {
        float resistance = Math.min(1.0f, target.getMaxHealth() / 100.0f);
        int base = Math.max(60, Math.round(400.0f * (1.0f - 0.75f * resistance)));
        return MindTransferAbility.scaledControlTicks(data, base);
    }

    private static void tickPossession(ShadowCloneEntity clone, Player owner, ServerLevel level,
                                       CompoundTag tag, long now) {
        clone.getNavigation().stop();
        clone.setDeltaMovement(Vec3.ZERO);

        UUID mobId = parseUuid(tag.getString(POSSESS_MOB_TAG));
        Entity entity = mobId == null ? null : level.getEntity(mobId);
        if (!(entity instanceof Mob mob) || !mob.isAlive()
                || !clone.getStringUUID().equals(mob.getPersistentData().getString(POSSESSED_BY_TAG))) {
            release(clone, level, tag, false);
            return;
        }
        if (owner == null || !owner.isAlive() || now >= tag.getLong(POSSESS_UNTIL_TAG)) {
            release(clone, level, tag, true);
            return;
        }

        if (clone.tickCount % RETARGET_INTERVAL == 0 || mob.getTarget() == null) {
            LivingEntity enemy = findEnemy(level, mob, owner, clone);
            forceTarget(mob, enemy);
            if (enemy != null) {
                if (mob.distanceToSqr(enemy) > 2.5d * 2.5d) {
                    mob.getNavigation().moveTo(enemy, 1.2d);
                } else {
                    mob.getLookControl().setLookAt(enemy, 30.0f, 30.0f);
                }
            } else if (mob.distanceToSqr(owner) > 5.0d * 5.0d) {
                mob.getNavigation().moveTo(owner, 1.0d);
            }
        }
        if (clone.tickCount % 10 == 0) {
            drawTransfer(level, clone, mob);
        }
    }

    private static LivingEntity findEnemy(ServerLevel level, Mob mob, Player owner,
                                          ShadowCloneEntity clone) {
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class,
                mob.getBoundingBox().inflate(CONTROL_RANGE),
                e -> e != mob && e != clone && e != owner && e.isAlive() && !e.isSpectator()
                        && !(e instanceof Player p && (p.isCreative() || p.isSpectator()))
                        && !(e instanceof ShadowCloneEntity other && other.isOwnedBy(owner))
                        && !Friends.isOwnSide(owner, e)
                        && e.distanceToSqr(mob) <= CONTROL_RANGE * CONTROL_RANGE);
        return enemies.stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(mob)))
                .orElse(null);
    }

    /** Sets target on both ordinary Mob#target and the brain memories some mobs read instead. */
    private static void forceTarget(Mob mob, LivingEntity target) {
        mob.setTarget(target);
        if (!usesBrainTarget(mob)) {
            return;
        }
        Brain<?> brain = mob.getBrain();
        if (target == null) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
            return;
        }
        brain.setMemory(MemoryModuleType.ATTACK_TARGET, target);
        if (mob instanceof AbstractPiglin) {
            brain.setMemory(MemoryModuleType.ANGRY_AT, target.getUUID());
        } else {
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        }
    }

    private static boolean usesBrainTarget(Mob mob) {
        Brain<?> brain = mob.getBrain();
        return brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED);
    }

    /** Called when a blow lands on the frozen clone body: the mind snaps back at once. */
    public static void releaseFromHit(ShadowCloneEntity clone) {
        if (!isPossessing(clone) || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        release(clone, level, clone.getPersistentData(), true);
    }

    /** Called from the death hook: puts the worn mob back to its own mind. */
    public static void releaseOnDeath(ShadowCloneEntity clone) {
        if (!isPossessing(clone) || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        release(clone, level, clone.getPersistentData(), true);
    }

    /** Called when the clone entity itself is removed for any reason. */
    public static void releaseOnRemoved(ShadowCloneEntity clone) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        if (tag.contains(POSSESS_MOB_TAG)) {
            release(clone, level, tag, true);
        }
    }

    /** Called when the worn mob dies while a clone's mind is in it. */
    public static void onPossessedMobDeath(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        UUID cloneId = parseUuid(data.getString(POSSESSED_BY_TAG));
        data.remove(POSSESSED_BY_TAG);
        if (cloneId == null) {
            return;
        }
        Entity entity = level.getEntity(cloneId);
        if (entity instanceof ShadowCloneEntity clone
                && clone.getPersistentData().contains(POSSESS_MOB_TAG)) {
            release(clone, level, clone.getPersistentData(), false);
        }
    }

    private static void release(ShadowCloneEntity clone, ServerLevel level, CompoundTag tag,
                                boolean restoreMobTarget) {
        String mobUuid = tag.getString(POSSESS_MOB_TAG);
        tag.remove(POSSESS_MOB_TAG);
        tag.remove(POSSESS_UNTIL_TAG);

        if (!mobUuid.isEmpty()) {
            UUID id = parseUuid(mobUuid);
            Entity entity = id == null ? null : level.getEntity(id);
            if (entity instanceof Mob mob) {
                if (clone.getStringUUID().equals(mob.getPersistentData().getString(POSSESSED_BY_TAG))) {
                    mob.getPersistentData().remove(POSSESSED_BY_TAG);
                }
                if (restoreMobTarget) {
                    forceTarget(mob, null);
                }
            }
        }

        // The mind is back home: the copy can move and fight again.
        clone.setNoAi(false);
        clone.getNavigation().stop();
        clone.setDeltaMovement(Vec3.ZERO);
        CloneCooldowns.set(clone, "mind_transfer", COOLDOWN);
        WorkerTrace.event(clone, "MIND_TRANSFER", "state=end");
    }

    private static void drawTransfer(ServerLevel level, ShadowCloneEntity from, LivingEntity to) {
        Vec3 start = new Vec3(from.getX(), from.getY() + from.getBbHeight() * 0.65d, from.getZ());
        Vec3 end = to.position().add(0.0d, to.getBbHeight() * 0.6d, 0.0d);
        Vec3 span = end.subtract(start);
        for (int i = 1; i <= 8; i++) {
            Vec3 at = start.add(span.scale(i / 9.0d));
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z,
                    1, 0.01d, 0.01d, 0.01d, 0.0d);
        }
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
