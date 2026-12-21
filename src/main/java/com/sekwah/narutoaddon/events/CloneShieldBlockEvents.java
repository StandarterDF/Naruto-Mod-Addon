package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.CloneCombatAI;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A copy holding its shield turns the blocked blow into a short ram: the living attacker in front
 * of it is shoved, slowed and struck back, exactly as the open-palm guard already does for a copy
 * that catches a blow on its hands (see {@code KenjutsuTaijutsuEvents}).
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CloneShieldBlockEvents {

    private CloneShieldBlockEvents() {
    }

    @SubscribeEvent
    public static void onShieldBlock(ShieldBlockEvent event) {
        if (!(event.getEntity() instanceof ShadowCloneEntity clone)
                || clone.level().isClientSide) {
            return;
        }
        DamageSource source = event.getDamageSource();
        if (source == null) {
            return;
        }
        Entity direct = source.getDirectEntity();
        if (!(direct instanceof LivingEntity attacker) || direct != source.getEntity()) {
            return;
        }
        CloneCombatAI.ramBlockedAttacker(clone, attacker);
    }
}
