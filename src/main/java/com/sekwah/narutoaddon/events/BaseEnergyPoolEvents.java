package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Keeps the base mod's energy-bar maximums equal to this mod's own numbers.
 *
 * <p>Why this exists at all is explained on {@link NarutoConfig#applyBasePool()}: the base mod's
 * defaults (100 chakra, 3 substitutions) come from a later rebalance, while every cost and the whole
 * skill tree here assume 25 chakra and one substitution.</p>
 *
 * <p>The listener is deliberately on {@code EventPriority.LOWEST} and does not filter on the event's
 * config. The base mod reloads its baked maximums on <em>every</em> config event, whatever mod the
 * event belongs to ({@code com.sekwah.narutomod.config.NarutoConfig#onLoad} and {@code #onReload} do
 * not look at {@code configEvent.getConfig()}), so the copy has to be put back after the base's own
 * handler has run - and whatever event triggered it, because any mod's config loading or reloading
 * resets those fields to the base mod's file. Running last on the same event bus is what guarantees
 * that order; filtering on the mod id would leave the base's numbers in place whenever some other
 * mod's config was the one that fired.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BaseEnergyPoolEvents {

    private BaseEnergyPoolEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLoad(final ModConfigEvent.Loading event) {
        NarutoConfig.applyBasePool();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onReload(final ModConfigEvent.Reloading event) {
        NarutoConfig.applyBasePool();
    }
}
