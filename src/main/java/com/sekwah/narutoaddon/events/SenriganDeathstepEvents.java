package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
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
 * <p>Only the coordinate is kept: death used to leave a second copy of the chakra marker log on the
 * ground, which was indistinguishable from the log planted with the marker technique and read as if
 * the caster's own marker had moved. The chakra marker is now left alone, and the death mark lives in
 * its own slot.</p>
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
            // Kept in its own slot: the log planted with the chakra marker technique is the caster's
            // way home and must not be moved by dying with the deathmark armed.
            ninjaData.setDeathmarkLoc(spot, level.dimension().location());
        }
        player.getPersistentData().putBoolean("narutomod:senriganDeathmark", false);
    }
}