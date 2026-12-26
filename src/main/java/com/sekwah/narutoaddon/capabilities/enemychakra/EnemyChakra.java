package com.sekwah.narutoaddon.capabilities.enemychakra;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundEnemyChakraPacket;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.network.PacketDistributor;

/**
 * Hidden chakra pool attached to any living entity (mob or player), stored in the entity's persistent
 * data. The pool scales with maximum health and, for mobs with a Naruto style, with their rolled
 * strength (eye, gates, mini-boss elite, trait), and drives debuffs at low ratios.
 */
public final class EnemyChakra {

    public static final float CHAKRA_PER_HEALTH = 4.0f;

    /** The node that teaches a caster to reach another body's pool at all. */
    public static final String POOL_UNLOCK = "mechanic:enemy_chakra_pool";

    private static final String KEY_CHAKRA = "narutoaddon:enemy_chakra";
    private static final String KEY_MAX = "narutoaddon:enemy_chakra_max";
    private static final String KEY_HIT_AT = "narutoaddon:enemy_chakra_hit_at";
    private static final String KEY_SILENCED_UNTIL = "narutoaddon:silenced_until";
    /**
     * Set by {@link #drain(LivingEntity, float)} only: marks a pool emptied or thinned by somebody
     * else (a player's Byakugan or chakra technique). The debuffs in
     * {@code EnemyChakraEvents} read this flag, so a mob that spends its own chakra on a technique
     * (via {@link #spend(LivingEntity, float)}) is not slowed, blinded and silenced by its own
     * casting. The flag is cleared once the pool recovers to full or is reset.
     */
    private static final String KEY_EXTERNALLY_DRAINED = "narutoaddon:enemy_chakra_external";

    private EnemyChakra() {
    }

    /**
     * Whether this caster has learned to reach another body's hidden pool. Only the reaching is
     * gated: the debuffs the pool hands out are consequences of a drain that already happened, so a
     * target never needs the node for them to apply.
     */
    public static boolean canReach(INinjaData casterData) {
        return casterData != null
                && SkillTree.hasUnlock(casterData.getSkillData().getUnlocked(), POOL_UNLOCK);
    }

    private static float baseMax(LivingEntity e) {
        float value = e.getMaxHealth() * CHAKRA_PER_HEALTH;
        if (e instanceof Mob mob) {
            value *= Math.max(1.0f, MobArts.chakraMultiplier(mob));
        }
        return value;
    }

    public static float max(LivingEntity e) {
        CompoundTag data = e.getPersistentData();
        if (data.contains(KEY_MAX)) {
            return data.getFloat(KEY_MAX);
        }
        float value = baseMax(e);
        data.putFloat(KEY_MAX, value);
        return value;
    }

    public static float pool(LivingEntity e) {
        CompoundTag data = e.getPersistentData();
        if (!data.contains(KEY_CHAKRA)) {
            float value = max(e);
            data.putFloat(KEY_CHAKRA, value);
            return value;
        }
        return data.getFloat(KEY_CHAKRA);
    }

    public static float ratio(LivingEntity e) {
        float m = max(e);
        if (m <= 0.0f) {
            return 1.0f;
        }
        return pool(e) / m;
    }

    /**
     * Spends chakra taken out by somebody else (an enemy technique, a gentle-fist hit, a weapon
     * that drinks chakra). Marks the body as externally drained, which is what turns the low-pool
     * consequences in {@code EnemyChakraEvents} on.
     */
    public static void drain(LivingEntity e, float amount) {
        float current = pool(e);
        float next = Math.max(0.0f, current - amount);
        e.getPersistentData().putFloat(KEY_CHAKRA, next);
        e.getPersistentData().putLong(KEY_HIT_AT, e.level().getGameTime());
        e.getPersistentData().putBoolean(KEY_EXTERNALLY_DRAINED, true);
        if (next != current) {
            syncRatio(e);
        }
    }

    /**
     * Spends chakra the body itself is casting with. Deliberately does not set the external-drain
     * flag and does not touch the regeneration clock: a mob paying for its own jutsu is not a
     * victim of a chakra attack and must not be slowed, blinded or silenced by its own spending.
     */
    public static void spend(LivingEntity e, float amount) {
        float current = pool(e);
        float next = Math.max(0.0f, current - amount);
        if (next == current) {
            return;
        }
        e.getPersistentData().putFloat(KEY_CHAKRA, next);
        syncRatio(e);
    }

    /** @return whether this body's pool was thinned by somebody else's technique (drives debuffs). */
    public static boolean isExternallyDrained(LivingEntity e) {
        return e.getPersistentData().getBoolean(KEY_EXTERNALLY_DRAINED);
    }

    /**
     * Recomputes the cached maximum after the body's max health changed (power-boosted mobs). Keeps
     * the current fill ratio, so a mob that was full stays full and a drained one stays drained by
     * the same share of a larger pool.
     */
    public static void refreshMax(LivingEntity e) {
        CompoundTag data = e.getPersistentData();
        float oldMax = max(e);
        float newMax = baseMax(e);
        if (oldMax <= 0.0f || Math.abs(newMax - oldMax) < 1.0E-4f) {
            return;
        }
        float ratio = Math.min(1.0f, Math.max(0.0f, pool(e) / oldMax));
        data.putFloat(KEY_MAX, newMax);
        data.putFloat(KEY_CHAKRA, newMax * ratio);
        syncRatio(e);
    }

    /** Copies the hidden-pool state between two bodies (used when a mob wears a henge body). */
    public static void copyState(LivingEntity from, LivingEntity to) {
        CompoundTag src = from.getPersistentData();
        CompoundTag dst = to.getPersistentData();
        for (String key : new String[] {KEY_CHAKRA, KEY_MAX, KEY_HIT_AT, KEY_SILENCED_UNTIL,
                KEY_EXTERNALLY_DRAINED}) {
            if (src.contains(key)) {
                dst.put(key, src.get(key).copy());
            } else {
                dst.remove(key);
            }
        }
    }

    public static void restore(LivingEntity e, float amount) {
        float current = pool(e);
        float m = max(e);
        float next = Math.min(m, current + amount);
        if (next == current) {
            if (current >= m) {
                e.getPersistentData().remove(KEY_EXTERNALLY_DRAINED);
            }
            return;
        }
        e.getPersistentData().putFloat(KEY_CHAKRA, next);
        if (next >= m) {
            e.getPersistentData().remove(KEY_EXTERNALLY_DRAINED);
        }
        syncRatio(e);
    }

    public static void reset(LivingEntity e) {
        e.getPersistentData().remove(KEY_EXTERNALLY_DRAINED);
        float m = max(e);
        if (pool(e) == m) {
            return;
        }
        e.getPersistentData().putFloat(KEY_CHAKRA, m);
        syncRatio(e);
    }

    /**
     * Pushes the current ratio to every client that tracks this body, so the Byakugan can dim its
     * picture as the pool drains and drop the body from the through-wall view once it is empty.
     * Client-side changes are never authoritative and do not broadcast.
     */
    private static void syncRatio(LivingEntity e) {
        if (e.level().isClientSide || !(e.level() instanceof ServerLevel)) {
            return;
        }
        PacketHandler.NARUTO_CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e),
                new ClientboundEnemyChakraPacket(e.getId(), ratio(e)));
    }

    public static int tier(float ratio) {
        if (ratio <= 0.0f) {
            return 5;
        }
        if (ratio < 0.10f) {
            return 4;
        }
        if (ratio < 0.25f) {
            return 3;
        }
        if (ratio < 0.50f) {
            return 2;
        }
        if (ratio < 0.75f) {
            return 1;
        }
        return 0;
    }

    public static long lastHitAt(LivingEntity e) {
        return e.getPersistentData().getLong(KEY_HIT_AT);
    }

    public static void silence(LivingEntity e, int ticks) {
        e.getPersistentData().putLong(KEY_SILENCED_UNTIL, e.level().getGameTime() + ticks);
    }

    public static boolean isSilenced(LivingEntity e) {
        return e.getPersistentData().getLong(KEY_SILENCED_UNTIL) > e.level().getGameTime();
    }
}