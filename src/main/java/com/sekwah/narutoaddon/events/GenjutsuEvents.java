package com.sekwah.narutoaddon.events;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;

import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.network.GenjutsuBroadcast;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * The upkeep of genjutsu: what a mob (or, on servers that allow it, a player) does while its mind is
 * being held.
 *
 * <p>A victim keeps the illusion until its timer runs out. For mobs the existing behaviour applies:
 * they are pointed at other mobs and never acquire players. For players the illusion is lighter but
 * still costly - they cannot hit the caster, their techniques deal no damage to the caster and they
 * cannot draw on their chakra for as long as it lasts.</p>
 *
 * <p>The affected flag lives in the entity's persistent data rather than a map kept in memory, so a
 * mob or player that is unloaded and loaded again (or saved and reloaded with the world) keeps the
 * illusion for exactly as long as it should.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class GenjutsuEvents {

    /** Game time at which the illusion drops off the victim. */
    private static final String END_TAG = "narutomod:genjutsu_until";

    /** Who cast it. */
    private static final String CASTER_TAG = "narutomod:genjutsu_caster";

    /**
     * Marks a victim whose illusion was laid through an open Rinnegan. Such a mind breaks when the
     * illusion lets go: the body is given the eye's own strength while it lasts, and dies when it
     * ends.
     */
    private static final String RINNEGAN_TAG = "narutomod:genjutsu_rinnegan";

    /** How much experience a mind broken by the Rinnegan is worth, against a normal kill. */
    private static final int RINNEGAN_XP_MULTIPLIER = 3;

    /** How far a victim looks for something else to fight. */
    private static final double SEARCH_RANGE = 16.0d;

    /** How often a victim that has lost its target is given a new one, in ticks. */
    private static final int RETARGET_INTERVAL = 20;

    /**
     * Puts a mob under the illusion. Server side only, callers are expected to have checked that the
     * mob is a sensible victim.
     */
    public static void apply(Player caster, Mob victim, int duration) {
        apply(caster, victim, duration, false);
    }

    /**
     * The same, with the eye that laid it. A Rinnegan illusion is heavier: the victim is given the
     * eye's own strength and speed for as long as it holds, and the mind breaks - the body dies -
     * when it lets go. See {@link #breakUnderRinnegan}.
     */
    public static void apply(Player caster, Mob victim, int duration, boolean rinnegan) {
        // Kai leaves a short window in which the mind refuses another illusion.
        if (victim.getPersistentData().getLong("narutomod:kai_immunity_until") > victim.level().getGameTime()) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        data.putLong(END_TAG, victim.level().getGameTime() + duration);
        data.putString(CASTER_TAG, caster.getUUID().toString());
        if (rinnegan) {
            data.putBoolean(RINNEGAN_TAG, true);
            victim.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 1, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, duration, 0, false, true));
        } else {
            data.remove(RINNEGAN_TAG);
        }
        // Only the caster gets a countdown tag over the victim; the illusion itself stays on the
        // server (see GenjutsuBroadcast).
        GenjutsuBroadcast.send(caster, victim, duration);
        // Whatever it was about to hit, it is no longer its enemy.
        victim.setTarget(null);
        // Piglins think with their brain, not with setTarget: clear the attack target and the
        // grudge from the brain too, or the illusion never reaches them.
        if (victim instanceof AbstractPiglin piglin) {
            Brain<?> brain = piglin.getBrain();
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        }
        // An evoker's vexes are an extension of its will: a genjutsu on the master reaches them too,
        // otherwise the caster has tamed the hand but not the swarm.
        if (victim instanceof Evoker) {
            for (Vex vex : victim.level().getEntitiesOfClass(Vex.class,
                    victim.getBoundingBox().inflate(32.0d),
                    v -> v.isAlive() && v.getOwner() == victim)) {
                apply(caster, vex, duration, rinnegan);
            }
        }
    }

    /** Puts a player under the illusion. Only meaningful when the server allows it. */
    public static void apply(Player caster, Player victim, int duration) {
        // Server-wide switch: a caller that slipped past the ability's own check must not turn the
        // illusion on in a world that has refused it.
        if (!NarutoConfig.genjutsuOnPlayers) {
            return;
        }
        if (victim.getTags().contains("narutomod:genjutsu_resistant")) {
            return;
        }
        if (victim.getPersistentData().getLong("narutomod:kai_immunity_until") > victim.level().getGameTime()) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        data.putLong(END_TAG, victim.level().getGameTime() + duration);
        data.putString(CASTER_TAG, caster.getUUID().toString());
        victim.addEffect(new MobEffectInstance(MobEffects.DARKNESS, duration, 0, false, true));
        victim.addEffect(new MobEffectInstance(MobEffects.CONFUSION, Math.min(duration, 160), 1, false, true));
        if (victim.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.WITCH, victim.getX(),
                    victim.getY() + victim.getBbHeight() * 0.8d, victim.getZ(),
                    24, 0.5d, 0.7d, 0.5d, 0.02d);
        }
    }

    /** Drops the illusion early. */
    public static void clear(Mob victim) {
        CompoundTag data = victim.getPersistentData();
        // The caster is read before the tag is wiped: their client has to hear that the timer is
        // over, or an old countdown would keep floating over a mob that is already free.
        UUID casterId = parseUuid(data.getString(CASTER_TAG));
        data.remove(END_TAG);
        data.remove(CASTER_TAG);
        if (data.getBoolean(RINNEGAN_TAG)) {
            data.remove(RINNEGAN_TAG);
            victim.removeEffect(MobEffects.DAMAGE_BOOST);
            victim.removeEffect(MobEffects.MOVEMENT_SPEED);
        }
        if (casterId != null && !victim.level().isClientSide) {
            Player caster = onlineCaster(victim, casterId);
            if (caster != null) {
                GenjutsuBroadcast.send(caster, victim, 0);
            }
        }
        victim.setTarget(null);
        if (victim instanceof AbstractPiglin piglin) {
            piglin.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            piglin.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
        }
    }

    /** Drops the illusion early from a player. */
    public static void clear(Player victim) {
        CompoundTag data = victim.getPersistentData();
        data.remove(END_TAG);
        data.remove(CASTER_TAG);
        victim.removeEffect(MobEffects.DARKNESS);
        victim.removeEffect(MobEffects.CONFUSION);
        victim.removeEffect(MobEffects.BLINDNESS);
    }

    /**
     * Breaks a Rinnegan-held mind when the illusion lets go: the body dies and the caster is paid
     * three times the experience of an ordinary kill.
     *
     * <p>The blow is the level's own {@code kill}, not a damage source of the technique, so the
     * death is clean and the loot table still runs. Vanilla's automatic experience is switched off
     * first - a mob that a player happened to hit earlier in its life would otherwise spill orbs on
     * top of the reward below - and the reward is handed to the caster directly, the way
     * {@code KillCreditEvents} pays for a clone's kill.</p>
     */
    private static void breakUnderRinnegan(Mob mob) {
        if (!mob.isAlive() || mob.isDeadOrDying()) {
            return;
        }
        Player caster = onlineCaster(mob, getCasterUUID(mob));
        int reward = 0;
        if (caster != null
                && mob.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)
                && mob.shouldDropExperience()) {
            reward = ForgeEventFactory.getExperienceDrop(mob, caster, mob.getExperienceReward());
        }
        mob.skipDropExperience();
        mob.kill();
        if (caster != null && reward > 0) {
            caster.giveExperiencePoints(reward * RINNEGAN_XP_MULTIPLIER);
        }
    }

    /** @return whether the mob is currently under the illusion. */
    public static boolean isUnderGenjutsu(Mob mob) {
        return mob.getPersistentData().contains(END_TAG);
    }

    /** @return whether the player is currently under the illusion. */
    public static boolean isUnderGenjutsu(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(END_TAG)) {
            return false;
        }
        return data.getLong(END_TAG) > player.level().getGameTime();
    }

    /** @return the illusion's end time, or 0 when the mob is not affected. */
    public static long getEnd(Mob mob) {
        return mob.getPersistentData().getLong(END_TAG);
    }

    /** @return the illusion's end time, or 0 when the player is not affected. */
    public static long getEnd(Player player) {
        return player.getPersistentData().getLong(END_TAG);
    }

    /** @return the caster's id, or null when the player is not affected. */
    public static UUID getCasterUUID(Player player) {
        return parseUuid(player.getPersistentData().getString(CASTER_TAG));
    }

    /** @return the caster's id, or null when the mob is not affected. */
    public static UUID getCasterUUID(Mob mob) {
        return parseUuid(mob.getPersistentData().getString(CASTER_TAG));
    }

    /** @return the parsed id, or null for an empty or broken tag. */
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

    /**
     * Finds the caster wherever they are, not only in the victim's own level: a caster who stepped
     * into the Kamui pocket still owns what their illusion is doing in the overworld, and the
     * countdown or the Rinnegan's reward must reach them there.
     */
    private static Player onlineCaster(Mob mob, UUID id) {
        if (id == null) {
            return null;
        }
        Player local = mob.level().getPlayerByUUID(id);
        if (local != null) {
            return local;
        }
        MinecraftServer server = mob.getServer();
        return server == null ? null : server.getPlayerList().getPlayer(id);
    }

    /**
     * @return the player holding this mob's mind, or null when it is not under an illusion.
     *
     * <p>Used where the caster has to be credited for what the puppet does, such as experience for
     * a kill the victim would never have made on its own.</p>
     */
    public static Player getCaster(Mob mob) {
        if (!isUnderGenjutsu(mob)) {
            return null;
        }
        String value = mob.getPersistentData().getString(CASTER_TAG);
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return mob.level().getPlayerByUUID(UUID.fromString(value));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * A victim that dies on its own (or to somebody else) is no longer under the illusion: the tag
     * and the caster's countdown are dropped here, so the timer does not outlive the body and the
     * Rinnegan's end-of-illusion death never fires for a mob that is already gone.
     */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide && isUnderGenjutsu(mob)) {
            clear(mob);
        }
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        if (entity instanceof Mob mob) {
            if (!isUnderGenjutsu(mob)) {
                return;
            }
            if (mob.level().getGameTime() >= getEnd(mob)) {
                if (mob.getPersistentData().getBoolean(RINNEGAN_TAG)) {
                    breakUnderRinnegan(mob);
                }
                clear(mob);
                return;
            }

            // Piglins decide their target from the brain, not from setTarget, so the illusion has to
            // keep clearing the brain's target every tick or they re-acquire the caster immediately.
            if (mob instanceof AbstractPiglin piglin) {
                Brain<?> brain = piglin.getBrain();
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
                brain.eraseMemory(MemoryModuleType.ANGRY_AT);
            }

            // An evoker under the illusion passes it to any vex it summons while it lasts.
            if (mob instanceof Evoker) {
                for (Vex vex : mob.level().getEntitiesOfClass(Vex.class,
                        mob.getBoundingBox().inflate(32.0d),
                        v -> v.isAlive() && v.getOwner() == mob && !isUnderGenjutsu(v))) {
                    Player caster = mob.level().getPlayerByUUID(
                            java.util.UUID.fromString(mob.getPersistentData().getString(CASTER_TAG)));
                    if (caster != null) {
                        apply(caster, vex, (int) (getEnd(mob) - mob.level().getGameTime()));
                    }
                }
            }

            LivingEntity target = mob.getTarget();
            if (target != null && !isValidVictim(mob, target)) {
                mob.setTarget(null);
                target = null;
            }

            if (target == null && mob.tickCount % RETARGET_INTERVAL == 0) {
                LivingEntity next = findVictim(mob);
                if (next != null) {
                    mob.setTarget(next);
                    if (mob instanceof AbstractPiglin piglin) {
                        piglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, next);
                    }
                }
            }

            if (mob.tickCount % 10 == 0 && mob.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.WITCH, mob.getX(),
                        mob.getY() + mob.getBbHeight() + 0.3d, mob.getZ(), 3, 0.3d, 0.2d, 0.3d, 0.0d);
            }
        } else if (entity instanceof Player player) {
            if (!isUnderGenjutsu(player)) {
                return;
            }
            if (player.level().getGameTime() >= getEnd(player)) {
                clear(player);
            }
        }
    }

    /**
     * Refuses targeting changes that would break the illusion, which is what actually keeps a victim
     * off the caster: the vanilla targeting goals fire this every time they pick a player.
     */
    @SubscribeEvent
    public static void onTargetChange(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) {
            return;
        }
        if (!isUnderGenjutsu(mob)) {
            return;
        }
        LivingEntity newTarget = event.getNewTarget();
        // Clearing the target must stay possible, or the victim could never be let go.
        if (newTarget == null) {
            return;
        }
        if (!isValidVictim(mob, newTarget)) {
            event.setCanceled(true);
        }
    }

    private static boolean isValidVictim(Mob mob, LivingEntity candidate) {
        if (candidate == mob || !candidate.isAlive()) {
            return false;
        }
        if (candidate instanceof Player) {
            return false;
        }
        if (candidate instanceof com.sekwah.narutoaddon.entity.ShadowCloneEntity) {
            return false;
        }
        if (candidate instanceof Mob other && isUnderGenjutsu(other)) {
            return false;
        }
        return !mob.isAlliedTo(candidate);
    }

    private static LivingEntity findVictim(Mob mob) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Mob other : mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(SEARCH_RANGE))) {
            if (!isValidVictim(mob, other)) {
                continue;
            }
            double distance = mob.distanceToSqr(other);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = other;
            }
        }
        return best;
    }
}
