package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.abilities.BlackFlameArts;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ElementalStates;
import com.sekwah.narutoaddon.util.FireIgnition;
import com.sekwah.narutoaddon.util.FireLight;
import com.sekwah.narutoaddon.util.ScalingDamage;
import com.sekwah.narutoaddon.item.weapons.WeaponHealthDamageTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * A crescent travelling away from the caster: the shared flight of cutting, palm and elemental
 * waves.
 *
 * <p>The front leaves the caster and crosses the ground in front of them, widening a little as it
 * goes. Cutting kinds open whatever the edge passes through; the gentle fist carries a palm blow;
 * water and flame carry a push with their own extinguishing or burning effect. Each body is struck
 * once no matter how long the front lingers on it.</p>
 *
 * <p>The entity itself never moves: it stands where it was drawn and the front is a function of
 * its age, so the flight is smooth on both sides with no packets. It is never saved - a wave lives
 * about a second. Most kinds draw nothing themselves and their arc is server-sent particles; the
 * Executioner's Blade is drawn as a standing quad by {@code TravellingArcRenderer} instead.</p>
 */
public class TravellingArcEntity extends Entity {

    /** The scythe that cuts what flies. */
    public static final int KIND_CUT = 0;

    /** The crescent thrown off a sword's edge. */
    public static final int KIND_VACUUM = 1;
    public static final int KIND_VISUAL = 2;

    /** The gentle fist's palm wave: the hand's own blow carried outward. */
    public static final int KIND_JUKEN = 3;

    /** The elemental waves: water extinguishes and pushes, flame burns and pushes. */
    public static final int KIND_WATER = 4;
    public static final int KIND_FIRE = 5;

    /** The Executioner's Blade's vertical wave: a standing crescent, not a flat fan. */
    public static final int KIND_KUBIKIRIBOCHO = 6;

    /** How fast the front advances, in blocks a tick: a smooth visible flight, not a snap. */
    private static final double SPEED = 0.5d;

    /** The front cuts a little behind and a little ahead of where it stands this tick. */
    private static final double SLICE_BEHIND = 1.0d;
    private static final double SLICE_AHEAD = 0.5d;

    /** How far below the eye the gentle-fist front is drawn, matching {@link #drawFront}. */
    private static final double JUKEN_FRONT_DROP = 0.4d;

    /**
     * How far above or below a body's own box the palm front may pass and still count as a hit.
     * Generous enough that a small body is not skipped by the front sailing just over its head,
     * tight enough that a body a couple of blocks below a level gaze is not struck through the air.
     */
    private static final double JUKEN_FRONT_SLACK = 0.6d;

    /**
     * Below this horizontal share of a unit aim the gaze counts as straight up or down: there is no
     * compass heading to fan across, so drawing and cutting both switch to the ray itself instead
     * of one of them settling on an arbitrary direction.
     */
    private static final double MIN_FLAT_SHARE = 0.01d;

    private static final EntityDataAccessor<Float> DATA_RANGE =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_ARC_COS =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DAMAGE =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_KIND =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_CUT =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_BLEED =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_MAGIC =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.FLOAT);

    /** Whether a flame wave is the blue-black Amaterasu-shaped form. */
    private static final EntityDataAccessor<Boolean> DATA_BLACK_FLAME =
            SynchedEntityData.defineId(TravellingArcEntity.class, EntityDataSerializers.BOOLEAN);

    /** Bodies already struck on the way through, so a slow front never bills twice. */
    private final Set<Integer> hitIds = new HashSet<>();

    /** The caster of the wave, used by the Kagutsuchi coating; null before the constructor finishes. */
    public LivingEntity caster() {
        return this.caster;
    }

    /**
     * A body the caster's own hand struck this swing. The wave carries the same blow outward, so
     * a target within arm's reach must not be billed twice for one strike. Server side only.
     */
    private int exemptId = -1;

    /** Who drew the wave. Server side only; the wave lives about a second, so no sync needed. */
    private LivingEntity caster;

    /** Ticks since the draw, advanced on both sides so the flight needs no packets. */
    private int age;

    /**
     * How deep the current call stack is inside a wave's own blow. A wave deals its damage through
     * {@code LivingEntity#hurt}, which is indistinguishable from a punch by the time the hurt hooks
     * run, so the hooks that belong to the hand have to know they are looking at a wave instead.
     * Server side only, and synchronous: the counter is back to zero before the next blow.
     */
    private static int waveBlowDepth;

    public TravellingArcEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        // The wave's box stays at the draw point while its crescent flies up to sixteen blocks
        // ahead; without this the whole front would blink out as soon as the caster looked away.
        this.noCulling = true;
    }

    public TravellingArcEntity(Level level, LivingEntity caster, double range, double arcCos,
                               float damage, int kind, boolean cutProjectiles, int bleedTicks,
                               float magicShare) {
        this(NarutoEntities.TRAVELLING_ARC.get(), level);
        Vec3 eye = caster.getEyePosition();
        this.moveTo(eye.x, eye.y, eye.z, caster.getYRot(), caster.getXRot());
        this.caster = caster;
        this.entityData.set(DATA_RANGE, (float) range);
        this.entityData.set(DATA_ARC_COS, (float) arcCos);
        this.entityData.set(DATA_DAMAGE, damage);
        this.entityData.set(DATA_KIND, kind);
        this.entityData.set(DATA_CUT, cutProjectiles);
        this.entityData.set(DATA_BLEED, bleedTicks);
        this.entityData.set(DATA_MAGIC, magicShare);
    }

    /** Marks one body the caster's hand already struck, so the wave passes it without a second bill. */
    public void setExemptEntity(int entityId) {
        this.exemptId = entityId;
    }

    /** Makes this wave the blue-black Amaterasu-shaped form of a flame wave. */
    public void setBlackFlame(boolean blackFlame) {
        this.entityData.set(DATA_BLACK_FLAME, blackFlame);
    }

    /** @return whether this wave is a black-flame wave. */
    public boolean isBlackFlame() {
        return this.entityData.get(DATA_BLACK_FLAME);
    }

    /** @return whether this wave is the Executioner's Blade's standing crescent. */
    public boolean isKubikiribocho() {
        return this.entityData.get(DATA_KIND) == KIND_KUBIKIRIBOCHO;
    }

    /** @return how far the wave has reached from the draw point at the given partial tick, capped to range. */
    public double frontDistance(float partialTick) {
        return Math.min((this.age + partialTick) * SPEED, this.entityData.get(DATA_RANGE));
    }

    /** @return the full reach of this wave, in blocks. */
    public float range() {
        return this.entityData.get(DATA_RANGE);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_RANGE, 6.0f);
        this.entityData.define(DATA_ARC_COS, 0.5f);
        this.entityData.define(DATA_DAMAGE, 3.0f);
        this.entityData.define(DATA_KIND, KIND_CUT);
        this.entityData.define(DATA_CUT, false);
        this.entityData.define(DATA_BLEED, 0);
        this.entityData.define(DATA_MAGIC, 0.0f);
        this.entityData.define(DATA_BLACK_FLAME, false);
    }

    @Override
    public void tick() {
        super.tick();
        this.age++;
        if (this.level().isClientSide) {
            return;
        }
        float range = this.entityData.get(DATA_RANGE);
        double traveled = this.age * SPEED;
        if (traveled > range + SLICE_AHEAD) {
            this.discard();
            return;
        }
        if (this.entityData.get(DATA_KIND) != KIND_VISUAL) {
            this.cutSlice(Math.min(traveled, range));
        }
        this.drawFront(Math.min(traveled, range));
    }

    /**
     * Cuts the slice the front stands in: flying things come apart, bodies are opened. Everything
     * is measured from the draw point along the draw direction, so the wave works the ground as it
     * crosses it rather than judging the whole cone at once.
     */
    private void cutSlice(double traveled) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        Entity owner = this.caster;
        if (!(owner instanceof LivingEntity caster)) {
            this.discard();
            return;
        }
        float range = this.entityData.get(DATA_RANGE);
        float arcCos = this.entityData.get(DATA_ARC_COS);
        double tanHalf = Math.sqrt(Math.max(0.0d, 1.0d - arcCos * arcCos)) / Math.max(0.05d, arcCos);
        Vec3 origin = this.position();
        Vec3 direction = this.getViewVector(1.0f).normalize();

        for (Entity entity : level.getEntities(this, this.getBoundingBox().inflate(range + 2.0d))) {
            if (entity == this || entity == owner || entity.getId() == this.exemptId
                    || this.hitIds.contains(entity.getId())) {
                continue;
            }
            if (!this.frontCuts(entity, origin, direction, traveled, range, tanHalf)) {
                continue;
            }
            if (this.entityData.get(DATA_CUT) && isCuttable(entity)) {
                level.sendParticles(ParticleTypes.CRIT, entity.getX(), entity.getY(), entity.getZ(),
                        6, 0.15d, 0.15d, 0.15d, 0.05d);
                entity.discard();
                this.hitIds.add(entity.getId());
                continue;
            }
            if (entity instanceof LivingEntity living && canHit(caster, living)) {
                this.hitIds.add(entity.getId());
                this.cutBody(level, caster, living);
            }
        }
        if (this.entityData.get(DATA_KIND) == KIND_FIRE) {
            igniteFireInFront(level, caster, origin, direction, traveled, range, tanHalf);
        }
    }

    /**
     * Fire waves pass over charges the same way they pass over bodies: any TNT block, placed paper
     * bomb, TNT minecart or seal trap the travelling front covers is set off, and a temporary light
     * follows the flame along its path.
     */
    private void igniteFireInFront(ServerLevel level, LivingEntity caster, Vec3 origin, Vec3 direction,
                                   double traveled, double range, double tanHalf) {
        double halfWidth = traveled * tanHalf + 1.6d;
        Vec3 centre = origin.add(direction.scale(traveled));
        FireLight.place(level, BlockPos.containing(centre), 40);
        BlockPos min = BlockPos.containing(centre.x - halfWidth, centre.y - halfWidth, centre.z - halfWidth);
        BlockPos max = BlockPos.containing(centre.x + halfWidth, centre.y + halfWidth, centre.z + halfWidth);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockState state = level.getBlockState(pos);
            if (!FireIgnition.isTnt(state) && !FireIgnition.isPaperBombBlock(state)) {
                continue;
            }
            Vec3 point = new Vec3(pos.getX() + 0.5d, pos.getY() + 1.0d, pos.getZ() + 0.5d);
            if (!frontCoversPoint(point, origin, direction, traveled, range, tanHalf)) {
                continue;
            }
            FireIgnition.igniteExplosiveBlock(level, pos, caster);
        }
        AABB area = new AABB(centre, centre).inflate(halfWidth + 1.0d);
        FireIgnition.igniteFireSensitiveEntities(level, area, entity -> {
            Vec3 point = entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
            return frontCoversPoint(point, origin, direction, traveled, range, tanHalf);
        });
    }

    /**
     * Whether a point (a block's top centre for TNT) sits in the slice the front occupies right
     * now, with the same reach along the aim as
     * {@link #frontCuts(Entity, Vec3, Vec3, double, double, double)} and a little more lateral
     * slack so ground-level blocks are not skipped under a level gaze.
     */
    private static boolean frontCoversPoint(Vec3 point, Vec3 origin, Vec3 direction, double traveled,
                                            double range, double tanHalf) {
        Vec3 to = point.subtract(origin);
        double distance = to.dot(direction);
        if (distance < 0.5d || distance > range
                || distance < traveled - SLICE_BEHIND || distance > traveled + SLICE_AHEAD) {
            return false;
        }
        double lateral = to.subtract(direction.scale(distance)).length();
        return lateral <= distance * tanHalf + 1.2d;
    }

    /**
     * Whether the travelling front is over this body right now. The gentle fist is measured against
     * the very same three-dimensional reach {@link #drawFront} draws, so the visible edge and the
     * cutting edge are one edge; the other kinds keep their plain cone.
     */
    private boolean frontCuts(Entity entity, Vec3 origin, Vec3 direction, double traveled,
                              double range, double tanHalf) {
        Vec3 to = centreOf(entity).subtract(origin);
        if (this.entityData.get(DATA_KIND) == KIND_KUBIKIRIBOCHO) {
            double distance = to.dot(direction);
            if (distance < 0.5d || distance > range
                    || distance < traveled - SLICE_BEHIND || distance > traveled + SLICE_AHEAD) {
                return false;
            }
            // The blade is tall, not wide: a body close to the plane of the crescent is cut.
            return to.subtract(direction.scale(distance)).length() <= 2.6d;
        }
        if (this.entityData.get(DATA_KIND) != KIND_JUKEN) {
            double distance = to.dot(direction);
            if (distance < 0.5d || distance > range
                    || distance < traveled - SLICE_BEHIND || distance > traveled + SLICE_AHEAD) {
                return false;
            }
            double lateral = to.subtract(direction.scale(distance)).length();
            return lateral <= distance * tanHalf + 0.4d;
        }
        // The palm front is a horizontal slice at the height the pitched aim puts it, and that
        // height is the same for every body under the slice: measuring the pitch per candidate
        // bent the front into a slanted plane that no longer matched the motes on screen.
        double frontY = origin.y + direction.y * traveled - JUKEN_FRONT_DROP;
        if (frontY < entity.getY() - JUKEN_FRONT_SLACK
                || frontY > entity.getY() + entity.getBbHeight() + JUKEN_FRONT_SLACK) {
            return false;
        }
        Vec3 flat = flatHeading(direction);
        if (flat == null) {
            // Straight up or down: the crescent has no heading and closes into a ring around the
            // ray (see drawRing), so the palm wave is measured along the ray itself instead of a
            // substituted +Z that made the cut wander off to the side of the gaze.
            if (to.lengthSqr() < 0.25d) {
                return false;
            }
            double distance = to.dot(direction);
            // The ring is drawn the same little way below the aim, which lengthens the projection
            // along a steep ray by up to JUKEN_FRONT_DROP; the range cap has to allow for it or
            // the last tick of a straight-down strike would cut nothing it had just drawn.
            if (distance > range + JUKEN_FRONT_DROP
                    || distance < traveled - SLICE_BEHIND || distance > traveled + SLICE_AHEAD) {
                return false;
            }
            double lateral = to.subtract(direction.scale(distance)).length();
            return lateral <= distance * tanHalf + Math.max(0.4d, entity.getBbWidth() * 0.5d);
        }
        Vec3 horizTo = new Vec3(to.x, 0.0d, to.z);
        double forward = horizTo.dot(flat);
        // The slice stands at the horizontal share of the same 3D reach, exactly where the motes
        // are drawn, rather than at the full reach on one side and the horizontal share on the
        // other.
        double reach = flatReach(traveled, direction);
        // Fronting is judged by the distance from the eye, not by the horizontal projection alone:
        // the horizontal share shrinks to nothing as the gaze steepens, and a minimum on it used to
        // throw away bodies the crescent was visibly passing over from just above.
        if (to.lengthSqr() < 0.25d || forward > range
                || forward < reach - SLICE_BEHIND || forward > reach + SLICE_AHEAD) {
            return false;
        }
        double lateral = horizTo.subtract(flat.scale(forward)).length();
        return lateral <= reach * tanHalf + Math.max(0.4d, entity.getBbWidth() * 0.5d);
    }

    /**
     * The horizontal heading of the aim, or {@code null} when the gaze is (near) straight up or
     * down and has no heading to fan across. Both the drawn front and the cut go through this, so
     * the two can never disagree about whether the aim is vertical.
     */
    private static Vec3 flatHeading(Vec3 direction) {
        Vec3 flat = new Vec3(direction.x, 0.0d, direction.z);
        return flat.lengthSqr() < MIN_FLAT_SHARE * MIN_FLAT_SHARE ? null : flat.normalize();
    }

    /**
     * The horizontal part of a reach along a unit aim: the 3D reach tilted by the pitch. Drawing
     * the front at the full reach sideways while measuring the cut by this share was the drift
     * that put the motes past the body they were supposed to be cutting.
     */
    private static double flatReach(double reach, Vec3 direction) {
        return reach * Math.sqrt(Math.max(0.0d, 1.0d - direction.y * direction.y));
    }

    /** Turns a horizontal unit heading by the sweep angle, keeping it a unit vector. */
    private static Vec3 rotateAroundY(Vec3 flat, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        return new Vec3(flat.x * cos - flat.z * sin, 0.0d, flat.x * sin + flat.z * cos);
    }

    /**
     * @return whether the hurt hooks are currently running for a wave's own blow rather than for the
     *     caster's hand. The gentle fist uses this to keep the wave from being mistaken for a punch.
     */
    public static boolean isWaveBlow() {
        return waveBlowDepth > 0;
    }

    /** Deals a wave's blow with the marker up, so hooks can tell it apart from a hand strike. */
    private static void waveBlow(LivingEntity target, net.minecraft.world.damagesource.DamageSource source,
                                 float amount) {
        waveBlowDepth++;
        try {
            target.hurt(source, amount);
        } finally {
            waveBlowDepth--;
        }
    }

    /** One body under the front: the edge for this kind, and the wound it leaves. */
    private void cutBody(ServerLevel level, LivingEntity caster, LivingEntity target) {
        if (caster instanceof Player player) {
            target.setLastHurtByMob(player);
        }
        float damage = this.entityData.get(DATA_DAMAGE);
        int kind = this.entityData.get(DATA_KIND);
        if (kind == KIND_WATER || kind == KIND_FIRE) {
            float total = damage;
            boolean blackFlame = kind == KIND_FIRE && this.isBlackFlame();
            if (kind == KIND_WATER) {
                if (WaterHandAbility.isNetherMob(target)) {
                    total *= 1.25f;
                }
                total *= ElementalPower.damageFactor(caster, target, Nature.WATER);
            } else if (blackFlame) {
                total *= ElementalPower.blackFlameFactor(caster, target, Nature.FIRE);
            } else {
                total *= ElementalPower.damageFactor(caster, target, Nature.FIRE);
            }
            Vec3 momentum = target.getDeltaMovement();
            waveBlow(target, strikeSource(caster), total);
            ElementalPower.applyStateEffects(target, kind == KIND_WATER ? Nature.WATER : Nature.FIRE);

            Vec3 away = new Vec3(target.getX() - caster.getX(), 0.0d, target.getZ() - caster.getZ());
            if (away.lengthSqr() < 1.0e-4d) {
                away = caster.getViewVector(1.0f);
            }
            away = away.normalize().scale(0.6d);
            target.setDeltaMovement(away.x, momentum.y, away.z);
            target.hurtMarked = true;

            double y = target.getY() + target.getBbHeight() * 0.6d;
            if (kind == KIND_WATER) {
                target.clearFire();
                target.setRemainingFireTicks(0);
                ElementalStates.setWet(target, ElementalStates.wetTicksAt(level, target.blockPosition()));
                level.sendParticles(ParticleTypes.SPLASH, target.getX(), y, target.getZ(),
                        12, 0.25d, 0.3d, 0.25d, 0.03d);
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), y, target.getZ(),
                        4, 0.2d, 0.25d, 0.2d, 0.02d);
            } else if (blackFlame && caster instanceof Player player) {
                INinjaData ninjaData = ElementalPower.dataOf(player);
                AmaterasuEvents.infuse(level, target, player, BlackFlameArts.burnTicks(ninjaData));
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(), y, target.getZ(),
                        12, 0.25d, 0.3d, 0.25d, 0.02d);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, target.getX(), y, target.getZ(),
                        6, 0.2d, 0.25d, 0.2d, 0.01d);
            } else {
                target.setSecondsOnFire(4);
                level.sendParticles(ParticleTypes.FLAME, target.getX(), y, target.getZ(),
                        12, 0.25d, 0.3d, 0.25d, 0.02d);
                level.sendParticles(ParticleTypes.SMOKE, target.getX(), y, target.getZ(),
                        8, 0.2d, 0.25d, 0.2d, 0.02d);
            }
        } else if (kind == KIND_KUBIKIRIBOCHO) {
            // The wave carries the sword's own blow: the caster's attack damage plus the same
            // percentage slice a real swing of the blade would take, so it is not a second, weaker
            // rule for the same weapon.
            float total = damage;
            if (caster instanceof Player player) {
                total += ScalingDamage.shareDamage(target,
                        WeaponHealthDamageTable.share(player.getMainHandItem(), player));
            }
            Vec3 momentum = target.getDeltaMovement();
            waveBlow(target, strikeSource(caster), total);
            target.setDeltaMovement(momentum);
        } else if (kind == KIND_VACUUM) {
            // One blow, not two. The vacuum share used to land as a second hurt in the same tick,
            // which read as two hits on the victim and reset its invulnerability window; it is now
            // folded into the cut, with part of the armour made up for so the weight is unchanged.
            float share = this.entityData.get(DATA_MAGIC);
            float total = damage + target.getArmorValue() * share;
            waveBlow(target, strikeSource(caster), total);
            int bleed = this.entityData.get(DATA_BLEED);
            if (bleed > 0) {
                target.getPersistentData().putLong(CamelliaDanceAbility.BLEED_TAG,
                        level.getGameTime() + bleed);
                if (caster instanceof Player player) {
                    target.getPersistentData().putUUID(CamelliaDanceAbility.BLEED_BY_TAG, player.getUUID());
                } else {
                    // A mob's arc must not leave a stale player credit on the victim.
                    target.getPersistentData().remove(CamelliaDanceAbility.BLEED_BY_TAG);
                }
            }
            level.sendParticles(ParticleTypes.CRIT, target.getX(),
                    target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                    6, 0.2d, 0.3d, 0.2d, 0.05d);
        } else {
            // A cut, not a blow: the game's own damage path applies knockback as part of the hit,
            // so the momentum is taken before the blow and put back afterwards.
            Vec3 momentum = target.getDeltaMovement();
            waveBlow(target, strikeSource(caster), damage);
            target.setDeltaMovement(momentum);
        }
    }

    /** The edge's own blow: a player's strike when drawn by one, a mob's otherwise. */
    private static net.minecraft.world.damagesource.DamageSource strikeSource(LivingEntity caster) {
        return caster instanceof Player player
                ? caster.damageSources().playerAttack(player)
                : caster.damageSources().mobAttack(caster);
    }

    /**
     * The front itself: a fan of sweep motes across the arc at this tick's reach. The fan widens
     * with the distance, a little, so the wave reads as spreading while it travels.
     *
     * <p>Every mote rides the same 3D reach from the eye: the aim turned across the sweep angle,
     * left at the height the pitch puts it, and set the same little way below as the cutting plane.
     * The front used to take the full reach sideways while the cut measured only its horizontal
     * share, so the drawn edge drifted past the cutting one as soon as the gaze was not level.</p>
     */
    private void drawFront(double traveled) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        float arcCos = this.entityData.get(DATA_ARC_COS);
        double halfAngle = Math.acos(Mth.clamp(arcCos, -1.0f, 1.0f));
        Vec3 direction = this.getViewVector(1.0f).normalize();
        Vec3 origin = this.position();
        double frontY = origin.y + direction.y * traveled - JUKEN_FRONT_DROP;
        Vec3 flat = flatHeading(direction);
        if (this.entityData.get(DATA_KIND) == KIND_KUBIKIRIBOCHO && flat != null) {
            // The standing crescent is drawn as a world-space quad by TravellingArcRenderer. Sending
            // SWEEP_ATTACK here would stack vanilla's horizontal sprites along the vertical edge.
            // A straight-up/down shot has no standing plane, so it falls through to the ring below.
            return;
        }
        if (flat == null) {
            // Straight up or down: there is no heading to fan across, so the front closes into a
            // ring around the aim instead of the motes stopping while the cut keeps running.
            drawRing(level, origin, direction, traveled, halfAngle);
            return;
        }
        int kind = this.entityData.get(DATA_KIND);
        int points = kind == KIND_VACUUM || kind == KIND_WATER || kind == KIND_FIRE ? 7 : 9;
        if (kind == KIND_JUKEN) {
            // A narrow palm crescent needs fewer motes to read as one continuous edge.
            points = 5;
        }
        ParticleOptions particle = frontParticle(kind);
        double reach = flatReach(traveled, direction);
        for (int i = 0; i < points; i++) {
            double share = points == 1 ? 0.5d : i / (double) (points - 1);
            double angle = (share - 0.5d) * 2.0d * halfAngle;
            Vec3 across = rotateAroundY(flat, angle);
            level.sendParticles(particle,
                    origin.x + across.x * reach, frontY, origin.z + across.z * reach,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        if (this.entityData.get(DATA_KIND) == KIND_VACUUM && this.age % 2 == 0) {
            level.sendParticles(ParticleTypes.CRIT,
                    origin.x + flat.x * reach, frontY, origin.z + flat.z * reach,
                    2, 0.2d, 0.2d, 0.2d, 0.02d);
        }
        if (kind == KIND_FIRE && this.isBlackFlame() && this.age % 2 == 0) {
            // A dark core under the blue soul-fire edge.
            level.sendParticles(ParticleTypes.SQUID_INK,
                    origin.x + flat.x * reach, frontY, origin.z + flat.z * reach,
                    1, 0.18d, 0.18d, 0.18d, 0.0d);
        }
    }

    /**
     * The front for a gaze with no heading: the cross-section of the palm wave, a ring standing
     * square to the aim where the 3D reach puts it. Drawn and cut at the same radius, so a strike
     * poured straight down (or up) is as visible as it is dangerous.
     */
    private void drawRing(ServerLevel level, Vec3 origin, Vec3 direction, double traveled,
                          double halfAngle) {
        Vec3 side = direction.cross(new Vec3(1.0d, 0.0d, 0.0d));
        if (side.lengthSqr() < 1.0E-6d) {
            side = direction.cross(new Vec3(0.0d, 0.0d, 1.0d));
        }
        side = side.normalize();
        Vec3 up = direction.cross(side).normalize();
        double radius = traveled * Math.tan(Mth.clamp(halfAngle, 0.02d, 1.4d));
        int kind = this.entityData.get(DATA_KIND);
        int points = kind == KIND_JUKEN ? 5
                : (kind == KIND_VACUUM || kind == KIND_WATER || kind == KIND_FIRE ? 7 : 9);
        ParticleOptions particle = frontParticle(kind);
        Vec3 centre = origin.add(direction.scale(traveled)).add(0.0d, -JUKEN_FRONT_DROP, 0.0d);
        for (int i = 0; i < points; i++) {
            double angle = i * (Math.PI * 2.0d / points);
            Vec3 at = centre.add(side.scale(Math.cos(angle) * radius))
                    .add(up.scale(Math.sin(angle) * radius));
            level.sendParticles(particle, at.x, at.y, at.z,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
    }

    /** The visible edge of each kind; the older cutting waves keep their sweep motes. */
    private ParticleOptions frontParticle(int kind) {
        if (kind == KIND_FIRE && this.isBlackFlame()) {
            return ParticleTypes.SOUL_FIRE_FLAME;
        }
        return switch (kind) {
            case KIND_WATER -> ParticleTypes.SPLASH;
            case KIND_FIRE -> ParticleTypes.FLAME;
            default -> ParticleTypes.SWEEP_ATTACK;
        };
    }

    /** Whether the thing is one of the flying kinds the scythe is meant to answer. */
    private static boolean isCuttable(Entity entity) {
        return entity instanceof AbstractArrow
                || entity instanceof AbstractHurtingProjectile
                || entity instanceof ThrowableItemProjectile;
    }

    /** Anything alive is fair game except the caster, their allies and the untouchable. */
    private static boolean canHit(LivingEntity caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(caster, target);
    }

    private static Vec3 centreOf(Entity entity) {
        return entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
    }

    /**
     * Never saved. A wave lives about a second, and an entity reloaded from disk would cut the
     * ground twice.
     */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    /** Purely a carrier for the front: it must not be pickable or block arrows. */
    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        // Never saved, see shouldBeSaved.
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        // Never saved, see shouldBeSaved.
    }
}
