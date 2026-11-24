package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.BeastCarryAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.BeastCarryBroadcast;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The server side of the beast carry outside the technique's own tick: the load on the carrier, the
 * body left behind by a death, and the sync that lets every client draw the carried beast.
 *
 * <p>The stance itself is paid for and driven by the generic toggle loop; this class only handles
 * what that loop cannot: the movement modifier has to be refreshed every tick, a body stored in NBT
 * has to be put down when the stance disappears without a proper end, and a viewer who joins late
 * has to be told what the bodies around them are carrying.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class BeastCarryEvents {

    private BeastCarryEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data != null) {
            BeastCarryAbility.serverTick(player, data);
        }
    }

    /** A dead carrier does not keep a beast in their pocket; it is set down where they fell. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data != null) {
            BeastCarryAbility.dropOnDeath(player, data);
        } else {
            BeastCarryAbility.release(player, false);
        }
    }

    /**
     * A respawn copies the capability and the Forge persistent data. The beast was already put down by
     * {@link #onDeath}, but if some path skipped that event the new body must not inherit it.
     */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (!event.isWasDeath() || !(event.getEntity() instanceof ServerPlayer fresh)) {
            return;
        }
        INinjaData data = fresh.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data != null) {
            // A respawned body must not inherit a stance whose beast was dropped with the old one.
            ToggleState.clear(data, BeastCarryAbility.ID);
        }
        if (!BeastCarryAbility.isCarrying(fresh)) {
            return;
        }
        if (data != null) {
            BeastCarryAbility.dropOnDeath(fresh, data);
        } else {
            BeastCarryAbility.release(fresh, false);
        }
    }

    /** A viewer began tracking a body: hand it that body's current load. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer carrier
                && event.getEntity() instanceof ServerPlayer viewer) {
            BeastCarryBroadcast.send(viewer, carrier);
        }
    }

    /**
     * A rejoin restores the stance and the stored body together. If the stance is gone (an admin
     * removed it, or the save is from an older version), the body is put down instead of waiting in
     * NBT forever. Everyone is then told what the newcomer carries, and the newcomer learns what
     * everybody else carries.
     */
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer newcomer) || newcomer.server == null) {
            return;
        }
        INinjaData data = newcomer.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (BeastCarryAbility.isCarrying(newcomer)) {
            if (data != null && ToggleState.isActive(data, BeastCarryAbility.ID)) {
                BeastCarryAbility.refreshLease(newcomer);
            } else {
                BeastCarryAbility.release(newcomer, true);
            }
        } else if (data != null) {
            // A stance without a beast would only drain chakra and refuse every tick; drop it.
            ToggleState.clear(data, BeastCarryAbility.ID);
        }
        BeastCarryBroadcast.send(newcomer, newcomer);
        for (ServerPlayer other : newcomer.server.getPlayerList().getPlayers()) {
            if (other == newcomer) {
                continue;
            }
            BeastCarryBroadcast.send(newcomer, other);
            BeastCarryBroadcast.send(other, newcomer);
        }
    }

    /** A new client body needs its own load again; viewers get it from StartTracking. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BeastCarryAbility.refreshLease(player);
            BeastCarryBroadcast.send(player, player);
        }
    }
}
