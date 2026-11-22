package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.network.GenjutsuBroadcast;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Restores the genjutsu countdown for a caster who has just started looking at their victim again.
 *
 * <p>{@code GenjutsuBroadcast} talks on apply and on clear, which is enough for as long as the victim
 * stays tracked. This hook covers the other cases - a fresh login, a dimension change, walking back
 * into range - where the client missed the original message and would otherwise show nothing.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class GenjutsuSyncEvents {

    private GenjutsuSyncEvents() {
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof Mob mob) {
            GenjutsuBroadcast.onTracking(viewer, mob);
        }
    }
}
