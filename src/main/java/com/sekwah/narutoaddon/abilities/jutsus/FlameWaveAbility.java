package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.BlackFlameArts;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The tap of the flame pair: a travelling arc that pushes and sets fire. */
public class FlameWaveAbility extends AbstractElementalWaveAbility {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "flame_wave");

    @Override
    protected int waveKind() {
        return TravellingArcEntity.KIND_FIRE;
    }

    @Override
    protected SoundEvent sound() {
        return SoundEvents.BLAZE_SHOOT;
    }

    @Override
    protected boolean blackFlameActive(INinjaData ninjaData) {
        return BlackFlameArts.isActive(ninjaData);
    }

    @Override
    protected ResourceLocation masteryId() {
        return ID;
    }

    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.FIRE;
    }
}
