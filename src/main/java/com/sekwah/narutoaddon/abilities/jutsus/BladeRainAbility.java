package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.projectile.ShurikenEntity;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The scroll of blades: one seal unrolls into a patch of falling steel.
 *
 * <p>Blades are drawn out of the air above the caster and dropped over a wide disc centred on the
 * caster - not in a tidy ring, but scattered evenly across it, the way a real volley of thrown steel
 * would fall. Whatever body is standing in the disc is aimed at directly; open ground is covered at
 * random, so the technique is useful even when the caster cannot see a target. The look direction
 * does not matter: the rain falls around the caster, not in front of them.</p>
 *
 * <p>It can be held: a tap drops one small volley, and keeping the seal open keeps the rain falling
 * for as long as the chakra lasts. Any single blade still only carries what a thrown blade carries -
 * the scroll buys reach across a crowd, not a heavier hit - so it is aimed at unarmoured bodies and
 * open ground, never at walls.</p>
 *
 * <p>The blades are real projectiles, so they fall, are stopped by terrain and can be dodged. They
 * are deliberately not pickable up: a technique that hands its steel back to the caster would be a
 * source of ammunition rather than a technique.</p>
 */
public class BladeRainAbility extends Ability implements Ability.Channeled {

    /** V C V C B B - the summoning keys of the guardian, with the last two turned. */
    public static final long COMBO = 1122L;

    public static final ResourceLocation ID = new ResourceLocation("narutomod", "blade_rain");

    /**
     * Chakra for a tap, and chakra burnt for every tick the rain is kept up.
     *
     * <p>The rain is a wide, sustained barrage, not a single throw, and the first numbers made it
     * nearly free to hold: 10 chakra a second meant it could be left running forever. Four times
     * that is a real drain without turning the technique into a two-second stunt - a master with
     * mastery discounts still pays about 24 chakra a second for a full circle of steel.</p>
     */
    private static final float TAP_COST = 100.0f;
    private static final float PER_TICK = 2.0f;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** How wide the disc around the caster is: it grows with mastery. */
    private static final double SPREAD_MIN = 5.0d;
    private static final double SPREAD_MAX = 11.0d;

    /** How high above the aim point the blades appear, and how much that height varies. */
    private static final double DROP_HEIGHT = 10.0d;
    private static final double DROP_HEIGHT_JITTER = 3.0d;

    /**
     * Blades in a tap and blades per held volley, from untrained to mastered. A novice throws a
     * handful over a small area; a master fills a wide circle with every beat. The numbers are three
     * times the first pass: the rain is meant to look like a rain.
     */
    private static final int TAP_BLADES_MIN = 15;
    private static final int TAP_BLADES_MAX = 42;
    private static final int VOLLEY_BLADES_MIN = 6;
    private static final int VOLLEY_BLADES_MAX = 18;
    /** One volley every half second: the blades live ten seconds, so the field fills without the
     *  server having to tick a new blade every other tick. */
    private static final int VOLLEY_INTERVAL = 10;

    /**
     * What one blade is worth. Vanilla works a projectile's damage out from its speed times its base
     * damage, so the base is set to this divided by {@link #SPEED} to land on it at launch.
     */
    private static final double DAMAGE = 4.0d;

    /** Launch speed, in blocks per tick. */
    private static final float SPEED = 3.0f;

    /** How much the fall is spread rather than aimed. */
    private static final float INACCURACY = 0.6f;

    /** How close to a body a blade has to land to count as aimed at it. */
    private static final double TARGET_PADDING = 0.6d;

    /** A volley of steel is heard. */
    private static final int NOISE_RADIUS = 16;

    /** Mastery earned per held volley, in cast-equivalents. */
    private static final float VOLLEY_CREDIT = 0.05f;

    @Override
    public int noiseRadius() {
        return NOISE_RADIUS;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float cost = this.masteryCost(ninjaData, chargeAmount < 0 ? TAP_COST : PER_TICK);
        if (ninjaData.getChakra() < cost) {
            if (chargeAmount == 0) {
                player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    /** A tap drops one volley; a held seal drops one every {@link #VOLLEY_INTERVAL} ticks. */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A tap is a below-minimum channel and arrives here with -1; the release of a hold has
        // already done its work tick by tick.
        if (ticksActive < 0 && player.level() instanceof ServerLevel level) {
            float mastery = this.masteryLevel(ninjaData);
            volley(level, player, scale(TAP_BLADES_MIN, TAP_BLADES_MAX, mastery), spread(mastery));
        }
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (ticksChanneled == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0f, 0.9f);
        }
        if (ticksChanneled % VOLLEY_INTERVAL == 0) {
            float mastery = this.masteryLevel(ninjaData);
            volley(level, player, scale(VOLLEY_BLADES_MIN, VOLLEY_BLADES_MAX, mastery), spread(mastery));
            this.recordMasteryCredit(player, ninjaData, VOLLEY_CREDIT);
        }
    }

    /** Blades in a volley at this mastery. */
    private static int scale(int min, int max, float mastery) {
        return Math.round(min + (max - min) * Mth.clamp(mastery, 0.0f, 1.0f));
    }

    /** Radius of the disc at this mastery. */
    private static double spread(float mastery) {
        return SPREAD_MIN + (SPREAD_MAX - SPREAD_MIN) * Mth.clamp(mastery, 0.0f, 1.0f);
    }

    /** A rain is trained by raining, not by opening the scroll. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /**
     * Drops {@code count} blades over a disc of radius {@code spread} centred on the caster. Bodies
     * standing in the disc are aimed at directly; the rest of the disc is covered at random, so the
     * volley still lands around the caster when there is nothing to hit. The look direction plays no
     * part at all: the rain is the caster's own area, not a cone in front of them.
     */
    private void volley(ServerLevel level, Player player, int count, double spread) {
        Vec3 centre = player.position();
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
                new AABB(centre, centre).inflate(spread, 6.0d, spread),
                target -> canStrike(player, target));
        RandomSource random = player.getRandom();

        for (int i = 0; i < count; i++) {
            Vec3 aim;
            if (!targets.isEmpty() && random.nextFloat() < 0.6f) {
                LivingEntity target = targets.get(random.nextInt(targets.size()));
                double half = Math.max(0.2d, target.getBbWidth() * 0.5d);
                aim = target.position()
                        .add(between(random, -half, half),
                                target.getBbHeight() * between(random, 0.15d, 0.9d),
                                between(random, -half, half));
            } else {
                // Uniform over the disc, not a ring: the radius is square-rooted so every square
                // block of the area gets the same chance and the middle is not left empty.
                double radius = spread * Math.sqrt(random.nextDouble());
                double angle = random.nextDouble() * Math.PI * 2.0d;
                aim = centre.add(Math.cos(angle) * radius, 0.0d, Math.sin(angle) * radius);
            }

            Vec3 spawn = aim.add(between(random, -1.5d, 1.5d),
                    DROP_HEIGHT + between(random, 0.0d, DROP_HEIGHT_JITTER),
                    between(random, -1.5d, 1.5d));
            Vec3 direction = aim.subtract(spawn);
            if (direction.lengthSqr() < 1.0E-4d) {
                continue;
            }
            direction = direction.normalize();

            ShurikenEntity blade = new ShurikenEntity(level, player);
            blade.setBaseDamage(DAMAGE / SPEED);
            blade.setKnockback(0);
            // A thrown blade that could be walked over and picked up would make the scroll a source
            // of ammunition; the steel is chakra-shaped and gone once it lands.
            blade.pickup = AbstractArrow.Pickup.DISALLOWED;
            // The rain leaves hundreds of blades: each fades a second after it lands, and never
            // hurts the caster it was called by.
            blade.markTechniqueBlade();
            blade.setFadeAfterTicks(ShurikenEntity.RAIN_LIFETIME);
            blade.setPos(spawn.x, spawn.y, spawn.z);
            blade.shoot(direction.x, direction.y, direction.z, SPEED, INACCURACY);
            level.addFreshEntity(blade);
        }
    }

    /** Anything alive that is not the caster, their allies and their friends. */
    private static boolean canStrike(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        return !target.isAlliedTo(caster) && !Friends.areFriends(caster, target);
    }

    /** A uniform value between {@code min} and {@code max}. */
    private static double between(RandomSource random, double min, double max) {
        return min + random.nextDouble() * (max - min);
    }
}
