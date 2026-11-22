package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundPhasingPacket;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tells clients which bodies are currently out of phase.
 *
 * <p>The Kamui phase is not a spectator body: the renderer has no idea about {@code noPhysics}, so
 * without this every viewer - the caster included - drew a solid player model walking through stone,
 * with armour and held items on it, while the camera sat inside a wall. The server compares the
 * stance every {@link #INTERVAL_TICKS} ticks and sends it to the players who can see that body; the
 * client keeps it in {@code ClientPhasing} and the renderer, the fog and the level culling read it
 * back.</p>
 *
 * <p>The last sent value carries the entity id as well as the state: a respawn gives the same
 * {@link ServerPlayer} a new id, and a body that is still phasing has to be restamped under that new
 * id instead of being judged "unchanged".</p>
 */
public final class PhasingBroadcast {

    /** How often the stance is compared with what was last sent, in ticks. */
    public static final int INTERVAL_TICKS = 5;

    /** The last state sent per caster; weak so a logged-out player does not linger. */
    private static final Map<ServerPlayer, Sent> LAST_SENT = new WeakHashMap<>();

    private PhasingBroadcast() {
    }

    /** One stamp: which body was labelled, and with what. */
    private record Sent(int entityId, boolean phasing) {
    }

    /** Called from the server tick, next to the other per-player syncs. */
    public static void tick(ServerPlayer player) {
        if (player.tickCount % INTERVAL_TICKS != 0) {
            return;
        }
        Sent state = new Sent(player.getId(), isPhasing(player));
        if (state.equals(LAST_SENT.get(player))) {
            return;
        }
        LAST_SENT.put(player, state);
        PacketHandler.sentToTrackingAndSelf(
                new ClientboundPhasingPacket(player.getId(), state.phasing()), player);
    }

    /** @return whether that player's body is currently in the phasing stance. */
    public static boolean isPhasing(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return data != null && KamuiPhaseAbility.isActive(data);
    }

    /** Hands one player's current state to one viewer, for a login or a start of tracking. */
    public static void send(ServerPlayer viewer, ServerPlayer subject) {
        PacketHandler.sendToPlayer(
                new ClientboundPhasingPacket(subject.getId(), isPhasing(subject)), viewer);
    }

    /** Forgets what was last sent to a player who left, so a rejoin sends its state again. */
    public static void forget(ServerPlayer player) {
        LAST_SENT.remove(player);
    }
}
