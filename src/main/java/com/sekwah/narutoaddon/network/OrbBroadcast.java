package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundOrbStatePacket;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Sends the visual state of the Six Paths and Tenseigan orb halos to every viewer.
 *
 * <p>The halo renderers used to read each player's addon capability. That snapshot is owner-only,
 * so a remote player always looked as if they had no active mode, unlock or orbs. This broadcaster
 * keeps the two small counts on the same change-only and start-tracking schedule as the aura.</p>
 */
public final class OrbBroadcast {

    private static final int INTERVAL_TICKS = 5;
    private static final Map<ServerPlayer, ClientboundOrbStatePacket> LAST_SENT = new WeakHashMap<>();

    private OrbBroadcast() {
    }

    public static void tick(ServerPlayer player) {
        if (player.tickCount % INTERVAL_TICKS != 0) {
            return;
        }
        ClientboundOrbStatePacket state = stateOf(player);
        ClientboundOrbStatePacket last = LAST_SENT.get(player);
        if (last != null && last.matches(state)) {
            return;
        }
        LAST_SENT.put(player, state);
        PacketHandler.sentToTrackingAndSelf(state, player);
    }

    public static void send(ServerPlayer viewer, ServerPlayer subject) {
        PacketHandler.sendToPlayer(stateOf(subject), viewer);
    }

    public static void forget(ServerPlayer player) {
        LAST_SENT.remove(player);
    }

    private static ClientboundOrbStatePacket stateOf(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return new ClientboundOrbStatePacket(player.getId(), 0, 0);
        }
        boolean sixPathsActive = ToggleState.isActive(data, SixPathsModeAbility.ID);
        int sixPaths = sixPathsActive
                ? Mth.clamp(SixPathsModeAbility.orbs(player), 0, SixPathsModeAbility.MAX_ORBS)
                : 0;
        boolean truthOrbs = SkillTree.hasUnlock(
                data.getSkillData().getUnlocked(), "mechanic:truth_orbs");
        // While the mode is held, the mode ring replaces the eye ring, so viewers see the Tenseigan
        // counter as zero. Only the visual channel changes; the eye's counter and mechanic are intact.
        int tenseigan = !sixPathsActive && ToggleState.isActive(data, TenseiganAbility.ID) && truthOrbs
                ? TenseiganAbility.orbs(data)
                : 0;
        return new ClientboundOrbStatePacket(player.getId(), sixPaths, tenseigan);
    }
}
