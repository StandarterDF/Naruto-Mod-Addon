package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.network.s2c.ClientboundGenjutsuTimerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * Keeps the caster's client told how long each of their illusions still holds.
 *
 * <p>The illusion itself lives in the victim's persistent data and stays on the server. The only
 * thing a client may know is the time left, and only the caster's client: a bystander has no interest
 * in somebody else's puppet and must not see the tag at all. There is no periodic sweep - the state
 * is sent when the illusion is laid ({@code GenjutsuEvents#apply}), when it is lifted
 * ({@code GenjutsuEvents#clear}) and when the caster starts tracking the victim again after a login,
 * a dimension change or coming back into range ({@code events/GenjutsuSyncEvents}).</p>
 */
public final class GenjutsuBroadcast {

    private GenjutsuBroadcast() {
    }

    /** Hands one victim's time left to its caster; {@code ticks <= 0} clears the tag. */
    public static void send(Player caster, Mob victim, int ticks) {
        if (caster instanceof ServerPlayer serverPlayer) {
            PacketHandler.sendToPlayer(
                    new ClientboundGenjutsuTimerPacket(victim.getId(), ticks), serverPlayer);
        }
    }

    /**
     * Re-sends the remaining time when the caster starts tracking the victim again. A caster who
     * logged out, changed dimension or simply walked away and came back missed the original apply,
     * and the illusion would otherwise run without a visible timer.
     */
    public static void onTracking(ServerPlayer viewer, Mob victim) {
        if (!GenjutsuEvents.isUnderGenjutsu(victim)) {
            return;
        }
        UUID caster = GenjutsuEvents.getCasterUUID(victim);
        if (caster == null || !viewer.getUUID().equals(caster)) {
            return;
        }
        long left = GenjutsuEvents.getEnd(victim) - victim.level().getGameTime();
        if (left > 0L) {
            send(viewer, victim, (int) Math.min(left, Integer.MAX_VALUE));
        }
    }
}
