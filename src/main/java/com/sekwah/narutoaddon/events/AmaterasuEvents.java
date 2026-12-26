package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChibakuTenseiEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.DharmaCubeEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.FurnaceHeat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The upkeep of Amaterasu: a body that is burning without being on fire.
 *
 * <p>The flame is deliberately not vanilla fire. Vanilla fire is put out by water, by rain and by a
 * fire resistance potion, and the whole point of the black flame is that none of those help. So the
 * burn is a timer of its own, written into the victim's persistent data and worked through here:
 * every second it takes a flat bite (5–10 by mastery) plus one percent of the victim's current
 * health, with its own damage type, and it burns for six to fourteen minutes depending on mastery
 * (MIN_DURATION / MAX_DURATION) before it goes out, leaving only smoke. A victim
 * that dies or is unloaded takes the tag with it, so nothing has to be cleaned up on the way out.</p>
 *
 * <p>The caster is remembered by UUID so kills are credited to them. If they log out mid-burn the
 * flame keeps working, simply without a name to hang the death message on.</p>
 *
 * <p>The caster's friends are never a target of the black flame. Amaterasu and every passive that
 * borrows its ignition (the second Susanoo stage, the forged shuriken, the disc it becomes, a
 * scattered Kagutsuchi flame) all go through {@link #ignite}, so the friend rule lives here rather
 * than in each caller: a friend who is somehow already carrying the flame is put out the moment the
 * rule sees it, and a new one is never lit.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class AmaterasuEvents {

    /** Game time the flame goes out on. */
    private static final String UNTIL_TAG = "narutomod:amaterasu_until";

    /** Who lit it, for kill credit. */
    private static final String CASTER_TAG = "narutomod:amaterasu_caster";

    /**
     * Set when a shadow clone lights the flame, not the caster directly. The kill still names the
     * caster, but the experience is handed to them directly instead of dropping orbs at the body.
     */
    public static final String HELPER_OWNER_TAG = "narutomod:amaterasu_helper_owner";

    /** How long the black flame burns at the weakest and strongest mastery, in ticks. */
    private static final int MIN_DURATION = 20 * 60 * 6;
    private static final int MAX_DURATION = 20 * 60 * 14;

    /** Clone point-target Amaterasu is shorter: 10 to 30 seconds, scaled by the owner's mastery. */
    public static final int CLONE_MIN_DURATION = 20 * 10;
    public static final int CLONE_MAX_DURATION = 20 * 30;

    /** How often it bites, and the flat part of the bite at the weakest and strongest mastery. */
    private static final int DAMAGE_INTERVAL = 20;
    private static final float MIN_BURN_DAMAGE = 5.0f;
    private static final float MAX_BURN_DAMAGE = 10.0f;

    /** Every bite also takes this share of the victim's CURRENT health, before the bite lands. */
    private static final float CURRENT_HEALTH_SHARE = 0.01f;

    /** Package marker for the addon's technique projectiles (fireballs, discs, orbs, arcs...). */
    private static final String JUTSU_PACKAGE = "com.sekwah.narutoaddon.entity.jutsuprojectile.";

    /** Flat part of the bite stored on the victim; absent on saves lit before mastery scaling. */
    private static final String DAMAGE_TAG = "narutomod:amaterasu_damage";

    /**
     * How long a furnace touched by the black flame keeps cooking fast, at the weakest and strongest
     * mastery. The upper end is a full minute at more than ten times the speed.
     */
    private static final int MIN_FURNACE_TICKS = 20 * 20;
    private static final int MAX_FURNACE_TICKS = 60 * 20;

    /**
     * Extra cooking progress per tick at the weakest and strongest mastery, on a furnace with no
     * fuel. Vanilla adds one of its own, so the black flame alone runs a furnace at seven to
     * thirteen times its normal speed.
     *
     * <p>With real fuel waiting in the fuel slot the flame bellows it instead: twice this boost per
     * tick, and the fuel is spent twice as fast. See {@link FurnaceHeat}.</p>
     */
    private static final int MIN_COOK_BOOST = 6;
    private static final int MAX_COOK_BOOST = 12;

    /** Burn ticks lent to a furnace that has no fuel of its own, or the boost would have nothing to burn. */
    private static final int FURNACE_LIT_BOOST = 40;

    /**
     * Furnaces being cooked by the black flame, per world instance. A block position is enough: the
     * boost is a property of the place the flame was fixed to, not of the block entity instance, so a
     * chunk that unloads and comes back resumes the count.
     *
     * <p>Keyed by the {@link ServerLevel} itself rather than by its dimension: a dimension outlives
     * neither a new save nor a teardown and rebuild of that dimension, and the replacement starts
     * its own game time from zero. A leftover "until" would then lie in the future for a furnace
     * nobody ever lit. The map holds the world weakly and is emptied when it unloads, so no heat
     * survives the world it belongs to, while an unloaded chunk inside a live world keeps it.</p>
     */
    private static final Map<ServerLevel, Map<BlockPos, FurnaceBoost>> FURNACE_BOOSTS =
            new WeakHashMap<>();

    /** One furnace's remaining heat: when it ends and how much extra cooking each tick gets. */
    private record FurnaceBoost(long until, int cook) {
    }

    /**
     * Technique projectiles currently trailing the black flame. Weak keys: an entity that is gone
     * takes its entry with it. The tick pass only visits this small set, so the coating costs nothing
     * when no Kagutsuchi caster has a technique in the air.
     */
    private static final Map<Entity, Boolean> COATED = new WeakHashMap<>();

    /**
     * Bodies whose black-flame bite is being dealt right now. Vanilla shoves any hurt that carries
     * an entity away from that entity, and the flame's source carries the caster on purpose (kills,
     * experience and the death message stay theirs). The bite marks the victim for the duration of
     * its own {@code hurt} call, so the shove that call raises can be cancelled without taking the
     * caster out of the source - a real blow landing at any other moment still pushes as usual.
     */
    private static final Set<Integer> BITING = ConcurrentHashMap.newKeySet();

    /**
     * Fixes the black flame onto a creature. Server side only; callers check that the target is a
     * living, sensible one.
     */
    public static void ignite(ServerLevel level, LivingEntity target, Player caster) {
        float stretch = stretch(masteryOf(caster));
        ignite(level, target, caster, Math.round(Mth.lerp(stretch, MIN_DURATION, MAX_DURATION)));
    }

    /** A clone's point-target Amaterasu: same black flame, but experience is paid to the caster. */
    public static void igniteForClone(ServerLevel level, LivingEntity target, Player caster,
                                      int durationTicks) {
        ignite(level, target, caster, durationTicks, true);
    }

    /**
     * A mob's point-target Amaterasu (test module): the same black-flame mark and upkeep, with the
     * mob as the source entity and a fixed bite instead of a player's mastery curve.
     */
    public static void igniteForMob(ServerLevel level, LivingEntity target, LivingEntity caster,
                                    int durationTicks, float flatDamage) {
        if (durationTicks <= 0 || caster == null) {
            return;
        }
        CompoundTag data = target.getPersistentData();
        data.putLong(UNTIL_TAG, level.getGameTime() + durationTicks);
        data.putFloat(DAMAGE_TAG, flatDamage);
        data.putString(CASTER_TAG, caster.getUUID().toString());
        data.remove(HELPER_OWNER_TAG);
        target.clearFire();
        bite(target, NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.AMATERASU, caster, caster),
                flatDamage + target.getHealth() * CURRENT_HEALTH_SHARE);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                24, 0.45d, 0.45d, 0.45d, 0.02d);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, target.getX(),
                target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                10, 0.3d, 0.3d, 0.3d, 0.01d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.2f, 0.55f);
    }

    /** Duration in ticks for a clone's point-target Amaterasu: 10 s to 30 s by owner mastery. */
    public static int cloneDurationTicks(Player caster) {
        float stretch = stretch(masteryOf(caster));
        return Math.round(Mth.lerp(stretch, CLONE_MIN_DURATION, CLONE_MAX_DURATION));
    }

    /**
     * Fixes the black flame onto a creature for an explicit duration, still scaled by the caster's
     * mastery for damage. Server side only.
     */
    public static void ignite(ServerLevel level, LivingEntity target, Player caster,
                              int durationTicks) {
        ignite(level, target, caster, durationTicks, false);
    }

    /**
     * Leaves the black flame on a target for an explicit short time without the immediate ignition
     * bite. A fire technique delivers its own impact damage in the same tick, so a second bite here
     * would either be swallowed by the victim's invulnerability window or swallow the technique's
     * own hit. Later bites follow the ordinary black-flame upkeep. Server side only.
     */
    public static void infuse(ServerLevel level, LivingEntity target, Player caster, int durationTicks) {
        light(level, target, caster, durationTicks, false, false);
    }

    private static void ignite(ServerLevel level, LivingEntity target, Player caster,
                               int durationTicks, boolean helper) {
        light(level, target, caster, durationTicks, helper, true);
    }

    private static void light(ServerLevel level, LivingEntity target, Player caster,
                              int durationTicks, boolean helper, boolean immediateBite) {
        if (durationTicks <= 0) {
            return;
        }
        // The caster's friends are not fuel. Every ignition path (the eye, the black shuriken, the
        // disc, the second Susanoo stage, a scattered Kagutsuchi flame) ends here, so a stray melee
        // blow between two friends can no longer turn one of them into a bonfire. A flame that is
        // already there is put out instead of being refreshed.
        if (caster != null && Friends.areFriends(caster, target)) {
            extinguish(target);
            return;
        }
        // Six Paths: a bearer with an orb to spare shrugs the black flame off instead of burning.
        if (target instanceof Player player
                && SixPathsModeAbility.isActive(player)
                && SixPathsModeAbility.orbs(player) > 0) {
            SixPathsModeAbility.spendOrb(player);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    24, 0.45d, 0.45d, 0.45d, 0.02d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.2f, 1.0f);
            return;
        }
        float mastery = masteryOf(caster);
        float stretch = stretch(mastery);
        float flat = Mth.lerp(stretch, MIN_BURN_DAMAGE, MAX_BURN_DAMAGE);
        CompoundTag data = target.getPersistentData();
        data.putLong(UNTIL_TAG, level.getGameTime() + durationTicks);
        data.putFloat(DAMAGE_TAG, flat);
        data.putString(CASTER_TAG, caster.getUUID().toString());
        if (helper) {
            data.putString(HELPER_OWNER_TAG, caster.getUUID().toString());
        } else {
            data.remove(HELPER_OWNER_TAG);
        }
        // Whatever was already burning is irrelevant next to the black flame; clearing it also
        // stops vanilla fire from ticking alongside and doubling the visuals.
        target.clearFire();

        if (immediateBite) {
            // The ignition bite uses the same reading as every later bite: the flat part at this
            // mastery plus one percent of the health the victim has right now.
            bite(target, damageSource(level, caster),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(caster, flat)
                            + target.getHealth() * CURRENT_HEALTH_SHARE);
        }
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                24, 0.45d, 0.45d, 0.45d, 0.02d);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, target.getX(),
                target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                10, 0.3d, 0.3d, 0.3d, 0.01d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.2f, 0.55f);
    }

    /** @return whether the creature is currently burning with the black flame. */
    public static boolean isBurning(LivingEntity entity) {
        return entity.getPersistentData().contains(UNTIL_TAG);
    }

    /**
     * Whether a damage source comes from an addon technique rather than from a swung weapon. Used by
     * the Kagutsuchi stage: the black cage is supposed to cover the caster's jutsu, but not ordinary
     * thrown kunai or arrows.
     *
     * <p>Technique projectiles live in {@code entity/jutsuprojectile}; a few techniques carry the
     * caster without a projectile (the bone shards use magic with the caster as the causing entity),
     * and the custom damage types catch the rest.</p>
     */
    public static boolean isTechniqueDamage(DamageSource source) {
        if (source == null || source.is(NarutoDamageTypes.AMATERASU)) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        if (direct != null
                && direct.getClass().getName().startsWith(JUTSU_PACKAGE)) {
            return true;
        }
        if (source.is(NarutoDamageTypes.FIREBALL) || source.is(NarutoDamageTypes.WATER_BULLET)
                || source.is(NarutoDamageTypes.WIND_RELEASE) || source.is(NarutoDamageTypes.FIRE_BREATH)
                || source.is(NarutoDamageTypes.CHIBAKU_TENSEI) || source.is(NarutoDamageTypes.TAILED_BALL)
                || source.is(NarutoDamageTypes.SENJUTSU) || source.is(NarutoDamageTypes.KIRIN)
                || source.is(NarutoDamageTypes.GOLDEN_WHEEL)) {
            return true;
        }
        // A caster-named magic blow with no direct entity (bone shards): it is a technique, not a
        // weapon, so the cage can light it up.
        return direct == null && source.getEntity() instanceof LivingEntity
                && source.is(DamageTypes.MAGIC);
    }

    /** @return ticks of black flame left on the creature, or 0 when it is not burning. */
    public static int remaining(LivingEntity entity) {
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(UNTIL_TAG) || !(entity.level() instanceof ServerLevel level)) {
            return 0;
        }
        return (int) Math.max(0L, data.getLong(UNTIL_TAG) - level.getGameTime());
    }

    /**
     * Keeps a flame alive and hands it a new master, which is what Kagutsuchi does when it gathers
     * scattered black fire onto one body. The flame never gets shorter: the later of the two ends
     * wins, so shaping a fire does not put it out.
     */
    public static void refresh(ServerLevel level, LivingEntity target, Player caster, int extraTicks) {
        // Shaping a fire never hands it to a friend of the caster either.
        if (caster != null && Friends.areFriends(caster, target)) {
            extinguish(target);
            return;
        }
        float stretch = stretch(masteryOf(caster));
        long duration = Math.round(Mth.lerp(stretch, MIN_DURATION, MAX_DURATION));
        CompoundTag data = target.getPersistentData();
        long until = data.contains(UNTIL_TAG) ? data.getLong(UNTIL_TAG) : level.getGameTime();
        data.putLong(UNTIL_TAG, Math.max(until, level.getGameTime() + duration) + extraTicks);
        if (!data.contains(DAMAGE_TAG)) {
            // A flame lit before the flat-value tag keeps a sensible flat part for its remaining
            // bites; the current-health share is added on top every tick regardless.
            data.putFloat(DAMAGE_TAG,
                    Mth.lerp(stretch, MIN_BURN_DAMAGE, MAX_BURN_DAMAGE));
        }
        data.putString(CASTER_TAG, caster.getUUID().toString());
        data.remove(HELPER_OWNER_TAG);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.4d, 0.4d, 0.4d, 0.02d);
    }

    /** Puts the flame out early, with the smoke of it going out. */
    public static void extinguish(LivingEntity entity) {
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(UNTIL_TAG)) {
            return;
        }
        data.remove(UNTIL_TAG);
        data.remove(CASTER_TAG);
        data.remove(DAMAGE_TAG);
        data.remove(HELPER_OWNER_TAG);
        if (entity.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.5d, entity.getZ(),
                    14, 0.35d, 0.35d, 0.35d, 0.01d);
        }
    }

    /**
     * Snuffs every black flame around a point, which is Kagutsuchi in its other direction: the same
     * hand that gathers the fire can also close it. Returns how many bodies were carrying it.
     */
    public static int snuffAround(ServerLevel level, net.minecraft.world.phys.Vec3 centre, double radius) {
        int snuffed = 0;
        for (LivingEntity burning : level.getEntitiesOfClass(LivingEntity.class,
                net.minecraft.world.phys.AABB.ofSize(centre, radius * 2.0d, radius * 2.0d, radius * 2.0d),
                AmaterasuEvents::isBurning)) {
            extinguish(burning);
            snuffed++;
        }
        return snuffed;
    }

    /**
     * Stakes the black flame's heat onto the single machine under the caster's crosshair. That
     * machine then cooks much faster for a while that grows with the caster's mastery of Amaterasu.
     * A vanilla furnace is driven directly: without fuel the flame keeps it lit and works it at its
     * own pace, with fuel it bellows it, at twice the pace and twice the fuel burn. A modded furnace
     * with a block entity of its own keeps its own fuel rules, so the flame only runs that machine's
     * own ticker several times per level tick - progress and its own fuel burn both scale with that.
     * Either way the position is remembered rather than the block entity: a chunk may unload and come
     * back inside the boost.
     */
    public static void heatFurnace(ServerLevel level, BlockPos pos, float mastery) {
        if (!level.hasChunkAt(pos)) {
            return;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return;
        }
        float stretch = stretch(mastery);
        // The duration rises late so the first ranks feel like a short stoke, not half the payoff.
        int ticks = Math.round(MIN_FURNACE_TICKS
                + (MAX_FURNACE_TICKS - MIN_FURNACE_TICKS) * stretch * stretch);
        int cook = Math.round(Mth.lerp(stretch, MIN_COOK_BOOST, MAX_COOK_BOOST));
        if (blockEntity instanceof AbstractFurnaceBlockEntity) {
            Map<BlockPos, FurnaceBoost> boosts = FURNACE_BOOSTS.computeIfAbsent(level,
                    key -> new HashMap<>());
            boosts.put(pos.immutable(), new FurnaceBoost(level.getGameTime() + ticks, cook));
        } else if (FurnaceHeat.isSmeltingMachine(level, blockEntity)) {
            // No counters to reach, so time itself is sped up. Half the cooking boost is used because
            // every extra tick is a whole machine tick, which is heavier than a counter nudge, and
            // because the machine also burns its own fuel once per extra tick.
            FurnaceHeat.overheat(level, pos, ticks, Math.max(1, cook / 2));
        } else {
            // Aimed at a block entity the flame cannot read as a furnace. Said once per type, so a
            // report of "it does not speed up" can be checked against the log instead of guessed at.
            FurnaceHeat.noteSkipped(blockEntity);
        }
    }

    /**
     * A technique fired while the black cage is worn is coated as it leaves the hand. Only technique
     * projectiles are remembered; a thrown kunai is not a jutsu and keeps its ordinary trail.
     */
    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        if (!entity.getClass().getName().startsWith(JUTSU_PACKAGE)) {
            return;
        }
        LivingEntity caster = techniqueCaster(entity);
        if (caster == null) {
            return;
        }
        INinjaData data = CloneModes.dataOf(caster);
        if (data != null && SusanooKagutsuchiAbility.isActive(data)) {
            COATED.put(entity, Boolean.TRUE);
        }
    }

    /** The player or clone behind a technique projectile, or null for a non-technique entity. */
    private static LivingEntity techniqueCaster(Entity entity) {
        if (entity instanceof Projectile projectile
                && projectile.getOwner() instanceof LivingEntity owner) {
            return owner;
        }
        if (entity instanceof ChibakuTenseiEntity chibaku
                && chibaku.getOwner() instanceof LivingEntity chibakuOwner) {
            return chibakuOwner;
        }
        if (entity instanceof DharmaCubeEntity cube) {
            return cube.caster();
        }
        if (entity instanceof TravellingArcEntity arc) {
            return arc.caster();
        }
        return null;
    }

    /**
     * Keeps the black trail on every coated technique and forgets it when the projectile dies or the
     * caster's Kagutsuchi stage ends. Client players see the same particles the black-flame shuriken
     * already drags, so no packet or renderer is involved.
     */
    private static void tickCoated(ServerLevel level) {
        if (COATED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Entity, Boolean>> iterator = COATED.entrySet().iterator();
        while (iterator.hasNext()) {
            Entity entity = iterator.next().getKey();
            if (entity == null || entity.isRemoved()) {
                iterator.remove();
                continue;
            }
            // Do not drop the entry on a dimension change: the new level re-joins it, and an old
            // level ticking afterwards must not empty the shared set.
            if (!(entity.level() instanceof ServerLevel entityLevel) || entityLevel != level) {
                continue;
            }
            LivingEntity caster = techniqueCaster(entity);
            INinjaData data = caster == null ? null : CloneModes.dataOf(caster);
            if (data == null || !SusanooKagutsuchiAbility.isActive(data)) {
                iterator.remove();
                continue;
            }
            if (!level.isLoaded(entity.blockPosition()) || entity.tickCount % 2 != 0) {
                continue;
            }
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    entity.getX(), entity.getY() + entity.getBbHeight() * 0.5d, entity.getZ(),
                    2, 0.18d, 0.18d, 0.18d, 0.01d);
            level.sendParticles(ParticleTypes.SQUID_INK,
                    entity.getX(), entity.getY() + entity.getBbHeight() * 0.5d, entity.getZ(),
                    1, 0.12d, 0.12d, 0.12d, 0.0d);
        }
    }

    /** Drives the heated furnaces while their heat lasts, and forgets them afterwards. */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        tickCoated(level);
        stokeFurnaces(level);
        // Machines of other mods have no counters to nudge, so they are run a few extra times per
        // level tick. This runs after the level's own block entity pass, so a heated machine gets
        // its normal tick first and the extra passes on top of it.
        FurnaceHeat.driveHeatedMachines(level);
    }

    /** Pokes the vanilla furnace family along while the black flame's heat lasts. */
    private static void stokeFurnaces(ServerLevel level) {
        Map<BlockPos, FurnaceBoost> boosts = FURNACE_BOOSTS.get(level);
        if (boosts == null || boosts.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<Map.Entry<BlockPos, FurnaceBoost>> iterator = boosts.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<BlockPos, FurnaceBoost> entry = iterator.next();
            if (now >= entry.getValue().until()) {
                iterator.remove();
                continue;
            }
            BlockPos pos = entry.getKey();
            if (level.hasChunkAt(pos)
                    && level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace) {
                stoke(furnace, entry.getValue().cook());
            }
        }
    }

    /**
     * A world that goes away takes its furnace heat with it: the same dimension loaded again is a
     * different {@link ServerLevel} with its own game time, so its furnaces start cold.
     */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            FURNACE_BOOSTS.remove(level);
            FurnaceHeat.forget(level);
        }
    }

    /**
     * Nudges one furnace along by {@code cook} extra ticks. The shared heat code decides what the
     * waiting fuel does: with none the black flame keeps the furnace lit and works it at this pace,
     * with real fuel it bellows it - twice the cook and twice the fuel burnt. One level tick is the
     * span since the previous call, so that is what the bellows take back from the fuel.
     */
    private static void stoke(AbstractFurnaceBlockEntity furnace, int cook) {
        FurnaceHeat.stoke(furnace, cook, FURNACE_LIT_BOOST, 1);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !isBurning(entity)) {
            return;
        }
        Level level = entity.level();
        long now = level.getGameTime();
        CompoundTag data = entity.getPersistentData();
        if (now >= data.getLong(UNTIL_TAG)) {
            extinguish(entity);
            return;
        }
        // A flame whose caster has become a friend goes out at once, even when it was lit before
        // the friendship or by a path that predates the guard in ignite(). The tag holds the caster,
        // so this keeps working for a caster who is offline.
        if (castByFriend(level, entity, data)) {
            extinguish(entity);
            return;
        }

        if (now % DAMAGE_INTERVAL == 0) {
            // The flat part was fixed at ignition; the share is read from the health the victim has
            // right now, so a 1000 HP body takes ~10+10 first and ~10+9.9 on the next bite.
            float flat = data.contains(DAMAGE_TAG) ? data.getFloat(DAMAGE_TAG) : MIN_BURN_DAMAGE;
            float damage = com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(casterOf(level, data), flat)
                    + entity.getHealth() * CURRENT_HEALTH_SHARE;
            bite(entity, damageSource(level, casterOf(level, data)), damage);
        }

        if (level instanceof ServerLevel serverLevel && entity.tickCount % 3 == 0) {
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.6d, entity.getZ(),
                    3, 0.3d, 0.35d, 0.3d, 0.01d);
        }
    }
    /**
     * Deals one black-flame bite without letting its own hurt shove the victim away.
     *
     * <p>The source carries the caster so the kill, its experience and the death message stay
     * theirs; vanilla answers any source with an entity by knocking the victim back. The mark is
     * held only for this call, so only the shove this bite raises is dropped.</p>
     */
    private static void bite(LivingEntity target, DamageSource source, float amount) {
        BITING.add(target.getId());
        try {
            target.hurt(source, amount);
        } finally {
            BITING.remove(target.getId());
        }
    }

    /** The flame burns a body where it stands: its own bite is damage, not a push. */
    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !BITING.contains(entity.getId())) {
            return;
        }
        event.setStrength(0.0f);
        event.setRatioX(0.0d);
        event.setRatioZ(0.0d);
    }

    /** The caster's effective mastery of Amaterasu, or the middle of the curve when it cannot be read. */
    private static float masteryOf(Player caster) {
        if (caster == null) {
            return 0.5f;
        }
        return caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve()
                .map(data -> Mastery.level(data, NarutoAbilities.AMATERASU.get()))
                .orElse(0.5f);
    }

    /** 0 at the weakest mastery, 1 at the strongest: the black flame has no useful range below 0.5. */
    private static float stretch(float mastery) {
        return Mth.clamp((mastery - 0.5f) / 0.5f, 0f, 1f);
    }

    /**
     * Whether the flame on this body was lit by one of its own friends. Read from the stored caster
     * UUID rather than from an online player, so a flame lit before a friendship or by a caster who
     * has since logged out is still recognized. Server side only.
     */
    private static boolean castByFriend(Level level, LivingEntity entity, CompoundTag data) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        UUID victim = Friends.playerId(entity);
        if (victim == null || !data.contains(CASTER_TAG)) {
            return false;
        }
        try {
            UUID caster = UUID.fromString(data.getString(CASTER_TAG));
            return Friends.areFriends(serverLevel.getServer(), caster, victim);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /** The caster, if they are still online, so the kill is credited and the death message names them. */
    private static Player casterOf(Level level, CompoundTag data) {
        if (!(level instanceof ServerLevel serverLevel) || !data.contains(CASTER_TAG)) {
            return null;
        }
        try {
            UUID id = UUID.fromString(data.getString(CASTER_TAG));
            return serverLevel.getServer().getPlayerList().getPlayer(id);
        } catch (IllegalArgumentException ignored) {
            // A malformed tag is not worth a crash: the flame simply burns unattributed.
            return null;
        }
    }

    private static DamageSource damageSource(Level level, Player caster) {
        return caster == null
                ? NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.AMATERASU)
                : NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.AMATERASU, caster, caster);
    }
}
