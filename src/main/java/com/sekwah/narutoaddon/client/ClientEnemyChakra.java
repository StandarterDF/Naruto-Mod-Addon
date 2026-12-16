package com.sekwah.narutoaddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.WeakHashMap;

/**
 * Client mirror of each living body's hidden chakra reserve ({@code EnemyChakra}), as the ratio
 * {@code pool / max} from 0 to 1. The server owns the real pool in the entity's persistent data and
 * pushes updates over {@code ClientboundEnemyChakraPacket}; the Byakugan reads this mirror to scale
 * the body's chakra picture with what is left inside it. An unknown entity defaults to a full pool,
 * matching the server's lazy initialisation.
 */
public final class ClientEnemyChakra {

    private ClientEnemyChakra() {
    }

    /** Weak keys: a body that leaves the level can be collected instead of pinning the old entity. */
    private static final WeakHashMap<LivingEntity, Float> RATIOS = new WeakHashMap<>();

    /** Stores the ratio the server reported for the entity with the given network id. */
    public static void apply(int entityId, float ratio) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity entity = mc.level.getEntity(entityId);
        if (entity instanceof LivingEntity living) {
            RATIOS.put(living, Mth.clamp(ratio, 0.0f, 1.0f));
        }
    }

    /** @return remaining share of the body's hidden pool, 0..1; 1 when nothing was synced yet. */
    public static float ratio(LivingEntity entity) {
        Float value = RATIOS.get(entity);
        return value == null ? 1.0f : value;
    }

    /** Drops every mirrored ratio, e.g. when leaving a world. */
    public static void clear() {
        RATIOS.clear();
    }
}
