package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.BodyAdaptationAbility;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What an adapted body simply shrugs off.
 *
 * <p>The stance already rewrites the body for the place it is standing in (water, lava, powder snow).
 * A sweet berry bush is the same kind of problem: the thorns are an environmental prickle, not a blow,
 * and a body that just rearranged its own skin to survive lava should not be scratched by a bush. The
 * bush still slows the caster down - only its damage is refused, which keeps the block useful as a
 * fence and keeps the stance from being a free pass through a berry farm.</p>
 *
 * <p>Cancelling at {@link LivingAttackEvent} is the earliest point the damage exists at all: the bush
 * calls {@code entity.hurt} on contact, and refusing the attack there means no knockback, no damage
 * cooldown and no "player hurt" sound, rather than healing the wound a moment later.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class BodyAdaptationEvents {

    private BodyAdaptationEvents() {
    }

    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (!event.getSource().is(DamageTypes.SWEET_BERRY_BUSH)) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (BodyAdaptationAbility.isActive(ninjaData)) {
                event.setCanceled(true);
            }
        });
    }
}
