package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The tap of the flame pair: a travelling arc that pushes and sets fire. */
public class FlameWaveAbility extends AbstractElementalWaveAbility {

    /** 1 3 3 - the click arm; holding the same keys wears Flame Fist. */
    public static final long COMBO = 133L;

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "flame_wave");

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    protected int waveKind() {
        return TravellingArcEntity.KIND_FIRE;
    }

    @Override
    protected SoundEvent sound() {
        return SoundEvents.BLAZE_SHOOT;
    }

    @Override
    protected ResourceLocation masteryId() {
        return ID;
    }
}
