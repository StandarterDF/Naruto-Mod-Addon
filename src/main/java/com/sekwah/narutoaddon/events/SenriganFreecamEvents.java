package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganFreecamAbility;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side support for the Senrigan freecam stance: pins the caster's body to its starting
 * position and cleans up stale anchors. The body left behind is ordinary flesh now - the eye may
 * wander through walls, but it no longer shields the caster from a blow.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganFreecamEvents {

    private SenriganFreecamEvents() {
    }

    /**
     * The world the pinned body belongs to, kept with the coordinates: a bare position would hold
     * the body at those numbers in whatever world the caster travels to next. Kamui makes that
     * concrete - a body pinned at the overworld's x/z high above the pocket's pillar field falls
     * into the void and is rescued only to be pulled straight back down.
     */
    private record Anchor(ResourceKey<Level> dimension, Vec3 pos) {
    }

    /** Last known body position for each caster while the eye is out. */
    private static final Map<UUID, Anchor> ANCHORS = new HashMap<>();

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        serverPlayer.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            boolean on = ToggleState.isActive(ninjaData, SenriganFreecamAbility.ID);
            if (on) {
                ResourceKey<Level> dimension = serverPlayer.level().dimension();
                Anchor anchor = ANCHORS.get(serverPlayer.getUUID());
                if (anchor == null || !anchor.dimension().equals(dimension)) {
                    // A technique may move the body to another world while the eye is out (Kamui, a
                    // step to a friend, a dimension door). The old anchor belongs to the old world:
                    // re-anchor where the body actually arrived instead of dragging it back to
                    // coordinates that mean something else here.
                    anchor = new Anchor(dimension, serverPlayer.position());
                    ANCHORS.put(serverPlayer.getUUID(), anchor);
                }
                serverPlayer.setDeltaMovement(Vec3.ZERO);
                serverPlayer.fallDistance = 0.0F;
                serverPlayer.hurtMarked = true;
                double dx = serverPlayer.getX() - anchor.pos().x;
                double dy = serverPlayer.getY() - anchor.pos().y;
                double dz = serverPlayer.getZ() - anchor.pos().z;
                if (Math.sqrt(dx * dx + dy * dy + dz * dz) > 1.0D) {
                    serverPlayer.teleportTo(anchor.pos().x, anchor.pos().y, anchor.pos().z);
                }
            } else {
                ANCHORS.remove(serverPlayer.getUUID());
            }
        });
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            ANCHORS.remove(serverPlayer.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            ANCHORS.remove(serverPlayer.getUUID());
        }
    }
}