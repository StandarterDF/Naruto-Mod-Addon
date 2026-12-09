package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.RasenganJutsuAbility;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Ends a rasengan hold that nobody released.
 *
 * <p>The caster's channel normally releases the caught body, but a caster who dies, logs out or is
 * disconnected mid-hold leaves the mark behind. The mark carries its own deadline, so one tick hook
 * is enough to give the body its own mind and its knockback back - no list of holds to keep, and no
 * mob left standing with {@code NoAI} for the rest of the session.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RasenganGripEvents {

    private RasenganGripEvents() {
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity body = event.getEntity();
        if (body.level().isClientSide) {
            return;
        }
        CompoundTag data = body.getPersistentData();
        if (!data.contains(RasenganJutsuAbility.GRIP_UNTIL_TAG)) {
            return;
        }
        if (data.getLong(RasenganJutsuAbility.GRIP_UNTIL_TAG) > body.level().getGameTime()) {
            return;
        }
        RasenganJutsuAbility.releaseGrip(body);
    }
}
