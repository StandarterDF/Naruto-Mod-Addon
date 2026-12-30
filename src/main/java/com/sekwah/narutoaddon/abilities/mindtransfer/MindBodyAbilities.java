package com.sekwah.narutoaddon.abilities.mindtransfer;

import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Illusioner;
import net.minecraft.world.entity.monster.Ravager;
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
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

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
        ILLUSIONER,
        RAVAGER,
        WARDEN,
        GUARDIAN,
        SHULKER
    }

    private MindBodyAbilities() {
    }

    /**
     * Reads the body once, while the mob is still in hand.
     *
     * <p>Spell layout on the right mouse button: the plain press casts the body's first spell, the
     * press with shift held casts the second (see {@link #use}).</p>
     */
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
        if (body instanceof Illusioner) {
            return BodyAbility.ILLUSIONER;
        }
        if (body instanceof Ravager) {
            return BodyAbility.RAVAGER;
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
        // (see onMeleeHit). Archers are not listed here either: a worn bow body shoots with the
        // player's own right-click and the vanilla bow, which MindTransferManager equips.
        if (body instanceof net.minecraft.world.entity.monster.WitherSkeleton) {
            return BodyAbility.NONE;
        }
        return BodyAbility.NONE;
    }

    /**
     * The body's trick on the right mouse button.
     *
     * <p>Two spells live on one button, split by the shift key: the plain press casts the first
     * spell of the body, the press with shift held casts the second. Evoker: fangs / vex summon.
     * Illusioner: blindness / mirror. The creeper body lights its fuse on the plain press and does
     * nothing extra on the shift press.</p>
     *
     * @param sneaking whether the caster held shift when the button was pressed.
     */
    public static void use(LivingEntity user, BodyAbility ability, String typeId, boolean sneaking) {
        Level level = user.level();
        if (level.isClientSide) {
            return;
        }
        Vec3 look = user.getViewVector(1.0f);
        switch (ability) {
            case CREEPER -> {
                if (!sneaking) {
                    MindTransferManager.primeCreeperFuse(user);
                }
            }
            case ENDERMAN -> teleport(user);
            case GHAST -> shoot(user, look, 4.0d, (level0, owner, dx, dy, dz) ->
                    new LargeFireball(level0, owner, dx, dy, dz, 1), SoundEvents.GHAST_SHOOT);
            case BLAZE -> shoot(user, look, 0.6d, (level0, owner, dx, dy, dz) ->
                    new SmallFireball(level0, owner, dx, dy, dz), SoundEvents.BLAZE_SHOOT);
            case WITHER -> skull(user, look);
            case DRAGON -> shoot(user, look, 2.0d, (level0, owner, dx, dy, dz) ->
                    new DragonFireball(level0, owner, dx, dy, dz), SoundEvents.ENDER_DRAGON_SHOOT);
            case SNOW_GOLEM -> snowball(user);
            case WITCH -> potion(user);
            case LLAMA -> spit(user, look);
            case EVOKER -> {
                if (sneaking) {
                    summonVex(user);
                } else {
                    fangs(user);
                }
            }
            case ILLUSIONER -> {
                if (sneaking) {
                    mirror(user);
                } else {
                    blindness(user);
                }
            }
            case RAVAGER -> roar(user);
            case WARDEN -> sonicBoom(user);
            case GUARDIAN -> beam(user);
            case SHULKER -> bullet(user);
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
     * @return whether water and rain hurt this body (enderman, blaze, snow golem, strider).
     *         Vanilla asks {@code LivingEntity#isSensitiveToWater()} in each mob's own aiStep, which
     *         a player never runs, so the answer is captured when the body is taken.
     */
    public static boolean isWaterSensitive(LivingEntity body) {
        return body.isSensitiveToWater();
    }

    /**
     * @return whether this body burns in daylight as its own mob would: zombie-kind (including
     *         drowned and zombified piglin, but not the sun-proof husk), skeletons and phantoms.
     */
    public static boolean burnsInSunlight(LivingEntity body) {
        if (body instanceof net.minecraft.world.entity.monster.Husk) {
            return false;
        }
        return body instanceof net.minecraft.world.entity.monster.Zombie
                || body instanceof net.minecraft.world.entity.monster.AbstractSkeleton
                || body instanceof net.minecraft.world.entity.monster.Phantom;
    }

    /**
     * The vanilla {@code Mob#isSunBurnTick} check for the caster, who is a player and not a mob:
     * daytime, bright enough sky light, not covered by water/rain/powder snow, and sky visible.
     */
    public static boolean isSunBurnTick(LivingEntity entity) {
        if (entity.level().isClientSide() || !entity.level().isDay()) {
            return false;
        }
        float light = entity.getLightLevelDependentMagicValue();
        BlockPos pos = BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ());
        boolean wet = entity.isInWaterRainOrBubble()
                || entity.isInPowderSnow || entity.wasInPowderSnow;
        return light > 0.5f
                && entity.getRandom().nextFloat() * 30.0f < (light - 0.4f) * 2.0f
                && !wet
                && entity.level().canSeeSky(pos);
    }

    /**
     * @return whether this body takes no fall damage. Vanilla decides it with the
     *         {@code #minecraft:fall_damage_immune} entity-type tag (cats, chickens, parrots, bats,
     *         slimes, shulkers and a few more), so the tag is read instead of a class list. A few
     *         small flyers are immune through an empty {@code checkFallDamage} override instead of
     *         the tag (allay, bat, bee, parrot), so they are listed here as well.
     */
    public static boolean fallsSafely(LivingEntity body) {
        return body.getType().is(EntityTypeTags.FALL_DAMAGE_IMMUNE)
                || body instanceof Allay || body instanceof Bat
                || body instanceof Bee || body instanceof Parrot;
    }

    /** The same question, from the saved type key: the client has no body entity to ask. */
    public static boolean fallsSafely(String typeId) {
        if (typeId == null || typeId.isEmpty()) {
            return false;
        }
        if ("minecraft:allay".equals(typeId) || "minecraft:bat".equals(typeId)
                || "minecraft:bee".equals(typeId) || "minecraft:parrot".equals(typeId)) {
            return true;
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
     * @return whether this body is a goat, whose falls hurt 10 less
     *         ({@code Goat#calculateFallDamage} subtracts 10 from the vanilla result).
     */
    public static boolean goatBody(String typeId) {
        return "minecraft:goat".equals(typeId);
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
                igniteLikeZombie(attacker, victim);
            }
            case "minecraft:zombie", "minecraft:drowned", "minecraft:zombie_villager",
                 "minecraft:zombified_piglin" -> igniteLikeZombie(attacker, victim);
            case "minecraft:wither_skeleton" ->
                    victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 0), attacker);
            case "minecraft:iron_golem" -> {
                // The golem's blow throws the target up, softened by its knockback resistance.
                var knockback = victim.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
                double resistance = knockback == null ? 0.0d : knockback.getValue();
                double scale = Math.max(0.0d, 1.0d - resistance);
                victim.setDeltaMovement(victim.getDeltaMovement().add(0.0d, 0.4d * scale, 0.0d));
            }
            case "minecraft:hoglin", "minecraft:zoglin" -> throwTarget(attacker, victim);
            default -> {
            }
        }
    }

    /**
     * The zombie family sets its target alight with a bare-handed burning blow, with the vanilla
     * chance and the vanilla difficulty scaling ({@code Zombie#doHurtTarget}).
     */
    private static void igniteLikeZombie(Player attacker, LivingEntity victim) {
        if (attacker.getMainHandItem().isEmpty() && attacker.isOnFire() && !victim.fireImmune()) {
            float difficulty = attacker.level()
                    .getCurrentDifficultyAt(attacker.blockPosition()).getEffectiveDifficulty();
            if (attacker.getRandom().nextFloat() < difficulty * 0.3f) {
                victim.setSecondsOnFire(2 * (int) difficulty);
            }
        }
    }

    /**
     * The hoglin and zoglin throw what they hit, an exact copy of {@code HoglinBase#throwTarget}:
     * the blow's knockback minus the target's resistance, spread over a random yaw and height.
     */
    private static void throwTarget(LivingEntity attacker, LivingEntity victim) {
        double knockback = attacker.getAttributeValue(Attributes.ATTACK_KNOCKBACK);
        double resistance = victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        double strength = knockback - resistance;
        if (strength <= 0.0) {
            return;
        }
        double dx = victim.getX() - attacker.getX();
        double dz = victim.getZ() - attacker.getZ();
        float yaw = attacker.level().getRandom().nextInt(21) - 10;
        double spread = strength * (attacker.level().getRandom().nextFloat() * 0.5f + 0.2f);
        Vec3 push = new Vec3(dx, 0.0, dz).normalize().scale(spread).yRot(yaw);
        double lift = strength * attacker.level().getRandom().nextFloat() * 0.5;
        victim.push(push.x, lift, push.z);
        victim.hurtMarked = true;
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

    /**
     * The witch's throw, an exact port of {@code Witch#performRangedAttack}: the potion is picked
     * against the target's state, and the lead and the arc are the vanilla ones. Without a target
     * the body still throws a harming potion straight ahead, the fallback this body has always had.
     */
    private static void potion(LivingEntity user) {
        Level level = user.level();
        LivingEntity target = lookedAt(user, 16.0d);
        Potion chosen = Potions.HARMING;
        double dx;
        double dy;
        double dz;
        double dist;
        if (target != null) {
            Vec3 delta = target.getDeltaMovement();
            dx = target.getX() + delta.x - user.getX();
            dy = target.getEyeY() - 1.1f - user.getY();
            dz = target.getZ() + delta.z - user.getZ();
            dist = Math.sqrt(dx * dx + dz * dz);
            if (target instanceof Raider) {
                // The witch heals raiders it is asked to help; the vanilla target reset has no
                // meaning for a player caster, who keeps no AI target.
                chosen = target.getHealth() <= 4.0f ? Potions.HEALING : Potions.REGENERATION;
            } else if (dist >= 8.0d && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
                chosen = Potions.SLOWNESS;
            } else if (target.getHealth() >= 8.0f && !target.hasEffect(MobEffects.POISON)) {
                chosen = Potions.POISON;
            } else if (dist <= 3.0d && !target.hasEffect(MobEffects.WEAKNESS)
                    && user.getRandom().nextFloat() < 0.25f) {
                chosen = Potions.WEAKNESS;
            }
        } else {
            Vec3 look = user.getViewVector(1.0f);
            dx = look.x;
            dy = look.y;
            dz = look.z;
            dist = 0.0d;
        }
        ThrownPotion thrown = new ThrownPotion(level, user);
        thrown.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), chosen));
        thrown.setXRot(thrown.getXRot() + 20.0f);
        thrown.shoot(dx, dy + dist * 0.2d, dz, 0.75f, 8.0f);
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.WITCH_THROW,
                SoundSource.HOSTILE, 1.0f, 0.8f + user.getRandom().nextFloat() * 0.4f);
        level.addFreshEntity(thrown);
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

    /**
     * The evoker's fangs, an exact port of {@code Evoker.EvokerAttackSpellGoal#performSpellCasting}
     * and its {@code createSpellEntity}: close to the target the fangs ring it in two circles,
     * further away they walk a line out along the aim, and each fang walks down to the first
     * sturdy face before it is spawned. With no entity in reach the aim point stands in for the
     * target, as the vanilla goal would aim at whatever the caster looks at.
     */
    private static void fangs(LivingEntity user) {
        LivingEntity target = lookedAt(user, 16.0d);
        Vec3 point;
        if (target != null) {
            point = target.position();
        } else {
            HitResult hit = user.pick(16.0d, 1.0f, false);
            point = hit.getType() == HitResult.Type.MISS
                    ? user.getEyePosition().add(user.getViewVector(1.0f).scale(16.0d))
                    : hit.getLocation();
        }
        double d0 = Math.min(point.y, user.getY());
        double d1 = Math.max(point.y, user.getY()) + 1.0;
        float f = (float) Mth.atan2(point.z - user.getZ(), point.x - user.getX());
        if (target != null && user.distanceToSqr(target) < 9.0d) {
            for (int i = 0; i < 5; i++) {
                float f1 = f + i * (float) Math.PI * 0.4F;
                createSpellEntity(user, user.getX() + Mth.cos(f1) * 1.5d, user.getZ() + Mth.sin(f1) * 1.5d,
                        d0, d1, f1, 0);
            }
            for (int k = 0; k < 8; k++) {
                float f2 = f + k * (float) Math.PI * 2.0F / 8.0F + (float) (Math.PI * 2.0 / 5.0);
                createSpellEntity(user, user.getX() + Mth.cos(f2) * 2.5d, user.getZ() + Mth.sin(f2) * 2.5d,
                        d0, d1, f2, 3);
            }
        } else {
            for (int l = 0; l < 16; l++) {
                double d2 = 1.25 * (l + 1);
                createSpellEntity(user, user.getX() + Mth.cos(f) * d2, user.getZ() + Mth.sin(f) * d2,
                        d0, d1, f, l);
            }
        }
        playCastSound(user, SoundEvents.EVOKER_PREPARE_ATTACK, SoundEvents.EVOKER_CAST_SPELL);
    }

    /**
     * The vanilla {@code createSpellEntity} ground search: walk down from the aim height until a
     * sturdy face is found, then spawn the fangs on top of it, raised by the collision shape of
     * whatever filled the spot.
     */
    private static void createSpellEntity(LivingEntity user, double x, double z, double d0, double d1,
                                          float angle, int delay) {
        Level level = user.level();
        BlockPos pos = BlockPos.containing(x, d1, z);
        boolean found = false;
        double topY = 0.0d;
        do {
            BlockPos below = pos.below();
            if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                if (!level.isEmptyBlock(pos)) {
                    VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
                    if (!shape.isEmpty()) {
                        topY = shape.max(Direction.Axis.Y);
                    }
                }
                found = true;
                break;
            }
            pos = pos.below();
        } while (pos.getY() >= Mth.floor(d0) - 1);
        if (found) {
            level.addFreshEntity(new EvokerFangs(level, x, pos.getY() + topY, z, angle, delay, user));
        }
    }

    /**
     * The evoker's vex summon, {@code Evoker.EvokerSummonSpellGoal#performSpellCasting}: three vex
     * around the caster with the vanilla limited life. The vanilla owner is the evoker itself, but
     * {@code Vex#setOwner} only accepts a {@code Mob}, so a player caster cannot be recorded and
     * the vex are summoned ownerless.
     */
    private static void summonVex(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        for (int i = 0; i < 3; i++) {
            BlockPos pos = user.blockPosition().offset(-2 + user.getRandom().nextInt(5), 1,
                    -2 + user.getRandom().nextInt(5));
            Vex vex = EntityType.VEX.create(user.level());
            if (vex != null) {
                vex.moveTo(pos, 0.0f, 0.0f);
                vex.finalizeSpawn(serverLevel, user.level().getCurrentDifficultyAt(pos),
                        MobSpawnType.MOB_SUMMONED, null, null);
                vex.setBoundOrigin(pos);
                vex.setLimitedLife(20 * (30 + user.getRandom().nextInt(90)));
                serverLevel.addFreshEntityWithPassengers(vex);
            }
        }
        playCastSound(user, SoundEvents.EVOKER_PREPARE_SUMMON, SoundEvents.EVOKER_CAST_SPELL);
    }

    /**
     * The illusioner's blindness, {@code Illusioner.IllusionerBlindnessSpellGoal}: 400 ticks of
     * blindness on what the body looks at. Without a target the spell never starts, as in vanilla.
     */
    private static void blindness(LivingEntity user) {
        LivingEntity target = lookedAt(user, 16.0d);
        if (target == null) {
            return;
        }
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 400), user);
        playCastSound(user, SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, SoundEvents.ILLUSIONER_CAST_SPELL);
    }

    /**
     * The illusioner's mirror, {@code Illusioner.IllusionerMirrorSpellGoal}: 1200 ticks of
     * invisibility on the caster, and the vanilla rule that it cannot be cast while already
     * invisible. The four client-side illusions of the vanilla mob are not reproduced: they live
     * in the illusioner's own renderer, which a player never uses.
     */
    private static void mirror(LivingEntity user) {
        if (user.hasEffect(MobEffects.INVISIBILITY)) {
            return;
        }
        user.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 1200));
        playCastSound(user, SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundEvents.ILLUSIONER_CAST_SPELL);
    }

    /**
     * The ravager's roar, {@code Ravager#roar}: everything within four blocks is hurt for 6 and
     * thrown hard, illagers only feel the push, and the poof cloud is the vanilla one. Friends and
     * the caster's own pets are left alone, as everywhere else in the transfer.
     */
    private static void roar(LivingEntity user) {
        Level level = user.level();
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                user.getBoundingBox().inflate(4.0d))) {
            if (candidate == user || !candidate.isAlive() || candidate instanceof Ravager
                    || Friends.isOwnSide(user, candidate)
                    || (candidate instanceof OwnableEntity ownable
                        && user.getUUID().equals(ownable.getOwnerUUID()))) {
                continue;
            }
            if (!(candidate instanceof AbstractIllager)) {
                candidate.hurt(user.damageSources().mobAttack(user), 6.0f);
            }
            double dx = candidate.getX() - user.getX();
            double dz = candidate.getZ() - user.getZ();
            double d2 = Math.max(dx * dx + dz * dz, 0.001d);
            candidate.push(dx / d2 * 4.0d, 0.2d, dz / d2 * 4.0d);
        }
        Vec3 center = user.getBoundingBox().getCenter();
        for (int i = 0; i < 40; i++) {
            level.addParticle(ParticleTypes.POOF, center.x, center.y, center.z,
                    user.getRandom().nextGaussian() * 0.2d,
                    user.getRandom().nextGaussian() * 0.2d,
                    user.getRandom().nextGaussian() * 0.2d);
        }
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.RAVAGER_ROAR,
                SoundSource.HOSTILE, 1.0f, 1.0f);
        user.gameEvent(GameEvent.ENTITY_ROAR);
    }

    /**
     * The prepare and cast sounds of one vanilla spell cycle ({@code SpellcasterUseSpellGoal}):
     * the warmup of the AI cast is compressed into a single press, so both sounds play together.
     */
    private static void playCastSound(LivingEntity user, SoundEvent prepare, SoundEvent cast) {
        Level level = user.level();
        level.playSound(null, user.getX(), user.getY(), user.getZ(), prepare,
                SoundSource.HOSTILE, 1.0f, 1.0f);
        level.playSound(null, user.getX(), user.getY(), user.getZ(), cast,
                SoundSource.HOSTILE, 1.0f, 1.0f);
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

    /**
     * The warden's boom: a straight shockwave that hurts and throws the body in front of it.
     * Vanilla reaches 15 blocks across and 20 up, deals 10, and scales the push down by the
     * target's knockback resistance ({@code warden/SonicBoom}).
     */
    private static void sonicBoom(LivingEntity user) {
        LivingEntity target = lookedAt(user, 20.0d);
        if (target == null || !user.closerThan(target, 15.0d, 20.0d)) {
            return;
        }
        target.hurt(user.damageSources().sonicBoom(user), 10.0f);
        Vec3 push = target.getEyePosition().subtract(user.position().add(0.0d, 1.6d, 0.0d));
        if (push.lengthSqr() > 1.0E-4) {
            push = push.normalize();
            double resistance = target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            double horizontal = 2.5d * (1.0d - resistance);
            double vertical = 0.5d * (1.0d - resistance);
            target.push(push.x * horizontal, push.y * vertical, push.z * horizontal);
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

