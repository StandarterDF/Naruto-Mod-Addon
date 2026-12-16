package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.abilities.utility.WaterWalkAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The water-walking film as protection from the surface it is walking on.
 *
 * <p>Lava asks for its damage inside {@code Entity#baseTick} before the ability's own tick can put
 * the fire out, so holding the surface only would still cost health on every step. The contact hit
 * is refused here instead: a caster who is holding both Water Walking and the water hand takes no
 * lava damage, exactly as a caster standing on water takes no drowning damage from the blocks under
 * their feet. The water hand is the passive film and Water Walking is what puts the feet down, so
 * either one alone is not enough - the pair is the gate.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WaterWalkEvents {

    private WaterWalkEvents() {
    }

    @SubscribeEvent
    public static void onLavaHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (!event.getSource().is(DamageTypes.LAVA)) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null || !WaterWalkAbility.isActive(data) || !WaterHandAbility.isActive(data)) {
            return;
        }
        event.setCanceled(true);
        player.clearFire();
        player.setRemainingFireTicks(0);
    }
}
