package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.abilities.RasenganCoatings;
import com.sekwah.narutoaddon.abilities.jutsus.RasenganJutsuAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundRasenganPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tells clients which bodies are holding a Rasengan, how far it has grown and which coating it has.
 *
 * <p>The channel itself is synced only to its caster's own client, which is enough for the HUD but
 * not for the sphere model: other viewers would see only particles, and a clone's ever-growing
 * sphere was never sent at all. This broadcaster stamps the small visual state on the tracking
 * clients (and the caster) whenever it changes, or every {@link #INTERVAL_TICKS} ticks while the
 * sphere is growing so the rendered sphere keeps pace with the server's charge.</p>
 *
 * <p>Bodies are keyed by the entity object rather than by id so a removed clone does not linger in
 * the sender map; clients prune a body whose updates stop arriving through the packet timestamp.</p>
 */
public final class RasenganBroadcast {

    /** How many ticks may pass between charge updates while a sphere is held. */
    public static final int INTERVAL_TICKS = 4;

    /** The last state sent for each body; weak so logged-out casters and removed clones do not linger. */
    private static final Map<Entity, Sent> LAST_SENT = new WeakHashMap<>();

    private RasenganBroadcast() {
    }

    /** One sent state: enough to tell a transition from a routine charge update. */
    private record Sent(int entityId, boolean active, int ticks, int flags) {
    }

    /** Called from the server player tick, next to the other per-player syncs. */
    public static void tick(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (data == null || !RasenganJutsuAbility.ID.equals(data.getCurrentlyChanneledAbility())) {
            tickBody(player, false, 0, 0);
            return;
        }
        tickBody(player, true, data.getCurrentlyChanneledTicks(), RasenganCoatings.coatingFlags(data));
    }

    /**
     * Records and, when needed, publishes the sphere state of one body. Called every server tick
     * for players from {@link #tick(ServerPlayer)} and for shadow clones from their Rasengan hold.
     */
    public static void tickBody(Entity body, boolean active, int chargeTicks, int coatingFlags) {
        if (body == null) {
            return;
        }
        int entityId = body.getId();
        Sent previous = LAST_SENT.get(body);
        if (!active) {
            if (previous == null || !previous.active()) {
                return;
            }
            LAST_SENT.remove(body);
            send(body, new ClientboundRasenganPacket(entityId, false, 0, 0));
            return;
        }
        int ticks = Math.max(0, chargeTicks);
        if (previous != null
                && previous.active()
                && previous.entityId() == entityId
                && previous.flags() == coatingFlags
                && ticks >= previous.ticks()
                && ticks - previous.ticks() < INTERVAL_TICKS) {
            return;
        }
        LAST_SENT.put(body, new Sent(entityId, true, ticks, coatingFlags));
        send(body, new ClientboundRasenganPacket(entityId, true, ticks, coatingFlags));
    }

    private static void send(Entity body, ClientboundRasenganPacket packet) {
        if (body instanceof ServerPlayer player) {
            PacketHandler.sentToTrackingAndSelf(packet, player);
        } else {
            PacketHandler.sentToTracking(packet, body);
        }
    }

    /** Hands one player's current sphere state to one viewer, for a login or start of tracking. */
    public static void send(ServerPlayer viewer, ServerPlayer subject) {
        PacketHandler.sendToPlayer(stateOf(subject), viewer);
    }

    /** Forgets what was last sent for a player who left, so a rejoin starts clean. */
    public static void forget(ServerPlayer player) {
        LAST_SENT.remove(player);
    }

    private static ClientboundRasenganPacket stateOf(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (data == null || !RasenganJutsuAbility.ID.equals(data.getCurrentlyChanneledAbility())) {
            return new ClientboundRasenganPacket(player.getId(), false, 0, 0);
        }
        return new ClientboundRasenganPacket(player.getId(), true,
                data.getCurrentlyChanneledTicks(), RasenganCoatings.coatingFlags(data));
    }
}
