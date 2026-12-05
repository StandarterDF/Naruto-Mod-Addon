package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The tap of the water pair: a travelling arc that pushes and extinguishes. */
public class WaterWaveAbility extends AbstractElementalWaveAbility {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "water_wave");

    @Override
    protected int waveKind() {
        return TravellingArcEntity.KIND_WATER;
    }

    @Override
    protected SoundEvent sound() {
        return SoundEvents.PLAYER_SPLASH;
    }

    @Override
    protected ResourceLocation masteryId() {
        return ID;
    }

    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.WATER;
    }
}
