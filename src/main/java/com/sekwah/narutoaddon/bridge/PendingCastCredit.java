package com.sekwah.narutoaddon.bridge;

import com.sekwah.narutomod.registries.NarutoRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Arms one cast of an addon ability that is about to travel through the <em>base</em> mod's combo
 * packet, so the proxy can credit the mastery for it.
 *
 * <p>The base mod's {@code ServerAbilityActivatePacket} / {@code ServerAbilityChannelPacket} run
 * {@code performServer} but have no notion of mastery, and they are part of the shipped jar - there
 * is no seam to edit. A mixin does see the packet before the work is queued, but the actual cast
 * happens later inside {@code enqueueWork}, so the proxies cannot be told "this call came from the
 * combo keys" by inspecting the call stack.</p>
 *
 * <p>Hence the two-step handshake: a mixin arms one cast at the packet's HEAD, and
 * {@link AbilityProxy#performServer} claims the arm when the very same player casts the very same
 * ability. The arm expires after a few ticks so a refused cast (no chakra, closed gate) can never
 * leak into an unrelated tick of a stance that happens to be running.</p>
 */
public final class PendingCastCredit {

    /** How long an arm stays valid, in game ticks. The queued packet work runs in the same or next tick. */
    private static final long TTL_TICKS = 20L;

    private record Arm(ResourceLocation ability, long armedAt) {
    }

    private static final Map<UUID, Arm> ARMED = new HashMap<>();

    private PendingCastCredit() {
    }

    /** Arms one cast for this player; the next matching {@code performServer} takes it. */
    public static void arm(Player player, com.sekwah.narutomod.abilities.Ability ability) {
        ResourceLocation id = idOf(ability);
        if (id == null) {
            return;
        }
        ARMED.put(player.getUUID(), new Arm(id, player.level().getGameTime()));
    }

    /**
     * @return {@code true} exactly once for the cast that was armed, {@code false} for every other
     *         call (including a late or unrelated one).
     */
    public static boolean claim(Player player, com.sekwah.narutomod.abilities.Ability ability) {
        UUID uuid = player.getUUID();
        Arm arm = ARMED.get(uuid);
        if (arm == null) {
            return false;
        }
        ResourceLocation id = idOf(ability);
        if (id == null || !arm.ability().equals(id)) {
            return false;
        }
        ARMED.remove(uuid);
        return player.level().getGameTime() - arm.armedAt() <= TTL_TICKS;
    }

    private static ResourceLocation idOf(com.sekwah.narutomod.abilities.Ability ability) {
        if (ability == null) {
            return null;
        }
        return NarutoRegistries.ABILITIES.getResourceKey(ability)
                .map(ResourceKey::location)
                .orElse(null);
    }
}
