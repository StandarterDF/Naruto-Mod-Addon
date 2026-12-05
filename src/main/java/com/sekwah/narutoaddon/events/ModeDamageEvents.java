package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ModeDamageEvents {
    private ModeDamageEvents() {}

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide() || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity striker)) {
            return;
        }
        Player caster = CloneModes.casterOf(striker);
        INinjaData data = CloneModes.dataOf(striker);
        if (caster == null || data == null) return;

        // The modes' own damage is the configured percent in ModePower (one table for the whole
        // mod). This handler used to carry a second, larger set of per-mode multipliers, so a caster
        // in Six Paths got both that multiplier and ModePower on the same blow. Keep only the chakra
        // capacity scaling here: it is not a mode, it is the size of the pool.

        // Chakra capacity: one uniform multiplier on everything the ninja deals, so a four-digit
        // pool is felt in every hit while the relative balance of the techniques stays untouched.
        float multiplier = ChakraScaling.damageFactor(data);

        if (multiplier > 1.0f) {
            event.setAmount(event.getAmount() * multiplier);
        }
    }
}