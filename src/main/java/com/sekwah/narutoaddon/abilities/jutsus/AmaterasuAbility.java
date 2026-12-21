package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.BreathCone;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.util.FireIgnition;
import com.sekwah.narutoaddon.util.GroundCooking;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Amaterasu: the black flame that is willed onto a target rather than thrown at it.
 *
 * <p>Cast through an open Sharingan, it fixes on the creature the caster is looking at and sets it
 * burning with a fire that is not fire. The flame does not care about water, rain or a fire
 * resistance potion, because it is not burning the body - it is a chakra fire that gnaws at it for
 * six to fourteen minutes (lerped by mastery) and then goes out on its own. See {@link AmaterasuEvents}
 * for the burn itself.</p>
 *
 * <p>The price is deliberately steep: one cast is meant to be a decision, not a rotation. The black
 * flame is not a thrown fire but a bonfire's worth of chakra forced onto a body, so it burns a large
 * part of the bar at once. The breath is different: it is held, paid per tick, and has no cooldown
 * of its own, because a breath is a stance, not a shot. Only the tap that fixes the flame on a single
 * body from afar spends the eye for a while. While channelling it heats only the furnace the caster
 * is looking at (and primes TNT under the crosshair): that single furnace is stoked far past vanilla
 * speed, and with real fuel it is bellows-driven at twice that pace, burning the fuel twice as fast.
 * A modded furnace with a block
 * entity of its own is driven by ticking it several times per level tick instead, so its progress
 * and its own fuel burn both run faster. The held cone is also a fire for anything it covers: items
 * lying on the ground melt one by one, three a second at the first rank and ten at full mastery, and
 * unlike the fire breath it does not care whether they are food. Like every power built on an eye it
 * refuses to cast without the eye open.</p>
 */
public class AmaterasuAbility extends Ability implements Ability.Cooldown, Ability.Channeled {

    /** Black fire is loud in the chakra sense; it carries as far as a shout. */
    @Override
    public int noiseRadius() {
        return 12;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "amaterasu");

    /** How far down the look ray the flame can be fixed. Walls stop it, as they stop every eye. */
    private static final double RANGE = 24.0d;

    /** Chakra for one tap, and how long the eye needs before it can do it again. The breath is free
     * of this: it is a held technique and has no cooldown of its own. */
    private static final float COST = 150.0f;
    private static final int COOLDOWN = 400;

    /**
     * The held cone is a fire too: it melts what lies on the ground a piece at a time. The pace is
     * three items a second from the first rank and ten at full mastery, and the budget is fractional
     * so the output is spread across the pulses instead of arriving as one lump.
     */
    private static final int SMELT_INTERVAL = 10;
    private static final float COOK_RATE_MIN = 3.0f;
    private static final float COOK_RATE_MAX = 10.0f;

    /** The cone the black flame fills while held, and each caster's cooking budget across pulses. */
    private static final double COOK_CONE_COS = 0.7d;
    private static final Map<Player, Double> COOK_BUDGET = new WeakHashMap<>();

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /**
     * A tap spends the eye and starts the cooldown; the held breath is a stance of its own and is
     * paid tick by tick, so a cooldown left over from a tap must not lock the hold out. The first
     * upkeep tick still checks the Sharingan.
     */
    @Override
    public boolean canStartChannel(Player player, INinjaData ninjaData) {
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // Only the tap spends the eye. A held breath is its own stance and is paid tick by tick,
        // so a cooldown left over from a tap must not lock it out.
        if (chargeAmount < 0 && this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        if (!NarutoConfig.sharinganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // A tap (chargeAmount < 0) needs a target; a held breath does not. TNT under the crosshair
        // counts as a target too: the black flame can be fixed onto a charge just like onto a body.
        LivingEntity aimed = null;
        if (chargeAmount < 0 && Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity) instanceof LivingEntity living) {
            aimed = living;
        }
        boolean aimedExplosive = false;
        if (chargeAmount < 0 && aimed == null) {
            BlockHitResult aimedBlock = Targeting.lookedAtBlock(player, 8.0d);
            aimedExplosive = aimedBlock != null
                    && FireIgnition.isIgnitableExplosive(player.level().getBlockState(aimedBlock.getBlockPos()));
        }
        if (chargeAmount < 0 && aimed == null && !aimedExplosive) {
            player.displayClientMessage(Component.translatable("jutsu.fail.amaterasu.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // A friend is not a target, and the eye must not spend its chakra finding that out on the
        // next tick. The same rule is repeated in performServer as the server-side net.
        if (aimed != null && Friends.isOwnSide(player, aimed)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.friend")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float baseCost;
        if (chargeAmount < 0) {
            baseCost = COST;
        } else {
            baseCost = 2.0f;
        }
        float cost = this.masteryCost(ninjaData, baseCost);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        // A successful activation feeds the eye's fatigue once: the tap is the priced cast (150),
        // the held breath opens its stance on the first tick (2 per tick). Neither repeats per tick.
        if (chargeAmount < 0) {
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 5.0f);
        } else if (chargeAmount == 0) {
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 0.5f);
        }
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (ticksChanneled == 0) {
            level.playSound(null, player, net.minecraft.sounds.SoundEvents.BLAZE_SHOOT,
                    net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 0.8f);
            COOK_BUDGET.remove(player);
        }
        // Visual black-flame beam: a solid stream from the eye that dies on the first block. The
        // stream used to be drawn out to the full 24 blocks regardless, so it painted over walls and
        // looked like it had reached whatever stood behind them.
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        BlockHitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double reach = wall.getType() == HitResult.Type.MISS
                ? RANGE
                : Math.max(0.0d, wall.getLocation().distanceTo(eye));

        for (double dist = 0.5d; dist <= reach; dist += 0.5d) {
            double progress = dist / RANGE;
            double spread = 0.05d + 0.25d * progress;
            Vec3 point = eye.add(look.scale(dist));
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, point.x, point.y, point.z,
                    2, spread, spread, spread, 0.01d);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, point.x, point.y, point.z,
                    1, spread, spread, spread, 0.01d);
        }
        if (ticksChanneled % 10 == 0) {
            // The cone is only as long as the stream before the wall: what stands behind the block
            // the flame is eating into is out of its reach, even when it lies inside the cone angle.
            for (LivingEntity target : BreathCone.entities(level, player, reach, 0.7d)) {
                if (target == player || target.isSpectator() || !target.isAlive()) {
                    continue;
                }
                if (target instanceof Player other && other.isCreative()) {
                    continue;
                }
                if (Friends.isOwnSide(player, target)) {
                    continue;
                }
                if (!canSee(level, player, eye, target)) {
                    continue;
                }
                AmaterasuEvents.ignite(level, target, player);
            }
            net.minecraft.world.phys.BlockHitResult hit1 = Targeting.lookedAtBlock(player, 8.0d);
            if (hit1 != null) {
                BlockPos aimedPos = hit1.getBlockPos();
                AmaterasuEvents.heatFurnace(level, aimedPos, Mastery.level(ninjaData, this));
                FireIgnition.igniteExplosiveBlock(level, aimedPos, player);
                FireIgnition.igniteCandleOrCampfire(level, aimedPos, level.getBlockState(aimedPos));
            }
            igniteSensitiveEntities(level, player, reach, eye, look);
            cookDroppedItems(level, player, reach, Mastery.level(ninjaData, this));
        }
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
    }

    /**
     * Melts what the black cone covers, one piece at a time. Unlike the fire breath, which only
     * browns a meal, this is a furnace's worth of heat: ore becomes an ingot, sand becomes glass,
     * clay becomes brick. The pace is three items a second at the first rank, ten at full mastery,
     * and the leftover fraction is carried between pulses so the output streams out instead of
     * arriving as one lump.
     */
    private static void cookDroppedItems(ServerLevel level, Player player, double reach, float mastery) {
        float rate = Mth.lerp(mastery, COOK_RATE_MIN, COOK_RATE_MAX);
        double perPass = rate * SMELT_INTERVAL / 20.0d;
        double budget = GroundCooking.accrue(COOK_BUDGET.getOrDefault(player, 0.0d), perPass);
        int allowance = (int) Math.floor(budget);
        if (allowance <= 0) {
            COOK_BUDGET.put(player, budget);
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 centre = eye.add(look.scale(reach * 0.5d));
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class,
                new AABB(centre, centre).inflate(reach),
                entity -> entity.isAlive() && !entity.getItem().isEmpty()
                        && BreathCone.inJet(eye, look, entity.position(), reach, COOK_CONE_COS));
        int cooked = GroundCooking.cook(level, items, allowance, false);
        COOK_BUDGET.put(player, budget - cooked);
        if (cooked > 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, 1.2f);
        }
    }

    /**
     * Sets off TNT minecarts, paper bombs and seal traps caught in the black cone. The same cone and
     * line-of-sight rules as for living targets apply, so a charge behind a wall stays untouched.
     */
    private static void igniteSensitiveEntities(ServerLevel level, Player player, double reach, Vec3 eye, Vec3 look) {
        Vec3 centre = eye.add(look.scale(reach * 0.5d));
        AABB area = new AABB(centre, centre).inflate(reach);
        FireIgnition.igniteFireSensitiveEntities(level, area, entity -> {
            Vec3 point = entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
            return BreathCone.insideCone(eye, look, point, reach, COOK_CONE_COS)
                    && canSeePoint(level, player, eye, point);
        });
    }

    /**
     * Whether the black flame can actually reach this body: the cone is wide, and a body behind a
     * wall that still happened to sit inside the same cone used to catch fire through it.
     */
    private static boolean canSee(ServerLevel level, Player caster, Vec3 eye, LivingEntity target) {
        BlockHitResult hit = level.clip(new ClipContext(eye, target.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return hit.getType() != HitResult.Type.BLOCK;
    }

    private static boolean canSeePoint(ServerLevel level, Player caster, Vec3 eye, Vec3 point) {
        BlockHitResult hit = level.clip(new ClipContext(eye, point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return hit.getType() != HitResult.Type.BLOCK;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // The tap spent the eye; the breath did not. Registering the cooldown only here keeps the
        // held flame castable again the moment it is released, while a tap still waits out its
        // full 400 ticks. (ticksActive is -1 for a tap and the held tick count for a release.)
        if (ticksActive < 0) {
            this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
        } else {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // The black flame is a furnace's worth of heat: only the machine under the caster's crosshair
        // is driven far past its usual speed for twenty seconds up to a minute (lerped by mastery),
        // the way the fire breath stokes a furnace. This is done before the entity check so a tap
        // aimed at a furnace works without a victim.
        net.minecraft.world.phys.BlockHitResult hit2 = Targeting.lookedAtBlock(player, 8.0d);
        if (hit2 != null) {
            BlockPos aimedPos = hit2.getBlockPos();
            AmaterasuEvents.heatFurnace(level, aimedPos, Mastery.level(ninjaData, this));
            FireIgnition.igniteExplosiveBlock(level, aimedPos, player);
            FireIgnition.igniteCandleOrCampfire(level, aimedPos, level.getBlockState(aimedPos));
        }
        if (!(Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity) instanceof LivingEntity target)) {
            return;
        }
        if (target == player || target.isSpectator() || !target.isAlive()) {
            return;
        }
        if (target instanceof Player other && other.isCreative()) {
            return;
        }
        if (Friends.isOwnSide(player, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.friend")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        AmaterasuEvents.ignite(level, target, player);
    }
}
