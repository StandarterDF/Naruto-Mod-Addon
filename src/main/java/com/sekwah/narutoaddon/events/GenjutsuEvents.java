package com.sekwah.narutoaddon.events;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.GenjutsuJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.network.GenjutsuBroadcast;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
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
     * Chain of an eye-laid illusion on a clone's killer: how many more minds that victim can
     * still infect, how far it reaches, when its next infection may happen, and whether the
     * illusion was laid through a Rinnegan.
     */
    private static final String CHAIN_LEFT_TAG = "narutoaddon:genjutsu_chain_left";
    private static final String CHAIN_RADIUS_TAG = "narutoaddon:genjutsu_chain_radius";
    private static final String CHAIN_NEXT_TAG = "narutoaddon:genjutsu_chain_next";
    private static final String CHAIN_RINNEGAN_TAG = "narutoaddon:genjutsu_chain_rinnegan";
    private static final double SHARINGAN_CHAIN_RADIUS = 5.0d;
    private static final double RINNEGAN_CHAIN_RADIUS = 8.0d;
    private static final int CHAIN_DELAY_TICKS = 20;
    private static final int CHAIN_MIN_REMAINING_TICKS = 40;
    private static final float CHAIN_DURATION_SHARE = 0.6f;

    /**
     * Puts a mob under the illusion. Server side only, callers are expected to have checked that the
     * mob is a sensible victim.
     *
     * @return whether the illusion actually landed; a mind already held is left alone
     */
    public static boolean apply(Player caster, Mob victim, int duration) {
        return apply(caster, victim, duration, false);
    }

    /**
     * The same, with the eye that laid it. A Rinnegan illusion is heavier: the victim is given the
     * eye's own strength and speed for as long as it holds, and the mind breaks - the body dies -
     * when it lets go. See {@link #breakUnderRinnegan}.
     *
     * @return whether the illusion actually landed. A victim that is already held is refused: a
     *     second cast must never add its duration to the first one, or a held mass seal would stack
     *     itself into a minute-long stare.
     */
    public static boolean apply(Player caster, Mob victim, int duration, boolean rinnegan) {
        return apply(caster, victim, duration, rinnegan, false);
    }

    /**
     * The same, with an option to overwrite an existing hold of the same caster instead of refusing
     * it. Kotoamatsukami uses this: it is a separate art whose belief replaces the remaining time of
     * a plain illusion, so the victim's countdown has to move to the new duration instead of
     * expiring while the belief is still in force.
     */
    public static boolean apply(Player caster, Mob victim, int duration, boolean rinnegan, boolean refreshExisting) {
        // Kai leaves a short window in which the mind refuses another illusion.
        if (victim.getPersistentData().getLong("narutomod:kai_immunity_until") > victim.level().getGameTime()) {
            return false;
        }
        CompoundTag data = victim.getPersistentData();
        long now = victim.level().getGameTime();
        if (data.getLong(END_TAG) > now && caster.getUUID().equals(parseUuid(data.getString(CASTER_TAG)))) {
            // Already under this caster's illusion: one mind, one hold. This is what the owner saw
            // as the timer growing every time the seal was pressed again while the mob was still
            // held. Another caster may still take the mind over. A technique that refreshes an
            // existing hold (Kotoamatsukami) is allowed to move the end time and resend the timer.
            if (!refreshExisting) {
                return false;
            }
        }
        data.putLong(END_TAG, now + duration);
        data.putString(CASTER_TAG, caster.getUUID().toString());
        if (rinnegan) {
            data.putBoolean(RINNEGAN_TAG, true);
            victim.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 1, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, duration, 0, false, true));
        } else {
            if (data.getBoolean(RINNEGAN_TAG)) {
                victim.removeEffect(MobEffects.DAMAGE_BOOST);
                victim.removeEffect(MobEffects.MOVEMENT_SPEED);
            }
            data.remove(RINNEGAN_TAG);
        }
        // Only the caster gets a countdown tag over the victim; the illusion itself stays on the
        // server (see GenjutsuBroadcast).
        GenjutsuBroadcast.send(caster, victim, duration);
        // Whatever it was about to hit, it is no longer its enemy.
        victim.setTarget(null);
        // Brain-driven mobs (piglin, hoglin, zoglin, warden) keep their target in ATTACK_TARGET,
        // not in Mob#target: clearing both is what actually drops the old grudge for all of them.
        setBrainTarget(victim, null);
        // An evoker's vexes are an extension of its will: a genjutsu on the master reaches them too,
        // otherwise the caster has tamed the hand but not the swarm.
        if (victim instanceof Evoker) {
            for (Vex vex : victim.level().getEntitiesOfClass(Vex.class,
                    victim.getBoundingBox().inflate(32.0d),
                    v -> v.isAlive() && v.getOwner() == victim)) {
                apply(caster, vex, duration, rinnegan);
            }
        }
        // A fresh illusion starts without any spread budget from an earlier one; the clone-killer
        // caller marks the victim as a chain source afterwards.
        clearChain(data);
        return true;
    }

    /** Removes any chain-spread state from a mind. */
    private static void clearChain(CompoundTag data) {
        data.remove(CHAIN_LEFT_TAG);
        data.remove(CHAIN_RADIUS_TAG);
        data.remove(CHAIN_NEXT_TAG);
        data.remove(CHAIN_RINNEGAN_TAG);
    }

    /**
     * Marks a clone's killer that fell under the caster's Sharingan or Rinnegan genjutsu as a
     * source of chain illusions: a Sharingan victim can pass the illusion to one nearby mind
     * within five blocks, a Rinnegan victim to up to two within eight blocks, each for a shortened
     * share of the time left on the source.
     */
    public static void markChainSource(Mob victim, boolean rinnegan) {
        if (victim == null) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        data.putInt(CHAIN_LEFT_TAG, rinnegan ? 2 : 1);
        data.putDouble(CHAIN_RADIUS_TAG, rinnegan ? RINNEGAN_CHAIN_RADIUS : SHARINGAN_CHAIN_RADIUS);
        data.putLong(CHAIN_NEXT_TAG, victim.level().getGameTime() + CHAIN_DELAY_TICKS);
        data.putBoolean(CHAIN_RINNEGAN_TAG, rinnegan);
    }

    /**
     * One beat of chain spread: a held victim with budget left looks for the nearest mob that is
     * not yet held and can be caught by the same caster's Genjutsu, then passes the illusion on.
     */
    private static void maybeSpreadChain(Mob source) {
        if (!(source.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = source.getPersistentData();
        int left = data.getInt(CHAIN_LEFT_TAG);
        if (left <= 0) {
            return;
        }
        long now = level.getGameTime();
        if (data.getLong(CHAIN_NEXT_TAG) > now) {
            return;
        }
        long end = getEnd(source);
        if (end - now <= CHAIN_MIN_REMAINING_TICKS) {
            return;
        }
        double radius = data.getDouble(CHAIN_RADIUS_TAG);
        if (radius <= 0.0d) {
            return;
        }
        Player caster = getCaster(source);
        if (caster == null || !caster.isAlive() || caster.isSpectator()) {
            return;
        }
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null || !AbilityUnlocks.isUnlocked(ninjaData, GenjutsuJutsuAbility.ID)) {
            return;
        }
        GenjutsuJutsuAbility genjutsu = NarutoAbilities.GENJUTSU.get();
        boolean rinnegan = data.getBoolean(CHAIN_RINNEGAN_TAG);
        Mob best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Mob other : level.getEntitiesOfClass(Mob.class,
                source.getBoundingBox().inflate(radius))) {
            if (other == source || !other.isAlive() || isUnderGenjutsu(other)) {
                continue;
            }
            double distance = source.distanceToSqr(other);
            if (distance > radius * radius || distance >= bestDistance) {
                continue;
            }
            if (!isValidVictim(source, other) || !genjutsu.canHold(caster, other, ninjaData)) {
                continue;
            }
            bestDistance = distance;
            best = other;
        }
        if (best == null) {
            return;
        }
        int duration = Math.max(40, (int) ((end - now) * CHAIN_DURATION_SHARE));
        if (!apply(caster, best, duration, rinnegan)) {
            return;
        }
        int remaining = left - 1;
        data.putInt(CHAIN_LEFT_TAG, remaining);
        data.putLong(CHAIN_NEXT_TAG, now + CHAIN_DELAY_TICKS);
        if (remaining > 0) {
            CompoundTag nextData = best.getPersistentData();
            nextData.putInt(CHAIN_LEFT_TAG, remaining);
            nextData.putDouble(CHAIN_RADIUS_TAG, radius);
            nextData.putLong(CHAIN_NEXT_TAG, now + CHAIN_DELAY_TICKS);
            nextData.putBoolean(CHAIN_RINNEGAN_TAG, rinnegan);
        }
        Vec3 from = source.getEyePosition();
        Vec3 to = best.getEyePosition();
        Vec3 line = to.subtract(from);
        for (int i = 1; i <= 4; i++) {
            Vec3 at = from.add(line.scale(i / 5.0d));
            level.sendParticles(ParticleTypes.WITCH, at.x, at.y, at.z,
                    2, 0.15d, 0.15d, 0.15d, 0.01d);
            level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y, at.z,
                    1, 0.15d, 0.15d, 0.15d, 0.02d);
        }
        level.playSound(null, best.getX(), best.getY(), best.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.4f, 0.8f);
    }

    /**
     * Puts a player under the illusion. Only meaningful when the server allows it.
     *
     * @return whether the illusion actually landed
     */
    public static boolean apply(Player caster, Player victim, int duration) {
        // Server-wide switch: a caller that slipped past the ability's own check must not turn the
        // illusion on in a world that has refused it.
        if (!NarutoConfig.genjutsuOnPlayers) {
            return false;
        }
        if (victim.getTags().contains("narutomod:genjutsu_resistant")) {
            return false;
        }
        if (victim.getPersistentData().getLong("narutomod:kai_immunity_until") > victim.level().getGameTime()) {
            return false;
        }
        CompoundTag data = victim.getPersistentData();
        long now = victim.level().getGameTime();
        if (data.getLong(END_TAG) > now && caster.getUUID().equals(parseUuid(data.getString(CASTER_TAG)))) {
            return false;
        }
        data.putLong(END_TAG, now + duration);
        data.putString(CASTER_TAG, caster.getUUID().toString());
        victim.addEffect(new MobEffectInstance(MobEffects.DARKNESS, duration, 0, false, true));
        victim.addEffect(new MobEffectInstance(MobEffects.CONFUSION, Math.min(duration, 160), 1, false, true));
        if (victim.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.WITCH, victim.getX(),
                    victim.getY() + victim.getBbHeight() * 0.8d, victim.getZ(),
                    24, 0.5d, 0.7d, 0.5d, 0.02d);
        }
        return true;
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
        clearChain(data);
        if (casterId != null && !victim.level().isClientSide) {
            Player caster = onlineCaster(victim, casterId);
            if (caster != null) {
                GenjutsuBroadcast.send(caster, victim, 0);
            }
        }
        victim.setTarget(null);
        setBrainTarget(victim, null);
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

    /**
     * @return whether this caster already holds the mob's mind right now. Mirrors the rule in
     *     {@link #apply(Player, Mob, int, boolean)}: an unfinished illusion of the same caster is a
     *     refusal, while another caster may still take the mind over. Callers use this before paying
     *     for a cast, so a second tap is refused with a reason instead of being paid for and wasted.
     */
    public static boolean isHeldBy(Mob mob, Player caster) {
        CompoundTag data = mob.getPersistentData();
        return data.getLong(END_TAG) > mob.level().getGameTime()
                && caster.getUUID().equals(parseUuid(data.getString(CASTER_TAG)));
    }

    /** @return whether this caster already holds the player's mind right now. */
    public static boolean isHeldBy(Player victim, Player caster) {
        CompoundTag data = victim.getPersistentData();
        return data.getLong(END_TAG) > victim.level().getGameTime()
                && caster.getUUID().equals(parseUuid(data.getString(CASTER_TAG)));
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
        // Looked up through the server, not the victim's level: a caster who left for another
        // dimension still holds the mind, and `Friends.isOwnSide` depends on finding them.
        return onlineCaster(mob, getCasterUUID(mob));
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

            // An evoker under the illusion passes it to any vex it summons while it lasts.
            if (mob instanceof Evoker) {
                // Resolved once, through the server: the tag may be broken (parseUuid returns null)
                // and the caster may be in another dimension.
                Player caster = onlineCaster(mob, getCasterUUID(mob));
                if (caster != null) {
                    for (Vex vex : mob.level().getEntitiesOfClass(Vex.class,
                            mob.getBoundingBox().inflate(32.0d),
                            v -> v.isAlive() && v.getOwner() == mob && !isUnderGenjutsu(v))) {
                        apply(caster, vex, (int) (getEnd(mob) - mob.level().getGameTime()));
                    }
                }
            }
            maybeSpreadChain(mob);

            // Brain-driven mobs attack from ATTACK_TARGET, goal-driven ones from Mob#target. The
            // current victim is read from whichever the mob actually uses, so a hoglin or zoglin
            // no longer stands there while its brain remembers a target nobody validates.
            LivingEntity target = currentTarget(mob);
            if (target != null && !isValidVictim(mob, target)) {
                setAttackTarget(mob, null);
                target = null;
            }
            // A piglin's fight activity validates its target through ANGRY_AT, and its
            // StopAttackingIfTargetInvalid erases anything that is not that grudge. Keep the grudge
            // pointed at the chosen victim every tick, or a piglin can never be made to hit another
            // piglin (findNearestValidAttackTarget simply never offers one on its own).
            setBrainTarget(mob, target);

            if (target == null && mob.tickCount % RETARGET_INTERVAL == 0) {
                LivingEntity next = findVictim(mob);
                if (next != null) {
                    setAttackTarget(mob, next);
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
        UUID casterId = getCasterUUID(mob);
        Player caster = getCaster(mob);
        // The ordinary genjutsu hides players from its victim completely: not the caster, not
        // anybody else. Kotoamatsukami is the exception - the charmed body is meant to fight the
        // caster's enemies, and `SharinganIllusionEvents#onKotoLivingTick` already points it at
        // them; refusing every Player here would silently cancel that order.
        if (candidate instanceof Player other) {
            if (!underKoto(mob)) {
                return false;
            }
            if ((casterId != null && casterId.equals(other.getUUID()))
                    || other.isCreative() || other.isSpectator()) {
                return false;
            }
            return caster == null || !Friends.isOwnSide(caster, other);
        }
        if (candidate instanceof com.sekwah.narutoaddon.entity.ShadowCloneEntity) {
            return false;
        }
        if (candidate instanceof Mob other && isUnderGenjutsu(other)) {
            return false;
        }

        // The illusion breaks the victim's own alliances - a pillager must be free to shoot the
        // rest of the raid, a piglin its kin - so `mob.isAlliedTo(candidate)` is deliberately not
        // checked here. What still has to be protected is the caster's own side.
        if (casterId != null && candidate instanceof TamableAnimal pet && pet.isTame()
                && casterId.equals(pet.getOwnerUUID())) {
            return false;
        }
        if (caster != null && Friends.isOwnSide(caster, candidate)) {
            return false;
        }
        return true;
    }

    /** @return whether the mob is still held by a Kotoamatsukami belief (the charmed-body mode). */
    private static boolean underKoto(Mob mob) {
        return mob.getPersistentData().getLong(KotoamatsukamiAbility.UNTIL_TAG)
                > mob.level().getGameTime();
    }

    /**
     * @return whether this mob reads its attack target from the brain's {@code ATTACK_TARGET}
     *     memory instead of {@code Mob#target}. Hoglin, zoglin, piglin and warden do; an ordinary
     *     goal-driven mob has no such memory registered at all.
     */
    private static boolean usesBrainTarget(Mob mob) {
        Brain<?> brain = mob.getBrain();
        return brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED);
    }

    /** The target the mob is actually acting on, whichever system its AI uses. */
    private static LivingEntity currentTarget(Mob mob) {
        // Kotoamatsukami points the charmed body with Mob#target, even when its AI would normally
        // read a brain memory; that order has to win so the body fights the caster's enemies.
        if (underKoto(mob) && mob.getTarget() != null) {
            return mob.getTarget();
        }
        if (usesBrainTarget(mob)) {
            return mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        }
        return mob.getTarget();
    }

    /** Puts the target into the brain for brain-driven mobs; goal-driven mobs ignore the call. */
    private static void setBrainTarget(Mob mob, LivingEntity target) {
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
        // Piglins and their brutes only accept a target that is also their ANGRY_AT grudge: their
        // StopAttackingIfTargetInvalid compares the target with findNearestValidAttackTarget, which
        // reads that memory first. Other brain mobs do not use it.
        if (mob instanceof AbstractPiglin) {
            brain.setMemory(MemoryModuleType.ANGRY_AT, target.getUUID());
        } else {
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        }
    }

    /** Sets the victim's target on both roads: the ordinary one and the brain memory. */
    private static void setAttackTarget(Mob mob, LivingEntity target) {
        mob.setTarget(target);
        setBrainTarget(mob, target);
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
