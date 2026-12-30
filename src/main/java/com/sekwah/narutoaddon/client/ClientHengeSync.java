package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Client-only half of {@code HengeBroadcast}: writes the henge strings onto the body they belong
 * to, rather than onto the local player.
 *
 * <p>It sits in its own class so the packet class can stay loadable on a dedicated server: the
 * {@code DistExecutor} lambda only touches this class on the client.</p>
 */
public final class ClientHengeSync {

    private ClientHengeSync() {
    }

    /** Applies one body's henge to that body's client-side capability. */
    public static void apply(int entityId, String target, String entityType, String name,
                             String originalType, String originalName) {
        if (Minecraft.getInstance().level == null) {
            return;
        }
        Entity entity = Minecraft.getInstance().level.getEntity(entityId);
        if (entity instanceof Player player) {
            player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
                data.setHengeTarget(target);
                data.setHengeEntityType(entityType);
                data.setHengeName(name);
            });
        } else if (entity != null) {
            ClientMobHengeData.apply(entityId, target, name, originalType, originalName);
        } else if (!originalType.isEmpty() || (target.isEmpty() && name.isEmpty() && entityType.isEmpty())) {
            // Mob packets carry the original type, so they are safe to keep by id even when the
            // add-entity packet has not reached the client yet; a clear packet for a gone entity
            // has no payload at all and removes the stale entry.
            ClientMobHengeData.apply(entityId, target, name, originalType, originalName);
        }
    }
}
