package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.util.SuppressedEffects;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Lifecycle of the effect claims kept by {@link SuppressedEffects}.
 *
 * <p>A claim remembers the potion or mode a temporary effect covered, so it may only live as long
 * as the body that took it. Logout and clone drop the claims of that player; a stopped server drops
 * all of them, so nothing can be restored onto a body or into a world it was not taken from.</p>
 *
 * <p>Dropping a claim never touches the effects themselves: the source's own release path
 * ({@code HidanScytheEvents#breakContract}, {@code SamehadaItem#endCloak}) still strips its own
 * effects by their exact signature when no claim is left.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SuppressedEffectEvents {

    private SuppressedEffectEvents() {
    }

    /** The claim must not survive into a body that logs back in later. */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SuppressedEffects.forget(event.getEntity());
    }

    /**
     * A clone is a new body - respawn, end conquest, or any other copy. Whatever the previous shell
     * covered is not owed to this one, even though the UUID is the same.
     */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        SuppressedEffects.forget(event.getEntity());
    }

    /** A new world starts with no claims, even for the same account. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SuppressedEffects.forgetAll();
    }
}
