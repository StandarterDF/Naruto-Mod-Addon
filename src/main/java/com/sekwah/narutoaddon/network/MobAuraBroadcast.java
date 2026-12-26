package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.network.s2c.ClientboundAuraCodePacket;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Sends the rolled stance aura of a mob to the players who can see it.
 *
 * <p>Mob styles live in server-side persistent data, so a client cannot work out whether a mob has
 * its gates, curse seal or Susanoo active. The server compares the current {@code ModeAura} code
 * every few ticks and sends it only when it changes; viewers that start tracking the mob later get
 * the current code from {@code events/AuraSyncEvents}.</p>
 */
public final class MobAuraBroadcast {

    /** How often a mob's aura is compared with what was last sent, in ticks. */
    public static final int INTERVAL_TICKS = 5;

    private static final Map<Mob, Integer> LAST_SENT = new WeakHashMap<>();

    private MobAuraBroadcast() {
    }

    /** Called from the mob tick for every styled mob. */
    public static void tick(Mob mob) {
        if (mob == null || mob.level().isClientSide || mob.tickCount % INTERVAL_TICKS != 0) {
            return;
        }
        int code = MobArts.auraCode(mob);
        Integer last = LAST_SENT.get(mob);
        if (last != null && last == code) {
            return;
        }
        LAST_SENT.put(mob, code);
        PacketHandler.sentToTracking(new ClientboundAuraCodePacket(mob.getId(), code), mob);
    }

    /** Hands one mob's current stance to one viewer that just started tracking it. */
    public static void send(ServerPlayer viewer, Mob mob) {
        if (viewer == null || mob == null) {
            return;
        }
        PacketHandler.sendToPlayer(
                new ClientboundAuraCodePacket(mob.getId(), MobArts.auraCode(mob)), viewer);
    }

    /** Sends a mob's aura to every viewer now, for a change made outside the mob tick. */
    public static void resend(Mob mob) {
        if (mob == null || mob.level().isClientSide) {
            return;
        }
        int code = MobArts.auraCode(mob);
        LAST_SENT.put(mob, code);
        PacketHandler.sentToTracking(new ClientboundAuraCodePacket(mob.getId(), code), mob);
    }
}
