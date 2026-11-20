package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundHengePacket;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tells clients which body is wearing a henge or the failed sage's frog form.
 *
 * <p>The henge fields are part of the addon snapshot, but that snapshot is pushed only to the
 * capability's owner ({@code AddonDataSync}). Without this every other player looked normal to
 * everyone - a disguised ninja was only disguised to themselves, and a frog was only a frog on its
 * own screen. The server compares the three strings every {@link #INTERVAL_TICKS} ticks and sends
 * them to the players who can see that body; a viewer that just started tracking gets the current
 * state from {@code HengeSyncEvents}.</p>
 */
public final class HengeBroadcast {

    /** How often the henge is compared with what was last sent, in ticks. */
    public static final int INTERVAL_TICKS = 5;

    /** The last state sent per caster; weak so a logged-out player does not linger. */
    private static final Map<ServerPlayer, State> LAST_SENT = new WeakHashMap<>();

    private HengeBroadcast() {
    }

    /** The three strings the client renderer reads: player UUID, mob id and display name. */
    public record State(String target, String entityType, String name) {
    }

    /** Called from the server tick, next to the other per-player syncs. */
    public static void tick(ServerPlayer player) {
        if (player.tickCount % INTERVAL_TICKS != 0) {
            return;
        }
        State state = stateOf(player);
        if (state.equals(LAST_SENT.get(player))) {
            return;
        }
        LAST_SENT.put(player, state);
        PacketHandler.sentToTrackingAndSelf(new ClientboundHengePacket(player.getId(),
                state.target(), state.entityType(), state.name()), player);
    }

    /** Hands one player's current henge to one viewer, for a login or a start of tracking. */
    public static void send(ServerPlayer viewer, ServerPlayer subject) {
        State state = stateOf(subject);
        PacketHandler.sendToPlayer(new ClientboundHengePacket(subject.getId(),
                state.target(), state.entityType(), state.name()), viewer);
    }

    /** Forgets what was last sent to a player who left, so a rejoin sends its state again. */
    public static void forget(ServerPlayer player) {
        LAST_SENT.remove(player);
    }

    private static State stateOf(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return new State("", "", "");
        }
        return new State(data.getHengeTarget(), data.getHengeEntityType(), data.getHengeName());
    }
}
