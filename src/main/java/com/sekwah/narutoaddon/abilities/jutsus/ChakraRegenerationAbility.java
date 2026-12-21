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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;

/**
 * Knits the caster's wounds shut with chakra and whatever is in their stomach.
 *
 * <p>Vanilla healing is paid for out of saturation, so a starving ninja heals slowly and one who has
 * not eaten at all heals not at all. This runs the other way round: it burns chakra to close the
 * wound and food to feed the process, so a caster who is full of chakra and has a meal in them can
 * put themselves back together in the middle of a fight instead of waiting for the hunger bar.</p>
 *
 * <p>The balance is deliberately flat: one mouthful of food per two points of health and a small
 * handful of chakra, two points of health a second. Food is the real cost, so running out of it
 * makes the technique two and a half times as expensive in chakra and eventually impossible.</p>
 *
 * <p>It closes wounds fast, faster than any potion does, because the price is paid twice over for
 * every point it knits shut: it is meant to be the thing a ninja falls back on when they are losing
 * a fight, not an out-of-combat top-up, and the chakra and the hunger it burns are meant to hurt.</p>
 */
public class ChakraRegenerationAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {
    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "chakra_regeneration");

    /**
     * How often a point of health is knitted back, in ticks. Ten ticks is two points of health a
     * second, which is far quicker than any potion - it used to be one every two seconds, which was
     * too slow to save anyone, hence the shortened interval.
     */
    private static final int HEAL_INTERVAL = 10;

    /** Chakra for one point of health while there is food to burn as well. */
    private static final float CHAKRA_PER_HEAL = 6.0f;

    /** Chakra for one point of health with an empty stomach, where chakra has to do all the work. */
    private static final float CHAKRA_PER_HEAL_STARVING = 15.0f;

    /**
     * Food points burned for a paying heal. The stance heals on its current interval, but only pays
     * food every second heal, so a point of hunger buys two points of health instead of one - the old
     * price ate a whole loaf of bread in a couple of minutes of fighting and left no room for any
     * other food use.
     */
    private static final int FOOD_PER_HEAL = 1;

    /** The healing cadence shortens with mastery while keeping the rate bonus capped at 1.5x. */
    private int healInterval(INinjaData ninjaData) {
        float mastered = (float) HEAL_INTERVAL / (1.0f + Mastery.EFFECT_BONUS);
        return Math.max(1, Math.round(Mastery.scaled(ninjaData, this, (float) HEAL_INTERVAL, mastered)));
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }


    /**
     * The stance stays up while its curve upkeep is payable; when even that is out of reach the
     * technique turns itself off rather than sit there doing nothing. The wound itself is paid for
     * per heal in {@link #performServer}, which keeps the flat food-and-chakra price.
     */
    /**
     * The real upkeep the stance pays in {@link #performServer}, in chakra points per second: one
     * heal payment every {@link #healInterval(INinjaData)} ticks, at the fed or starving price, with
     * the same mastery/sage/affinity/armour multipliers the payment uses. Zero at full health, since
     * the technique heals nothing and pays nothing then.
     */
    public float forecastUpkeepPerSecond(Player player, INinjaData ninjaData) {
        if (player.getHealth() >= player.getMaxHealth()) {
            return 0.0f;
        }
        boolean fed = player.getFoodData().getFoodLevel() > 0;
        float cost = this.masteryCost(ninjaData, fed ? CHAKRA_PER_HEAL : CHAKRA_PER_HEAL_STARVING);
        return cost * 20.0f / healInterval(ninjaData);
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (ninjaData.getChakra() < ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Mastery is paid for the time the stance is up, not for switching it on. It used to be
        // credited before the hunger/health checks, so a caster standing at full health with an
        // empty stomach earned exactly as much as one actually healing.
        int healInterval = healInterval(ninjaData);
        if (player.tickCount % healInterval != 0 || player.getHealth() >= player.getMaxHealth()) {
            return;
        }

        FoodData food = player.getFoodData();
        boolean fed = food.getFoodLevel() > 0;
        float cost = this.masteryCost(ninjaData, fed ? CHAKRA_PER_HEAL : CHAKRA_PER_HEAL_STARVING);
        if (ninjaData.getChakra() < cost) {
            return;
        }

        ninjaData.useChakra(cost, healInterval);
        if (fed && player.tickCount % (healInterval * 2) == 0) {
            food.setFoodLevel(Math.max(0, food.getFoodLevel() - FOOD_PER_HEAL));
        }
        player.heal(1.0f);
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK * healInterval);

        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(),
                    player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                    6, 0.35d, 0.35d, 0.35d, 0.01d);
        }
    }

    /**
     * A healing stance is mastered by the time it is up, not by switching it on, so the credit is
     * paid per active tick from {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // Nothing to show on the client, the particles come from the server.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        // Nothing to clean up.
    }
}
