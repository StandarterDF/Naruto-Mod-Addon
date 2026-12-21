package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.ShurikenShadowAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.projectile.ShurikenEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Turns one landing shadow shuriken of a cast into the pair of shadow clones the technique promises:
 * two blades in the air, two copies on the field.
 *
 * <p>Each blade is an ordinary shuriken with a mark on it. The blade that carries the clone mark is
 * the bearer: the moment it meets a body or a block the damage is applied here, the blade is taken
 * out of the world, and two one-health combat clones are left standing where it struck. The other
 * blade of the cast is only steel - it harms what it meets but leaves nothing behind.</p>
 *
 * <p>This split is what makes the count reliable. Both blades fly the same line a hair apart, so
 * they land on the same body in the same tick; whichever of them was left to carry the clone mark
 * would otherwise spend itself on the copy the other one had just left standing, and the pair came
 * out as one. With a single bearer there is nothing to spend the delivery on: the copies are placed
 * together, stepped apart along the caster's line of sight, in the first open spots above whatever
 * the blade stopped in - a blade buried in a wall or the ground still leaves its pair on the
 * surface rather than inside rock. A one-health copy is also given a moment of grace after it
 * appears, see {@link ShadowCloneEntity#grantSpawnGuard(int)}.</p>
 *
 * <p>The pair are hunters, not escorts: they were thrown into the fight, often a field away from
 * their caster, so they hold the ground they landed on and go after hostile bodies on their own
 * instead of following - and teleporting to - the caster like a summoned clone.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShadowShurikenEvents {

    /** Marks a blade of a cast. Both blades carry it; only the bearer also carries {@link #CLONE_TAG}. */
    public static final String BLADE_TAG = "narutomod:shadow_shuriken";

    /** Marks the one blade of a cast that leaves the pair of clones behind. */
    public static final String CLONE_TAG = "narutomod:shadow_shuriken_clone";

    /** The caster, kept as a UUID so the impact can find the body even after a reload. */
    public static final String OWNER_TAG = "narutomod:shadow_shuriken_owner";

    /** How long the pair stays, in ticks. */
    private static final int CLONE_LIFETIME = 20 * 20;

    /**
     * How long a clone left by a blade shrugs off blows. The copies are dropped straight into the
     * thick of it, one point of health strong, so a moment of grace is what keeps a landed hit from
     * turning into a clone that popped before it was seen.
     */
    private static final int SPAWN_GUARD_TICKS = 20;

    /** How far apart the two copies are stood when they appear on the same spot. */
    private static final double SPOT_OFFSET = 0.9d;

    /**
     * How far above a landing spot a copy may be lifted to find open air. A blade that stopped a
     * few blocks deep in the ground or inside a wall needs to climb that far to stand clear of it.
     */
    private static final int SEARCH_HEIGHT = 6;

    private ShadowShurikenEvents() {
    }

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ShurikenEntity shuriken) || shuriken.level().isClientSide) {
            return;
        }
        CompoundTag tags = shuriken.getPersistentData();
        if (!tags.getBoolean(BLADE_TAG)) {
            return;
        }
        if (!(shuriken.level() instanceof ServerLevel level)) {
            return;
        }

        Player caster = casterOf(shuriken);
        if (caster == null) {
            return;
        }

        boolean bearer = tags.getBoolean(CLONE_TAG);
        LivingEntity hitTarget = null;
        if (event.getRayTraceResult() instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof LivingEntity target) {
            if (!isFairTarget(caster, target)) {
                // The blade met the caster, a body on their side, or a copy another blade of the
                // same cast left standing. Nothing here may be hurt:
                event.setCanceled(true);
                if (!bearer) {
                    // Steel spends itself on the caster's own side - it is not allowed to cut a
                    // clone of theirs on the way past - but the delivery blade is never wasted this
                    // way: it keeps its mark and its pair, and flies on to where it was aimed.
                    shuriken.discard();
                }
                return;
            }
            hitTarget = target;
        }

        // Take the marks off before anything else, so a second event from the same blade cannot
        // produce a second pair.
        tags.remove(BLADE_TAG);
        tags.remove(CLONE_TAG);

        // Vanilla would handle the hit after this event; the blade is resolved here instead so it
        // can be removed cleanly and leave its copies in exactly the place it landed.
        Vec3 impact = event.getRayTraceResult().getLocation();
        if (hitTarget != null) {
            hitTarget.hurt(shuriken.damageSources().thrown(shuriken, caster),
                    (float) shuriken.getBaseDamage());
        }
        event.setCanceled(true);
        if (bearer) {
            spawnPair(level, caster, impact, hitTarget);
        }
        shuriken.discard();
    }

    /**
     * @return whether the blade may hurt this body. Anything on the caster's side is out - above
     *     all the caster's own clones, which an {@code areFriends} check alone does not catch (a
     *     clone answers to the caster's own id, and same-id pairs are never "friends").
     */
    private static boolean isFairTarget(Player caster, LivingEntity target) {
        if (target == caster || !target.isAlive()) {
            return false;
        }
        if (caster.getUUID().equals(Friends.playerId(target))) {
            return false;
        }
        return !Friends.isOwnSide(caster, target);
    }

    /** @return the player who threw the blade, or null once they have left the world. */
    private static Player casterOf(ShurikenEntity shuriken) {
        Entity owner = shuriken.getOwner();
        if (owner instanceof Player player) {
            return player;
        }
        String uuid = shuriken.getPersistentData().getString(OWNER_TAG);
        if (uuid.isEmpty()) {
            return null;
        }
        for (Player player : shuriken.level().players()) {
            if (player.getStringUUID().equals(uuid)) {
                return player;
            }
        }
        return null;
    }

    /**
     * The horizontal normal to the caster's line of sight: the direction the two copies are stepped
     * apart along, so they stand shoulder to shoulder rather than in one another.
     */
    private static Vec3 sideOf(Player caster) {
        Vec3 look = caster.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0d, look.z);
        if (flat.lengthSqr() < 1.0E-4d) {
            return new Vec3(1.0d, 0.0d, 0.0d);
        }
        return new Vec3(-flat.z, 0.0d, flat.x).normalize();
    }

    /** The pair a landed bearer leaves: one copy where it struck, its twin a step to the side. */
    private static void spawnPair(ServerLevel level, Player caster, Vec3 impact, LivingEntity target) {
        // A practised shadow shuriken leaves its copies on the field longer, like the clones of the
        // parent technique.
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        int lifetime = ninjaData == null ? CLONE_LIFETIME
                : Math.round(CLONE_LIFETIME * Mastery.durationFactor(ninjaData, ShurikenShadowAbility.ID));

        Vec3 side = sideOf(caster);
        Vec3 first = spawnClone(level, caster, impact, target, lifetime);
        spawnClone(level, caster, first.add(side.scale(SPOT_OFFSET)), target, lifetime);
    }

    /**
     * Leaves one one-health fighting copy near {@code anchor} and answers where it was put.
     *
     * <p>The anchor is only a hint: the blade can land on a face or stop inside a block, so the
     * copy is stood in the first open spot found around it. A copy is never grown out of a sibling
     * either - a spot already taken by another clone is passed over.</p>
     */
    private static Vec3 spawnClone(ServerLevel level, Player caster, Vec3 anchor, LivingEntity target,
                                   int lifetime) {
        ShadowCloneEntity clone = new ShadowCloneEntity(level, caster, lifetime, false, false);
        clone.setWorker(false);
        // A copy left by a blade is not an escort: it holds the ground it landed on and hunts
        // hostile bodies on its own instead of walking or teleporting back to its caster.
        clone.setHunter(true);
        clone.setCombatRole(com.sekwah.narutoaddon.entity.ai.CloneCombatAI.Role.HUNTER);
        clone.setHealth(1.0f);
        clone.grantSpawnGuard(SPAWN_GUARD_TICKS);
        if (target != null) {
            clone.setTarget(target);
        }

        Vec3 spot = findOpenSpot(level, clone, anchor, caster);
        clone.moveTo(spot.x, spot.y, spot.z, caster.getYRot(), 0.0f);
        if (level.addFreshEntity(clone) && caster instanceof ServerPlayer serverPlayer
                && !serverPlayer.isCreative()) {
            NarutoAdvancements.fireEvent(serverPlayer, "clone_event", "shadow_shuriken");
        }
        level.sendParticles(ParticleTypes.CLOUD, clone.getX(),
                clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                30, 0.45d, 0.55d, 0.45d, 0.02d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 1.1f);
        return spot;
    }

    /**
     * Finds open air for a copy around a landing spot: first straight at the spot, then a step to
     * either side and along the throw, each tried a few blocks up. Up is the important direction -
     * a blade that buried itself in the ground or a wall needs to come out on top of it rather than
     * be placed inside it, where it would suffocate the moment its grace ran out.
     *
     * <p>If the whole neighbourhood is solid (a blade stopped in a one-block tunnel or the face of a
     * cliff), the search steps back along the throw toward the caster, because that is the air the
     * blade just came through and is therefore open. The old fallback asked the heightmap for the
     * surface of the column, which in a cave, a dungeon or a generated dimension put the pair on the
     * roof of the world - the cast looked as if it had done nothing at all.</p>
     */
    private static Vec3 findOpenSpot(ServerLevel level, ShadowCloneEntity clone, Vec3 anchor, Player caster) {
        Vec3 side = sideOf(caster);
        Vec3 look = caster.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0.0d, look.z);
        forward = forward.lengthSqr() < 1.0E-4d ? new Vec3(0.0d, 0.0d, 1.0d) : forward.normalize();
        Vec3 towardCaster = new Vec3(caster.getX() - anchor.x, 0.0d, caster.getZ() - anchor.z);
        towardCaster = towardCaster.lengthSqr() < 1.0E-4d ? forward.scale(-1.0d) : towardCaster.normalize();

        Vec3[] around = {
                Vec3.ZERO,
                side.scale(SPOT_OFFSET),
                side.scale(-SPOT_OFFSET),
                forward.scale(SPOT_OFFSET),
                forward.scale(-SPOT_OFFSET),
                side.scale(SPOT_OFFSET * 2.0d),
                side.scale(-SPOT_OFFSET * 2.0d),
                forward.scale(SPOT_OFFSET * 2.0d),
                forward.scale(-SPOT_OFFSET * 2.0d),
                side.add(forward).normalize().scale(SPOT_OFFSET),
                side.subtract(forward).normalize().scale(SPOT_OFFSET)
        };
        for (Vec3 offset : around) {
            Vec3 base = anchor.add(offset);
            for (int dy = 0; dy <= SEARCH_HEIGHT; dy++) {
                Vec3 spot = new Vec3(base.x, base.y + dy, base.z);
                if (isOpen(level, clone, spot, caster)) {
                    return spot;
                }
            }
        }

        // Solid on every side: walk back out of the wall along the line the blade came in on.
        for (int back = 1; back <= 6; back++) {
            Vec3 base = anchor.add(towardCaster.scale(back * 0.5d));
            for (int dy = 0; dy <= SEARCH_HEIGHT; dy++) {
                Vec3 spot = new Vec3(base.x, base.y + dy, base.z);
                if (isOpen(level, clone, spot, caster)) {
                    return spot;
                }
            }
        }
        // Nothing open within reach: leave the copy at the impact point and let the spawn guard
        // push it out. Better a copy a block deep in stone for a moment than a cast that silently
        // did nothing.
        return anchor;
    }

    /** Whether the copy could stand at {@code spot}: no block in the way and no twin already there. */
    private static boolean isOpen(ServerLevel level, ShadowCloneEntity clone, Vec3 spot, Player caster) {
        clone.moveTo(spot.x, spot.y, spot.z, caster.getYRot(), 0.0f);
        if (!level.noCollision(clone, clone.getBoundingBox())) {
            return false;
        }
        return level.getEntitiesOfClass(ShadowCloneEntity.class,
                clone.getBoundingBox().inflate(0.2d, 0.1d, 0.2d)).isEmpty();
    }
}
