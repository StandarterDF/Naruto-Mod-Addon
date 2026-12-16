package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.DeathmarkLogEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Records where a caster with the Senrigan Deathmark mode died, so the deathstep technique can walk
 * them back to that spot.
 *
 * <p>Death leaves its own {@link DeathmarkLogEntity} at the spot, a distinct entity type from the
 * chakra marker log: the two can stand in the world together and neither replaces the other. The
 * coordinate and dimension are kept in a separate slot so the deathstep can cross dimensions.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class SenriganDeathstepEvents {

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!NarutoConfig.senriganEnabled) {
            return;
        }
        if (!player.getPersistentData().getBoolean("narutomod:senriganDeathmark")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        Vec3 spot = player.position();
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData != null) {
            // Clear the previous deathmark log, wherever it was, before placing the new one.
            Vec3 oldLoc = ninjaData.getDeathmarkLoc();
            ResourceLocation oldDim = ninjaData.getDeathmarkDimension();
            if (oldLoc != null && oldDim != null) {
                ServerLevel oldLevel = level.getServer().getLevel(
                        ResourceKey.create(Registries.DIMENSION, oldDim));
                if (oldLevel != null) {
                    net.minecraft.world.level.ChunkPos oldChunk =
                            new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(oldLoc));
                    oldLevel.getChunk(oldChunk.x, oldChunk.z);
                    DeathmarkLogEntity.discardOwnedNear(oldLevel, oldLoc, 4.0d, player);
                }
            }
            // Kept in its own slot and entity type: the log planted with the chakra marker technique
            // is the caster's way home and must not be moved or replaced by dying with this armed.
            DeathmarkLogEntity log = new DeathmarkLogEntity(level, player);
            log.moveTo(spot.x, spot.y, spot.z, player.getYRot(), 0.0f);
            level.addFreshEntity(log);
            player.getPersistentData().putUUID(DeathmarkLogEntity.ENTITY_TAG, log.getUUID());
            ninjaData.setDeathmarkLoc(spot, level.dimension().location());
        }
        player.getPersistentData().putBoolean("narutomod:senriganDeathmark", false);
    }
}