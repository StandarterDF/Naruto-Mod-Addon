package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.BlackFlameArts;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.FireballJutsuEntity;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The fireball technique: a fire projectile shot along the caster's look, on a short cooldown.
 */
public class FireballJutsuAbility extends Ability implements Ability.Cooldown {
    /**
     * How far a cast of this technique carries as a game event. An ordinary cast.
     */
    @Override
    public int noiseRadius() {
        return 24;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public long defaultCombo() {
        // Same value as the "112 fireball" row in ComboLayout; kept so the two never drift.
        return 112;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float cost = BlackFlameArts.cost(ElementalPower.chakraCost(ninjaData, this), ninjaData);
        if(ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra", Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 30);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Fix the form at the moment of the cast: closing the eye afterwards does not turn a ball
        // already in flight back into ordinary fire, and it keeps the price and the form in step.
        boolean blackFlame = BlackFlameArts.isActive(ninjaData);
        ninjaData.scheduleDelayedTickEvent((delayedPlayer) -> {
            Vec3 shootSpeed = player.getLookAngle();
            FireballJutsuEntity fireball = new FireballJutsuEntity(player, shootSpeed.x, shootSpeed.y, shootSpeed.z);
            fireball.setMastery(this.masteryLevel(ninjaData));
            fireball.setBlackFlame(blackFlame);
            player.level().addFreshEntity(fireball);
            player.level().playSound(null, player, com.sekwah.narutomod.sounds.NarutoSounds.FIREBALL_SHOOT.get(), SoundSource.PLAYERS, 1f, 1.0f);
        }, 10);
    }

    @Override
    public int getCooldown() {
        return 3 * 20;
    }

    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        BlackFlameArts.registerCooldown(this, player, ninjaData, translationKey);
    }

    /** The element this technique belongs to, for the caster's innate affinity. */
    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.FIRE;
    }
}
