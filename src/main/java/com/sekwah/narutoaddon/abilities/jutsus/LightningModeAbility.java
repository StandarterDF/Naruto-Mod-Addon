package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * Lightning Release worn as a mode: the body is charged until it moves like a spark and bites back at
 * anyone who touches it.
 *
 * <p>The mode grows from one and a half times the caster's speed to three times as the technique is
 * practised, and it leaves a wake of sparks. Its upkeep is a rising curve, not a settled price: it
 * starts at a tenth of the pool per second and climbs with every second held (the ramp keeps
 * climbing at full strength), so the hold always ends; mastery softens the starting price and
 * slows the clock (held time counts as elapsed/(1+mastery)), but never buys a cheaper charge at
 * full mastery. Under a clear sky the whole curve is paid at triple. It also turns the caster into
 * a live circuit: a melee attacker is answered with
 * a shock of its own, once per mastery-scaled cooldown, see {@code ModeSealEvents}. That retaliation
 * is the whole point - a lightning user is meant to be a bad thing to hit - and it costs nothing beyond the
 * upkeep.</p>
 *
 * <p>Water is the counter, and it is an immediate one. Stepping into rain, a river or the soaked
 * state a water technique leaves behind grounds the charge and drops the mode where it stands, so a
 * caster cannot simply keep it up through a storm or a fight in the shallows.</p>
 */
public class LightningModeAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** The mode is a quiet hum until something touches it; it does not post a game event. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "lightning_mode");

    /**
     * The mark that says the mode is up. The parent's retaliation and wet check both read it, and a
     * mark that has run out is what ends the mode after a death or a relog.
     */
    public static final String UNTIL_TAG = "narutomod:lightning_mode_until";

    /** A stable id, so the same modifier is added and taken off rather than stacking. */
    private static final UUID SPEED_MODIFIER_ID = UUID.fromString("e5b3c972-7a14-4d68-90f2-3c8b6d1a4e75");

    /**
     * Speed bonus at no mastery and once the mode is fully practised: x1.5 at the start, x3 at the
     * end. The modifier is MULTIPLY_TOTAL, so the bonus is the multiplier minus one.
     */
    private static final double SPEED_MIN_BONUS = 0.5d;
    private static final double SPEED_MAX_BONUS = 2.0d;

    /** How finely the speed is stepped, so a creeping mastery does not resend the attribute every tick. */
    private static final double SPEED_STEP = 0.05d;

    /**
     * A storm does the work of the charge, so holding it in a thunderstorm is cheaper. This is a
     * local multiplier on the shared rising curve, not a separate flat upkeep price.
     */
    private static final float CLEAR_SKY_MULTIPLIER = 3.0f;

    /** Retaliation damage, reach and cooldown at no mastery and at full mastery. */
    private static final float ZAP_DAMAGE = 4.0f;
    private static final float ZAP_DAMAGE_MAX = 6.0f;
    private static final double ZAP_RANGE = 4.0d;
    private static final double ZAP_RANGE_MAX = 6.0d;
    private static final int ZAP_COOLDOWN = 20;
    private static final int ZAP_COOLDOWN_MAX = 14;

    /** @return retaliation damage at the caster's current mastery. */
    public static float zapDamage(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, ZAP_DAMAGE, ZAP_DAMAGE_MAX);
    }

    /** @return retaliation reach at the caster's current mastery. */
    public static double zapRange(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, (float) ZAP_RANGE, (float) ZAP_RANGE_MAX);
    }

    /** @return ticks between retaliations at the caster's current mastery. */
    public static int zapCooldown(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, ZAP_COOLDOWN, ZAP_COOLDOWN_MAX);
    }

    /** How far ahead the mark is kept while the mode is up. */
    private static final int MARK_GRACE = 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    /**
     * @return the upkeep multiplier the current weather puts on the curve: 3 outside a thunderstorm,
     * 1 inside one. Shared by {@link #handleCost} and the server's HUD forecast so both agree.
     */
    public static float forecastDrainMultiplier(Player player) {
        if (player != null && player.level() instanceof ServerLevel level && level.isThundering()) {
            return 1.0f;
        }
        return CLEAR_SKY_MULTIPLIER;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        // The sky is already feeding the charge in a storm; elsewhere the curve is paid in full.
        cost *= forecastDrainMultiplier(player);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 0);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A stance is mastered by the time it is held, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        long now = player.level().getGameTime();
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= now;
        this.applySpeed(player, ninjaData);
        player.getPersistentData().putLong(UNTIL_TAG, now + MARK_GRACE);

        if (player.level() instanceof ServerLevel level) {
            if (opening) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(),
                        player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                        40, 0.5d, 0.9d, 0.5d, 0.1d);
                level.playSound(null, player, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.6f, 1.6f);
            } else if (player.tickCount % 3 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(),
                        player.getY() + player.getBbHeight() * 0.7d, player.getZ(),
                        2, 0.35d, 0.5d, 0.35d, 0.02d);
            }
        }
    }

    /**
     * Keeps the speed modifier in step with the mode's mastery: x1.5 at the start, x3 at full. The
     * amount is quantised to a step so the attribute is not re-sent every tick while the per-tick
     * mastery credit creeps up, and the modifier is replaced only when the rounded value changes.
     * Re-applied every tick so a lost modifier comes back with the stance.
     */
    private void applySpeed(Player player, INinjaData ninjaData) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        double mastery = Mastery.level(ninjaData, this);
        double bonus = SPEED_MIN_BONUS + (SPEED_MAX_BONUS - SPEED_MIN_BONUS) * mastery;
        bonus = Math.round(bonus / SPEED_STEP) * SPEED_STEP;

        AttributeModifier existing = speed.getModifier(SPEED_MODIFIER_ID);
        if (existing != null && Math.abs(existing.getAmount() - bonus) < 1.0e-4d) {
            return;
        }
        if (existing != null) {
            speed.removeModifier(SPEED_MODIFIER_ID);
        }
        speed.addTransientModifier(new AttributeModifier(SPEED_MODIFIER_ID, "narutomod:lightning_mode",
                bonus, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /**
     * Takes the charge off the caster's attributes. Used when the mode ends and when a mark is found
     * to have expired without it (a death, a relog).
     */
    public static void removeModifiers(Player player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_MODIFIER_ID);
        }
    }

    /** Whether the charge is currently held, asked by anything that leans on the mode. */
    public static boolean isActive(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** A stance is mastered by the time it is up, so the credit is paid per tick above. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The attribute is synced from the server, so there is nothing to do on the client.
    }

    /** Letting the charge go takes its mark and its speed with it. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        player.getPersistentData().remove(UNTIL_TAG);
        removeModifiers(player);
    }
}
