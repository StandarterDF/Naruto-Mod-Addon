package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChibakuTenseiEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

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
 * <p>A tap drops the classic {@link ChibakuTenseiEntity}, which climbs, pulls, shakes and finally
 * drops on its own whether the caster stays to watch or not. A hold instead gathers a solid ball
 * upward without pulling anyone, and releasing sends it to the crossed point to shatter once for
 * heavy damage. Nothing is ever taken out of the world: the ball is drawn, not excavated. The eye
 * has to be open for it, see {@link RinneganAbility}.</p>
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

    /**
     * The aim point of the channel, as it was last seen to be valid. The crosshair is free to
     * move while the seals are held, but a point that has no room above it must not move the ball
     * into stone: the last good point is kept instead, so the preview and the released ball agree.
     */
    private static final String AIM_X_TAG = "narutoaddon:chibaku_aim_x";
    private static final String AIM_Y_TAG = "narutoaddon:chibaku_aim_y";
    private static final String AIM_Z_TAG = "narutoaddon:chibaku_aim_z";

    /** Game time of the last refusal message, so holding into a wall cannot spam the action bar. */
    private static final String AIM_WARNING_TAG = "narutoaddon:chibaku_aim_warning";

    /** How often, in ticks, the action bar may repeat the "no open sky" message. */
    private static final int AIM_WARNING_INTERVAL = 20;

    /** Extra room kept around the classic ball so its drawn corner blocks do not clip walls. */
    private static final double SPACE_PADDING = 1.0d;

    /** Extra room kept around the held ball above the caster. */
    private static final double HELD_SPACE_PADDING = 0.5d;

    /**
     * Fraction of the classic ball's radius that has to be free. The ball is only a picture and
     * never breaks blocks, so requiring the whole sphere to miss every hillside refused casts in
     * ordinary open terrain; the core column and most of the ball still must fit.
     */
    private static final double CLASSIC_CORE_FRACTION = 0.6d;

    /** A press no longer than this is a tap; anything held longer is the launched hold form. */
    private static final int TAP_TICKS = 4;

    /** Entity id of the ball currently gathering in the caster's hold, if any. */
    private static final String CHARGE_ENTITY_TAG = "narutoaddon:chibaku_charge_entity";

    /** Last charge power the anchored held ball had room for. */
    private static final String CHARGE_POWER_TAG = "narutoaddon:chibaku_charge_power";

    /** Set when the opening aim only had room for the small held ball, not the classic tap ball. */
    private static final String HELD_ONLY_TAG = "narutoaddon:chibaku_held_only";

    /** Set once the growing held ball has hit terrain and must stay at its last fitting power. */
    private static final String CHARGE_BLOCKED_TAG = "narutoaddon:chibaku_charge_blocked";

    /** How far the released ball can fly to the point under the crosshair. */
    private static final double LAUNCH_RANGE = 48.0d;

    /** Average flight speed of the released ball, in blocks per tick. */
    private static final double LAUNCH_SPEED = 1.25d;

    /** Shortest and longest flight, in ticks. */
    private static final int MIN_FLIGHT_TICKS = 8;
    private static final int MAX_FLIGHT_TICKS = 60;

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

    /** The radius the classic dropping ball a press of this many ticks makes will reach. */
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
            // A new hold starts with no aim: a point left by an abandoned channel must not be
            // reused by this one.
            clearAim(player);
            discardChargingBall(player);
            player.getPersistentData().remove(CHARGE_ENTITY_TAG);
            player.getPersistentData().remove(CHARGE_POWER_TAG);
            player.getPersistentData().remove(HELD_ONLY_TAG);
            player.getPersistentData().remove(CHARGE_BLOCKED_TAG);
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
        // The ball is assembled out of the ground it is aimed at, so the whole path it sweeps has to
        // fit in free space - open sky and caves alike. Checked before the seal is paid for: a cast
        // that cannot be built must cost nothing.
        if (firstTick && player.level() instanceof ServerLevel level) {
            Vec3 aim = this.aimPoint(level, player);
            float firstPower = powerFor(0);
            float firstMastery = masteryMultiplier(ninjaData);
            boolean guaranteedTap = chargeAmount < 0;
            if (guaranteedTap) {
                // A known tap must fit the classic dropping ball before the opening seal is paid.
                if (!canBuildAt(level, aim, firstPower, firstMastery)) {
                    this.warnNoSky(player);
                    return false;
                }
                storeAim(player, aim);
            } else {
                boolean classicFits = canBuildAt(level, aim, firstPower, firstMastery);
                boolean heldFits = canBuildAbove(level, player, firstPower, firstMastery);
                if (!classicFits && !heldFits) {
                    this.warnNoSky(player);
                    return false;
                }
                if (classicFits) {
                    storeAim(player, aim);
                } else {
                    // Only the small held ball fits above the caster here; if the press ends up a
                    // tap it launches that small ball instead of charging for a cast that would
                    // then be rejected.
                    player.getPersistentData().putBoolean(HELD_ONLY_TAG, true);
                }
            }
            player.getPersistentData().putFloat(CHARGE_POWER_TAG, firstPower);
        }
        ninjaData.useChakra(cost, 25);
        if (firstTick) {
            // The seal was paid for, so this channel is allowed to leave a ball behind when it ends.
            player.getPersistentData().putBoolean(OPENED_TAG, true);
            // The opening seal feeds the eye once (the ball drinks per tick after it).
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "rinnegan"), 2.0f);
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

        float power = powerFor(ticksChanneled);
        float mastery = masteryMultiplier(ninjaData);
        ChibakuTenseiEntity chargeBall = chargingBall(player, level);
        boolean justSpawned = false;
        Vec3 target;
        float radius;
        if (chargeBall == null) {
            // Before the held ball exists, keep the classic tap point updated (it stands on the
            // aimed ground) and separately check the room a held ball needs above the caster. A
            // held ball hangs over the caster rather than over the crosshair, so flying in the
            // open never refuses the hold just because the aim crosses a hill or a slope.
            Vec3 freshAim = this.aimPoint(level, player);
            Vec3 locked = storedAim(player);
            boolean aimMoved = locked == null || freshAim.distanceToSqr(locked) > 0.25d;
            if (aimMoved || ticksChanneled <= TAP_TICKS) {
                if (canBuildAt(level, freshAim, powerFor(Math.min(ticksChanneled, TAP_TICKS)),
                        mastery)) {
                    storeAim(player, freshAim);
                }
            }
            boolean roomAbove = canBuildAbove(level, player, power, mastery);
            if (roomAbove) {
                player.getPersistentData().putFloat(CHARGE_POWER_TAG, power);
            } else if (ticksChanneled <= TAP_TICKS) {
                this.warnNoSky(player);
            }
            if (ticksChanneled >= TAP_TICKS) {
                float allowed = player.getPersistentData().getFloat(CHARGE_POWER_TAG);
                if (allowed <= 0f) {
                    allowed = power;
                }
                if (!roomAbove) {
                    power = Math.min(power, allowed);
                }
                chargeBall = buildChargingBall(level, player, ninjaData, power);
                player.getPersistentData().putInt(CHARGE_ENTITY_TAG, chargeBall.getId());
                player.getPersistentData().putFloat(CHARGE_POWER_TAG, power);
                player.getPersistentData().remove(CHARGE_BLOCKED_TAG);
                justSpawned = true;
            }
        }
        if (chargeBall != null) {
            // The ball follows the caster and grows while it fits; once a periodic check finds
            // terrain in the way it freezes at the last power that fitted. Between checks the
            // power is not clamped, so an unobstructed ball grows every tick.
            boolean blocked = player.getPersistentData().getBoolean(CHARGE_BLOCKED_TAG);
            if (!justSpawned && !blocked && ticksChanneled % 10 == 0) {
                if (canBuildAbove(level, player, power, mastery)) {
                    player.getPersistentData().putFloat(CHARGE_POWER_TAG, power);
                } else {
                    float lastGood = powerFor(Math.max(0, ticksChanneled - 1));
                    player.getPersistentData().putFloat(CHARGE_POWER_TAG, lastGood);
                    player.getPersistentData().putBoolean(CHARGE_BLOCKED_TAG, true);
                    blocked = true;
                    this.warnNoSky(player);
                }
            }
            if (blocked) {
                power = Math.min(power, player.getPersistentData().getFloat(CHARGE_POWER_TAG));
            }
            chargeBall.setPower(power);
            chargeBall.setBiteShare(Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(),
                    0.02f, 0.03f));
            chargeBall.setImpactShare(Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(),
                    0.06f, 0.10f));
            Vec3 center = chargeBall.ballCenter(0.0f);
            target = center;
            radius = chargeBall.ballRadius();
            int steps = Mth.clamp(4 + ticksChanneled / 10, 4, 18);
            for (int i = 0; i < steps; i++) {
                double theta = level.random.nextDouble() * Math.PI * 2.0d;
                double phi = Math.acos(2.0d * level.random.nextDouble() - 1.0d);
                double x = center.x + Math.sin(phi) * Math.cos(theta) * radius * 1.1d;
                double y = center.y + Math.cos(phi) * radius * 1.1d;
                double z = center.z + Math.sin(phi) * Math.sin(theta) * radius * 1.1d;
                level.sendParticles(ParticleTypes.PORTAL, x, y, z, 1, 0.0d, 0.0d, 0.0d, 0.0d);
            }
        } else {
            // Before the held ball spawns, preview above the caster where it is about to gather,
            // using the held radius rather than the wider classic one so nothing snaps at spawn.
            radius = ChibakuTenseiEntity.heldRadiusFor(power) * mastery;
            Vec3 casterPos = player.position();
            double centerY = ChibakuTenseiEntity.heldCenterY(casterPos.y, player.getBbHeight(),
                    power, radius);
            target = new Vec3(casterPos.x, centerY, casterPos.z);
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
        }
        if (ticksChanneled % 10 == 0) {
            level.playSound(null, target.x, target.y, target.z,
                    SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS,
                    0.5f + radius * 0.12f, 0.35f);
        }
        if (ticksChanneled % 5 == 0) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.x, target.y, target.z,
                    1, radius * 0.5d, 0.2d, radius * 0.5d, 0.0d);
        }
    }

    /** The held ball that is visibly gathering for this caster, or null when none exists yet. */
    @Nullable
    private static ChibakuTenseiEntity chargingBall(Player player, ServerLevel level) {
        int id = player.getPersistentData().getInt(CHARGE_ENTITY_TAG);
        if (id == 0) {
            return null;
        }
        Entity entity = level.getEntity(id);
        if (entity instanceof ChibakuTenseiEntity ball && !ball.isRemoved()
                && ball.getMode() == ChibakuTenseiEntity.MODE_CHARGING) {
            return ball;
        }
        return null;
    }

    private ChibakuTenseiEntity buildChargingBall(ServerLevel level, Player player,
                                                  INinjaData ninjaData, float power) {
        // The entity stays at the cast spot (the renderer samples the local ground from there);
        // the held ball itself hangs above the caster and is worked out from the synced owner id.
        double groundY = this.groundBelow(level, player, player.position());
        ChibakuTenseiEntity ball = new ChibakuTenseiEntity(player, player.getX(), player.getY(),
                player.getZ(), masteryMultiplier(ninjaData));
        ball.beginCharging(groundY);
        ball.setPower(power);
        ball.setBiteShare(Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(), 0.02f, 0.03f));
        ball.setImpactShare(Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(), 0.06f, 0.10f));
        level.addFreshEntity(ball);
        return ball;
    }

    /** Drops a held ball left over from an abandoned channel, if it is still alive. */
    private static void discardChargingBall(Player player) {
        int id = player.getPersistentData().getInt(CHARGE_ENTITY_TAG);
        if (id == 0 || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = level.getEntity(id);
        if (entity instanceof ChibakuTenseiEntity ball
                && ball.getMode() == ChibakuTenseiEntity.MODE_CHARGING) {
            ball.discard();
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
        // The channel fixed the aim point; read it before any early return so a refused or
        // cancelled cast cannot leave a stale point behind for the next one.
        Vec3 aim = storedAim(player);
        clearAim(player);
        // Only a channel whose opening seal was really paid for may leave a ball behind. The base
        // loop also calls this after a refused upkeep tick, so without the mark a cast the server
        // turned down (cooldown, no chakra) would still put a ball in the sky.
        boolean opened = player.getPersistentData().getBoolean(OPENED_TAG);
        player.getPersistentData().remove(OPENED_TAG);
        int chargeId = player.getPersistentData().getInt(CHARGE_ENTITY_TAG);
        player.getPersistentData().remove(CHARGE_ENTITY_TAG);
        float allowedPower = player.getPersistentData().getFloat(CHARGE_POWER_TAG);
        player.getPersistentData().remove(CHARGE_POWER_TAG);
        boolean blocked = player.getPersistentData().getBoolean(CHARGE_BLOCKED_TAG);
        player.getPersistentData().remove(CHARGE_BLOCKED_TAG);
        boolean heldOnly = player.getPersistentData().getBoolean(HELD_ONLY_TAG);
        player.getPersistentData().remove(HELD_ONLY_TAG);
        Entity chargeEntity = chargeId == 0 ? null : level.getEntity(chargeId);
        ChibakuTenseiEntity chargeBall = chargeEntity instanceof ChibakuTenseiEntity candidate
                && !candidate.isRemoved() && candidate.getMode() == ChibakuTenseiEntity.MODE_CHARGING
                ? candidate : null;
        if (!opened) {
            if (chargeBall != null) {
                chargeBall.discard();
            }
            return;
        }
        // The ball is the eye's own work, so the eye has to be open at the moment it is built, not
        // only when the seals went up. The base mod's hold ends by calling this after a refused
        // upkeep tick as well - it reads a refusal as "the chakra ran out" and lets the technique
        // finish with what was charged - so without this check a caster whose Rinnegan closed (or
        // who never had one to begin with) still ended up with a ball in the sky.
        if (!NarutoConfig.chibakuTenseiEnabled || !RinneganAbility.isActive(ninjaData)) {
            if (chargeBall != null) {
                chargeBall.discard();
            }
            return;
        }
        // A tap arrives as -1, and a hold may stop a tick or two in. Both are still a cast: build
        // the smallest ball rather than returning early, which would look like the technique did
        // nothing when it was only tapped.
        int held = Math.max(0, ticksActive);
        float power = powerFor(held);
        // Only a ball that was actually blocked by terrain is capped at its last fitting power,
        // and a tiny held-only tap is capped at the power its opening check approved; an
        // unobstructed ball keeps the full charge it grew to on the last tick.
        if (allowedPower > 0f && (blocked || (heldOnly && chargeBall == null))) {
            power = Math.min(power, allowedPower);
        }
        boolean hold = ticksActive > TAP_TICKS || chargeBall != null || heldOnly;
        if (hold) {
            float mastery = masteryMultiplier(ninjaData);
            if (chargeBall == null) {
                if (!canBuildAbove(level, player, power, mastery)) {
                    this.warnNoSky(player);
                    return;
                }
                chargeBall = buildChargingBall(level, player, ninjaData, power);
            }
            chargeBall.setPower(power);
            float launchShare = Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(),
                    0.20f, 0.30f) * power;
            chargeBall.setLaunchShare(launchShare);
            chargeBall.setBiteShare(Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(),
                    0.02f, 0.03f));
            chargeBall.setImpactShare(Mastery.scaled(ninjaData, NarutoAbilities.CHIBAKU_TENSEI.getId(),
                    0.06f, 0.10f));
            LaunchTarget launch = this.launchTarget(level, player, chargeBall.ballRadius());
            Vec3 from = chargeBall.ballCenter(0.0f);
            double distance = from.distanceTo(launch.center());
            int flightTicks = Mth.clamp((int) Math.ceil(distance / LAUNCH_SPEED),
                    MIN_FLIGHT_TICKS, MAX_FLIGHT_TICKS);
            chargeBall.launchAt(launch.center(), (float) launch.groundY(), flightTicks);
            this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 2.0f, 0.4f);
            float launchRadius = chargeBall.ballRadius();
            level.sendParticles(ParticleTypes.PORTAL, from.x, from.y, from.z,
                    36, launchRadius * 0.35d, launchRadius * 0.35d, launchRadius * 0.35d, 0.22d);
            level.sendParticles(ParticleTypes.EXPLOSION, from.x, from.y, from.z,
                    5, launchRadius * 0.2d, launchRadius * 0.2d, launchRadius * 0.2d, 0.0d);
            return;
        }
        if (aim == null) {
            // No channel ever stored one (an old hold, or a path that skipped the first tick): the
            // current crosshair is the only point left to try.
            aim = this.aimPoint(level, player);
        }
        if (!canBuildAt(level, aim, power, masteryMultiplier(ninjaData))) {
            this.warnNoSky(player);
            return;
        }
        Vec3 target = aim;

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

    /**
     * Where the released ball flies and shatters: the hostile under the crosshair first, else the
     * ground under the aimed block, else the ground at the far end of the view ray.
     */
    private LaunchTarget launchTarget(ServerLevel level, Player player, float radius) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Entity looked = Targeting.softTarget(player, LAUNCH_RANGE, e -> e instanceof LivingEntity le
                && le.isAlive() && !le.isSpectator() && !Friends.isOwnSide(player, le));
        if (looked instanceof LivingEntity target) {
            Vec3 center = target.getBoundingBox().getCenter();
            double ground = this.groundBelow(level, player, center);
            return new LaunchTarget(center, ground);
        }
        BlockHitResult hit = Targeting.lookedAtBlock(player, LAUNCH_RANGE);
        if (hit != null) {
            BlockPos landing = hit.getBlockPos().relative(hit.getDirection());
            double x = landing.getX() + 0.5d;
            double z = landing.getZ() + 0.5d;
            Vec3 from = new Vec3(x, landing.getY() + 0.5d, z);
            Vec3 down = new Vec3(x, level.getMinBuildHeight(), z);
            BlockHitResult floor = level.clip(new ClipContext(from, down,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            double baseY = landing.getY();
            if (floor.getType() == HitResult.Type.BLOCK) {
                baseY = floor.getLocation().y;
            } else {
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        Mth.floor(x), Mth.floor(z));
                if (ground > level.getMinBuildHeight()) {
                    baseY = ground;
                }
            }
            // The ball shatters when its centre reaches the ground, so it sinks a little way in
            // instead of bursting as soon as its rim touches the grass.
            Vec3 center = new Vec3(x, baseY, z);
            return new LaunchTarget(center, baseY);
        }
        Vec3 reach = eye.add(look.scale(LAUNCH_RANGE));
        int x = Mth.floor(reach.x);
        int z = Mth.floor(reach.z);
        double baseY = this.groundBelow(level, player, reach);
        Vec3 center = new Vec3(x + 0.5d, baseY, z + 0.5d);
        return new LaunchTarget(center, baseY);
    }

    /** Actual floor under a point (caves and roofs included), not the heightmap of the surface. */
    private double groundBelow(ServerLevel level, Player player, Vec3 point) {
        Vec3 from = new Vec3(point.x, point.y + 0.1d, point.z);
        Vec3 down = new Vec3(point.x, level.getMinBuildHeight(), point.z);
        BlockHitResult floor = level.clip(new ClipContext(from, down,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (floor.getType() == HitResult.Type.BLOCK) {
            return floor.getLocation().y;
        }
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(point.x), Mth.floor(point.z));
        return ground > level.getMinBuildHeight() ? ground : point.y;
    }

    private record LaunchTarget(Vec3 center, double groundY) {
    }

    /** The technique is mastered by holding it, not by tapping it, so the end of a cast gives nothing. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
        // Earned per tick in handleChannelling, see MASTERY_CREDIT_PER_TICK.
    }

    /**
     * The first free block above the ground under the crosshair, or a point a little ahead when the
     * caster is looking at the sky.
     *
     * <p>A block under the crosshair is taken as it is: the ball stands on the top of that block.
     * Reading the column height here instead used to build the ball on the top of the world at the
     * same x/z, so a cast aimed at a ledge, a cave floor or the side of a hill appeared on the
     * mountain over the caster's head. Only a cast into open sky falls back to the column ahead,
     * because there is no block to stand on.</p>
     */
    private Vec3 aimPoint(ServerLevel level, Player player) {
        BlockHitResult hit = Targeting.lookedAtBlock(player, AIM_RANGE);
        if (hit != null) {
            BlockPos pos = hit.getBlockPos();
            return new Vec3(pos.getX() + 0.5d, pos.getY() + 1.0d, pos.getZ() + 0.5d);
        }
        Vec3 ahead = player.position().add(player.getLookAngle().scale(AIM_FALLBACK));
        int x = Mth.floor(ahead.x);
        int z = Mth.floor(ahead.z);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new Vec3(x + 0.5d, y, z + 0.5d);
    }

    /**
     * Whether the ball the cast is worth can be built over {@code aim} without being assembled
     * inside terrain.
     *
     * <p>The ball is a sphere that climbs from just above the ground to its peak, so the space it
     * sweeps is a vertical capsule: every block whose distance to that climb segment is within the
     * ball's radius (plus a small padding for the drawn shell) must be free of collision blocks.
     * This no longer asks for open sky, so caves, roofed rooms and dimensions without a sky work
     * as long as the ball's own path fits; a low ceiling, a wall or the side of a hill inside that
     * path still refuses the cast. Fluids count as free space, matching the drawn, non-excavating
     * ball. The radius and climb are read from the charge being cast, so a small tap fits in a
     * tighter space than a fully held ball.</p>
     */
    private static boolean canBuildAt(ServerLevel level, Vec3 aim, float power,
                                      float masteryMultiplier) {
        BlockPos pos = BlockPos.containing(aim);
        if (pos.getY() >= level.getMaxBuildHeight() || pos.getY() < level.getMinBuildHeight()) {
            return false;
        }
        double radius = ChibakuTenseiEntity.radiusFor(power) * masteryMultiplier;
        double checkedRadius = radius * CLASSIC_CORE_FRACTION + SPACE_PADDING;
        // Same centre line as the ball in ChibakuTenseiEntity: baseY is where the ball starts
        // before its climb, peakY is the highest its centre gets at this charge.
        double baseY = aim.y + radius + 1.0d;
        double peakY = baseY + ChibakuTenseiEntity.riseFor(power);
        return hasRoom(level, aim.x, aim.z, baseY, peakY, checkedRadius);
    }

    /**
     * Whether the held ball fits where it hangs right now: the sphere around the caster's current
     * centre at this charge, not a full-size sweep from the ground up. The held ball grows and
     * climbs together, so at low charge it is small and close, and by the time it is large its
     * centre is high above the hillside; checking the full final sphere down at the start used to
     * refuse ordinary sloped terrain in the open. Flying in open air above the terrain always fits
     * here, even when the crosshair points at a hillside.
     */
    private static boolean canBuildAbove(ServerLevel level, Player caster, float power,
                                         float masteryMultiplier) {
        Vec3 pos = caster.position();
        if (Mth.floor(pos.y) >= level.getMaxBuildHeight() || Mth.floor(pos.y) < level.getMinBuildHeight()) {
            return false;
        }
        double radius = ChibakuTenseiEntity.heldRadiusFor(power) * masteryMultiplier;
        double checkedRadius = radius + HELD_SPACE_PADDING;
        double centerY = ChibakuTenseiEntity.heldCenterY(pos.y, caster.getBbHeight(),
                power, (float) radius);
        return hasRoom(level, pos.x, pos.z, centerY, centerY, checkedRadius);
    }

    /** Free-space test for a vertical capsule: radius around the segment {@code bottomY..topY}. */
    private static boolean hasRoom(ServerLevel level, double centerX, double centerZ,
                                   double bottomY, double topY, double checkedRadius) {
        double radiusSqr = checkedRadius * checkedRadius;
        int minY = Math.max(level.getMinBuildHeight(), Mth.floor(bottomY - checkedRadius));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(topY + checkedRadius));
        if (minY > maxY) {
            return true;
        }
        int minChunkX = Mth.floor(centerX - checkedRadius) >> 4;
        int maxChunkX = Mth.floor(centerX + checkedRadius) >> 4;
        int minChunkZ = Mth.floor(centerZ - checkedRadius) >> 4;
        int maxChunkZ = Mth.floor(centerZ + checkedRadius) >> 4;
        int chunksZ = maxChunkZ - minChunkZ + 1;
        LevelChunk[] chunks = new LevelChunk[(maxChunkX - minChunkX + 1) * chunksZ];
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                chunks[(cx - minChunkX) * chunksZ + (cz - minChunkZ)] = level.getChunk(cx, cz);
            }
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y++) {
            double vertical = verticalGap(y, bottomY, topY);
            double verticalSqr = vertical * vertical;
            if (verticalSqr >= radiusSqr - 1.0e-6d) {
                continue;
            }
            double horizontalSq = radiusSqr - verticalSqr - 1.0e-6d;
            double horizontal = Math.sqrt(horizontalSq);
            int x0 = Mth.floor(centerX - horizontal);
            int x1 = Mth.floor(centerX + horizontal);
            int z0 = Mth.floor(centerZ - horizontal);
            int z1 = Mth.floor(centerZ + horizontal);
            for (int x = x0; x <= x1; x++) {
                double dx = axisGap(x, centerX);
                double dxSqr = dx * dx;
                if (dxSqr >= horizontalSq) {
                    continue;
                }
                int chunkX = ((x >> 4) - minChunkX) * chunksZ;
                for (int z = z0; z <= z1; z++) {
                    double dz = axisGap(z, centerZ);
                    if (dxSqr + dz * dz >= horizontalSq) {
                        continue;
                    }
                    cursor.set(x, y, z);
                    BlockState state = chunks[chunkX + ((z >> 4) - minChunkZ)].getBlockState(cursor);
                    if (state.isAir()) {
                        continue;
                    }
                    if (!state.getCollisionShape(level, cursor).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Shortest horizontal distance from a block column to the ball's vertical axis. */
    private static double axisGap(int blockCoord, double coordinate) {
        if (coordinate < blockCoord) {
            return blockCoord - coordinate;
        }
        if (coordinate > blockCoord + 1.0d) {
            return coordinate - (blockCoord + 1.0d);
        }
        return 0.0d;
    }

    /** Shortest vertical distance from block layer {@code y..y+1} to the climb segment. */
    private static double verticalGap(int y, double baseY, double peakY) {
        double bottom = y;
        double top = y + 1.0d;
        if (top < baseY) {
            return baseY - top;
        }
        if (bottom > peakY) {
            return bottom - peakY;
        }
        return 0.0d;
    }

    /** Stores the last aim point that could host the ball, for the rest of the channel. */
    private static void storeAim(Player player, Vec3 aim) {
        CompoundTag data = player.getPersistentData();
        data.putDouble(AIM_X_TAG, aim.x);
        data.putDouble(AIM_Y_TAG, aim.y);
        data.putDouble(AIM_Z_TAG, aim.z);
    }

    /** @return the last valid aim point of this channel, or null when none was stored. */
    @Nullable
    private static Vec3 storedAim(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(AIM_X_TAG)) {
            return null;
        }
        return new Vec3(data.getDouble(AIM_X_TAG), data.getDouble(AIM_Y_TAG),
                data.getDouble(AIM_Z_TAG));
    }

    /** Drops the stored aim point, so it cannot leak into the next cast. */
    private static void clearAim(Player player) {
        CompoundTag data = player.getPersistentData();
        data.remove(AIM_X_TAG);
        data.remove(AIM_Y_TAG);
        data.remove(AIM_Z_TAG);
    }

    /** Tells the caster why the ball cannot be built, at most once per second. */
    private void warnNoSky(Player player) {
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();
        if (now - data.getLong(AIM_WARNING_TAG) < AIM_WARNING_INTERVAL) {
            return;
        }
        data.putLong(AIM_WARNING_TAG, now);
        player.displayClientMessage(Component.translatable("jutsu.fail.chibaku.nosky")
                .withStyle(ChatFormatting.RED), true);
    }
}
