package com.sekwah.narutoaddon.bridge;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Marks a channel that ends for a reason of its own, so the generic end-of-hold message is not
 * printed over the reason the technique just gave.
 *
 * <p>The base mod has one way to close a channel: {@code NinjaData#setCurrentlyChanneledAbility(
 * player, null)}. It always says "you stopped holding" and resets the held ticks, whether the caster
 * really let the keys go or the server ended the hold because the upkeep could not be paid, a target
 * walked away or the technique finished itself. That message lands on the action bar in the same
 * tick as the real refusal, so it replaces it - which is why a hold on cooldown looked like a hold
 * that was released instantly.</p>
 *
 * <p>A mark is bound to one game tick. The base loop refuses an upkeep and closes the channel in the
 * same tick, so a mark can never leak into a later real release: {@link #consume(Player)} throws away
 * an older mark instead of honouring it. The map is keyed weakly so a player who logs out cannot
 * leave an entry behind.</p>
 */
public final class ChannelEnd {

    private static final Map<Player, Long> SILENT_ENDS = new WeakHashMap<>();

    private ChannelEnd() {
    }

    /** A server-side reason ends the channel; the technique has already said (or will say) why. */
    public static void markSilent(Player player) {
        if (player == null || player.level() == null || player.level().isClientSide) {
            return;
        }
        SILENT_ENDS.put(player, player.level().getGameTime());
    }

    /**
     * @return true when this close belongs to a server-side refusal from this very tick, so the
     *         generic message must be skipped. A stale mark is dropped and reported as false.
     */
    public static boolean consume(Player player) {
        if (player == null || player.level() == null) {
            return false;
        }
        Long markedAt = SILENT_ENDS.remove(player);
        return markedAt != null && markedAt == player.level().getGameTime();
    }

    /** Closes the channel without the generic "you stopped holding" line. */
    public static void end(Player player, INinjaData ninjaData) {
        if (player == null || ninjaData == null) {
            return;
        }
        markSilent(player);
        ninjaData.setCurrentlyChanneledAbility(player, null);
    }
}
