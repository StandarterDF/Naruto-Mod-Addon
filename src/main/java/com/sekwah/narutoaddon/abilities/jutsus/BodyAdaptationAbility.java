package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/**
 * The body quietly rewrites itself to fit wherever the caster is standing.
 *
 * <p>Under water it takes the water it needs and stops needing air; in lava it stops burning; in
 * powder snow it will not freeze. That is all it does - no armour, no strength, no speed. It is a
 * survival stance, not a combat one, and it is deliberately not the sage mode: sage mode is about
 * being more than human for a while, this is about being able to stay somewhere a human cannot.</p>
 *
 * <p>The price follows the environment rather than the clock: a trickle while the stance is up, and
 * roughly two and a half times that while it is holding the caster inside lava. The effects are given
 * short, refreshed durations, so when the stance is dropped they run out on their own within a
 * couple of seconds instead of having to be stripped off by hand.</p>
 */
public class BodyAdaptationAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {
    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "body_adaptation");

    /** Chakra paid per tick while the stance is up, and while it is holding the caster in lava. */
    private static final float BASE_COST = 0.2f;
    private static final float LAVA_COST = 0.5f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /**
     * How long each gift lasts. Renewed twice a second rather than every tick, so the HUD shows a
     * timer that actually moves and the effect packets are not re-sent twenty times a second. It is
     * still short enough that the gift is gone a few seconds after the stance ends.
     */
    private static final int EFFECT_DURATION = 100;

    /** How often the gifts are renewed while the stance is up. */
    private static final int EFFECT_REFRESH = 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    /**
     * The real per-second upkeep this tick, in chakra points: the lava price while holding the caster
     * in lava, otherwise the normal price, after the same mastery/sage/affinity/armour multipliers
     * {@link #handleCost} charges.
     */
    public float forecastUpkeepPerSecond(Player player, INinjaData ninjaData) {
        float perTick = this.masteryCost(ninjaData, player.isInLava() ? LAVA_COST : BASE_COST);
        return perTick * 20.0f;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.adaptationEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.adaptation.disabled",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, player.isInLava() ? LAVA_COST : BASE_COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Mastery is paid for the time the body is actually adapted, not for switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        int effectDuration = Mastery.scaledTicks(ninjaData, this, EFFECT_DURATION);
        boolean refresh = player.tickCount % EFFECT_REFRESH == 0;
        if (player.isInWater()) {
            if (refresh) {
                player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING,
                        effectDuration, 0, false, false, false));
            }
            player.setAirSupply(player.getMaxAirSupply());
        }
        if (player.isInLava() || player.isOnFire() || player.getRemainingFireTicks() > 0) {
            if (refresh) {
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,
                        effectDuration, 0, false, false, false));
            }
            player.setRemainingFireTicks(0);
        }
        if (player.isInPowderSnow || player.getTicksFrozen() > 0) {
            player.setTicksFrozen(0);
        }
    }

    /**
     * A stance is mastered by the time it is up, not by switching it on, so the credit is paid per
     * active tick from {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /**
     * Whether the body is currently adapted to its surroundings, asked by the events that lean on
     * it - eating something the stomach would rather not digest, for now.
     */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The effects are given by the server and reach the client through the usual effect sync.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        // The effects were given short durations and expire on their own.
    }
}
