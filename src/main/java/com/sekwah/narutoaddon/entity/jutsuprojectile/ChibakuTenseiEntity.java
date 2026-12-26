package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.gameevents.NarutoGameEvents;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * The ball of rock Chibaku Tensei makes: the ground under the crosshair gathers into a sphere in
 * the sky, everything standing on it comes up with it, and then the whole thing is dropped.
 *
 * <p>The entity is only the centre of the technique. What it looks like is drawn by
 * {@code ChibakuTenseiRenderer} - a shell of the local ground, assembled block by block out of the
 * terrain around the cast - so the ball is made of nothing at all. It lifts no block out of the
 * world and breaks none: a cast leaves the landscape exactly as it found it, which is the one thing
 * this version of the technique is not allowed to do.</p>
 *
 * <p>The classic cast runs in four movements: the core climbs while its shell condenses, the pull
 * drags everything not on the caster's side into the shell, the ball is let go and falls, and at
 * the bottom it bursts, throwing whatever it carried and crushing the ground it landed on. A held
 * cast instead uses {@link #MODE_CHARGING} (gathers upward as a solid ball, no pull, no damage) and
 * on release {@link #MODE_LAUNCHED} (flies to the crossed point and shatters there once for heavy
 * damage). The size of the ball, the reach of the pull and the weight of the final blow all come
 * from the charge the caster put in, carried in {@link #DATA_POWER}.</p>
 */
public class ChibakuTenseiEntity extends Entity {

    /** Age at which the core stops climbing and starts to hold the battlefield. */
    public static final int RISE_END = 140;

    /** Age at which the pull lets go and the ball starts to come down. */
    public static final int HOLD_END = 410;

    /** Age at which the ball hits the ground. */
    public static final int IMPACT_AGE = 460;

    /** Age at which the rubble has scattered and the entity can go. */
    public static final int BURST_END = IMPACT_AGE + 30;

    /** Classic cast: rises, pulls, hangs, drops, bursts on the cast ground. */
    public static final int MODE_CLASSIC = 0;
    /** Hold cast: gathers upward around the cast point without pulling anyone. */
    public static final int MODE_CHARGING = 1;
    /** Released hold cast: flies to the crossed target and shatters there once. */
    public static final int MODE_LAUNCHED = 2;

    /** Minimum power a channel can have; used to turn charge power into rising progress. */
    private static final float CHARGE_MIN_POWER = 0.2f;

    /** Flat damage of the single launched shatter at the centre, from a barely held ball to a full one. */
    private static final float LAUNCH_MIN_FLAT = 60.0f;
    private static final float LAUNCH_MAX_FLAT = 140.0f;

    /** The channel that owns a charging ball; it is dropped if the caster stops or restarts. */
    private static final ResourceLocation CHIBAKU_CHANNEL =
            new ResourceLocation("narutoaddon", "chibaku_tensei");

    /** Radius of the smallest ball, in blocks. A full one is {@code NarutoConfig.chibakuTenseiRadius}. */
    public static final float MIN_RADIUS = 5.0f;

    /** Radius a held ball starts at when the hold is barely longer than a tap. */
    public static final float MIN_HELD_RADIUS = 2.5f;

    /** Ticks the single core block climbs from the caster to its place above them. */
    public static final int CORE_RISE_TICKS = 14;

    /** Gap kept between the top of the caster and the underside of the held ball. */
    private static final double HELD_CLEARANCE = 0.5d;

    /** How far above the ground the core settles at the smallest and the fullest charge. */
    private static final double MIN_RISE = 8.0d;
    private static final double MAX_RISE = 26.0d;

    /**
     * How far above its base the core climbs for a given charge, in blocks. The ability reads this
     * together with {@link #radiusFor(float)} when it checks that the swept ball has room.
     */
    public static double riseFor(float power) {
        return MIN_RISE + (MAX_RISE - MIN_RISE) * Mth.clamp(power, 0.0f, 1.0f);
    }

    /** How far the pull reaches, as a multiple of the ball's own radius, and its floor. */
    private static final double PULL_REACH = 2.6d;
    private static final double MIN_PULL_REACH = 20.0d;

    /** The biggest step the pull moves anything in a tick, in blocks. */
    private static final double PULL_MAX_STEP = 0.7d;

    /** Ticks between the bites the ball takes out of what it drags, and between core blasts. */
    private static final int PULL_DAMAGE_INTERVAL = 20;
    private static final int CORE_BLAST_INTERVAL = 4;

    /** Damage of the landing at the centre of the smallest and of the fullest ball. */
    private static final float MIN_IMPACT_DAMAGE = 20.0f;
    private static final float MAX_IMPACT_DAMAGE = 55.0f;

    /** The charge the caster put in, 0.2 for a tap up to 1.0 for a full one. Synched: the height
     *  of the ball is derived from it, so the client must not guess. */
    private static final EntityDataAccessor<Float> DATA_POWER =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /** Final radius and damage multiplier from the caster's mastery when the ball was built. */
    private static final EntityDataAccessor<Float> DATA_MASTERY_MULTIPLIER =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /**
     * The radius the charge makes, synched so the client draws exactly the ball the server is
     * working with even if the two config files disagree.
     */
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /** How far into the technique the ball is. Synched so the client draws the same movement. */
    private static final EntityDataAccessor<Integer> DATA_AGE =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.INT);

    /**
     * The ground the ball was cast on. Synched because the whole climb is computed from it on both
     * sides - without it the client would draw the ball at world height zero.
     */
    private static final EntityDataAccessor<Float> DATA_START_Y =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /** Cast mode: classic dropping ball, charging hold ball or launched single-burst ball. */
    private static final EntityDataAccessor<Integer> DATA_MODE =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.INT);

    /** Height of the held ball's centre above the caster, so it always hangs over them. */
    public static double heldCenterY(double casterY, double casterHeight, float power, float radius) {
        return casterY + casterHeight + HELD_CLEARANCE + radius
                + riseFor(power) * chargingRiseFraction(power);
    }

    /** Entity id of the caster, synched so both sides can anchor a held ball above them. */
    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.INT);

    /** Where a launched ball started flying from: the held ball's centre, which is not the entity. */
    private static final EntityDataAccessor<Float> DATA_LAUNCH_X =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_LAUNCH_Y =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_LAUNCH_Z =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /** Point the launched ball flies to and shatters on. */
    private static final EntityDataAccessor<Float> DATA_TARGET_X =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TARGET_Y =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TARGET_Z =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /** Age at launch and how many ticks the flight lasts. */
    private static final EntityDataAccessor<Integer> DATA_LAUNCH_AGE =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FLIGHT_TICKS =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.INT);

    /** Ground under the point where the ball shatters, used to scatter its blocks onto it. */
    private static final EntityDataAccessor<Float> DATA_GROUND_Y =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /** Largest radius this ball can reach at full charge, synced so renderer never reads client config. */
    private static final EntityDataAccessor<Float> DATA_MAX_RADIUS =
            SynchedEntityData.defineId(ChibakuTenseiEntity.class, EntityDataSerializers.FLOAT);

    /** Who cast it, and therefore who is spared by the storm. */
    @Nullable
    private UUID owner;

    /** Share of the target's maximum health a bite takes, from 0.02 up to 0.03 with mastery. */
    private float biteShare = 0.02f;

    /** Share of the target's maximum health the landing takes, from 0.06 up to 0.10 with mastery. */
    private float impactShare = 0.06f;

    /** Share of the target's maximum health the single launched shatter takes. */
    private float launchShare = 0.2f;

    /**
     * The clock the ball is drawn on. It is advanced one tick per client tick instead of being read
     * straight off the synced age, so a packet that lands halfway between two frames can never make
     * the ball jump: the drawing always moves in even, continuous steps.
     */
    private float visualAge;
    private float prevVisualAge;

    public ChibakuTenseiEntity(EntityType<? extends ChibakuTenseiEntity> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    /**
     * @param caster the ninja who cast it
     * @param x      the point on the ground the ball is built over
     * @param y      that point's height
     * @param z      the same, on the other axis
     */
    public ChibakuTenseiEntity(Player caster, double x, double y, double z) {
        this(caster, x, y, z, 1.0f);
    }

    /**
     * @param caster            the ninja who cast it
     * @param x                 the point on the ground the ball is built over
     * @param y                 that point's height
     * @param z                 the same, on the other axis
     * @param masteryMultiplier the final radius and damage multiplier at cast time
     */
    public ChibakuTenseiEntity(Player caster, double x, double y, double z, float masteryMultiplier) {
        this(NarutoEntities.CHIBAKU_TENSEI.get(), caster.level());
        this.setPos(x, y, z);
        this.entityData.set(DATA_START_Y, (float) y);
        this.entityData.set(DATA_GROUND_Y, (float) y);
        this.entityData.set(DATA_MAX_RADIUS, maxRadius());
        this.owner = caster.getUUID();
        this.entityData.set(DATA_OWNER_ID, caster.getId());
        this.setMasteryMultiplier(masteryMultiplier);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_POWER, 1.0f);
        this.entityData.define(DATA_MASTERY_MULTIPLIER, 1.0f);
        this.entityData.define(DATA_RADIUS, MIN_RADIUS);
        this.entityData.define(DATA_AGE, 0);
        this.entityData.define(DATA_START_Y, 0.0f);
        this.entityData.define(DATA_MODE, MODE_CLASSIC);
        this.entityData.define(DATA_OWNER_ID, -1);
        this.entityData.define(DATA_LAUNCH_X, 0.0f);
        this.entityData.define(DATA_LAUNCH_Y, 0.0f);
        this.entityData.define(DATA_LAUNCH_Z, 0.0f);
        this.entityData.define(DATA_TARGET_X, 0.0f);
        this.entityData.define(DATA_TARGET_Y, 0.0f);
        this.entityData.define(DATA_TARGET_Z, 0.0f);
        this.entityData.define(DATA_LAUNCH_AGE, 0);
        this.entityData.define(DATA_FLIGHT_TICKS, 0);
        this.entityData.define(DATA_GROUND_Y, 0.0f);
        this.entityData.define(DATA_MAX_RADIUS, MIN_RADIUS + 1.0f);
    }

    public int getMode() {
        return this.entityData.get(DATA_MODE);
    }

    /** Switches a freshly built ball into the held charging state: it rises, pulls nothing. */
    public void beginCharging(double groundY) {
        this.entityData.set(DATA_MODE, MODE_CHARGING);
        // Actual ground under the caster, not their feet: the renderer samples the local ground
        // palette from around here even when the hold was cast from mid-air.
        this.entityData.set(DATA_GROUND_Y, (float) groundY);
    }

    /** Ground under the ball's cast or landing point. */
    public float getGroundY() {
        return this.getMode() == MODE_CLASSIC ? (float) this.getStartY() : this.entityData.get(DATA_GROUND_Y);
    }

    public void setLaunchShare(float share) {
        this.launchShare = share;
    }

    /** Sends a charging ball at the crossed point; it shatters there once and is gone. */
    public void launchAt(Vec3 targetCenter, float groundY, int flightTicks) {
        Vec3 launch = this.ballCenter(0.0f);
        this.entityData.set(DATA_LAUNCH_X, (float) launch.x);
        this.entityData.set(DATA_LAUNCH_Y, (float) launch.y);
        this.entityData.set(DATA_LAUNCH_Z, (float) launch.z);
        this.entityData.set(DATA_TARGET_X, (float) targetCenter.x);
        this.entityData.set(DATA_TARGET_Y, (float) targetCenter.y);
        this.entityData.set(DATA_TARGET_Z, (float) targetCenter.z);
        this.entityData.set(DATA_LAUNCH_AGE, this.getAge());
        this.entityData.set(DATA_FLIGHT_TICKS, Math.max(1, flightTicks));
        this.entityData.set(DATA_GROUND_Y, groundY);
        this.entityData.set(DATA_MODE, MODE_LAUNCHED);
    }

    /** Age the ball shatters at, or -1 while a held ball is still charging. */
    public int getImpactAge() {
        int mode = this.getMode();
        if (mode == MODE_CHARGING) {
            return -1;
        }
        if (mode == MODE_LAUNCHED) {
            return this.entityData.get(DATA_LAUNCH_AGE) + Math.max(1, this.entityData.get(DATA_FLIGHT_TICKS));
        }
        return IMPACT_AGE;
    }

    /** Age after which the rubble is fully gone. */
    public int getBurstEnd() {
        int impactAge = this.getImpactAge();
        return impactAge < 0 ? Integer.MAX_VALUE : impactAge + (BURST_END - IMPACT_AGE);
    }

    /** The ground the ball was cast on; the whole climb is measured from here. */
    public double getStartY() {
        return this.entityData.get(DATA_START_Y);
    }

    /** The radius of the classic dropping ball for a given power. */
    public static float radiusFor(float power) {
        return MIN_RADIUS + (maxRadius() - MIN_RADIUS) * Mth.clamp(power, 0.0f, 1.0f);
    }

    /**
     * The radius of a held launch ball: a small 2-3 block ball for a short hold, growing all the
     * way to the full config radius at a complete charge.
     */
    public static float heldRadiusFor(float power) {
        float progress = Mth.clamp((power - CHARGE_MIN_POWER) / (1.0f - CHARGE_MIN_POWER), 0.0f, 1.0f);
        return MIN_HELD_RADIUS + (maxRadius() - MIN_HELD_RADIUS) * progress;
    }

    /** The largest radius this ball reaches at full charge with the caster's mastery multiplier. */
    public float getMaxRadius() {
        return this.entityData.get(DATA_MAX_RADIUS);
    }

    /**
     * The biggest the ball can get. Read from the config every time rather than cached, so a server
     * owner changing the number sees it on the next cast without a restart.
     */
    public static float maxRadius() {
        return Math.max(MIN_RADIUS + 1.0f, NarutoConfig.chibakuTenseiRadius);
    }

    public void setPower(float power) {
        float clamped = Mth.clamp(power, 0.0f, 1.0f);
        this.entityData.set(DATA_POWER, clamped);
        float base = this.getMode() == MODE_CLASSIC ? radiusFor(clamped) : heldRadiusFor(clamped);
        this.entityData.set(DATA_RADIUS, base * this.getMasteryMultiplier());
    }

    /** Synched, because the climb is derived from it and both sides have to agree on the height. */
    public float getPower() {
        return this.entityData.get(DATA_POWER);
    }

    /** Sets the mastery multiplier and recomputes the synced final radius. */
    public void setMasteryMultiplier(float multiplier) {
        // Mastery scales the ball up to 1.15x, so the upper bound must allow that instead of 1.0.
        float clamped = Mth.clamp(multiplier, 0.0f, 2.0f);
        this.entityData.set(DATA_MASTERY_MULTIPLIER, clamped);
        this.entityData.set(DATA_MAX_RADIUS, maxRadius() * clamped);
        float base = this.getMode() == MODE_CLASSIC ? radiusFor(this.getPower())
                : heldRadiusFor(this.getPower());
        this.entityData.set(DATA_RADIUS, base * clamped);
    }

    /** @return the mastery multiplier applied to the final radius and all damage. */
    public float getMasteryMultiplier() {
        return this.entityData.get(DATA_MASTERY_MULTIPLIER);
    }

    /** @return the share of the target's maximum health each bite takes. */
    public float getBiteShare() {
        return this.biteShare;
    }

    /** Sets the bite share; called by the ability at cast time from the caster's mastery. */
    public void setBiteShare(float share) {
        this.biteShare = share;
    }

    /** @return the share of the target's maximum health the landing takes. */
    public float getImpactShare() {
        return this.impactShare;
    }

    /** Sets the landing share; called by the ability at cast time from the caster's mastery. */
    public void setImpactShare(float share) {
        this.impactShare = share;
    }

    /** The radius the charge is worth. Synched, so both sides agree on the size of the ball. */
    public float getFullRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public int getAge() {
        return this.entityData.get(DATA_AGE);
    }

    private void setAge(int age) {
        this.entityData.set(DATA_AGE, age);
    }

    /**
     * How big the ball is. The blocks that build it are drawn flying in from the ground, so the
     * size is fixed from the first tick and the shell simply starts empty and fills up.
     */
    public float ballRadius() {
        return this.getFullRadius();
    }

    /** The highest the core climbs, measured from where it starts. */
    private double peakY() {
        return baseY() + riseFor(this.getPower());
    }

    /**
     * Where the ball sits before it lifts: its underside exactly on the ground. Starting the centre
     * on the ground would have put the whole lower half of the shell underground for the first
     * seconds, and the blocks flying into it would have disappeared into the dirt.
     */
    private double baseY() {
        return this.getStartY() + this.getFullRadius() + 1.0d;
    }

    @Nullable
    public Entity getOwner() {
        return this.owner == null ? null : this.level().getPlayerByUUID(this.owner);
    }

    /**
     * The caster as both sides can see them: synched entity id first, so the client rendering a
     * held ball follows the player's smoothly interpolated position rather than snapping to the
     * tick the server last sent. Falls back to the owner UUID on the server.
     */
    @Nullable
    public Entity getCaster() {
        int id = this.entityData.get(DATA_OWNER_ID);
        if (id >= 0) {
            Entity entity = this.level().getEntity(id);
            if (entity != null) {
                return entity;
            }
        }
        return this.getOwner();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            this.tickVisualAge();
            this.drawParticles();
            return;
        }
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }

        int age = this.getAge();
        int mode = this.getMode();
        if (mode == MODE_CHARGING) {
            this.setAge(age + 1);
            // A charging ball belongs to its caster: if they die, leave or stop channeling, it goes too.
            Entity owner = this.getOwner();
            if (owner == null || !owner.isAlive() || owner.isRemoved()) {
                this.discard();
                return;
            }
            if (owner instanceof Player player) {
                INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                        .resolve().orElse(null);
                if (data == null || !CHIBAKU_CHANNEL.equals(data.getCurrentlyChanneledAbility())) {
                    this.discard();
                }
            }
            return;
        }
        if (mode == MODE_LAUNCHED) {
            this.setAge(age + 1);
            int impactAge = this.getImpactAge();
            if (age == impactAge) {
                this.launchedImpact(level);
            }
            if (age >= this.getBurstEnd()) {
                this.discard();
                return;
            }
            if (age >= impactAge) {
                return;
            }
            return;
        }
        this.setAge(age + 1);
        if (age == IMPACT_AGE) {
            this.impact(level);
        }
        if (age >= BURST_END) {
            this.discard();
            return;
        }
        if (age >= IMPACT_AGE) {
            // The landing has happened; all that is left is the rubble coming down, which the
            // renderer draws on its own until BURST_END.
            return;
        }

        if (age == 1) {
            level.playSound(null, this.getX(), this.ballCenterY(0.0f), this.getZ(),
                    SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 4.0f, 0.55f);
        }
        this.storm(level, age);
        this.pull(level, age);
    }

    /**
     * Where the ball's centre is at this moment.
     *
     * <p>The entity itself never moves: it stays where it was cast. The climb is a function of the
     * age and nothing else, so both sides work out the same position, and the client can evaluate it
     * for any fraction between two ticks. Moving the entity itself would have meant a position
     * packet a tick, and a plain {@code Entity} snaps to each one instead of sliding between them -
     * which is exactly what made the ball stutter its way into the sky.</p>
     */
    /**
     * Centre of a held ball right now, hanging above its caster. The horizontal position follows
     * the caster and the height keeps the ball's underside clear of their head; the climb curve
     * with charge stays on top of that. Syncs nothing per tick: the client works the same centre
     * out from the caster it already has, interpolated at the render fraction.
     */
    private Vec3 chargingCenter(float partialTicks) {
        Entity caster = this.getCaster();
        if (caster == null) {
            return new Vec3(this.getX(), this.getY(), this.getZ());
        }
        Vec3 pos = this.level().isClientSide ? caster.getPosition(partialTicks) : caster.position();
        double y = heldCenterY(pos.y, caster.getBbHeight(), this.getPower(), this.getFullRadius());
        return new Vec3(pos.x, y, pos.z);
    }

    public double ballCenterY(float partialTicks) {
        if (this.getMode() == MODE_CHARGING) {
            return this.chargingCenter(partialTicks).y;
        }
        return this.ballCenterYAt(this.renderAge(partialTicks));
    }

    /** The same climb, evaluated at any age. */
    private double ballCenterYAt(double age) {
        int mode = this.getMode();
        if (mode == MODE_CHARGING) {
            return this.chargingCenter(0.0f).y;
        }
        if (mode == MODE_LAUNCHED) {
            double t = this.launchProgress(age);
            return Mth.lerp(t, this.entityData.get(DATA_LAUNCH_Y), this.entityData.get(DATA_TARGET_Y));
        }
        double base = this.baseY();
        double peak = this.peakY();
        if (age <= RISE_END) {
            double t = Mth.clamp(age / (double) RISE_END, 0.0d, 1.0d);
            return Mth.lerp(t * t * (3.0d - 2.0d * t), base, peak);
        }
        if (age <= HOLD_END) {
            // A slow swell while it hangs, so the ball breathes instead of being a frozen picture.
            return peak + Math.sin(age * 0.05d) * 0.4d;
        }
        double t = Mth.clamp((age - HOLD_END) / (double) (IMPACT_AGE - HOLD_END), 0.0d, 1.0d);
        // It comes back down onto the very spot it was lifted from, underside on the ground, and
        // breaks apart there.
        return Mth.lerp(t * t, peak, base);
    }

    /** Charge progress of a held ball: 0 at the minimum power, 1 at full charge. */
    public static float chargingProgress(float power) {
        return Mth.clamp((power - CHARGE_MIN_POWER) / (1.0f - CHARGE_MIN_POWER), 0.0f, 1.0f);
    }

    /** Fraction of the full climb a held ball has reached at this power (0 at start, 1 at full). */
    public static double chargingRiseFraction(float power) {
        float progress = chargingProgress(power);
        return progress * progress * (3.0d - 2.0d * progress);
    }

    private double launchProgress(double age) {
        int launchAge = this.entityData.get(DATA_LAUNCH_AGE);
        int flight = Math.max(1, this.entityData.get(DATA_FLIGHT_TICKS));
        double t = Mth.clamp((age - launchAge) / (double) flight, 0.0d, 1.0d);
        // Accelerates into the landing: the ball does not hover and sink slowly into the ground,
        // it slams in, so the half-buried moment before the burst is over in an instant.
        return t * t;
    }

    public double ballCenterX(float partialTicks) {
        int mode = this.getMode();
        if (mode == MODE_CHARGING) {
            return this.chargingCenter(partialTicks).x;
        }
        if (mode == MODE_LAUNCHED) {
            double t = this.launchProgress(this.renderAge(partialTicks));
            return Mth.lerp(t, this.entityData.get(DATA_LAUNCH_X), this.entityData.get(DATA_TARGET_X));
        }
        return this.getX();
    }

    public double ballCenterZ(float partialTicks) {
        int mode = this.getMode();
        if (mode == MODE_CHARGING) {
            return this.chargingCenter(partialTicks).z;
        }
        if (mode == MODE_LAUNCHED) {
            double t = this.launchProgress(this.renderAge(partialTicks));
            return Mth.lerp(t, this.entityData.get(DATA_LAUNCH_Z), this.entityData.get(DATA_TARGET_Z));
        }
        return this.getZ();
    }

    /**
     * The clock the renderer should use, in ticks. On the client that is the smoothed one for
     * every mode, including flight: reading the synced integer age directly made the ball jump a
     * tick every time a position update arrived and stall between updates, which is the stutter
     * the released ball showed. On the server the synced age is exact enough.
     */
    public float renderAge(float partialTicks) {
        if (!this.level().isClientSide) {
            return this.getAge() + partialTicks;
        }
        return Mth.lerp(partialTicks, this.prevVisualAge, this.visualAge);
    }

    /**
     * Moves the drawing clock on by exactly one tick, and snaps it to the synced age only when the
     * two have drifted apart (a chunk reload, or a very long stall).
     */
    private void tickVisualAge() {
        this.prevVisualAge = this.visualAge;
        this.visualAge += 1.0f;
        double gap = this.getAge() - this.visualAge;
        if (gap > 4.0d || gap < -10.0d) {
            this.visualAge = this.getAge();
        }
    }

    /** The sound and dust of the ball turning over the battlefield. */
    private void storm(ServerLevel level, int age) {
        double centerY = this.ballCenterY(0.0f);
        if (age % 60 == 0 && age > RISE_END / 2) {
            level.playSound(null, this.getX(), centerY, this.getZ(),
                    SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 3.0f, 0.32f);
        }
        if (age < RISE_END) {
            // Dust torn out of the ground under the core while it climbs.
            double progress = age / (double) RISE_END;
            double spread = this.ballRadius() * 1.15d;
            level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getStartY() + 0.5d, this.getZ(),
                    6, spread, 0.4d, spread, 0.06d);
            if (progress > 0.4d) {
                level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getStartY() + 1.0d, this.getZ(),
                        3, spread * 0.8d, 0.3d, spread * 0.8d, 0.02d);
            }
        }
        if (age > RISE_END && age < HOLD_END && age % 10 == 0) {
            double spread = this.ballRadius() * 1.05d;
            level.sendParticles(ParticleTypes.PORTAL, this.getX(), centerY, this.getZ(),
                    8, spread, spread, spread, 0.35d);
            level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), centerY, this.getZ(),
                    3, spread * 0.35d, spread * 0.35d, spread * 0.35d, 0.02d);
        }
    }

    /**
     * Pulls everything that is not on the caster's side smoothly into the core of the ball.
     *
     * <p>There is no teleporting and no parking on the shell any more: a creature is eased towards
     * the centre a little faster the further away it is, so it hangs on the pull instead of being
     * snapped around. Whatever reaches the heart of the ball is inside the blast furnace that the
     * core has become.</p>
     *
     * <p>The reach is an ellipsoid rather than a sphere: as the ball climbs, the pull keeps reaching
     * all the way down to the ground it came from, so a caster does not make a big ball that then
     * leaves the battlefield standing under it untouched.</p>
     */
    private void pull(ServerLevel level, int age) {
        double centerY = this.ballCenterY(0.0f);
        // A cylinder, not a sphere: from the ground it has to reach as wide as the ball's own
        // gathering ring, or the ball pulls blocks from further out than it pulls creatures and the
        // field around it is left untouched. The floor keeps even a tapped ball from collecting
        // only what is right under it.
        double reach = Mth.clamp(this.ballRadius() * PULL_REACH, MIN_PULL_REACH, 34.0d);
        AABB area = new AABB(this.getX() - reach, this.getStartY() - 4.0d, this.getZ() - reach,
                this.getX() + reach, centerY + reach, this.getZ() + reach);
        List<Entity> nearby = level.getEntities(this, area, this::canAffect);

        Vec3 center = this.ballCenter(0.0f);
        for (Entity target : nearby) {
            Vec3 middle = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
            double dx = middle.x - center.x;
            double dz = middle.z - center.z;
            if (dx * dx + dz * dz > reach * reach || middle.y > center.y + reach) {
                continue;
            }

            Vec3 towards = center.subtract(middle);
            double distance = towards.length();
            if (distance < 0.001d) {
                continue;
            }
            // Moved by hand, a small step at a time, straight at the centre. Velocity alone let the
            // mob's own movement AI fight the pull and made it look like things were being dragged
            // along the ground under the ball; a step of at most PULL_MAX_STEP can neither be fought
            // nor overshoot, and the client interpolates the result into a smooth slide.
            double step = Math.min(PULL_MAX_STEP, 0.10d + distance * 0.035d);
            Vec3 next = middle.add(towards.scale(step / distance));
            target.teleportTo(next.x, next.y - target.getBbHeight() * 0.5d, next.z);
            target.setDeltaMovement(Vec3.ZERO);
            target.hurtMarked = true;
            target.fallDistance = 0.0f;

            if (age % PULL_DAMAGE_INTERVAL == 0 && target instanceof LivingEntity living) {
                this.bite(living, 1.0f + this.getPower(), this.getBiteShare());
            }
            if (age % 6 == 0) {
                trailParticles(target);
            }
        }

        if (age % CORE_BLAST_INTERVAL == 0) {
            this.coreBlast(level, center, age);
        }
    }

    /**
     * The heart of the ball: a running series of blasts that eats whatever was dragged into it.
     *
     * <p>The blasts are particles and damage rather than real explosions, so they never shove the
     * catch back out of the core: the point is that everything pulled in stays in and is ground
     * down, a little at a time but several times a second. Bursts are also thrown out on the shell,
     * because from outside the ball is a solid mass of rock and the only place the violence shows
     * is its surface.</p>
     */
    private void coreBlast(ServerLevel level, Vec3 center, int age) {
        float power = this.getPower();
        double reach = 2.0d + 3.0d * power;
        AABB area = new AABB(center.x - reach, center.y - reach, center.z - reach,
                center.x + reach, center.y + reach, center.z + reach);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, this::canAffect)) {
            if (target.distanceToSqr(center) <= reach * reach) {
                // The core keeps its flat formula: it grinds what was dragged in at a steady rate,
                // and a share of the target's health on top of that would stack a second percentage.
                this.bite(target, 1.0f + 1.0f * power, 0.0f);
            }
        }

        float radius = this.ballRadius();
        RandomSource random = level.random;
        level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z,
                1, radius * 0.2d, radius * 0.2d, radius * 0.2d, 0.0d);
        // A burst on the shell itself so the player sees the ball churning.
        double theta = random.nextDouble() * Math.PI * 2.0d;
        double phi = Math.acos(2.0d * random.nextDouble() - 1.0d);
        double x = center.x + Math.sin(phi) * Math.cos(theta) * radius;
        double y = center.y + Math.cos(phi) * radius;
        double z = center.z + Math.sin(phi) * Math.sin(theta) * radius;
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 1, 0.2d, 0.2d, 0.2d, 0.0d);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 1, 0.2d, 0.2d, 0.2d, 0.02d);

        // Every other burst also gets the bigger effects, so it roars without turning into noise.
        if (age % (CORE_BLAST_INTERVAL * 2) == 0) {
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z,
                    1, radius * 0.2d, radius * 0.2d, radius * 0.2d, 0.0d);
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS,
                    0.5f + radius * 0.03f, 0.9f + random.nextFloat() * 0.3f);
        }
    }

    /** The centre of the ball right now, for anything that needs to measure from it. */
    public Vec3 ballCenter(float partialTicks) {
        if (this.getMode() == MODE_CHARGING) {
            return this.chargingCenter(partialTicks);
        }
        return new Vec3(this.ballCenterX(partialTicks), this.ballCenterY(partialTicks),
                this.ballCenterZ(partialTicks));
    }

    private void trailParticles(Entity target) {
        if (this.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.PORTAL, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    2, 0.3d, 0.3d, 0.3d, 0.05d);
        }
    }

    /**
     * One bite out of what the ball drags. The damage is the larger of the technique's own flat hit
     * and {@code share} of the target's maximum health, so the same bite stays relevant against a
     * body with a health bar in the thousands; a share of 0 keeps the hit flat.
     */
    private void bite(LivingEntity target, float damage, float share) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        Entity caster = this.getOwner();
        // The core bites several times a second; the vanilla hurt cooldown would swallow most of
        // those hits, so it is cleared before every one. The hit is dealt from the centre of the
        // ball, which also keeps the knockback pointing out of the core instead of sideways from
        // the point on the ground the entity sits on.
        float flat = damage * this.getMasteryMultiplier();
        float amount = ScalingDamage.percentOrFlat(target,
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(
                        caster instanceof net.minecraft.world.entity.player.Player p ? p : null, flat), share);
        target.invulnerableTime = 0;
        target.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.CHIBAKU_TENSEI,
                this, caster, this.ballCenter(0.0f)), amount);
    }

    /**
     * The classic landing: one crushing blow at ground level. The ball itself breaks apart over the
     * next second and a half, which the renderer animates, so this does not discard the entity.
     */
    private void impact(ServerLevel level) {
        float radius = this.ballRadius();
        double reach = radius * 1.9d;
        double x = this.getX();
        double y = this.getStartY() + 1.0d;
        double z = this.getZ();

        Entity caster = this.getOwner();
        DamageSource source = NarutoDamageTypes.getDamageSource(level,
                NarutoDamageTypes.CHIBAKU_TENSEI, this, caster);
        AABB area = new AABB(x - reach, y - reach, z - reach, x + reach, y + reach, z + reach);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, this::canAffect)) {
            double distance = Math.sqrt(target.distanceToSqr(x, y, z));
            double falloff = Math.max(0.0d, 1.0d - distance / reach);
            float flat = (float) (Mth.lerp(this.getPower(), MIN_IMPACT_DAMAGE, MAX_IMPACT_DAMAGE)
                    * (0.25d + 0.75d * falloff) * this.getMasteryMultiplier());
            float damage = ScalingDamage.percentOrFlat(target,
                    ChakraScaling.scaleFlat(
                            caster instanceof Player p ? p : null, flat),
                    this.getImpactShare());
            target.hurt(source, damage);

            Vec3 push = target.position().subtract(x, y, z);
            if (push.lengthSqr() < 0.0001d) {
                push = new Vec3(0.0d, 0.0d, 1.0d);
            }
            push = push.normalize().scale(1.1d + 1.6d * falloff);
            target.push(push.x, 0.8d + 0.7d * falloff, push.z);
            target.hurtMarked = true;
        }

        this.spawnImpactEffects(level, x, y, z, radius, (float) this.getStartY());
    }

    /**
     * The launched hold ball: one shattering blow at the crossed point. It pulls nothing and did
     * no damage on the way, so the whole cast is packed into this single burst.
     */
    private void launchedImpact(ServerLevel level) {
        float radius = this.ballRadius();
        double reach = radius * 1.9d;
        Vec3 center = this.ballCenter(0.0f);

        Entity caster = this.getOwner();
        Player casterPlayer = caster instanceof Player p ? p : null;
        DamageSource source = NarutoDamageTypes.getDamageSource(level,
                NarutoDamageTypes.CHIBAKU_TENSEI, this, caster, center);
        AABB area = new AABB(center.x - reach, center.y - reach, center.z - reach,
                center.x + reach, center.y + reach, center.z + reach);
        float power = this.getPower();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, this::canAffect)) {
            double distance = Math.sqrt(target.distanceToSqr(center.x, center.y, center.z));
            double falloff = Math.max(0.0d, 1.0d - distance / reach);
            float flat = (float) (Mth.lerp(power, LAUNCH_MIN_FLAT, LAUNCH_MAX_FLAT)
                    * (0.35d + 0.65d * falloff) * this.getMasteryMultiplier());
            float damage = ScalingDamage.percentOrFlat(target,
                    ChakraScaling.scaleFlat(casterPlayer, flat), this.launchShare);
            target.invulnerableTime = 0;
            target.hurt(source, damage);

            Vec3 push = target.position().subtract(center);
            if (push.lengthSqr() < 0.0001d) {
                push = new Vec3(0.0d, 0.0d, 1.0d);
            }
            push = push.normalize().scale(1.1d + 1.6d * falloff);
            target.push(push.x, 0.8d + 0.7d * falloff, push.z);
            target.hurtMarked = true;
        }

        this.spawnImpactEffects(level, center.x, center.y, center.z, radius, this.getGroundY());
    }

    /** Crater dust, thrown ground and the roar shared by both kinds of landing. */
    private void spawnImpactEffects(ServerLevel level, double x, double y, double z,
                                    float radius, float groundY) {
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z,
                6, radius * 0.35d, radius * 0.15d, radius * 0.35d, 0.0d);
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                40, radius * 0.55d, radius * 0.2d, radius * 0.55d, 0.0d);
        level.sendParticles(ParticleTypes.FLASH, x, y, z,
                4, radius * 0.3d, radius * 0.1d, radius * 0.3d, 0.0d);
        level.sendParticles(ParticleTypes.CLOUD, x, y, z,
                260, radius * 0.95d, radius * 0.35d, radius * 0.95d, 0.65d);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z,
                120, radius * 0.8d, radius * 0.25d, radius * 0.8d, 0.12d);
        level.sendParticles(ParticleTypes.SQUID_INK, x, y, z,
                70, radius * 0.45d, radius * 0.2d, radius * 0.45d, 0.12d);
        // Real ground thrown out of the crater that is never actually made: the debris is a
        // particle of what is still lying under the ball, not a block taken out of it.
        BlockState ground = level.getBlockState(BlockPos.containing(x, groundY - 1.0d, z));
        if (ground.isAir() || !ground.getFluidState().isEmpty()) {
            ground = Blocks.STONE.defaultBlockState();
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), x, y, z,
                300, radius * 0.85d, radius * 0.3d, radius * 0.85d, 0.45d);
        // Two ground-hugging dust rings rolling outward from the landing point, so the impact
        // reads as a slam into the surface even when most of the ball is still above it.
        for (int ring = 0; ring < 2; ring++) {
            double ringRadius = radius * (ring == 0 ? 0.55d : 0.95d);
            for (int i = 0; i < 20; i++) {
                double angle = (i + ring * 0.5d) * Math.PI * 2.0d / 20.0d;
                double px = x + Math.cos(angle) * ringRadius;
                double pz = z + Math.sin(angle) * ringRadius;
                level.sendParticles(ParticleTypes.CLOUD, px, groundY + 0.35d, pz,
                        2, 0.12d, 0.04d, 0.12d, 0.05d);
                if (ring == 1) {
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                            px, groundY + 0.25d, pz, 2, 0.10d, 0.06d, 0.10d, 0.18d);
                }
            }
        }

        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 8.0f, 0.35f);
        level.playSound(null, x, y, z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 5.0f, 0.6f);
        level.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 8.0f, 0.45f);
        level.playSound(null, x, y, z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 6.0f, 0.3f);
        level.gameEvent(this, NarutoGameEvents.JUTSU_BOOM.get(), new Vec3(x, y, z));
    }

    /** Anything but the caster, their allies, another ball, and the untouchable. */
    private boolean canAffect(Entity target) {
        if (target == this || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        // Two balls cast near each other must not start dragging one another around.
        if (target instanceof ChibakuTenseiEntity) {
            return false;
        }
        if (target instanceof Player player && player.isCreative()) {
            return false;
        }
        Entity caster = this.getOwner();
        if (caster == null) {
            return true;
        }
        return target != caster && !Friends.isOwnSide(caster, target);
    }

    /** Chakra dust and ink around the core, drawn by whoever can see the ball. */
    private void drawParticles() {
        float radius = this.ballRadius();
        if (radius < 0.5f) {
            return;
        }
        Vec3 center = this.ballCenter(0.0f);
        double centerX = center.x;
        double centerY = center.y;
        double centerZ = center.z;
        RandomSource random = this.random;
        for (int i = 0; i < 4; i++) {
            double theta = random.nextDouble() * Math.PI * 2.0d;
            double phi = Math.acos(2.0d * random.nextDouble() - 1.0d);
            double dx = Math.sin(phi) * Math.cos(theta);
            double dy = Math.cos(phi);
            double dz = Math.sin(phi) * Math.sin(theta);
            double distance = radius * (1.12d + random.nextDouble() * 0.2d);
            this.level().addParticle(ParticleTypes.PORTAL,
                    centerX + dx * distance, centerY + dy * distance, centerZ + dz * distance,
                    -dx * 0.16d, -dy * 0.16d, -dz * 0.16d);
        }
        if (this.tickCount % 2 == 0) {
            double spread = radius * 0.45d;
            this.level().addParticle(ParticleTypes.SQUID_INK,
                    centerX + (random.nextDouble() - 0.5d) * spread,
                    centerY + (random.nextDouble() - 0.5d) * spread,
                    centerZ + (random.nextDouble() - 0.5d) * spread,
                    0.0d, 0.0d, 0.0d);
        }
        if (this.tickCount % 3 == 0) {
            double theta = random.nextDouble() * Math.PI * 2.0d;
            this.level().addParticle(ParticleTypes.END_ROD,
                    centerX + Math.cos(theta) * radius * 0.9d,
                    centerY + (random.nextDouble() - 0.35d) * radius,
                    centerZ + Math.sin(theta) * radius * 0.9d,
                    0.0d, 0.01d, 0.0d);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) {
            this.owner = tag.getUUID("Owner");
        }
        this.entityData.set(DATA_START_Y, tag.getFloat("StartY"));
        // Mode first: power and radius are interpreted differently by classic and held balls.
        this.entityData.set(DATA_MODE, tag.contains("Mode") ? tag.getInt("Mode") : MODE_CLASSIC);
        this.setMasteryMultiplier(tag.contains("MasteryMultiplier") ? tag.getFloat("MasteryMultiplier") : 1.0f);
        this.setPower(tag.getFloat("Power"));
        this.biteShare = tag.contains("BiteShare") ? tag.getFloat("BiteShare") : 0.02f;
        this.impactShare = tag.contains("ImpactShare") ? tag.getFloat("ImpactShare") : 0.06f;
        this.launchShare = tag.contains("LaunchShare") ? tag.getFloat("LaunchShare") : 0.2f;
        this.entityData.set(DATA_GROUND_Y, tag.contains("GroundY") ? tag.getFloat("GroundY") : tag.getFloat("StartY"));
        if (tag.contains("OwnerId")) {
            this.entityData.set(DATA_OWNER_ID, tag.getInt("OwnerId"));
        }
        this.entityData.set(DATA_LAUNCH_X, tag.getFloat("LaunchX"));
        this.entityData.set(DATA_LAUNCH_Y, tag.getFloat("LaunchY"));
        this.entityData.set(DATA_LAUNCH_Z, tag.getFloat("LaunchZ"));
        this.entityData.set(DATA_TARGET_X, tag.getFloat("TargetX"));
        this.entityData.set(DATA_TARGET_Y, tag.getFloat("TargetY"));
        this.entityData.set(DATA_TARGET_Z, tag.getFloat("TargetZ"));
        this.entityData.set(DATA_LAUNCH_AGE, tag.getInt("LaunchAge"));
        this.entityData.set(DATA_FLIGHT_TICKS, tag.getInt("FlightTicks"));
        if (tag.contains("MaxRadius")) {
            this.entityData.set(DATA_MAX_RADIUS, tag.getFloat("MaxRadius"));
        }
        this.setAge(tag.getInt("Age"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.owner != null) {
            tag.putUUID("Owner", this.owner);
        }
        tag.putFloat("StartY", (float) this.getStartY());
        tag.putFloat("Power", this.getPower());
        tag.putFloat("MasteryMultiplier", this.getMasteryMultiplier());
        tag.putFloat("BiteShare", this.biteShare);
        tag.putFloat("ImpactShare", this.impactShare);
        tag.putFloat("LaunchShare", this.launchShare);
        tag.putInt("Mode", this.getMode());
        tag.putFloat("GroundY", this.entityData.get(DATA_GROUND_Y));
        tag.putInt("OwnerId", this.entityData.get(DATA_OWNER_ID));
        tag.putFloat("LaunchX", this.entityData.get(DATA_LAUNCH_X));
        tag.putFloat("LaunchY", this.entityData.get(DATA_LAUNCH_Y));
        tag.putFloat("LaunchZ", this.entityData.get(DATA_LAUNCH_Z));
        tag.putFloat("TargetX", this.entityData.get(DATA_TARGET_X));
        tag.putFloat("TargetY", this.entityData.get(DATA_TARGET_Y));
        tag.putFloat("TargetZ", this.entityData.get(DATA_TARGET_Z));
        tag.putInt("LaunchAge", this.entityData.get(DATA_LAUNCH_AGE));
        tag.putInt("FlightTicks", this.entityData.get(DATA_FLIGHT_TICKS));
        tag.putFloat("MaxRadius", this.getMaxRadius());
        tag.putInt("Age", this.getAge());
    }

    /**
     * The ball is far bigger than its box, so the culling box has to be told: without this the ball
     * vanishes as soon as its centre leaves the screen while its edge is still in view. The box
     * stretches from the ground, where the blocks launch, up past the ball itself, so neither half
     * of the picture disappears when only one of them is in frame.
     */
    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 center = this.ballCenter(0.0f);
        double half = this.getFullRadius() * 2.5d + 6.0d;
        double bottom = Math.min(this.getStartY() - 2.0d, center.y - half);
        double top = Math.max(center.y + half, this.getStartY() + 2.0d * half);
        return new AABB(Math.min(this.getX(), center.x) - half, bottom,
                Math.min(this.getZ(), center.z) - half,
                Math.max(this.getX(), center.x) + half, top,
                Math.max(this.getZ(), center.z) + half);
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

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double drawDistance = Math.max(128.0d, this.getFullRadius() * 24.0d);
        return distance < drawDistance * drawDistance;
    }
}
