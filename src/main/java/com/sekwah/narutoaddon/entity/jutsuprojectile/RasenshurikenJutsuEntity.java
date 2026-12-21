package com.sekwah.narutoaddon.entity.jutsuprojectile;

import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.abilities.RasenganCoatings;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.entity.projectile.AbstractNonGlowingHurtingProjectile;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The wind disc of the rasenshuriken: a blade of chakra that is thrown rather than driven in.
 *
 * <p>Where the {@code RasenganJutsuAbility} ends at the caster's arm, this carries on: once it is
 * let go it flies straight until it buries itself in something. Landing on a wall it simply comes
 * apart, but landing on a living target is what the technique is for - the disc does not burst on
 * them, it <b>scoops them up</b>, holds them in the air and then goes off over their head in a storm
 * of blasts. Whoever it caught is left hanging in the sky when it is done.</p>
 *
 * <p>The disc is not a model: the renderer blows up the mod's shuriken item and spins it, and the
 * wind is particles. The two sides of the game both drive the hold on their own, following the
 * caught entity through the id carried in {@link #DATA_CARRIED_ID}, so the lift looks the same
 * wherever it is seen from.</p>
 */
public class RasenshurikenJutsuEntity extends AbstractNonGlowingHurtingProjectile {

    /**
     * This is roughly the max speed a projectile can have before going sideways or weird, if you go
     * crazily faster it fixes again but that's too fast.
     */
    private static final double MULTIPLIER = 0.78D;

    /** How long the disc is allowed to live before it loses shape (ticks). */
    private static final int MAX_LIFE = 80;

    /**
     * The direct hit's own number. On top of it goes a share of the victim's maximum health, see
     * {@link #directDamage}. A modpack body with a five-digit bar would otherwise take a scratch from
     * the same disc that one-shots a vanilla animal.
     */
    private static final float DIRECT_DAMAGE = 70.0f;

    /** Damage the burst does at its centre, falling off to nothing at the edge. */
    private static final float BURST_DAMAGE = 40.0f;

    /** How far the final burst reaches. Both base radii are floats, like {@link #finalRadius()}. */
    private static final float BURST_RADIUS = 6.0f;

    /** How hard the final burst shoves what it catches. */
    private static final double BURST_PUSH = 2.2d;

    /** How long the disc holds a caught target up in the air before it starts blowing up. */
    private static final int CARRY_TICKS = 24;

    /** How far the hold lifts its catch every tick. */
    private static final double CARRY_RISE = 0.4d;

    /** How far the hold carries its catch forward every tick, along the disc's flight. */
    private static final double CARRY_FORWARD = 0.45d;

    /** How long the storm of blasts lasts once the disc stops rising. */
    private static final int DETONATION_TICKS = 30;

    /** Ticks between the blasts in that storm. */
    private static final int BARRAGE_INTERVAL = 5;

    /** How wide each blast in the storm is. */
    private static final float BARRAGE_RADIUS = 2.4f;

    /** Flat damage one blast in the storm does at its centre. */
    private static final float BARRAGE_DAMAGE = 18.0f;

    /** How far from the caught target those blasts land. */
    private static final double BARRAGE_SPREAD = 1.2d;

    /** The last one, which takes the disc with it. */
    private static final float FINAL_RADIUS = 4.5f;

    /**
     * The entity the disc has hold of, as a network id so that both sides can follow it (0 = nobody).
     */
    private static final EntityDataAccessor<Integer> DATA_CARRIED_ID =
            SynchedEntityData.defineId(RasenshurikenJutsuEntity.class, EntityDataSerializers.INT);

    /**
     * Which empowered forms the throw carries. Synched because the client paints the discs: Sage adds
     * green nature particles, the Six Paths adds black orbs. The mechanical part - bigger radius,
     * inward pull and Slowness - is worked out by the server and never trusted to a client.
     */
    private static final EntityDataAccessor<Integer> DATA_EMPOWER_FLAGS =
            SynchedEntityData.defineId(RasenshurikenJutsuEntity.class, EntityDataSerializers.INT);

    private int lifeSpan = MAX_LIFE;

    /**
     * -1 while the disc is still flying. From the moment it catches someone, how many ticks it has
     * held them for. Only the server counts it, the client just follows the entity.
     */
    private int carryTicks = -1;

    /** How far into the spin the disc is, advanced on both sides so it can be drawn spinning. */
    private int spinTicks;
    private int prevSpinTicks;

    /**
     * The direction the disc was flying when it caught someone, flattened to the ground plane. The
     * hold keeps carrying the catch that way while lifting it, instead of leaving it to rise on the
     * spot - the technique is a throw, and the victim is supposed to be taken where it was going.
     */
    private double carryDirX;
    private double carryDirZ;

    /**
     * The charge the caster put in, 0.7 for a barely held disc up to 1.0 for a full one. Only ever
     * read on the server, so it is not carried over the network: the shot is decided the moment it
     * is thrown.
     */
    private float power = 1.0f;

    /** Mastery scaling for the disc's damage: a fully mastered caster hits harder with the same throw. */
    private float masteryDamageMultiplier = 1.0f;

    /** Caster mastery at the moment of the throw (0..1), used for the shares of maximum health. */
    private float mastery;

    /**
     * Whether this disc is the black-flame shuriken of Scorch Release: Halo Hurricane. Set by the
     * forged item before it is thrown; every body the disc strikes or catches is set alight. Only the
     * server reads it, so it is not carried over the network - but the flame's own particles are sent
     * from the server, so the throw still reads black on every client.
     */
    private boolean blackFlame;

    public RasenshurikenJutsuEntity(EntityType<RasenshurikenJutsuEntity> entityType, Level level) {
        super(entityType, level);
    }

    public RasenshurikenJutsuEntity(EntityType<? extends AbstractNonGlowingHurtingProjectile> entityType,
                                    double posX, double posY, double posZ,
                                    double velX, double velY, double velZ, Level level) {
        super(entityType, level);
        this.moveTo(posX, posY, posZ, this.getYRot(), this.getXRot());
        this.reapplyPosition();
        double d0 = Math.sqrt(velX * velX + velY * velY + velZ * velZ);
        if (d0 != 0.0D) {
            this.xPower = velX / d0 * MULTIPLIER;
            this.yPower = velY / d0 * MULTIPLIER;
            this.zPower = velZ / d0 * MULTIPLIER;
        }
    }

    /**
     * @param caster the ninja throwing it
     * @param speed  how fast the disc leaves the hand, scaled by how long it was held
     */
    public RasenshurikenJutsuEntity(LivingEntity caster, double speed) {
        this(NarutoEntities.RASENSHURIKEN_JUTSU.get(), caster.getX(), caster.getEyeY() - 0.2d, caster.getZ(),
                caster.getLookAngle().x * speed, caster.getLookAngle().y * speed, caster.getLookAngle().z * speed,
                caster.level());
        this.setOwner(caster);
        this.setRot(caster.getYRot(), caster.getXRot());
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_CARRIED_ID, 0);
        this.entityData.define(DATA_EMPOWER_FLAGS, 0);
    }

    /** Stamped by the ability before the disc is spawned, so the flags travel with the spawn packet. */
    public void setEmpowerFlags(int flags) {
        this.entityData.set(DATA_EMPOWER_FLAGS, flags);
    }

    /** @return the Sage and Six Paths bits this throw was made with. */
    public int empowerFlags() {
        return this.entityData.get(DATA_EMPOWER_FLAGS);
    }

    private boolean isSageThrow() {
        return (this.empowerFlags() & ModeSynergyRules.EMPOWER_SAGE) != 0;
    }

    private boolean isTruthThrow() {
        return (this.empowerFlags() & ModeSynergyRules.EMPOWER_SIX_PATHS) != 0;
    }

    /** Radius of the wind burst: half a block more in Sage, a full block more with black orbs. */
    private double burstRadius() {
        return BURST_RADIUS + (this.isSageThrow() ? 0.5d : 0.0d)
                + (this.isTruthThrow() ? 1.0d : 0.0d);
    }

    /** Radius of the last blast that ends the storm, grown by the same two forms. */
    private double finalRadius() {
        return FINAL_RADIUS + (this.isSageThrow() ? 0.5d : 0.0d)
                + (this.isTruthThrow() ? 1.0d : 0.0d);
    }

    public void setPower(float power) {
        this.power = power;
    }

    public void setMasteryDamageMultiplier(float multiplier) {
        this.masteryDamageMultiplier = multiplier;
    }

    /** The caster's mastery at the throw, so the shares of the victim's maximum health can scale. */
    public void setMastery(float mastery) {
        this.mastery = Mth.clamp(mastery, 0.0f, 1.0f);
    }

    /** Makes this disc the black-flame shuriken: everything it touches catches Amaterasu. */
    public void setBlackFlame(boolean blackFlame) {
        this.blackFlame = blackFlame;
    }

    /** @return whether this disc is the black-flame shuriken. */
    public boolean isBlackFlame() {
        return this.blackFlame;
    }

    /** Where the renderer is in the spin, and where it was last frame, so it can be interpolated. */
    public int getSpinTicks() {
        return this.spinTicks;
    }

    public int getPrevSpinTicks() {
        return this.prevSpinTicks;
    }

    /**
     * Whoever the disc has hold of, on whichever side is asking. Both sides find them by the id that
     * the caster's hit wrote into the synched data, so the hold looks the same to everyone.
     */
    private Entity getCarried() {
        int id = this.entityData.get(DATA_CARRIED_ID);
        return id == 0 ? null : this.level().getEntity(id);
    }

    @Override
    public void tick() {
        this.prevSpinTicks = this.spinTicks++;
        if (this.level().isClientSide && this.spinTicks % 2 == 0) {
            this.empowerParticles();
        }
        Entity carried = this.getCarried();

        // Holding someone: the disc is not flying any more, it is hanging over their head.
        if (carried != null || this.carryTicks >= 0) {
            if (carried != null && carried.isAlive()) {
                this.tickCarry(carried);
            } else if (this.level() instanceof ServerLevel level) {
                // They died or left before the storm was over: set the rest off where we are.
                this.detonate(level, carried);
            }
            return;
        }

        super.tick();

        if (this.level() instanceof ServerLevel level && this.spinTicks % 2 == 0) {
            // A ring of air being dragged round with the blades.
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, this.getX(), this.getY(), this.getZ(),
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            if (this.blackFlame) {
                // The black-flame shuriken drags its own fire behind it.
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(), this.getZ(),
                        3, 0.25d, 0.25d, 0.25d, 0.01d);
                level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY(), this.getZ(),
                        2, 0.2d, 0.2d, 0.2d, 0.0d);
            }
            int auraFlags = this.empowerFlags();
            if (RasenganCoatings.hasCoating(auraFlags)) {
                RasenganCoatings.emitCoatingParticles(level,
                        new Vec3(this.getX(), this.getY(), this.getZ()), auraFlags, 1);
            }
        }

        if (--this.lifeSpan <= 0) {
            this.burst();
        }
    }

    /**
     * The visual half of the empowerment, driven only by the synched flags. Green nature motes mark
     * a Sage throw, black ink motes the Truth-Seeking orbs around it. Both are client particles: the
     * server keeps its own wind trail and never has to send a packet per mote.
     */
    private void empowerParticles() {
        int flags = this.empowerFlags();
        if (flags == 0) {
            return;
        }
        RandomSource random = this.level().random;
        if ((flags & ModeSynergyRules.EMPOWER_SAGE) != 0) {
            for (int i = 0; i < 2; i++) {
                this.level().addParticle(ParticleTypes.HAPPY_VILLAGER,
                        this.getX() + (random.nextDouble() - 0.5d) * 0.7d,
                        this.getY() + (random.nextDouble() - 0.5d) * 0.5d,
                        this.getZ() + (random.nextDouble() - 0.5d) * 0.7d, 0.0d, 0.01d, 0.0d);
            }
        }
        if ((flags & ModeSynergyRules.EMPOWER_SIX_PATHS) != 0) {
            for (int i = 0; i < 2; i++) {
                this.level().addParticle(ParticleTypes.SQUID_INK,
                        this.getX() + (random.nextDouble() - 0.5d) * 0.8d,
                        this.getY() + (random.nextDouble() - 0.5d) * 0.6d,
                        this.getZ() + (random.nextDouble() - 0.5d) * 0.8d, 0.0d, 0.0d, 0.0d);
            }
        }
        if ((flags & ModeSynergyRules.EMPOWER_FIRE) != 0) {
            this.level().addParticle(ParticleTypes.FLAME,
                    this.getX() + (random.nextDouble() - 0.5d) * 0.9d,
                    this.getY() + (random.nextDouble() - 0.5d) * 0.5d,
                    this.getZ() + (random.nextDouble() - 0.5d) * 0.9d, 0.0d, 0.01d, 0.0d);
        }
        if ((flags & ModeSynergyRules.EMPOWER_WATER) != 0) {
            this.level().addParticle(ParticleTypes.SPLASH,
                    this.getX() + (random.nextDouble() - 0.5d) * 0.9d,
                    this.getY() + (random.nextDouble() - 0.5d) * 0.5d,
                    this.getZ() + (random.nextDouble() - 0.5d) * 0.9d, 0.0d, 0.0d, 0.0d);
        }
        if ((flags & ModeSynergyRules.EMPOWER_AMATERASU) != 0) {
            this.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                    this.getX() + (random.nextDouble() - 0.5d) * 0.9d,
                    this.getY() + (random.nextDouble() - 0.5d) * 0.5d,
                    this.getZ() + (random.nextDouble() - 0.5d) * 0.9d, 0.0d, 0.01d, 0.0d);
        }
        if ((flags & ModeSynergyRules.EMPOWER_TAILED) != 0) {
            this.level().addParticle(ParticleTypes.FLAME,
                    this.getX() + (random.nextDouble() - 0.5d) * 1.1d,
                    this.getY() + (random.nextDouble() - 0.5d) * 0.6d,
                    this.getZ() + (random.nextDouble() - 0.5d) * 1.1d, 0.0d, 0.02d, 0.0d);
        }
    }

    /**
     * The hold: carry the catch forward and up, then blow up. Both sides put the disc over the
     * target every tick, but only the server moves and explodes - the client is following along a
     * step behind it.
     */
    private void tickCarry(Entity carried) {
        this.setDeltaMovement(Vec3.ZERO);
        this.xPower = 0.0D;
        this.yPower = 0.0D;
        this.zPower = 0.0D;

        if (!(this.level() instanceof ServerLevel level)) {
            this.follow(carried);
            return;
        }
        this.carryTicks++;
        double midY = carried.getY() + carried.getBbHeight() * 0.5d;

        if (this.carryTicks <= CARRY_TICKS) {
            // Carrying them onward and up. Teleporting rather than pushing, because a player's own
            // client would otherwise just walk back out of it.
            carried.teleportTo(carried.getX() + this.carryDirX * CARRY_FORWARD,
                    carried.getY() + CARRY_RISE,
                    carried.getZ() + this.carryDirZ * CARRY_FORWARD);
            carried.fallDistance = 0.0f;
            level.sendParticles(ParticleTypes.CLOUD, carried.getX(), midY, carried.getZ(),
                    6, 0.8d, 0.6d, 0.8d, 0.02d);
            if (this.carryTicks % 4 == 0) {
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, carried.getX(), midY, carried.getZ(),
                        2, 1.0d, 0.5d, 1.0d, 0.0d);
                if (this.blackFlame) {
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, carried.getX(), midY, carried.getZ(),
                            8, 0.7d, 0.5d, 0.7d, 0.02d);
                }
            }
            this.follow(carried);
            return;
        }

        // Up there now: the storm.
        level.sendParticles(ParticleTypes.CRIT, carried.getX(), midY, carried.getZ(),
                12, 1.0d, 1.0d, 1.0d, 0.4d);
        if (this.carryTicks % BARRAGE_INTERVAL == 0) {
            this.fireBarrage(level, carried);
        }
        if (this.carryTicks >= CARRY_TICKS + DETONATION_TICKS) {
            this.detonate(level, carried);
            return;
        }
        this.follow(carried);
    }

    /** Keeps the disc hovering over whatever it is carrying, on both sides. */
    private void follow(Entity carried) {
        this.setPos(carried.getX(), carried.getY() + carried.getBbHeight() * 0.5d, carried.getZ());
    }

    /**
     * One volley of the storm: a couple of small blasts scattered around the catch, each of which
     * really hurts. The old version only spawned a vanilla explosion, whose damage is cut to almost
     * nothing by modpack armour and blast protection, which is why the storm looked fierce and did
     * not move a health bar.
     */
    private void fireBarrage(ServerLevel level, Entity carried) {
        RandomSource random = level.random;
        int shots = 1 + random.nextInt(2);
        Entity owner = this.getOwner();
        for (int i = 0; i < shots; i++) {
            double x = carried.getX() + (random.nextDouble() - 0.5d) * 2.0d * BARRAGE_SPREAD;
            double y = carried.getY() + carried.getBbHeight() * 0.5d
                    + (random.nextDouble() - 0.5d) * 2.0d * BARRAGE_SPREAD;
            double z = carried.getZ() + (random.nextDouble() - 0.5d) * 2.0d * BARRAGE_SPREAD;
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, x, y, z, 4, 0.6d, 0.6d, 0.6d, 0.0d);
            Vec3 centre = new Vec3(x, y, z);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                    new net.minecraft.world.phys.AABB(centre, centre).inflate(BARRAGE_RADIUS),
                    this::canBurstHit)) {
                double distance = Math.sqrt(target.distanceToSqr(centre));
                float falloff = (float) Math.max(0.0d, 1.0d - distance / BARRAGE_RADIUS);
                if (falloff <= 0.0f) {
                    continue;
                }
                int barrageFlags = this.empowerFlags();
                float flat = BARRAGE_DAMAGE * this.power * this.masteryDamageMultiplier * falloff
                        * RasenganCoatings.flatMultiplier(barrageFlags);
                float share = (0.05f + 0.025f * this.mastery) * this.power * falloff;
                if (owner instanceof LivingEntity livingOwner) {
                    target.setLastHurtByMob(livingOwner);
                }
                boolean struck = target.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.WIND_RELEASE, this, owner),
                        ScalingDamage.percentPlusFlat(target,
                                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(
                                        owner instanceof net.minecraft.world.entity.player.Player p ? p : null, flat),
                                share));
                if (struck) {
                    RasenganCoatings.applyStatuses(level, target,
                            owner instanceof Player caster ? caster : null, barrageFlags);
                }
                Vec3 push = target.position().subtract(centre);
                if (push.lengthSqr() > 1.0E-6d) {
                    push = push.normalize().scale(0.5d + 0.5d * this.power);
                    target.push(push.x, 0.15d, push.z);
                    target.hurtMarked = true;
                }
            }
        }
    }

    /**
     * The end of it: one last blast where the disc is and the wind burst with it. The caster and
     * their side are kept out of the blasts by {@code ExplosionEvents}.
     */
    private void detonate(ServerLevel level, Entity carried) {
        double x = this.getX();
        double y = this.getY();
        double z = this.getZ();
        if (carried != null) {
            x = carried.getX();
            y = carried.getY() + carried.getBbHeight() * 0.5d;
            z = carried.getZ();
            this.setPos(x, y, z);
        }
        level.explode(this, x, y, z, (float) this.finalRadius(), Level.ExplosionInteraction.NONE);
        this.burst();
    }

    /**
     * A direct hit: the technique's own flat number plus a share of the victim's maximum health. The
     * two are added, not compared: a large modpack health bar has to feel the share while a vanilla
     * animal still dies from the flat hit alone.
     */
    private float directDamage(Entity entity) {
        int flags = this.empowerFlags();
        float flat = DIRECT_DAMAGE * this.power * this.masteryDamageMultiplier
                * RasenganCoatings.flatMultiplier(flags);
        // The capacity multiplier lands on the flat part only, before the share is added: the share
        // of maximum health is never scaled (same rule as the burst path above).
        flat = com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(
                this.getOwner() instanceof net.minecraft.world.entity.player.Player p ? p : null, flat);
        if (!(entity instanceof LivingEntity living)) {
            return flat;
        }
        float share = (0.16f + 0.10f * this.mastery) * this.power;
        if ((flags & ModeSynergyRules.EMPOWER_TAILED) != 0) {
            share += RasenganCoatings.TAILED_SHARE;
        }
        return ScalingDamage.percentPlusFlat(living, flat, share);
    }

    /** Whether the disc should scoop this hit up rather than simply coming apart on it. */
    private boolean canCarry(LivingEntity target) {
        Entity owner = this.getOwner();
        if (target == owner || (owner != null && target.isAlliedTo(owner))
                || Friends.areFriends(owner, target)) {
            return false;
        }
        return !target.isSpectator() && !(target instanceof Player player && player.isCreative());
    }

    /**
     * The disc is the caster's own technique: it never registers a hit on the caster, their friends,
     * their clones or their pets. The direct hit used to land before the carry check, so a
     * Rasenshuriken thrown into a group wounded the caster's own side.
     */
    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target)) {
            return false;
        }
        if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        Entity owner = this.getOwner();
        return owner == null || !Friends.isOwnSide(owner, target);
    }

    /** Take hold of a target: stop flying, hang on and start the count up. */
    private void capture(LivingEntity target) {
        this.carryTicks = 0;
        this.entityData.set(DATA_CARRIED_ID, target.getId());
        // Remember where the disc was heading before its motion is zeroed: the hold carries the
        // catch on along that line rather than letting it rise straight up on the spot.
        Vec3 motion = this.getDeltaMovement();
        if (motion.lengthSqr() < 1.0E-4d) {
            motion = new Vec3(this.xPower, this.yPower, this.zPower);
        }
        Vec3 flat = new Vec3(motion.x, 0.0d, motion.z);
        if (flat.lengthSqr() > 1.0E-4d) {
            flat = flat.normalize();
            this.carryDirX = flat.x;
            this.carryDirZ = flat.z;
        }
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level() instanceof ServerLevel level) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 2.0f, 0.6f);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    8, 0.8d, 0.8d, 0.8d, 0.0d);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult hitResult) {
        super.onHitEntity(hitResult);
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = hitResult.getEntity();
        // The victim must know who hit it, or revenge goals and drop rules treat the wound as an accident.
        if (this.getOwner() instanceof LivingEntity owner && entity instanceof LivingEntity living) {
            living.setLastHurtByMob(owner);
        }
        boolean struck = entity.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.WIND_RELEASE, this, this.getOwner()),
                directDamage(entity));
        if (struck && entity instanceof LivingEntity directTarget) {
            RasenganCoatings.applyStatuses(level, directTarget,
                    this.getOwner() instanceof Player caster ? caster : null, this.empowerFlags());
        }
        if (struck && this.blackFlame && this.getOwner() instanceof Player caster
                && entity instanceof LivingEntity living && !AmaterasuEvents.isBurning(living)) {
            AmaterasuEvents.ignite(level, living, caster);
        }
        if (this.getOwner() instanceof LivingEntity owner) {
            this.doEnchantDamageEffects(owner, entity);
        }

        if (entity instanceof LivingEntity living && this.canCarry(living)) {
            this.capture(living);
        } else {
            this.burst();
        }
    }

    @Override
    protected void onHit(HitResult hitResult) {
        super.onHit(hitResult);
        // Landing on a block (or on someone the disc cannot hold) just comes apart. A catch is
        // handled in onHitEntity and stays alive to be carried.
        if (hitResult.getType() == HitResult.Type.BLOCK && this.carryTicks < 0) {
            this.burst();
        }
    }

    /**
     * Coming apart: everything standing around the impact is cut and thrown, whether the disc buried
     * itself in a wall or finished with whoever it was holding. The caster and their allies are left
     * out of it - it is their own technique sitting in the middle of the blast.
     */
    private void burst() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        double radius = this.burstRadius();
        level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY(), this.getZ(),
                60, radius * 0.45d, radius * 0.3d, radius * 0.45d, 0.12d);
        level.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY(), this.getZ(),
                30, radius * 0.4d, radius * 0.25d, radius * 0.4d, 0.4d);

        Entity owner = this.getOwner();
        int burstFlags = this.empowerFlags();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(radius), this::canBurstHit)) {
            double falloff = Math.max(0.0d, 1.0d - Math.sqrt(target.distanceToSqr(this)) / radius);
            float damage = (float) (BURST_DAMAGE * this.power * this.masteryDamageMultiplier * falloff
                    * RasenganCoatings.flatMultiplier(burstFlags));
            if (damage <= 0.0f) {
                continue;
            }
            float share = (float) ((0.12f + 0.08f * this.mastery) * this.power * falloff);
            if (owner instanceof LivingEntity livingOwner) {
                target.setLastHurtByMob(livingOwner);
            }
            boolean struck = target.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.WIND_RELEASE, this, owner),
                    ScalingDamage.percentPlusFlat(target,
                            com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(
                                    owner instanceof net.minecraft.world.entity.player.Player p ? p : null, damage),
                            share));
            if (struck) {
                RasenganCoatings.applyStatuses(level, target,
                        owner instanceof Player caster ? caster : null, burstFlags);
                if (this.isSageThrow()) {
                    // Nature's field slows what it catches for two seconds. No extra damage is dealt:
                    // the empowerment is control, not a hidden damage multiplier.
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 0, false, false));
                }
                if (this.blackFlame && owner instanceof Player caster
                        && !AmaterasuEvents.isBurning(target)) {
                    AmaterasuEvents.ignite(level, target, caster);
                }
            }
            Vec3 push = target.position().subtract(this.position());
            if (push.lengthSqr() < 0.0001d) {
                push = new Vec3(0.0d, 0.0d, 1.0d);
            }
            push = push.normalize();
            if (this.isTruthThrow()) {
                // The black orbs draw what they catch back toward the centre instead of throwing it
                // clear. This replaces the outward shove, so the control reads as a separate effect
                // rather than as two pushes cancelling each other out.
                target.push(-push.x * 0.5d, 0.1d, -push.z * 0.5d);
            } else {
                push = push.scale(BURST_PUSH);
                target.push(push.x, 0.4d, push.z);
            }
            target.hurtMarked = true;
        }

        level.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 2.0f, 0.7f);
        level.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.0f, 1.7f);
        this.discard();
    }

    private boolean canBurstHit(Entity entity) {
        Entity owner = this.getOwner();
        if (entity == owner || entity == this) {
            return false;
        }
        if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
            // Hurt returns false on a creative body but the shove still applies; neither belongs in
            // a technique's own blast.
            return false;
        }
        return owner == null || !Friends.isOwnSide(owner, entity);
    }

    /** Keeps the throw's charge and empowerment when the chunk is reloaded mid-flight. */
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Power", this.power);
        tag.putFloat("Mastery", this.mastery);
        tag.putFloat("MasteryDamage", this.masteryDamageMultiplier);
        tag.putBoolean("BlackFlame", this.blackFlame);
        tag.putInt("LifeSpan", this.lifeSpan);
        tag.putInt("EmpowerFlags", this.empowerFlags());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.power = tag.contains("Power") ? tag.getFloat("Power") : 1.0f;
        this.mastery = tag.contains("Mastery") ? tag.getFloat("Mastery") : 0.0f;
        this.masteryDamageMultiplier = tag.contains("MasteryDamage") ? tag.getFloat("MasteryDamage") : 1.0f;
        this.blackFlame = tag.getBoolean("BlackFlame");
        this.lifeSpan = tag.contains("LifeSpan") ? tag.getInt("LifeSpan") : MAX_LIFE;
        if (tag.contains("EmpowerFlags")) {
            this.setEmpowerFlags(tag.getInt("EmpowerFlags"));
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected ParticleOptions getTrailParticle() {
        return ParticleTypes.CLOUD;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        // To counteract weird tracking delay
        if (this.getOwner() != null) {
            this.setYRot(this.getOwner().getYRot() - 180);
            this.yRotO = this.getYRot();
        }
        double d0 = packet.getXa();
        double d1 = packet.getYa();
        double d2 = packet.getZa();
        double d3 = Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
        if (d3 != 0.0D) {
            this.xPower = d0 / d3 * MULTIPLIER;
            this.yPower = d1 / d3 * MULTIPLIER;
            this.zPower = d2 / d3 * MULTIPLIER;
        }
    }
}
