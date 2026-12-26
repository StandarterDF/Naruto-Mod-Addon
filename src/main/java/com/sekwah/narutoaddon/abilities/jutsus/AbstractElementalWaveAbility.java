package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.BlackFlameArts;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * A travelling elemental arc shared by the tap arms of the water and flame pairs.
 *
 * <p>The subclasses choose only the look, sound, nature and mastery id. Range grows from six to
 * twelve with mastery, damage from six to forty, every target in the thirty-degree cone is struck
 * once by the travelling front, and the element's own push, extinguishing or burning is applied by
 * {@link TravellingArcEntity}. The price is a share of the maximum stamina pool, seven per cent down
 * to two and a half, so it stays a real decision at every stage of the game.</p>
 */
public abstract class AbstractElementalWaveAbility extends Ability implements Ability.Cooldown {

    protected static final int COOLDOWN = 160;
    protected static final int STAMINA_REGEN_DELAY = 20;
    protected static final double BASE_RANGE = 6.0d;
    protected static final double RANGE_PER_MASTERY = 6.0d;
    protected static final float BASE_DAMAGE = 6.0f;
    protected static final float DAMAGE_MAX = 40.0f;
    protected static final double CONE_DEGREES = 30.0d;

    /** An elemental wave is heard across the space it crosses. */
    @Override
    public int noiseRadius() {
        return 8;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float ordinaryCost = ElementalPower.staminaCost(ninjaData, this);
        float cost = blackFlameActive(ninjaData)
                ? BlackFlameArts.cost(ordinaryCost, ninjaData) : ordinaryCost;
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float mastery = Mastery.level(ninjaData, masteryId());
        double range = BASE_RANGE + RANGE_PER_MASTERY * mastery;
        float damage = com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData,
                BASE_DAMAGE + (DAMAGE_MAX - BASE_DAMAGE) * mastery);
        double arcCos = Math.cos(Math.toRadians(CONE_DEGREES / 2.0d));
        TravellingArcEntity arc = new TravellingArcEntity(level, player, range, arcCos, damage,
                waveKind(), false, 0, 0.0f);
        arc.setBlackFlame(blackFlameActive(ninjaData));
        level.addFreshEntity(arc);
        level.playSound(null, player, sound(), SoundSource.PLAYERS, 1.0f, 1.0f);
        this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
    }

    /** @return whether this wave takes the black-flame form for the caster right now. */
    protected boolean blackFlameActive(INinjaData ninjaData) {
        return false;
    }

    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        BlackFlameArts.registerCooldown(this, player, ninjaData, translationKey,
                blackFlameActive(ninjaData));
    }

    /** @return the element-specific behaviour applied by {@link TravellingArcEntity}. */
    protected abstract int waveKind();

    /** @return the sound played when the arc leaves the hand. */
    protected abstract SoundEvent sound();

    /** @return the registered id whose mastery scales this wave. */
    protected abstract ResourceLocation masteryId();
}
