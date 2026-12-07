package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChibakuTenseiEntity;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Chibaku Tensei: the Rinnegan's answer to a battlefield, shaped as a ball of its own ground.
 *
 * <p>It is channelled because the ball has to be built, and the ball grows with every seal held:
 * a tap still drops a small one, while a full hold makes a ball the size of a mountain. Holding is
 * expensive on purpose - the technique is paid for by the tick, not by the cast - so a caster is
 * always choosing between a quick, cheap ball and one that is worth standing still for. Where it
 * lands is where the caster was looking, so the seals are aimed, not dropped on the caster's own
 * feet.</p>
 *
 * <p>The ball itself is a {@link ChibakuTenseiEntity}, which climbs, pulls, shakes and finally drops
 * on its own whether the caster stays to watch or not. Nothing is ever taken out of the world: the
 * ball is drawn, not excavated. The eye has to be open for it, see {@link RinneganAbility}.</p>
 */
public class ChibakuTenseiAbility extends Ability implements Ability.Channeled, Ability.Cooldown {

    /** A held charge paid out of a full bar: a few casts per fight at most. */
    @Override
    public float masteryGain() {
        return 4.0f;
    }

    /**
     * How far a cast of this technique carries as a game event. The ball landing is heard across a
     * village.
     */
    @Override
    public int noiseRadius() {
        return 96;
    }


    /** Ticks of holding at which the ball is as big as it gets. */
    public static final int FULL_CHARGE = 160;

    /** Chakra burnt for every tick it is held. Deliberately brutal: this is not a cheap technique. */
    private static final float CHAKRA_PER_TICK = 2.0f;

    /**
     * The opening seal's share of the caster's maximum chakra: half the pool at no mastery, a
     * quarter at full. A percentage rather than a flat number, so a deep reserve pays in proportion
     * to what it can actually shape - the eye's heaviest art should empty a bar, not nibble it.
     */
    private static final float OPENING_SHARE = 0.5f;
    private static final float OPENING_SHARE_AT_FULL_MASTERY = 0.25f;

    /** What a ball that was barely held is worth, as a fraction of a fully charged one. */
    private static final float MIN_POWER = 0.2f;

    /** How far away the ground under the crosshair can be. */
    private static final double AIM_RANGE = 48.0d;

    /** How far ahead the ball is built when the caster is looking at open sky. */
    private static final double AIM_FALLBACK = 14.0d;

    /**
     * The wait after a ball is built: a full minute, halved at full mastery. Deliberately its own
     * curve rather than the shared mastery reduction - the generic one also takes the skill-tree
     * discount and the Six Paths mode's fifth, which turned the eye's heaviest art into something
     * that could be thrown again almost at once.
     */
    private static final int COOLDOWN = 60 * 20;
    private static final int COOLDOWN_AT_FULL_MASTERY = 30 * 20;

    /**
     * Set when the opening seal was really paid for. The base channel loop hands a hold it could not
     * pay for to {@code performServer} as if it had simply run out of chakra, so without this a ball
     * could be built from a refused first tick - which is exactly how the cooldown would leak.
     */
    private static final String OPENED_TAG = "narutoaddon:chibaku_opened";

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }


    /** How much of a full charge a hold of this many ticks is worth, from a tap up to a full one. */
    public static float powerFor(int ticks) {
        return MIN_POWER + (1.0f - MIN_POWER) * Mth.clamp(ticks / (float) FULL_CHARGE, 0.0f, 1.0f);
    }

    /** @return the final size and damage multiplier at the caster's current mastery. */
    public static float masteryMultiplier(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(), 1.0f, 1.15f);
    }

    /** The radius the ball a hold of this many ticks makes will reach. */
    public static float radiusFor(int ticks) {
        return ChibakuTenseiEntity.radiusFor(powerFor(ticks));
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /**
     * Registers the paid wait itself: from a minute at no mastery down to half of it at full, then
     * the skill tree's share - and nothing else, no Six Paths fifth. The generic default was
     * exactly what made the ball feel free.
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        float mastery = NarutoConfig.masteryEnabled ? Mastery.level(ninjaData, this) : 0f;
        int ticks = Math.round(COOLDOWN + (COOLDOWN_AT_FULL_MASTERY - COOLDOWN) * mastery);
        ticks = Mastery.applySkillCooldown(ninjaData, ticks);
        ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(ticks));
    }

    /** The one-off seal: this caster's own percentage of their maximum chakra, before any ticks. */
    private float openingCost(INinjaData ninjaData) {
        float mastery = NarutoConfig.masteryEnabled ? Mastery.level(ninjaData, this) : 0f;
        float share = OPENING_SHARE
                + (OPENING_SHARE_AT_FULL_MASTERY - OPENING_SHARE) * mastery;
        return Math.max(1.0f, ninjaData.getMaxChakra() * share);
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean firstTick = chargeAmount <= 0;
        if (firstTick) {
            // A new channel starts here, and until this tick is paid for there is no cast: the base
            // loop hands a refused hold to performServer as "out of chakra", so a stale open mark
            // from an earlier channel must not let a ball be built from this refusal.
            player.getPersistentData().remove(OPENED_TAG);
            // Only the first tick of a hold (and a tap) may be refused by the cooldown; a channel
            // that is already building its ball must not be interrupted by it.
            if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
                return false;
            }
        }
        if (!NarutoConfig.chibakuTenseiEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.chibaku.disabled",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!RinneganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The first tick is the seal that starts the technique; every tick after it is the ball
        // drinking the caster's chakra to grow. A tap arrives as -1, and is a first tick too.
        float cost = this.masteryCost(ninjaData, CHAKRA_PER_TICK);
        if (firstTick) {
            cost += this.openingCost(ninjaData);
        }
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 25);
        if (firstTick) {
            // The seal was paid for, so this channel is allowed to leave a ball behind when it ends.
            player.getPersistentData().putBoolean(OPENED_TAG, true);
        }
        return true;
    }

    /**
     * The ball forming at the aim point while the seals are held: a sphere of chakra that grows to
     * exactly the size the ball will be, so how long to keep holding is something the caster can
     * see rather than guess.
     */
    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        Vec3 target = this.aimPoint(level, player);
        float radius = radiusFor(ticksChanneled) * masteryMultiplier(ninjaData);
        int steps = Mth.clamp(6 + ticksChanneled / 6, 6, 28);
        for (int i = 0; i < steps; i++) {
            double theta = level.random.nextDouble() * Math.PI * 2.0d;
            double phi = Math.acos(2.0d * level.random.nextDouble() - 1.0d);
            double x = target.x + Math.sin(phi) * Math.cos(theta) * radius;
            double y = target.y + Math.abs(Math.cos(phi)) * radius * 0.7d;
            double z = target.z + Math.sin(phi) * Math.sin(theta) * radius;
            level.sendParticles(ParticleTypes.PORTAL, x, y, z, 1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        level.sendParticles(ParticleTypes.CLOUD, target.x, target.y + 0.5d, target.z,
                3, radius * 0.6d, 0.35d, radius * 0.6d, 0.02d);
        if (ticksChanneled % 10 == 0) {
            level.playSound(null, target.x, target.y, target.z,
                    SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS,
                    0.5f + radius * 0.12f, 0.35f);
        }
        if (ticksChanneled % 5 == 0) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.x, target.y + 0.5d, target.z,
                    1, radius * 0.5d, 0.2d, radius * 0.5d, 0.0d);
        }
    }

    /**
     * Builds the ball: how big it ends up is decided here from how long the seals were held, and
     * where it is built is the ground the caster was looking at. The chakra has already been paid
     * tick by tick, so letting go never costs anything on its own - a caster who spent the bar on
     * the ball still gets the ball.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // Only a channel whose opening seal was really paid for may leave a ball behind. The base
        // loop also calls this after a refused upkeep tick, so without the mark a cast the server
        // turned down (cooldown, no chakra) would still put a ball in the sky.
        boolean opened = player.getPersistentData().getBoolean(OPENED_TAG);
        player.getPersistentData().remove(OPENED_TAG);
        if (!opened) {
            return;
        }
        // The ball is the eye's own work, so the eye has to be open at the moment it is built, not
        // only when the seals went up. The base mod's hold ends by calling this after a refused
        // upkeep tick as well - it reads a refusal as "the chakra ran out" and lets the technique
        // finish with what was charged - so without this check a caster whose Rinnegan closed (or
        // who never had one to begin with) still ended up with a ball in the sky.
        if (!NarutoConfig.chibakuTenseiEnabled || !RinneganAbility.isActive(ninjaData)) {
            return;
        }
        // A tap arrives as -1, and a hold may stop a tick or two in. Both are still a cast: build
        // the smallest ball rather than returning early, which would look like the technique did
        // nothing when it was only tapped.
        int held = Math.max(0, ticksActive);
        float power = powerFor(held);
        Vec3 target = this.aimPoint(level, player);

        // The shares of the target's maximum health the ball deals, scaled with mastery: the bite
        // from 2 % up to 3 %, the landing from 6 % up to 10 %.
        float biteShare = Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(), 0.02f, 0.03f);
        float impactShare = Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(), 0.06f, 0.10f);
        ChibakuTenseiEntity ball = new ChibakuTenseiEntity(player, target.x, target.y, target.z,
                masteryMultiplier(ninjaData));
        ball.setPower(power);
        ball.setBiteShare(biteShare);
        ball.setImpactShare(impactShare);
        level.addFreshEntity(ball);
        // A ball was really built, so the wait starts here rather than at the seal: a refused or
        // cancelled channel that never made one costs only the chakra it already burnt.
        this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 2.0f, 0.4f);
        level.sendParticles(ParticleTypes.PORTAL, target.x, target.y + 0.5d, target.z,
                40, 1.0d, 0.6d, 1.0d, 0.25d);
        level.sendParticles(ParticleTypes.EXPLOSION, target.x, target.y + 0.5d, target.z,
                6, 0.8d, 0.3d, 0.8d, 0.0d);
    }

    /** The technique is mastered by holding it, not by tapping it, so the end of a cast gives nothing. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
        // Earned per tick in handleChannelling, see MASTERY_CREDIT_PER_TICK.
    }

    /**
     * The first free block above the ground under the crosshair, or a point a little ahead when the
     * caster is looking at the sky.
     */
    private Vec3 aimPoint(ServerLevel level, Player player) {
        BlockHitResult hit = Targeting.lookedAtBlock(player, AIM_RANGE);
        int x;
        int z;
        if (hit != null) {
            x = hit.getBlockPos().getX();
            z = hit.getBlockPos().getZ();
        } else {
            Vec3 ahead = player.position().add(player.getLookAngle().scale(AIM_FALLBACK));
            x = Mth.floor(ahead.x);
            z = Mth.floor(ahead.z);
        }
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new Vec3(x + 0.5d, y, z + 0.5d);
    }
}
