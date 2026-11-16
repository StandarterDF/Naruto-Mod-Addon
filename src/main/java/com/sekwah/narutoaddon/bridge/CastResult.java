package com.sekwah.narutoaddon.bridge;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Says whether the cast that has just run actually did anything, so a failed cast is not practice.
 *
 * <p>Both cast paths call {@code performServer} first and {@code recordMastery} afterwards, with the
 * ability's own body in between. Several techniques return early when there is nothing to do - a
 * tap shorter than the minimum charge, an excavation that uncovered no ore, a clone that never
 * formed - yet the credit was paid anyway. Rather than teaching the packets what counts, the
 * technique marks its own failure here and the credit is skipped for that one tick.</p>
 *
 * <p>The mark is per player and per technique and lives for a single tick, so it can never silence
 * an unrelated later cast.</p>
 */
public final class CastResult {

    private record Mark(ResourceLocation ability, long tick) {
    }

    private static final Map<UUID, Mark> MARKS = new HashMap<>();

    private CastResult() {
    }

    /** Marks this cast as having produced nothing; the credit for it will be skipped. */
    public static void failed(Player player, Ability ability) {
        ResourceLocation id = idOf(ability);
        if (id == null) {
            return;
        }
        MARKS.put(player.getUUID(), new Mark(id, player.level().getGameTime()));
    }

    /**
     * @return {@code false} when this very cast was marked as failed, {@code true} in every other
     *         case (including a technique that never reports failures at all).
     */
    public static boolean counted(Player player, Ability ability) {
        UUID uuid = player.getUUID();
        Mark mark = MARKS.get(uuid);
        if (mark == null) {
            return true;
        }
        long now = player.level().getGameTime();
        if (now - mark.tick() > 0L) {
            MARKS.remove(uuid);
            return true;
        }
        ResourceLocation id = idOf(ability);
        if (id == null || !mark.ability().equals(id)) {
            return true;
        }
        MARKS.remove(uuid);
        return false;
    }

    private static ResourceLocation idOf(Ability ability) {
        return ability == null ? null : NarutoAbilities.idOf(ability);
    }
}
