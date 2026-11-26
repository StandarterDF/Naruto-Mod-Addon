package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.network.s2c.ClientboundAuraCodePacket;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tells clients which stance each body is wearing.
 *
 * <p>The look of a stance is a shell drawn by {@code ModeAuraLayer}, and whether to draw it is read
 * from the capability on the client. That works for the local player only: the addon's state (gate
 * count, open stances, sage mode) is synced to the owner's own client and nobody else's, so until
 * this existed every other player looked plain to everyone - a cloak no one but its caster could
 * see. The server now decides the {@link ModeAura#codeOf code} and broadcasts it to the players who
 * can actually see that body; the client keeps it in {@code ClientAuraCodes} and the renderer reads
 * it back.</p>
 *
 * <p>Sent on change only, checked every {@link #INTERVAL_TICKS} ticks: the code is one byte, so the
 * traffic is a rounding error compared to the capability snapshots already going out. Bodies whose
 * caster is out of sight stop being tracked and stop mattering; when they come back,
 * {@code PlayerEvent.StartTracking} sends the current code again.</p>
 */
public final class AuraBroadcast {

    /** How often the stance is compared with what was last sent, in ticks. */
    public static final int INTERVAL_TICKS = 5;

    /** The last code sent per caster; weak so a logged-out player does not linger. */
    private static final Map<ServerPlayer, Integer> LAST_SENT = new WeakHashMap<>();

    private AuraBroadcast() {
    }

    /** Called from the server tick, next to the other per-player syncs. */
    public static void tick(ServerPlayer player) {
        if (player.tickCount % INTERVAL_TICKS != 0) {
            return;
        }
        int code = codeOf(player);
        Integer last = LAST_SENT.get(player);
        if (last != null && last == code) {
            return;
        }
        LAST_SENT.put(player, code);
        PacketHandler.sentToTrackingAndSelf(new ClientboundAuraCodePacket(player.getId(), code), player);
    }

    /** The stance a player is in, as a {@code ModeAura} code. */
    public static int codeOf(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        int code = ModeAura.codeOf(data);
        // A stance that lives on a held item rather than in the capability: the capability cannot
        // see it, so the server stamps the code from the blade itself. Only when no stronger stance
        // is already up, because two shells never blend.
        if (code == ModeAura.NONE
                && com.sekwah.narutoaddon.item.weapons.SamehadaItem.isCloakActive(player.getMainHandItem())) {
            return ModeAura.SAMEHADA_CLOAK;
        }
        // An ally standing under somebody's divided cloak wears that shell without owning the
        // stance, so the code is stamped on them here. Their own aura, if they have one, wins.
        if (code == ModeAura.NONE && DividedCloakAbility.hasSharedAura(player)) {
            return ModeAura.DIVIDED_CLOAK;
        }
        return code;
    }

    /** Hands one player's current stance to one viewer, for a login or a start of tracking. */
    public static void send(ServerPlayer viewer, ServerPlayer subject) {
        PacketHandler.sendToPlayer(new ClientboundAuraCodePacket(subject.getId(), codeOf(subject)), viewer);
    }

    /** Forgets what was last sent to a player who left, so a rejoin sends its stance again. */
    public static void forget(ServerPlayer player) {
        LAST_SENT.remove(player);
    }
}
