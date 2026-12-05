package com.sekwah.narutoaddon.events;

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
 * is refused here instead: a caster who is holding Water Walking takes no lava damage, exactly as a
 * caster standing on water takes no drowning damage from the blocks under their feet. The toggle is
 * the only gate - there is no second stance and no separate lava mode.</p>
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
        if (data == null || !WaterWalkAbility.isActive(data)) {
            return;
        }
        event.setCanceled(true);
        player.clearFire();
        player.setRemainingFireTicks(0);
    }
}
