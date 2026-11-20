package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.ModePower;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Scales the damage a caster deals by the modes they are wearing.
 *
 * <p>One place, rather than a multiplier written into every technique: a technique that was balanced
 * at a fixed number then keeps up with the caster instead of being abandoned once the sword outgrows
 * it. The blow's owner is resolved through {@link CloneModes}, so a clone striking for a caster in a
 * cloak hits as hard as the caster would.</p>
 *
 * <p>Plain weapon swings are included on purpose. A mode is chakra running through the body, and the
 * arm holding the sword is the same body; splitting "technique damage" from "sword damage" would
 * need a marker on every technique's damage source and would still miss the ones other mods write.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class ModePowerEvents {

    private ModePowerEvents() {
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (event.getEntity().level().isClientSide) {
            return;
        }
        Entity blow = event.getSource().getEntity();
        Player caster = CloneModes.casterOf(blow);
        if (caster == null || caster == event.getEntity() || caster.isSpectator()) {
            return;
        }
        INinjaData data = CloneModes.dataOf(blow == null ? caster : blow);
        float multiplier = ModePower.multiplier(caster, data);
        if (multiplier <= 1.0f) {
            return;
        }
        event.setAmount(event.getAmount() * multiplier);
    }
}
