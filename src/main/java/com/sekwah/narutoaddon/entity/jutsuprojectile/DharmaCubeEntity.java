package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The Dharma cube: a block of black crystal that appears in the caster's hand, rises and grows
 * to three-to-five blocks depending on mastery, then flies into the target and breaks on it.
 *
 * <p>The sequence is driven by a synced age so the server and every client keep the same time:</p>
 * <ol>
 *   <li>{@code 0..APPEAR_TICKS}: a half-block cube materialises in the hands;</li>
 *   <li>{@code RISE_START..RISE_END}: it climbs high above the caster, staying small at first,
 *       then growing to its final size from {@code GROW_START} once it is clear of the body;</li>
 *   <li>{@code FLIGHT_START}: the grown cube darts at the target, homing on a living body;</li>
 *   <li>impact: the first, area hit lands and the cube starts to collapse;</li>
 *   <li>{@code SHRINK_TICKS} later the cube reaches 0x0x0 and lands the second, single-target
 *       crushing hit on the nearest hostile body.</li>
 * </ol>
 *
 * <p>Both hits take the larger of the mastery-scaled flat damage and a share of the target's
 * maximum health, matching the rest of the Dharma branch: the area burst and the finishing
 * crushing hit each use the full max(share, flat) formula.</p>
 */
public class DharmaCubeEntity extends Entity {

    /** Side length at no mastery and at full mastery, in blocks. */
    public static final float MIN_SIZE = 3.0f;
    public static final float MAX_SIZE = 5.0f;

    /** Size of the small cube that first appears in the caster's hands. */
    public static final float START_SIZE = 0.5f;

    /** Timeline of the sequence, in ticks. */
    public static final int APPEAR_TICKS = 3;
    public static final int RISE_START = APPEAR_TICKS;
    /** The cube keeps its small hand size until it has climbed clear of the caster. */
    public static final int GROW_START = 11;
    public static final int RISE_END = 26;
    public static final int FLIGHT_START = 30;
    public static final int SHRINK_TICKS = 12;

    /** Where the flight hits: close enough to the target centre to engulf it before collapsing. */
    private static final double IMPACT_TRIGGER = 0.9d;

    /** Flight speed ramps from the start value to the maximum over this many ticks. */
    private static final double FLIGHT_SPEED_START = 0.35d;
    private static final double FLIGHT_SPEED_MAX = 1.55d;
    private static final double FLIGHT_RAMP_TICKS = 8.0d;

    private static final String OWNER_TAG = "Owner";
    private static final String TARGET_TAG = "Target";
    private static final String DAMAGE_TAG = "Damage";
    private static final String SHARE_TAG = "Share";
    private static final String SIZE_TAG = "Size";
    private static final String AGE_TAG = "Age";
    private static final String IMPACT_AGE_TAG = "ImpactAge";
    private static final String TARGET_X_TAG = "TargetX";
    private static final String TARGET_Y_TAG = "TargetY";
    private static final String TARGET_Z_TAG = "TargetZ";
    private static final String SPAWN_X_TAG = "SpawnX";
    private static final String SPAWN_Y_TAG = "SpawnY";
    private static final String SPAWN_Z_TAG = "SpawnZ";
    private static final String HOVER_X_TAG = "HoverX";
    private static final String HOVER_Y_TAG = "HoverY";
    private static final String HOVER_Z_TAG = "HoverZ";

    private static final float DEFAULT_DAMAGE = 26.0f;

    private static final EntityDataAccessor<Float> DATA_SIZE =
            SynchedEntityData.defineId(DharmaCubeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_AGE =
            SynchedEntityData.defineId(DharmaCubeEntity.class, EntityDataSerializers.INT);
    /** First tick of the collapse, or -1 while the cube is still in the hand, growing or flying. */
    private static final EntityDataAccessor<Integer> DATA_IMPACT_AGE =
            SynchedEntityData.defineId(DharmaCubeEntity.class, EntityDataSerializers.INT);

    @Nullable
    private UUID owner;

    /** The target the cube flies at, if the cast was aimed at a living body. */
    @Nullable
    private UUID targetUuid;
    @Nullable
    private transient Entity trackedTarget;

    /** Last known aim point / pause point of the collapse. */
    private Vec3 targetCenter = Vec3.ZERO;
    /** Where the cube appears in the hands and where it hovers while growing. */
    private Vec3 spawnCenter = Vec3.ZERO;
    private Vec3 hoverCenter = Vec3.ZERO;

    /** Server-only payload of the cast; mastered and scaled by the ability before spawning. */
    private float damage = DEFAULT_DAMAGE;
    private float share;

    /** Server-only guard so the collapse hit can only fire once. */
    private boolean crushDone;

    /** Smoothed animation clock on the client, identical in purpose to Chibaku Tensei's. */
    private float visualAge;
    private float prevVisualAge;

    /** Last client tick position, used to point the flight wake away from the cube's motion. */
    private double lastClientX;
    private double lastClientY;
    private double lastClientZ;
    private boolean hasLastClientPos;

    public DharmaCubeEntity(EntityType<? extends DharmaCubeEntity> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    /**
     * @param caster       the ninja calling the cube down
     * @param level        the server level
     * @param targetCenter the point the cube flies at: a body's centre or the landing spot
     * @param target       the living body it homes on, or null for a fixed spot
     * @param finalSize    grown side length in blocks, 3 to 5
     * @param damage       mastery-scaled flat damage of the full hit
     * @param share        mastery-scaled share of maximum health of the full hit
     */
    public DharmaCubeEntity(Player caster, Level level, Vec3 targetCenter, @Nullable Entity target,
                            float finalSize, float damage, float share) {
        this(NarutoEntities.DHARMA_CUBE.get(), level);
        this.owner = caster.getUUID();
        this.damage = damage;
        this.share = share;
        this.entityData.set(DATA_SIZE, Mth.clamp(finalSize, MIN_SIZE, MAX_SIZE));
        this.entityData.set(DATA_AGE, 0);
        this.entityData.set(DATA_IMPACT_AGE, -1);
        this.targetCenter = targetCenter;
        if (target instanceof LivingEntity living) {
            this.trackedTarget = living;
            this.targetUuid = living.getUUID();
        }

        Vec3 look = caster.getViewVector(1.0f);
        Vec3 eye = caster.getEyePosition();
        this.spawnCenter = eye.add(look.scale(0.9d)).add(0.0d, -0.35d, 0.0d);
        Vec3 flat = new Vec3(look.x, 0.0d, look.z);
        if (flat.lengthSqr() < 1.0E-4d) {
            flat = new Vec3(0.0d, 0.0d, 1.0d);
        }
        flat = flat.normalize();
        double hoverY = caster.getY() + caster.getBbHeight() + 2.1d + this.getFinalCubeSize() * 0.5d;
        this.hoverCenter = new Vec3(caster.getX() + flat.x * 1.6d, hoverY,
                caster.getZ() + flat.z * 1.6d);

        this.refreshDimensions();
        this.placeAt(this.spawnCenter, this.visualSize(0.0f));
    }

    /** The player behind the cube, or null after they log out. Used by the Kagutsuchi coating. */
    @Nullable
    public Player caster() {
        return this.owner == null ? null : this.level().getPlayerByUUID(this.owner);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_SIZE, MIN_SIZE);
        this.entityData.define(DATA_AGE, 0);
        this.entityData.define(DATA_IMPACT_AGE, -1);
    }

    /** @return the final grown side of the cube in blocks, synced to every client. */
    public float getFinalCubeSize() {
        return this.entityData.get(DATA_SIZE);
    }

    /** @return ticks since the cast; drives every phase of the animation. */
    public int getAge() {
        return this.entityData.get(DATA_AGE);
    }

    private void setAge(int age) {
        this.entityData.set(DATA_AGE, age);
    }

    /** @return the tick the collapse started on, or -1 before impact. */
    public int getImpactAge() {
        return this.entityData.get(DATA_IMPACT_AGE);
    }

    private void setImpactAge(int impactAge) {
        this.entityData.set(DATA_IMPACT_AGE, impactAge);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        float side = this.getFinalCubeSize();
        return EntityDimensions.scalable(side, side);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SIZE.equals(key)) {
            this.refreshDimensions();
        }
    }

    /**
     * @param age age of the cube in ticks, including the fractional render age on the client
     * @return the side length the cube is drawn at on that frame
     */
    public float visualSize(float age) {
        float finalSize = this.getFinalCubeSize();
        int impactAge = this.getImpactAge();
        if (impactAge >= 0) {
            float t = Mth.clamp((age - impactAge) / (float) SHRINK_TICKS, 0.0f, 1.0f);
            return finalSize * (1.0f - t * t);
        }
        if (age <= 0.0f) {
            return 0.0f;
        }
        if (age < APPEAR_TICKS) {
            float pop = age / (float) APPEAR_TICKS;
            pop = pop * pop * (3.0f - 2.0f * pop);
            return START_SIZE * pop;
        }
        if (age < GROW_START) {
            return START_SIZE;
        }
        if (age < RISE_END) {
            float grow = (age - GROW_START) / (float) (RISE_END - GROW_START);
            grow = grow * grow * (3.0f - 2.0f * grow);
            return Mth.lerp(grow, START_SIZE, finalSize);
        }
        return finalSize;
    }

    /** Client-side smoothed animation age, the same pattern as {@code ChibakuTenseiEntity}. */
    public float renderAge(float partialTick) {
        if (!this.level().isClientSide) {
            return this.getAge() + partialTick;
        }
        return Mth.lerp(partialTick, this.prevVisualAge, this.visualAge);
    }

    private void tickVisualAge() {
        this.prevVisualAge = this.visualAge;
        this.visualAge += 1.0f;
        double gap = this.getAge() - this.visualAge;
        if (gap > 4.0d || gap < -10.0d) {
            this.visualAge = this.getAge();
            this.prevVisualAge = this.visualAge;
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        float size = this.visualSize(this.getAge());
        double margin = Math.max(this.getFinalCubeSize(), size) * 0.5d + 2.5d;
        double cy = this.getY() + size * 0.5d;
        return new AABB(this.getX() - margin, cy - margin, this.getZ() - margin,
                this.getX() + margin, cy + margin, this.getZ() + margin);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            this.tickVisualAge();
            this.emitClientParticles();
            return;
        }
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        int age = this.getAge();
        if (this.getImpactAge() < 0) {
            if (age < FLIGHT_START) {
                this.tickRise(level, age);
            } else {
                this.tickFlight(level, age);
            }
        } else {
            this.tickShrink(level, age);
        }
        if (!this.isRemoved()) {
            this.setAge(age + 1);
        }
    }

    private void placeAt(Vec3 center, float size) {
        this.setPos(center.x, center.y - size * 0.5d, center.z);
    }

    private Vec3 cubeCenter() {
        float size = this.getFinalCubeSize();
        return new Vec3(this.getX(), this.getY() + size * 0.5d, this.getZ());
    }

    private void tickRise(ServerLevel level, int age) {
        Vec3 center;
        if (age < RISE_START) {
            center = this.spawnCenter;
            if (age == 0) {
                level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z,
                        12, 0.18d, 0.18d, 0.18d, 0.05d);
                level.sendParticles(ParticleTypes.SQUID_INK, center.x, center.y, center.z,
                        4, 0.12d, 0.12d, 0.12d, 0.01d);
            }
        } else if (age < RISE_END) {
            float raw = (age - RISE_START) / (float) (RISE_END - RISE_START);
            float eased = raw * raw * (3.0f - 2.0f * raw);
            center = new Vec3(Mth.lerp(eased, this.spawnCenter.x, this.hoverCenter.x),
                    Mth.lerp(eased, this.spawnCenter.y, this.hoverCenter.y),
                    Mth.lerp(eased, this.spawnCenter.z, this.hoverCenter.z));
        } else {
            center = this.hoverCenter;
        }
        float size = this.visualSize(age);
        this.placeAt(center, size);

        if (age == RISE_END) {
            float half = size * 0.5f;
            level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 20,
                    half * 0.8d, half * 0.6d, half * 0.8d, 0.12d);
            level.sendParticles(ParticleTypes.ENCHANT, center.x, center.y + half, center.z, 12,
                    half * 0.7d, 0.3d, half * 0.7d, 0.0d);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.8f, 0.7f);
        }
    }

    private double flightSpeed(int age) {
        float ramp = Mth.clamp((age - FLIGHT_START) / (float) FLIGHT_RAMP_TICKS, 0.0f, 1.0f);
        return FLIGHT_SPEED_START + (FLIGHT_SPEED_MAX - FLIGHT_SPEED_START) * ramp;
    }

    private void tickFlight(ServerLevel level, int age) {
        Vec3 center = this.cubeCenter();
        Vec3 goal = this.trackedTargetCenter(level);
        float size = this.getFinalCubeSize();
        if (age == FLIGHT_START) {
            level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 30,
                    size * 0.35d, size * 0.35d, size * 0.35d, 0.22d);
            level.sendParticles(ParticleTypes.SQUID_INK, center.x, center.y, center.z, 12,
                    size * 0.25d, size * 0.25d, size * 0.25d, 0.08d);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.FIREWORK_ROCKET_LAUNCH,
                    SoundSource.PLAYERS, 1.0f, 0.55f);
        }
        Vec3 to = goal.subtract(center);
        double dist = to.length();
        double speed = this.flightSpeed(age);
        if (dist <= IMPACT_TRIGGER || dist <= speed) {
            this.impact(level, age, goal);
            return;
        }
        Vec3 next = center.add(to.scale(speed / dist));
        this.placeAt(next, size);
    }

    /** Follows the aimed body while it lives; otherwise returns the last known aim point. */
    private Vec3 trackedTargetCenter(ServerLevel level) {
        if (this.trackedTarget == null && this.targetUuid != null) {
            Entity resolved = level.getEntity(this.targetUuid);
            if (resolved instanceof LivingEntity living) {
                this.trackedTarget = living;
            }
        }
        if (this.trackedTarget instanceof LivingEntity living) {
            if (!living.isAlive() || living.isRemoved()) {
                this.trackedTarget = null;
            } else {
                this.targetCenter = living.getBoundingBox().getCenter();
            }
        }
        return this.targetCenter;
    }

    private void impact(ServerLevel level, int age, Vec3 center) {
        this.setImpactAge(age);
        this.targetCenter = center;
        float size = this.getFinalCubeSize();
        this.placeAt(center, size);

        Player caster = this.owner == null ? null : level.getPlayerByUUID(this.owner);
        DamageSource source = caster != null
                ? caster.damageSources().playerAttack(caster)
                : level.damageSources().magic();
        double reach = size * 0.5d + 3.0d;
        AABB area = new AABB(center.x - reach, center.y - reach, center.z - reach,
                center.x + reach, center.y + reach, center.z + reach);
        float flat = ChakraScaling.scaleFlat(caster, this.damage);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                LivingEntity::isAlive)) {
            if (!this.canHit(caster, target)) {
                continue;
            }
            target.hurt(source, ScalingDamage.percentOrFlat(target, flat, this.share));
        }
        this.playImpactEffects(level, center, size);
    }

    private void tickShrink(ServerLevel level, int age) {
        int impactAge = this.getImpactAge();
        float size = this.visualSize(age);
        Vec3 center = this.trackedTargetCenter(level);
        this.placeAt(center, size);
        if (!this.crushDone && age - impactAge >= SHRINK_TICKS) {
            this.crushDone = true;
            this.crush(level, center);
        }
    }

    /**
     * The collapse reaching zero: the second hit lands on the nearest hostile body and the cube
     * disappears in a tight burst.
     */
    private void crush(ServerLevel level, Vec3 center) {
        float size = this.getFinalCubeSize();
        double reach = size * 0.5d + 3.0d;
        AABB area = new AABB(center.x - reach, center.y - reach, center.z - reach,
                center.x + reach, center.y + reach, center.z + reach);
        Player caster = this.owner == null ? null : level.getPlayerByUUID(this.owner);
        DamageSource source = caster != null
                ? caster.damageSources().playerAttack(caster)
                : level.damageSources().magic();

        LivingEntity nearest = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                LivingEntity::isAlive)) {
            if (!this.canHit(caster, target)) {
                continue;
            }
            double distance = target.distanceToSqr(center.x, center.y, center.z);
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = target;
            }
        }
        if (nearest != null) {
            float flat = ChakraScaling.scaleFlat(caster, this.damage);
            // The collapse arrives on tick SHRINK_TICKS after the area hit; clear any remaining
            // hurt-immunity so the finishing crush cannot be swallowed by the first hit's window.
            nearest.invulnerableTime = 0;
            nearest.hurt(source, ScalingDamage.percentOrFlat(nearest, flat, this.share));
        }
        this.playCrushEffects(level, center, size);
        this.discard();
    }

    private boolean canHit(@Nullable Player caster, LivingEntity target) {
        if (!target.isAlive() || target.isRemoved()) {
            return false;
        }
        if (this.owner != null && target.getUUID().equals(this.owner)) {
            return false;
        }
        return caster == null || !Friends.isOwnSide(caster, target);
    }

    /**
     * First hit effects: the cube breaks on the target and a dark shockwave runs along the ground
     * or through the air, scaled to the cube's side.
     */
    private void playImpactEffects(ServerLevel level, Vec3 center, float size) {
        double half = size * 0.5d;
        double x = center.x;
        double z = center.z;
        double groundTop = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(x), Mth.floor(z));
        double ringY;
        if (groundTop <= level.getMinBuildHeight()) {
            ringY = center.y;
        } else {
            ringY = Mth.clamp(groundTop, center.y - half, center.y + half);
        }
        float punch = 0.75f + 0.15f * size;

        level.sendParticles(ParticleTypes.FLASH, x, center.y, z, 2,
                0.2d + half * 0.08d, 0.2d, 0.2d + half * 0.08d, 0.0d);
        level.sendParticles(ParticleTypes.EXPLOSION, x, center.y, z, 2,
                0.3d, 0.25d, 0.3d, 0.0d);

        int ringPoints = 24 + (int) size * 2;
        double ringRadius = half + 0.15d;
        for (int i = 0; i < ringPoints; i++) {
            double angle = Math.PI * 2.0d * i / ringPoints;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            level.sendParticles(ParticleTypes.SQUID_INK,
                    x + cos * ringRadius, ringY + 0.14d, z + sin * ringRadius,
                    0, cos, 0.02d, sin, 0.55d);
            level.sendParticles(new DustParticleOptions(new Vector3f(0.62f, 0.38f, 1.0f), 1.8f),
                    x + cos * ringRadius, ringY + 0.20d, z + sin * ringRadius,
                    0, cos, 0.05d, sin, 0.78d);
        }
        int sparkPoints = 16 + (int) size;
        for (int i = 0; i < sparkPoints; i++) {
            double angle = Math.PI * 2.0d * (i + 0.5d) / sparkPoints;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            level.sendParticles(ParticleTypes.PORTAL,
                    x + cos * (ringRadius + 0.15d), ringY + 0.35d, z + sin * (ringRadius + 0.15d),
                    0, cos, 0.16d, sin, 0.48d);
        }

        level.sendParticles(ParticleTypes.CLOUD, x, ringY + 0.45d, z,
                (int) (45.0f * punch), half + 0.6d, 0.25d, half + 0.6d, 0.18d);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, ringY + 0.6d, z,
                (int) (24.0f * punch), half + 0.3d, 0.5d, half + 0.3d, 0.08d);
        level.sendParticles(ParticleTypes.SQUID_INK, x, center.y, z,
                (int) (30.0f * punch), half * 0.9d + 0.2d, half * 0.6d + 0.2d, half * 0.9d + 0.2d,
                0.10d);
        level.sendParticles(ParticleTypes.PORTAL, x, center.y, z,
                (int) (40.0f * punch), half + 0.2d, half + 0.2d, half + 0.2d, 0.28d);

        BlockState ground = level.getBlockState(BlockPos.containing(x, center.y - half - 0.5d, z));
        if (ground.isAir() || !ground.getFluidState().isEmpty()) {
            ground = Blocks.OBSIDIAN.defaultBlockState();
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                x, ringY + 0.15d, z, (int) (70.0f * punch), half + 0.4d, 0.25d, half + 0.4d, 0.30d);

        level.playSound(null, x, center.y, z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 4.0f, 0.55f);
        level.playSound(null, x, center.y, z, SoundEvents.ANVIL_LAND,
                SoundSource.PLAYERS, 1.2f, 0.55f);
    }

    /** Second hit effects: the tight burst where the cube finishes collapsing to nothing. */
    private void playCrushEffects(ServerLevel level, Vec3 center, float size) {
        float punch = 0.7f + 0.15f * size;
        level.sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 2,
                0.15d, 0.15d, 0.15d, 0.0d);
        level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1,
                0.2d, 0.2d, 0.2d, 0.0d);
        level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z,
                (int) (36.0f * punch), 0.35d, 0.35d, 0.35d, 0.40d);
        level.sendParticles(ParticleTypes.SQUID_INK, center.x, center.y, center.z,
                (int) (20.0f * punch), 0.3d, 0.3d, 0.3d, 0.22d);
        level.sendParticles(ParticleTypes.CLOUD, center.x, center.y, center.z,
                (int) (16.0f * punch), 0.4d, 0.4d, 0.4d, 0.12d);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.76f, 0.58f, 1.0f), 2.0f),
                center.x, center.y, center.z, (int) (20.0f * punch), 0.3d, 0.3d, 0.3d, 0.30d);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 2.2f, 0.85f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.ANVIL_LAND,
                SoundSource.PLAYERS, 1.0f, 1.15f);
    }

    /**
     * Client-side atmosphere for every phase: orbiting motes while the cube charges and grows,
     * a trailing wake in flight, and an inward rush of chakra while it collapses.
     */
    private void emitClientParticles() {
        Level level = this.level();
        double dx = this.hasLastClientPos ? this.getX() - this.lastClientX : 0.0d;
        double dy = this.hasLastClientPos ? this.getY() - this.lastClientY : 0.0d;
        double dz = this.hasLastClientPos ? this.getZ() - this.lastClientZ : 0.0d;
        this.lastClientX = this.getX();
        this.lastClientY = this.getY();
        this.lastClientZ = this.getZ();
        this.hasLastClientPos = true;

        float age = this.getAge();
        float size = this.visualSize(age);
        if (size <= 0.02f || !level.isClientSide) {
            return;
        }
        double half = size * 0.5d;
        double cx = this.getX();
        double cy = this.getY() + half;
        double cz = this.getZ();

        int impactAge = this.getImpactAge();
        if (impactAge >= 0) {
            float t = Mth.clamp((age - impactAge) / (float) SHRINK_TICKS, 0.0f, 1.0f);
            int count = 2 + (int) (t * 4.0f);
            double ring = Math.max(half + 0.35d, 0.45d);
            for (int i = 0; i < count; i++) {
                double theta = this.random.nextDouble() * Math.PI * 2.0d;
                double phi = Math.acos(2.0d * this.random.nextDouble() - 1.0d);
                double ox = Math.sin(phi) * Math.cos(theta) * ring;
                double oy = Math.cos(phi) * ring;
                double oz = Math.sin(phi) * Math.sin(theta) * ring;
                double pull = 0.22d + 0.18d * t;
                if (i == 0 && (this.tickCount & 1) == 0) {
                    level.addParticle(new DustParticleOptions(new Vector3f(0.72f, 0.52f, 1.0f), 1.6f),
                            cx + ox, cy + oy, cz + oz, -ox * pull, -oy * pull, -oz * pull);
                } else {
                    level.addParticle(ParticleTypes.PORTAL, cx + ox, cy + oy, cz + oz,
                            -ox * pull, -oy * pull, -oz * pull);
                }
            }
            if (this.tickCount % 3 == 0) {
                double spread = half + 0.4d;
                level.addParticle(ParticleTypes.SQUID_INK,
                        cx + (this.random.nextDouble() - 0.5d) * spread,
                        cy + (this.random.nextDouble() - 0.5d) * spread,
                        cz + (this.random.nextDouble() - 0.5d) * spread,
                        (this.random.nextDouble() - 0.5d) * 0.1d, 0.02d,
                        (this.random.nextDouble() - 0.5d) * 0.1d);
            }
            return;
        }

        boolean flying = age >= FLIGHT_START;

        int motes = size < 1.0f ? 1 : 2;
        for (int i = 0; i < motes; i++) {
            double angle = this.random.nextDouble() * Math.PI * 2.0d;
            double radius = half + 0.12d + this.random.nextDouble() * 0.25d;
            double px = cx + Math.cos(angle) * radius;
            double pz = cz + Math.sin(angle) * radius;
            double py = this.getY() + this.random.nextDouble() * size;
            double vx = -Math.sin(angle) * 0.04d;
            double vz = Math.cos(angle) * 0.04d;
            double vy = 0.05d + this.random.nextDouble() * 0.05d;
            if (flying) {
                vx = -dx * 0.10d;
                vy = -dy * 0.10d + 0.02d;
                vz = -dz * 0.10d;
            }
            level.addParticle(ParticleTypes.PORTAL, px, py, pz, vx, vy, vz);
        }
        if ((this.tickCount & 1) == 0) {
            double angle = this.random.nextDouble() * Math.PI * 2.0d;
            double radius = half + 0.08d;
            double px = cx + Math.cos(angle) * radius;
            double pz = cz + Math.sin(angle) * radius;
            double py = this.getY() + this.random.nextDouble() * size;
            level.addParticle(new DustParticleOptions(new Vector3f(0.55f, 0.32f, 1.0f), 1.3f),
                    px, py, pz,
                    flying ? -dx * 0.08d : Math.cos(angle) * 0.03d,
                    flying ? -dy * 0.08d + 0.02d : 0.08d,
                    flying ? -dz * 0.08d : Math.sin(angle) * 0.03d);
        }
        if (this.random.nextInt(6) == 0) {
            level.addParticle(ParticleTypes.SQUID_INK,
                    cx + (this.random.nextDouble() - 0.5d) * size,
                    this.getY() + this.random.nextDouble() * size,
                    cz + (this.random.nextDouble() - 0.5d) * size,
                    flying ? -dx * 0.05d : 0.0d, 0.03d, flying ? -dz * 0.05d : 0.0d);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID(OWNER_TAG)) {
            this.owner = tag.getUUID(OWNER_TAG);
        }
        this.damage = tag.contains(DAMAGE_TAG) ? tag.getFloat(DAMAGE_TAG) : DEFAULT_DAMAGE;
        this.share = tag.contains(SHARE_TAG) ? tag.getFloat(SHARE_TAG) : 0.0f;
        float size = tag.contains(SIZE_TAG) ? tag.getFloat(SIZE_TAG) : MIN_SIZE;
        this.entityData.set(DATA_SIZE, Mth.clamp(size, MIN_SIZE, MAX_SIZE));
        this.entityData.set(DATA_AGE, tag.contains(AGE_TAG) ? tag.getInt(AGE_TAG) : 0);
        this.entityData.set(DATA_IMPACT_AGE,
                tag.contains(IMPACT_AGE_TAG) ? tag.getInt(IMPACT_AGE_TAG) : -1);
        this.targetCenter = new Vec3(tag.getDouble(TARGET_X_TAG), tag.getDouble(TARGET_Y_TAG),
                tag.getDouble(TARGET_Z_TAG));
        this.spawnCenter = tag.contains(SPAWN_X_TAG)
                ? new Vec3(tag.getDouble(SPAWN_X_TAG), tag.getDouble(SPAWN_Y_TAG),
                tag.getDouble(SPAWN_Z_TAG))
                : this.position();
        this.hoverCenter = tag.contains(HOVER_X_TAG)
                ? new Vec3(tag.getDouble(HOVER_X_TAG), tag.getDouble(HOVER_Y_TAG),
                tag.getDouble(HOVER_Z_TAG))
                : this.position();
        this.targetUuid = tag.hasUUID(TARGET_TAG) ? tag.getUUID(TARGET_TAG) : null;
        this.trackedTarget = null;
        this.refreshDimensions();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.owner != null) {
            tag.putUUID(OWNER_TAG, this.owner);
        }
        UUID target = this.trackedTarget != null ? this.trackedTarget.getUUID() : this.targetUuid;
        if (target != null) {
            tag.putUUID(TARGET_TAG, target);
        }
        tag.putFloat(DAMAGE_TAG, this.damage);
        tag.putFloat(SHARE_TAG, this.share);
        tag.putFloat(SIZE_TAG, this.getFinalCubeSize());
        tag.putInt(AGE_TAG, this.getAge());
        tag.putInt(IMPACT_AGE_TAG, this.getImpactAge());
        tag.putDouble(TARGET_X_TAG, this.targetCenter.x);
        tag.putDouble(TARGET_Y_TAG, this.targetCenter.y);
        tag.putDouble(TARGET_Z_TAG, this.targetCenter.z);
        tag.putDouble(SPAWN_X_TAG, this.spawnCenter.x);
        tag.putDouble(SPAWN_Y_TAG, this.spawnCenter.y);
        tag.putDouble(SPAWN_Z_TAG, this.spawnCenter.z);
        tag.putDouble(HOVER_X_TAG, this.hoverCenter.x);
        tag.putDouble(HOVER_Y_TAG, this.hoverCenter.y);
        tag.putDouble(HOVER_Z_TAG, this.hoverCenter.z);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }
}
