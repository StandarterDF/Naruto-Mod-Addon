package com.sekwah.narutoaddon.abilities.mindtransfer;

import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * What a worn body can do, and what it is.
 *
 * <p>This is the "identity" side of the transfer: a creeper body explodes, an enderman body blinks,
 * a blaze body throws fire, a zombie body simply hits things harder. The mapping is decided once,
 * when the body is taken, because by then the mob itself is out of the world and only its kind
 * remains. The right mouse button asks the server to run the trick (see {@code MindMorphClient}).</p>
 *
 * <p>Everything a player does normally - walking, jumping, hitting with the left button - is not
 * listed here on purpose: the caster is a real player entity now, so vanilla already does it, using
 * the body's attributes.</p>
 */
public final class MindBodyAbilities {

    /** What a body can do beyond hitting things. */
    public enum BodyAbility {
        NONE,
        CREEPER,
        ENDERMAN,
        GHAST,
        BLAZE,
        WITHER,
        DRAGON,
        SNOW_GOLEM,
        WITCH,
        LLAMA,
        EVOKER,
        WARDEN,
        GUARDIAN,
        SHULKER,
        RANGED
    }

    private MindBodyAbilities() {
    }

    /** Reads the body once, while the mob is still in hand. */
    public static BodyAbility of(LivingEntity body) {
        if (body instanceof Creeper) {
            return BodyAbility.CREEPER;
        }
        if (body instanceof EnderMan) {
            return BodyAbility.ENDERMAN;
        }
        if (body instanceof Ghast) {
            return BodyAbility.GHAST;
        }
        if (body instanceof Blaze) {
            return BodyAbility.BLAZE;
        }
        if (body instanceof WitherBoss) {
            return BodyAbility.WITHER;
        }
        if (body instanceof EnderDragon) {
            return BodyAbility.DRAGON;
        }
        if (body instanceof SnowGolem) {
            return BodyAbility.SNOW_GOLEM;
        }
        if (body instanceof Witch) {
            return BodyAbility.WITCH;
        }
        if (body instanceof net.minecraft.world.entity.animal.horse.Llama) {
            return BodyAbility.LLAMA;
        }
        if (body instanceof Evoker) {
            return BodyAbility.EVOKER;
        }
        if (body instanceof Warden) {
            return BodyAbility.WARDEN;
        }
        if (body instanceof Guardian) {
            return BodyAbility.GUARDIAN;
        }
        if (body instanceof Shulker) {
            return BodyAbility.SHULKER;
        }
        // A wither skeleton is a sword body, not an archer: its own wither rides on the melee hit
        // (see onMeleeHit), so the right-click must not hand it a bow.
        if (body instanceof net.minecraft.world.entity.monster.WitherSkeleton) {
            return BodyAbility.NONE;
        }
        return body instanceof RangedAttackMob ? BodyAbility.RANGED : BodyAbility.NONE;
    }

    public static void use(LivingEntity user, BodyAbility ability, String typeId) {
        Level level = user.level();
        if (level.isClientSide) {
            return;
        }
        Vec3 look = user.getViewVector(1.0f);
        switch (ability) {
            case CREEPER -> MindTransferManager.detonateBody(user);
            case ENDERMAN -> teleport(user);
            case GHAST -> shoot(user, look, 4.0d, (level0, owner, dx, dy, dz) ->
                    new LargeFireball(level0, owner, dx, dy, dz, 1), SoundEvents.GHAST_SHOOT);
            case BLAZE -> shoot(user, look, 0.6d, (level0, owner, dx, dy, dz) ->
                    new SmallFireball(level0, owner, dx, dy, dz), SoundEvents.BLAZE_SHOOT);
            case WITHER -> skull(user, look);
            case DRAGON -> shoot(user, look, 2.0d, (level0, owner, dx, dy, dz) ->
                    new DragonFireball(level0, owner, dx, dy, dz), SoundEvents.ENDER_DRAGON_SHOOT);
            case SNOW_GOLEM -> snowball(user);
            case WITCH -> potion(user, look);
            case LLAMA -> spit(user, look);
            case EVOKER -> fangs(user, look);
            case WARDEN -> sonicBoom(user);
            case GUARDIAN -> beam(user);
            case SHULKER -> bullet(user);
            case RANGED -> ranged(user, typeId);
            case NONE -> {
            }
        }
    }

    /** @return whether this body moves through the air on its own, and so needs flight. */
    public static boolean flies(LivingEntity body) {
        return body instanceof FlyingMob || body instanceof FlyingAnimal
                || body instanceof Blaze || body instanceof Vex || body instanceof Bat
                || body instanceof Allay || body instanceof WitherBoss;
    }

    /**
     * @return whether this kind of body walks up walls and ceilings the way a spider does. Read from
     *         the saved {@code EntityType} key (the mob itself is out of the world by then), so it
     *         works for both the server session and the client's morph view.
     */
    public static boolean climbsWalls(String typeId) {
        return "minecraft:spider".equals(typeId) || "minecraft:cave_spider".equals(typeId);
    }

    /**
     * @return whether this body would drown somewhere a player would not.
     *
     * <p>Asked of the body rather than listed by class: vanilla answers this per mob (fish, dolphin,
     * squid, guardian, axolotl, turtle and frog breathe under water) and the base
     * {@code LivingEntity} answers true for every undead, which is why a zombie or a skeleton body
     * was drowning as a player even though its own body never does.</p>
     */
    public static boolean breathesWater(LivingEntity body) {
        return body.canBreatheUnderwater();
    }

    /**
     * @return whether fire is this body's home. Read from the entity type, which is where vanilla
     *         keeps the flag, so the blaze, ghast, magma cube, shulker, strider, vex, warden, wither,
     *         wither skeleton, zoglin, zombified piglin and dragon are all covered at once.
     */
    public static boolean isFireProof(LivingEntity body) {
        return body.fireImmune();
    }

    /**
     * @return whether this body takes no fall damage. Vanilla decides it with the
     *         {@code #minecraft:fall_damage_immune} entity-type tag (cats, chickens, parrots, bats,
     *         slimes, shulkers and a few more), so the tag is read instead of a class list.
     */
    public static boolean fallsSafely(LivingEntity body) {
        return body.getType().is(EntityTypeTags.FALL_DAMAGE_IMMUNE);
    }

    /** The same question, from the saved type key: the client has no body entity to ask. */
    public static boolean fallsSafely(String typeId) {
        if (typeId == null || typeId.isEmpty()) {
            return false;
        }
        return EntityType.byString(typeId)
                .map(type -> type.is(EntityTypeTags.FALL_DAMAGE_IMMUNE))
                .orElse(false);
    }

    /** @return whether this body can walk on lava the way a strider does. */
    public static boolean walksOnLava(LivingEntity body) {
        return body instanceof Strider;
    }

    /** The same question, from the saved type key. */
    public static boolean walksOnLava(String typeId) {
        return "minecraft:strider".equals(typeId);
    }

    /**
     * The body's own mark left by a melee hit. Most mobs just hit harder, and the attribute copy
     * already covers that; the few whose hit carries an effect are listed here, with the same
     * durations and difficulty scaling their AI uses.
     */
    public static void onMeleeHit(Player attacker, LivingEntity victim, String typeId) {
        if (attacker.level().isClientSide || typeId == null) {
            return;
        }
        Difficulty difficulty = attacker.level().getDifficulty();
        switch (typeId) {
            case "minecraft:cave_spider" -> {
                int seconds = difficulty == Difficulty.NORMAL ? 7 : difficulty == Difficulty.HARD ? 15 : 0;
                if (seconds > 0) {
                    victim.addEffect(new MobEffectInstance(MobEffects.POISON, seconds * 20, 0), attacker);
                }
            }
            case "minecraft:bee" -> {
                int seconds = difficulty == Difficulty.NORMAL ? 10 : difficulty == Difficulty.HARD ? 18 : 0;
                if (seconds > 0) {
                    victim.addEffect(new MobEffectInstance(MobEffects.POISON, seconds * 20, 0), attacker);
                }
            }
            case "minecraft:husk" -> {
                // The husk's hunger rides on a bare hand, exactly as its own attack does.
                if (!attacker.getMainHandItem().isEmpty()) {
                    return;
                }
                int effective = (int) attacker.level()
                        .getCurrentDifficultyAt(attacker.blockPosition()).getEffectiveDifficulty();
                victim.addEffect(new MobEffectInstance(MobEffects.HUNGER, 140 * effective, 0), attacker);
            }
            case "minecraft:wither_skeleton" ->
                    victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 0), attacker);
            case "minecraft:iron_golem" -> {
                // The golem's blow throws the target up, softened by its knockback resistance.
                double resistance = victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
                double scale = Math.max(0.0d, 1.0d - resistance);
                victim.setDeltaMovement(victim.getDeltaMovement().add(0.0d, 0.4d * scale, 0.0d));
            }
            default -> {
            }
        }
    }

    /** Fires a projectile of the body's own kind from just in front of its eyes. */
    private static void shoot(LivingEntity user, Vec3 look, double offset,
                              ProjectileFactory factory, SoundEvent sound) {
        Level level = user.level();
        Vec3 spawn = user.getEyePosition().add(look.scale(offset));
        Entity projectile = factory.create(level, user, look.x, look.y, look.z);
        projectile.moveTo(spawn.x, spawn.y, spawn.z, user.getYRot(), user.getXRot());
        level.addFreshEntity(projectile);
        level.playSound(null, user.getX(), user.getY(), user.getZ(), sound,
                SoundSource.HOSTILE, 2.0f, 0.9f + user.getRandom().nextFloat() * 0.2f);
    }

    private static void skull(LivingEntity user, Vec3 look) {
        Level level = user.level();
        Vec3 spawn = user.getEyePosition().add(look.scale(2.0d));
        WitherSkull skull = new WitherSkull(level, user, look.x, look.y, look.z);
        skull.setDangerous(true);
        skull.moveTo(spawn.x, spawn.y, spawn.z, user.getYRot(), user.getXRot());
        level.addFreshEntity(skull);
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 2.0f, 0.8f);
    }

    private static void snowball(LivingEntity user) {
        Level level = user.level();
        Snowball snowball = new Snowball(level, user);
        snowball.shootFromRotation(user, user.getXRot(), user.getYRot(), 0.0f, 1.5f, 1.0f);
        level.addFreshEntity(snowball);
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.SNOW_GOLEM_SHOOT,
                SoundSource.NEUTRAL, 1.0f, 0.4f / (user.getRandom().nextFloat() * 0.4f + 0.8f));
    }

    private static void potion(LivingEntity user, Vec3 look) {
        Level level = user.level();
        ThrownPotion potion = new ThrownPotion(level, user);
        potion.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.HARMING));
        potion.setXRot(-20.0f);
        potion.shoot(look.x, look.y, look.z, 0.75f, 8.0f);
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.WITCH_THROW, SoundSource.HOSTILE, 1.0f, 0.8f);
        level.addFreshEntity(potion);
    }

    private static void spit(LivingEntity user, Vec3 look) {
        Level level = user.level();
        LlamaSpit spit = new LlamaSpit(EntityType.LLAMA_SPIT, level);
        spit.setOwner(user);
        spit.setPos(user.getX(), user.getEyeY() - 0.1d, user.getZ());
        spit.shoot(look.x, look.y, look.z, 1.5f, 10.0f);
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.LLAMA_SPIT, SoundSource.NEUTRAL, 1.0f, 1.0f);
        level.addFreshEntity(spit);
    }

    /** The evoker's row of fangs, walked out from the body along its look. */
    private static void fangs(LivingEntity user, Vec3 look) {
        Level level = user.level();
        Vec3 flat = new Vec3(look.x, 0.0d, look.z);
        if (flat.lengthSqr() < 1.0E-4) {
            return;
        }
        flat = flat.normalize();
        Vec3 origin = user.position();
        for (int step = 1; step <= 4; step++) {
            Vec3 point = origin.add(flat.scale(step));
            BlockPos below = BlockPos.containing(point.x, point.y, point.z).below();
            BlockState ground = level.getBlockState(below);
            if (!ground.isFaceSturdy(level, below, Direction.UP) || !level.isEmptyBlock(below.above())) {
                continue;
            }
            EvokerFangs fangs = new EvokerFangs(level, point.x, point.y, point.z,
                    user.getYRot() * Mth.DEG_TO_RAD, step * 2, user);
            level.addFreshEntity(fangs);
        }
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    /** The enderman's hop: to what the body is looking at, or as far as it can see. */
    private static void teleport(LivingEntity user) {
        Level level = user.level();
        Vec3 look = user.getLookAngle();
        HitResult hit = user.pick(32.0d, 0.0f, true);
        Vec3 wanted = hit.getType() == HitResult.Type.MISS
                ? user.position().add(look.scale(16.0d))
                : hit.getLocation();
        BlockPos spot = BlockPos.containing(wanted);
        while (spot.getY() > level.getMinBuildHeight() && !isSafeSpot(level, spot)) {
            spot = spot.below();
        }
        if (!isSafeSpot(level, spot)) {
            return;
        }
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0f, 1.0f);
        if (user instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
            serverPlayer.teleportTo(serverLevel, spot.getX() + 0.5d, spot.getY(), spot.getZ() + 0.5d,
                    serverPlayer.getYRot(), serverPlayer.getXRot());
        } else {
            user.teleportTo(spot.getX() + 0.5d, spot.getY(), spot.getZ() + 0.5d);
        }
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    private static boolean isSafeSpot(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())
                && below.isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** The warden's boom: a straight shockwave that hurts and throws the body in front of it. */
    private static void sonicBoom(LivingEntity user) {
        LivingEntity target = lookedAt(user, 20.0d);
        if (target == null) {
            return;
        }
        target.hurt(user.damageSources().sonicBoom(user), 10.0f);
        Vec3 push = target.position().subtract(user.position());
        if (push.lengthSqr() > 1.0E-4) {
            push = push.normalize().scale(2.5d);
            target.push(push.x, 0.5d, push.z);
        }
        user.level().playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 3.0f, 1.0f);
    }

    /** The guardian's beam, cut down to its effect: a focused hit on what the body is looking at. */
    private static void beam(LivingEntity user) {
        LivingEntity target = lookedAt(user, 16.0d);
        if (target == null) {
            return;
        }
        target.hurt(user.damageSources().mobAttack(user), 2.0f);
        user.level().playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    /** The shulker's homing bullet. */
    private static void bullet(LivingEntity user) {
        LivingEntity target = lookedAt(user, 24.0d);
        if (target == null) {
            return;
        }
        Level level = user.level();
        level.addFreshEntity(new ShulkerBullet(level, user, target, Direction.Axis.Y));
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.SHULKER_SHOOT, SoundSource.HOSTILE, 2.0f,
                0.9f + user.getRandom().nextFloat() * 0.2f);
    }

    /**
     * A ranged body's shot. The body itself is out of the world, and freshly created mobs come
     * without their bow, so the shot is made directly: an arrow, or a trident for a drowned. The
     * kinds that throw something more exotic are handled above by their own branches.
     */
    private static void ranged(LivingEntity user, String typeId) {
        LivingEntity target = lookedAt(user, 24.0d);
        Vec3 direction = target == null
                ? user.getViewVector(1.0f)
                : target.getEyePosition().subtract(user.getEyePosition()).normalize();
        Level level = user.level();
        if (typeId.contains("drowned")) {
            ThrownTrident trident = new ThrownTrident(level, user, new ItemStack(Items.TRIDENT));
            trident.shoot(direction.x, direction.y, direction.z, 1.6f, 4.0f);
            level.addFreshEntity(trident);
        } else {
            Arrow arrow = new Arrow(level, user);
            // A stray's arrow carries its frost; every other archer shoots a plain one.
            if (typeId.contains("stray")) {
                arrow.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600));
            }
            arrow.shoot(direction.x, direction.y, direction.z, 1.6f, 4.0f);
            level.addFreshEntity(arrow);
        }
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0f,
                1.0f / (user.getRandom().nextFloat() * 0.4f + 0.8f));
    }

    /** The living body in front of the user's eyes, within reach, that it is allowed to hit. */
    @Nullable
    static LivingEntity lookedAt(LivingEntity user, double reach) {
        Vec3 eye = user.getEyePosition();
        Vec3 look = user.getViewVector(1.0f).normalize();
        LivingEntity best = null;
        double bestDistance = reach;
        for (LivingEntity candidate : user.level().getEntitiesOfClass(LivingEntity.class,
                user.getBoundingBox().inflate(reach))) {
            if (candidate == user || !candidate.isAlive() || candidate.isSpectator()
                    || Friends.isOwnSide(user, candidate)) {
                continue;
            }
            if (candidate instanceof OwnableEntity ownable && user.getUUID().equals(ownable.getOwnerUUID())) {
                continue;
            }
            Vec3 to = candidate.getBoundingBox().getCenter().subtract(eye);
            double along = to.dot(look);
            if (along <= 0.0d || along > bestDistance) {
                continue;
            }
            double lateral = to.subtract(look.scale(along)).length();
            if (lateral > candidate.getBbWidth() * 0.5d + 0.6d) {
                continue;
            }
            best = candidate;
            bestDistance = along;
        }
        return best;
    }

    /** A projectile a body throws, built the way that body builds it. */
    @FunctionalInterface
    private interface ProjectileFactory {
        Entity create(Level level, LivingEntity owner, double dx, double dy, double dz);
    }
}

