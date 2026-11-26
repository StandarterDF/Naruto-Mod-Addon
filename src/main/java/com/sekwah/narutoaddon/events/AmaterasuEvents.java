package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.mixin.common.AbstractFurnaceAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The upkeep of Amaterasu: a body that is burning without being on fire.
 *
 * <p>The flame is deliberately not vanilla fire. Vanilla fire is put out by water, by rain and by a
 * fire resistance potion, and the whole point of the black flame is that none of those help. So the
 * burn is a timer of its own, written into the victim's persistent data and worked through here:
 * every second it eats a few points of health with its own damage type, and after ten seconds it
 * goes out, leaving only smoke. A victim that dies or is unloaded takes the tag with it, so nothing
 * has to be cleaned up on the way out.</p>
 *
 * <p>The caster is remembered by UUID so kills are credited to them. If they log out mid-burn the
 * flame keeps working, simply without a name to hang the death message on.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class AmaterasuEvents {

    /** Game time the flame goes out on. */
    private static final String UNTIL_TAG = "narutomod:amaterasu_until";

    /** Who lit it, for kill credit. */
    private static final String CASTER_TAG = "narutomod:amaterasu_caster";

    /** How long the black flame burns at the weakest and strongest mastery, in ticks. */
    private static final int MIN_DURATION = 20 * 60 * 6;
    private static final int MAX_DURATION = 20 * 60 * 14;

    /** How often it bites, and how hard, at the weakest and strongest mastery. */
    private static final int DAMAGE_INTERVAL = 20;
    private static final float MIN_BURN_DAMAGE = 3.0f;
    private static final float MAX_BURN_DAMAGE = 5.0f;

    /** What the stored burn is currently worth per bite; absent on saves lit before mastery scaling. */
    private static final String DAMAGE_TAG = "narutomod:amaterasu_damage";

    /** The bite that lands with the cast itself, at the weakest and strongest mastery. */
    private static final float MIN_IGNITION_DAMAGE = 4.0f;
    private static final float MAX_IGNITION_DAMAGE = 8.0f;

    /**
     * How long a furnace touched by the black flame keeps cooking fast, at the weakest and strongest
     * mastery. The upper end is a full minute at ten times the speed or better.
     */
    private static final int MIN_FURNACE_TICKS = 20 * 20;
    private static final int MAX_FURNACE_TICKS = 60 * 20;

    /**
     * Extra cooking progress per tick at the weakest and strongest mastery. Vanilla adds one of its
     * own, so nine more makes the furnace run at ten times its normal speed.
     */
    private static final int MIN_COOK_BOOST = 6;
    private static final int MAX_COOK_BOOST = 12;

    /** A furnace is kept lit while the flame is on it, or the boost would have nothing to burn. */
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
     * Fixes the black flame onto a creature. Server side only; callers check that the target is a
     * living, sensible one.
     */
    public static void ignite(ServerLevel level, LivingEntity target, Player caster) {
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
        float damage = Mth.lerp(stretch, MIN_BURN_DAMAGE, MAX_BURN_DAMAGE);
        CompoundTag data = target.getPersistentData();
        data.putLong(UNTIL_TAG, level.getGameTime()
                + Math.round(Mth.lerp(stretch, MIN_DURATION, MAX_DURATION)));
        data.putFloat(DAMAGE_TAG, damage);
        data.putString(CASTER_TAG, caster.getUUID().toString());
        // Whatever was already burning is irrelevant next to the black flame; clearing it also
        // stops vanilla fire from ticking alongside and doubling the visuals.
        target.clearFire();

        target.hurt(damageSource(level, caster),
                Mth.lerp(stretch, MIN_IGNITION_DAMAGE, MAX_IGNITION_DAMAGE));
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
        float stretch = stretch(masteryOf(caster));
        long duration = Math.round(Mth.lerp(stretch, MIN_DURATION, MAX_DURATION));
        CompoundTag data = target.getPersistentData();
        long until = data.contains(UNTIL_TAG) ? data.getLong(UNTIL_TAG) : level.getGameTime();
        data.putLong(UNTIL_TAG, Math.max(until, level.getGameTime() + duration) + extraTicks);
        if (!data.contains(DAMAGE_TAG)) {
            // A flame lit before mastery scaling keeps the old, fixed bite.
            data.putFloat(DAMAGE_TAG, 4.0f);
        }
        data.putString(CASTER_TAG, caster.getUUID().toString());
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
     * Stakes the black flame's heat onto the single furnace under the caster's crosshair. That
     * furnace then cooks at ten times its speed for a while that grows with the caster's mastery of
     * Amaterasu, and is kept lit so the boost has fuel to work with. The position is remembered
     * rather than the block entity: a chunk may unload and come back inside the boost.
     */
    public static void heatFurnace(ServerLevel level, BlockPos pos, float mastery) {
        if (!level.hasChunkAt(pos)) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity)) {
            return;
        }
        float stretch = stretch(mastery);
        // The duration rises late so the first ranks feel like a short stoke, not half the payoff.
        int ticks = Math.round(MIN_FURNACE_TICKS
                + (MAX_FURNACE_TICKS - MIN_FURNACE_TICKS) * stretch * stretch);
        int cook = Math.round(Mth.lerp(stretch, MIN_COOK_BOOST, MAX_COOK_BOOST));
        Map<BlockPos, FurnaceBoost> boosts = FURNACE_BOOSTS.computeIfAbsent(level,
                key -> new HashMap<>());
        boosts.put(pos.immutable(), new FurnaceBoost(level.getGameTime() + ticks, cook));
    }

    /** Drives the boosted furnaces while their heat lasts, and forgets them afterwards. */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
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
        }
    }

    /**
     * Nudges one furnace along by {@code cook} extra ticks. The furnace only finishes a cook when
     * its own tick lands exactly on the total, so this stops one short of it - the vanilla tick that
     * follows completes the item.
     */
    private static void stoke(AbstractFurnaceBlockEntity furnace, int cook) {
        AbstractFurnaceAccessor accessor = (AbstractFurnaceAccessor) furnace;
        int total = accessor.naruto$cookingTotalTime();
        if (total > 1 && !furnace.getItem(0).isEmpty()) {
            accessor.naruto$setCookingProgress(Math.min(total - 1,
                    accessor.naruto$cookingProgress() + cook));
        }
        int lit = Math.max(accessor.naruto$litTime(), FURNACE_LIT_BOOST);
        accessor.naruto$setLitTime(lit);
        accessor.naruto$setLitDuration(Math.max(accessor.naruto$litDuration(), lit));
        furnace.setChanged();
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

        if (now % DAMAGE_INTERVAL == 0) {
            float damage = data.contains(DAMAGE_TAG) ? data.getFloat(DAMAGE_TAG) : 4.0f;
            entity.hurt(damageSource(level, casterOf(level, data)), damage);
        }

        if (level instanceof ServerLevel serverLevel && entity.tickCount % 3 == 0) {
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.6d, entity.getZ(),
                    3, 0.3d, 0.35d, 0.3d, 0.01d);
        }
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
