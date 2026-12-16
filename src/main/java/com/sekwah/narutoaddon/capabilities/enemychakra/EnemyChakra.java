package com.sekwah.narutoaddon.capabilities.enemychakra;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundEnemyChakraPacket;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.PacketDistributor;

/**
 * Hidden chakra pool attached to any living entity (mob or player), stored in the entity's persistent
 * data. The pool scales with maximum health and drives debuffs at low ratios.
 */
public final class EnemyChakra {

    public static final float CHAKRA_PER_HEALTH = 4.0f;

    /** The node that teaches a caster to reach another body's pool at all. */
    public static final String POOL_UNLOCK = "mechanic:enemy_chakra_pool";

    private static final String KEY_CHAKRA = "narutoaddon:enemy_chakra";
    private static final String KEY_MAX = "narutoaddon:enemy_chakra_max";
    private static final String KEY_HIT_AT = "narutoaddon:enemy_chakra_hit_at";
    private static final String KEY_SILENCED_UNTIL = "narutoaddon:silenced_until";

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

    public static float max(LivingEntity e) {
        CompoundTag data = e.getPersistentData();
        if (data.contains(KEY_MAX)) {
            return data.getFloat(KEY_MAX);
        }
        float value = e.getMaxHealth() * CHAKRA_PER_HEALTH;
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

    public static void drain(LivingEntity e, float amount) {
        float current = pool(e);
        float next = Math.max(0.0f, current - amount);
        e.getPersistentData().putFloat(KEY_CHAKRA, next);
        e.getPersistentData().putLong(KEY_HIT_AT, e.level().getGameTime());
        if (next != current) {
            syncRatio(e);
        }
    }

    public static void restore(LivingEntity e, float amount) {
        float current = pool(e);
        float m = max(e);
        float next = Math.min(m, current + amount);
        if (next == current) {
            return;
        }
        e.getPersistentData().putFloat(KEY_CHAKRA, next);
        syncRatio(e);
    }

    public static void reset(LivingEntity e) {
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