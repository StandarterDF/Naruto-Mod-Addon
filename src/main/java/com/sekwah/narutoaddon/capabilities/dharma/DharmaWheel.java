package com.sekwah.narutoaddon.capabilities.dharma;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;

/**
 * Tracks per-damage-type adaptation ("Wheel of Dharma" passive). After the first hit of a given
 * damage type, every subsequent hit of the same type within the mastery-scaled window deals half
 * damage.
 *
 * <p>The ledger lives in the persistent data of the body it belongs to, so a shadow clone can carry
 * its own copy of the caster's wheel without a second implementation: the player's methods are the
 * entity methods with a narrower type.</p>
 */
public final class DharmaWheel {

    private static final String ROOT_KEY = "narutoaddon:dharma_wheel";

    private DharmaWheel() {
    }

    /** Stable identifier for a damage type, used as the key inside the stored compound. */
    private static String typeId(DamageSource source) {
        return source.typeHolder().unwrapKey()
                .map(key -> key.location().toString())
                .orElse(source.getMsgId());
    }

    public static boolean isAdapted(Entity entity, DamageSource source) {
        if (entity == null || source == null) {
            return false;
        }
        CompoundTag root = entity.getPersistentData().getCompound(ROOT_KEY);
        String id = typeId(source);
        if (!root.contains(id)) {
            return false;
        }
        CompoundTag entry = root.getCompound(id);
        int hits = entry.getInt("hits");
        long until = entry.getLong("until");
        return hits >= 2 && until > entity.level().getGameTime();
    }

    public static void recordHit(Entity entity, DamageSource source, int windowTicks) {
        if (entity == null || source == null) {
            return;
        }
        long now = entity.level().getGameTime();
        CompoundTag root = entity.getPersistentData().getCompound(ROOT_KEY);
        // Drop expired entries while we are here.
        for (String key : new ArrayList<>(root.getAllKeys())) {
            CompoundTag entry = root.getCompound(key);
            if (entry.getLong("until") <= now) {
                root.remove(key);
            }
        }
        String id = typeId(source);
        CompoundTag entry = root.contains(id) ? root.getCompound(id) : new CompoundTag();
        entry.putInt("hits", entry.getInt("hits") + 1);
        entry.putLong("until", now + windowTicks);
        root.put(id, entry);
        entity.getPersistentData().put(ROOT_KEY, root);
    }

    public static float multiplier(Entity entity, DamageSource source) {
        return isAdapted(entity, source) ? 0.5f : 1.0f;
    }

    public static boolean isAdapted(Player p, DamageSource source) {
        return isAdapted((Entity) p, source);
    }

    public static void recordHit(Player p, DamageSource source, int windowTicks) {
        recordHit((Entity) p, source, windowTicks);
    }

    public static float multiplier(Player p, DamageSource source) {
        return multiplier((Entity) p, source);
    }

    public static void reset(Player p) {
        if (p == null) {
            return;
        }
        p.getPersistentData().remove(ROOT_KEY);
    }

    public static void copy(Player from, Player to) {
        if (from == null || to == null) {
            return;
        }
        if (from.getPersistentData().contains(ROOT_KEY)) {
            to.getPersistentData().put(ROOT_KEY, from.getPersistentData().getCompound(ROOT_KEY).copy());
        } else {
            to.getPersistentData().remove(ROOT_KEY);
        }
    }
}
