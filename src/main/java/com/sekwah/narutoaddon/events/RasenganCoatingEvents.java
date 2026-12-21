package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.RasenganCoatings;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Upkeep of the water coating's "Drowning" brand: the target keeps having its air held down and
 * takes its water damage in one-second beats for the six seconds the brand lasts.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class RasenganCoatingEvents {

    private RasenganCoatingEvents() {
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(RasenganCoatings.WATER_CHOKE_UNTIL_TAG)) {
            return;
        }
        long now = entity.level().getGameTime();
        long until = data.getLong(RasenganCoatings.WATER_CHOKE_UNTIL_TAG);
        if (now >= until || !entity.isAlive()) {
            data.remove(RasenganCoatings.WATER_CHOKE_UNTIL_TAG);
            data.remove(RasenganCoatings.WATER_CHOKE_SOURCE_TAG);
            return;
        }
        // While branded the body keeps suffocating: air cannot refill even if it leaves water.
        if (entity.getAirSupply() > 0) {
            entity.setAirSupply(0);
        }
        if (entity.tickCount % 20 == 0 && entity.level() instanceof ServerLevel level) {
            Player caster = resolveCaster(level, data.getString(RasenganCoatings.WATER_CHOKE_SOURCE_TAG));
            entity.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.WATER_BULLET,
                    caster, caster), RasenganCoatings.WATER_CHOKE_DPS);
            level.sendParticles(ParticleTypes.SPLASH, entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.6d, entity.getZ(),
                    6, 0.35d, 0.35d, 0.35d, 0.05d);
        }
    }

    private static Player resolveCaster(ServerLevel level, String rawUuid) {
        if (rawUuid == null || rawUuid.isEmpty()) {
            return null;
        }
        try {
            UUID uuid = UUID.fromString(rawUuid);
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(uuid);
            return player != null && !player.isSpectator() ? player : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
