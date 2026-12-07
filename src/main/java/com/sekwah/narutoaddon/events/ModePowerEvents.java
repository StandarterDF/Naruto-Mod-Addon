package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.AutoBurstSources;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.ModePower;
import com.sekwah.narutoaddon.util.TechniqueDamage;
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
 *
 * <p>Automatic area bursts are the one exception: a Gudodama shock, a Tenseigan meteor or a Dharma
 * splash is marked while it is dealt (see {@link AutoBurstSources}) and stays at its own numbers.
 * Aimed player attacks, indirect-magic techniques and cloak blows without an attributer keep the
 * behaviour above.</p>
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
        if (AutoBurstSources.isMarked(event.getSource())) {
            return;
        }
        if (event.getEntity().level().isClientSide) {
            return;
        }
        Entity blow = event.getSource().getEntity();
        Player caster = CloneModes.casterOf(blow);
        if (caster == null && blow == null) {
            // A blow whose source carries nobody may still be a technique landed right now from
            // inside its own body: the cast stack names the caster even when the damage source is
            // anonymous magic or drowning, so the modes scale it like any other aimed cast.
            caster = TechniqueDamage.currentCaster();
        }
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
