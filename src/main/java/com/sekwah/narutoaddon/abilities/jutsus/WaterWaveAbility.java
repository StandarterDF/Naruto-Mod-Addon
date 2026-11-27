package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The tap of the water pair: a travelling arc that pushes and extinguishes. */
public class WaterWaveAbility extends AbstractElementalWaveAbility {

    /** 2 1 1 - the click arm; holding the same keys wears Water Hand. */
    public static final long COMBO = 211L;

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "water_wave");

    @Override
    public long defaultCombo() {
        return COMBO;
    }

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
}
