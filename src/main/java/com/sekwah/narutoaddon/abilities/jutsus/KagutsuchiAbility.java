package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Kagutsuchi: the second half of Amaterasu. Amaterasu puts the black flame somewhere; Kagutsuchi is
 * the hand that moves it afterwards.
 *
 * <p>It has two readings, chosen by whether the caster is sneaking:</p>
 * <ul>
 *     <li><strong>Scatter</strong> (default) - the black flame already in reach is flung wide: every
 *     body around the caster that is not on their side catches it. One fire becomes a ring of fires,
 *     which is what the shaping hand is for in a fight - carrying a fire back onto a single body is
 *     busywork nobody asked for.</li>
 *     <li><strong>Snuff</strong> (sneaking) - the same hand closes instead, putting out every black
 *     flame in reach. This is the only way to save a friend who was caught by somebody else's
 *     Amaterasu, and the way to put out a stray animal the flame landed on by accident.</li>
 * </ul>
 *
 * <p>Both readings need the Sharingan open, for the same reason Amaterasu does: the flame is shaped
 * by the eye, not thrown by the hand.</p>
 */
public class KagutsuchiAbility extends Ability implements Ability.Cooldown {

    /** C V V B B - one key past Amaterasu. */
    public static final long COMBO = 3113L;

    public static final ResourceLocation ID = new ResourceLocation("narutomod", "kagutsuchi");

    /** Radius the flames are scattered to and snuffed out in. */
    private static final double RADIUS = 12.0d;

    /** What each reading costs. Scattering a fire wide is the expensive one; putting it out is cheap. */
    private static final float SPREAD_COST = 40.0f;
    private static final float SNUFF_COST = 20.0f;

    /** The eye needs a moment after reshaping fire. */
    private static final int COOLDOWN = 120;

    /** Fire is loud in the chakra sense. */
    @Override
    public int noiseRadius() {
        return 10;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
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
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }

        boolean snuff = player.isShiftKeyDown();
        // Both readings work on fire that already exists: Kagutsuchi shapes the black flame, it
        // does not make one out of nothing.
        if (burningNear(level, player).isEmpty()) {
            this.fail(player, ninjaData, "jutsu.fail.kagutsuchi.noflame");
            return false;
        }
        if (!snuff && spreadTargets(level, player).isEmpty()) {
            this.fail(player, ninjaData, "jutsu.fail.kagutsuchi.nobody");
            return false;
        }

        // The third eye shapes the black flame more cheaply while it is open.
        float base = snuff ? SNUFF_COST : SPREAD_COST;
        if (RinneSharinganAbility.isActive(ninjaData)) {
            base *= 0.7f;
        }
        float cost = this.masteryCost(ninjaData, base);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (player.isShiftKeyDown()) {
            this.snuff(level, player);
        } else {
            this.scatter(level, player);
        }
    }

    /** Flings the black flame already in reach onto every body around that is not on the caster's side. */
    private void scatter(ServerLevel level, Player player) {
        List<LivingEntity> targets = spreadTargets(level, player);
        if (targets.isEmpty()) {
            return;
        }
        for (LivingEntity target : targets) {
            AmaterasuEvents.ignite(level, target, player);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.4f, 0.45f);
    }

    /** Puts out every black flame in reach, friend or not. */
    private void snuff(ServerLevel level, Player player) {
        int snuffed = AmaterasuEvents.snuffAround(level, player.position(), RADIUS);
        if (snuffed == 0) {
            return;
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.2f, 1.1f);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(),
                player.getY() + 1.0d, player.getZ(), 30, RADIUS * 0.4d, 0.6d, RADIUS * 0.4d, 0.01d);
    }

    /** Bodies around the caster that can catch the scattered flame: alive, not theirs, not alight yet. */
    private static List<LivingEntity> spreadTargets(ServerLevel level, Player player) {
        return level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RADIUS),
                target -> !AmaterasuEvents.isBurning(target) && canCatch(player, target));
    }

    /** A body the scattered flame may land on. */
    private static boolean canCatch(Player player, LivingEntity target) {
        if (target == player || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && other.isCreative()) {
            return false;
        }
        return !Friends.isOwnSide(player, target);
    }

    /** Every body in reach that is carrying the black flame, the caster included. */
    private static List<LivingEntity> burningNear(ServerLevel level, Player player) {
        return level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RADIUS),
                AmaterasuEvents::isBurning);
    }

    private void fail(Player player, INinjaData ninjaData, String key) {
        player.displayClientMessage(Component.translatable(key,
                Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.RED), true);
    }
}