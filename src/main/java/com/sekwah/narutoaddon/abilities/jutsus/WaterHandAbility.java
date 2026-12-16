package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;

import java.util.UUID;

/**
 * The water hand: a limb of water worn over the arm rather than thrown.
 *
 * <p>Water release does not have to leave the body. Held close, a film of it stretches the arm a
 * little past where the shoulder says it ends, which is the difference between a blow that lands and
 * one that falls short, and it pushes what it touches back the way a wave does. The same film keeps
 * the caster wet, lets them breathe and move like a dolphin, and puts out fire on their body.</p>
 *
 * <p>Walking on lava is a pair, not a single stance. The hand is the passive half: while it is worn
 * the film also wraps the boots and keeps the heat off them. It moves nobody on its own. The active
 * half is {@link WaterWalkAbility}, which is what puts the feet on the surface; with the hand down
 * that toggle carries the caster over water only, and with Water Walking off the hand never lifts a
 * foot off lava. Both have to be running.</p>
 *
 * <p>The reach is a transient attribute while the stance is up, and the push is read off the mark by
 * the melee hook: a technique cannot see a blow, so it can only leave word that it is there. Both go
 * with the stance, so a caster who lets it drop is back to the length of their own arm at once.</p>
 */
public class WaterHandAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** Water in the sleeve is quiet; the blow it lands is not part of this technique. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "water_hand");

    /** The mark the melee hook reads: kept a few ticks ahead while the hand is worn. */
    public static final String UNTIL_TAG = "narutomod:water_hand_until";

    /** What opening the hand costs, and what holding it costs every tick. */
    private static final float OPEN_COST = 15.0f;
    private static final float UPKEEP = 0.1f;

    private static final int STAMINA_REGEN_DELAY = 10;

    /** How much further the arm reaches, in blocks, and how hard the water pushes. */
    private static final double REACH_BONUS = 2.0d;
    private static final double PUSH = 0.6d;

    /** A stable id, so the same modifier is added and taken off rather than stacking. */
    private static final UUID REACH_MODIFIER_ID = UUID.fromString("c1a7f930-26e5-4b0d-9f83-6a5172d8be47");

    /**
     * How far ahead the mark is kept. It only has to outlive the tick it was written on, but the
     * small grace lets a blow resolved a moment after the stance drops still push.
     */
    private static final int MARK_GRACE = 5;

    /** The film is only drawn every few ticks: enough to be seen, not enough to fog the screen. */
    private static final int PARTICLE_INTERVAL = 4;
    private static final int PARTICLE_COUNT = 3;

    /** The water gifts are short and renewed while the stance is worn, then expire on their own. */
    private static final int WATER_EFFECT_DURATION = 100;
    private static final int FIRE_RESISTANCE_DURATION = 60;
    private static final int AURA_REFRESH_THRESHOLD = 40;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean opening = !isUp(player);
        float cost = this.masteryCost(ninjaData, opening ? OPEN_COST + UPKEEP : UPKEEP);
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        applyAura(player);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A stance is mastered by the time it is held, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        double reachBonus = Mastery.scaledBonus(ninjaData, this, (float) REACH_BONUS);
        AttributeInstance reach = player.getAttribute(ForgeMod.ENTITY_REACH.get());
        if (reach != null) {
            AttributeModifier existing = reach.getModifier(REACH_MODIFIER_ID);
            if (existing == null || existing.getAmount() != reachBonus) {
                if (existing != null) {
                    reach.removeModifier(REACH_MODIFIER_ID);
                }
                reach.addTransientModifier(new AttributeModifier(REACH_MODIFIER_ID, "narutomod:water_hand",
                        reachBonus, AttributeModifier.Operation.ADDITION));
            }
        }

        applyAura(player);

        player.getPersistentData().putLong(UNTIL_TAG, player.level().getGameTime() + MARK_GRACE);

        if (player.level() instanceof ServerLevel level && player.tickCount % PARTICLE_INTERVAL == 0) {
            Vec3 hand = JutsuEffects.handPosition(player);
            level.sendParticles(ParticleTypes.SPLASH, hand.x, hand.y, hand.z,
                    PARTICLE_COUNT, 0.2d, 0.2d, 0.2d, 0.02d);
        }
    }

    /** Applies the water film immediately, before lava or fire damage can resolve on the opening tick. */
    private static void applyAura(Player player) {
        player.clearFire();
        player.setRemainingFireTicks(0);
        player.setAirSupply(player.getMaxAirSupply());
        ensureEffect(player, MobEffects.WATER_BREATHING, WATER_EFFECT_DURATION, AURA_REFRESH_THRESHOLD);
        ensureEffect(player, MobEffects.DOLPHINS_GRACE, WATER_EFFECT_DURATION, AURA_REFRESH_THRESHOLD);
        ensureEffect(player, MobEffects.FIRE_RESISTANCE, FIRE_RESISTANCE_DURATION, AURA_REFRESH_THRESHOLD);
    }

    /** Renews the stance's level-I effect without replacing a longer or stronger foreign effect. */
    private static void ensureEffect(Player player, MobEffect effect, int duration, int refreshThreshold) {
        MobEffectInstance current = player.getEffect(effect);
        if (current == null || (current.getAmplifier() <= 0 && current.getDuration() < refreshThreshold)) {
            player.addEffect(new MobEffectInstance(effect, duration, 0, true, false, false));
        }
    }

    /** The water pushes what the fist lands on away from the caster and puts its fire out. */
    public static void onMeleeHit(Player caster, LivingEntity victim) {
        INinjaData data = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        double push = Mastery.scaledBonus(data, NarutoAbilities.WATER_HAND.get(), (float) PUSH);
        Vec3 away = new Vec3(victim.getX() - caster.getX(), 0.0d, victim.getZ() - caster.getZ());
        if (away.lengthSqr() < 1.0E-4d) {
            away = caster.getViewVector(1.0f);
        }
        away = away.normalize().scale(push);
        victim.setDeltaMovement(away.x, victim.getDeltaMovement().y, away.z);
        victim.hurtMarked = true;
        victim.clearFire();
        victim.setRemainingFireTicks(0);
    }

    /** @return whether a non-player target belongs to the Nether or is naturally immune to fire. */
    public static boolean isNetherMob(LivingEntity target) {
        return target != null && !(target instanceof Player)
                && (target.level().dimension() == Level.NETHER || target.fireImmune());
    }

    /** @return whether the hand is worn right now, asked by the melee hook. */
    public static boolean isUp(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** @return whether the stance is in the synced toggle set, for anything that asks the data. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /** The stance is mastered by holding it, so the tick credit is paid from {@link #performServer}. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The reach and effects are synced from the server; nothing is predicted locally.
    }

    /** Letting the hand go takes the reach and the mark with it; the short effects expire. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        AttributeInstance reach = player.getAttribute(ForgeMod.ENTITY_REACH.get());
        if (reach != null) {
            reach.removeModifier(REACH_MODIFIER_ID);
        }
        player.getPersistentData().remove(UNTIL_TAG);
    }
}
