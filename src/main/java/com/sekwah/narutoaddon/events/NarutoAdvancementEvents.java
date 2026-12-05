package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reports successful dimension changes to the addon's advancement pack. */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NarutoAdvancementEvents {

    private NarutoAdvancementEvents() {
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            NarutoAdvancements.fireEvent(player, "world_entered", event.getTo().location().toString());
        }
    }
}
