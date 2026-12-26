package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.entity.ImpurePlayerEntity;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/**
 * Per-copy and per-squad cooldowns for the adaptive clone techniques.
 *
 * <p>Each cooldown is a plain game-time deadline stored on persistent data: on the copy for the
 * per-clone limit, and on the caster for the shared squad limit. No timers are ticked down, so a
 * reload or an unloading chunk keeps them honest.</p>
 */
public final class CloneCooldowns {

    private static final String PREFIX = "narutoaddon:clone_cd:";
    private static final String SQUAD_PREFIX = "narutoaddon:squad_cd:";

    private CloneCooldowns() {
    }

    public static long now(ShadowCloneEntity clone) {
        return clone.level().getGameTime();
    }

    public static boolean ready(ShadowCloneEntity clone, String id) {
        return clone.getPersistentData().getLong(PREFIX + id) <= now(clone);
    }

    public static void set(ShadowCloneEntity clone, String id, int ticks) {
        if (ticks <= 0) {
            return;
        }
        clone.getPersistentData().putLong(PREFIX + id, now(clone) + ticks);
    }

    public static void setUntil(ShadowCloneEntity clone, String id, long until) {
        clone.getPersistentData().putLong(PREFIX + id, until);
    }

    /**
     * An impure player summon has its own squad clock, so its techniques never share a cooldown
     * with the caster's clones; every other copy keeps the caster's shared squad clock.
     */
    private static CompoundTag squadAnchor(ShadowCloneEntity clone, Player owner) {
        if (clone instanceof ImpurePlayerEntity) {
            return clone.getPersistentData();
        }
        return owner == null ? null : owner.getPersistentData();
    }

    public static boolean squadReady(ShadowCloneEntity clone, Player owner, String id) {
        CompoundTag anchor = squadAnchor(clone, owner);
        return anchor == null || anchor.getLong(SQUAD_PREFIX + id) <= now(clone);
    }

    public static void setSquad(ShadowCloneEntity clone, Player owner, String id, int ticks) {
        CompoundTag anchor = squadAnchor(clone, owner);
        if (anchor == null || ticks <= 0) {
            return;
        }
        anchor.putLong(SQUAD_PREFIX + id, now(clone) + ticks);
    }

    public static void setSquadUntil(Player owner, String id, long until) {
        if (owner != null) {
            owner.getPersistentData().putLong(SQUAD_PREFIX + id, until);
        }
    }

    public static void setSquadUntil(ShadowCloneEntity clone, Player owner, String id, long until) {
        CompoundTag anchor = squadAnchor(clone, owner);
        if (anchor != null) {
            anchor.putLong(SQUAD_PREFIX + id, until);
        }
    }

    public static long squadUntil(Player owner, String id) {
        return owner == null ? 0L : owner.getPersistentData().getLong(SQUAD_PREFIX + id);
    }

    public static long squadUntil(ShadowCloneEntity clone, Player owner, String id) {
        CompoundTag anchor = squadAnchor(clone, owner);
        return anchor == null ? 0L : anchor.getLong(SQUAD_PREFIX + id);
    }

    /** Pays from the copy's own chakra without touching the self-arts reserve. */
    public static boolean spendChakra(ShadowCloneEntity clone, float cost) {
        if (cost <= 0.0f) {
            return true;
        }
        return CloneSelfArts.canSpend(clone, cost) && clone.useCloneChakra(cost);
    }

    /** Whether a copy can still pay a maintenance tick without breaking its self-arts reserve. */
    public static boolean canPayUpkeep(ShadowCloneEntity clone, float cost) {
        return cost <= 0.0f || CloneSelfArts.canSpend(clone, cost);
    }

    public static String tag(String id) {
        return PREFIX + id;
    }

    public static CompoundTag data(ShadowCloneEntity clone) {
        return clone.getPersistentData();
    }
}
