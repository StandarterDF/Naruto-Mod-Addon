package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.world.EarthRestoreSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Remembers the ground every explosion is about to take, and forgets it again once ten minutes
 * have passed.
 *
 * <p>The listener runs at the lowest priority so it sees the final list of blocks an explosion is
 * going to destroy, after any other handler has had its say. It reads the block states for the
 * last time before the blast removes them; Earth Breath later replays those states inside its
 * cone.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EarthRestoreEvents {

    private EarthRestoreEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<BlockPos> affected = event.getAffectedBlocks();
        if (affected.isEmpty()) {
            return;
        }
        EarthRestoreSavedData.get(level).record(level, affected);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        EarthRestoreSavedData.get(level).pruneIfDue(level);
    }
}
