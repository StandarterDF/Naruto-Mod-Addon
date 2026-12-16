package com.sekwah.narutoaddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The beasts other bodies (and the local player) are carrying on their shoulders, as last stamped by
 * the server.
 *
 * <p>The carried body is not an entity in the world, so there is no entity tracking to read it from:
 * the server sends its NBT ({@code network/BeastCarryBroadcast}) and this cache rebuilds a stand-in
 * entity for the renderer. Keyed by the carrier's entity id, because that is what the render event
 * has at hand. The NBT cache is level-independent and survives level changes (it is only dropped on
 * logout); the stand-ins belonged to one level and are rebuilt when the level changes.</p>
 *
 * <p>The stand-in is built lazily on the client thread, when the level is available, and is never
 * added to the world - it only exists to hand a model and a texture to an entity renderer.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientBeastCarry {

    private static final Map<Integer, CompoundTag> LOADS = new HashMap<>();
    private static final Map<Integer, Entity> STAND_INS = new HashMap<>();
    private static ClientLevel level;

    private ClientBeastCarry() {
    }

    /** Applies the load stamped by the server; null or empty clears the body. */
    public static void set(int carrierId, @Nullable CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            LOADS.remove(carrierId);
            STAND_INS.remove(carrierId);
            return;
        }
        CompoundTag previous = LOADS.put(carrierId, tag.copy());
        if (previous == null || !previous.equals(tag)) {
            // The body changed: rebuild it from the new NBT instead of keeping a stale model.
            STAND_INS.remove(carrierId);
        }
    }

    /** The stand-in for one carrier, or null when that body carries nothing. */
    @Nullable
    public static Entity carried(int carrierId) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == null) {
            return null;
        }
        if (level == null) {
            // The load may have been stamped before the client had a level to build the stand-in in.
            level = current;
        } else if (current != level) {
            // The NBT is level-independent; only the stand-ins belonged to the old level.
            STAND_INS.clear();
            level = current;
        }
        if (!LOADS.containsKey(carrierId)) {
            return null;
        }
        return STAND_INS.computeIfAbsent(carrierId, id ->
                EntityType.create(LOADS.get(id), current).orElse(null));
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        LOADS.clear();
        STAND_INS.clear();
        level = null;
    }
}
