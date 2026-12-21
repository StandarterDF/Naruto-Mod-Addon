package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.util.FireIgnition;
import com.sekwah.narutoaddon.util.FireLight;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * World upkeep for fire technique leftovers: temporary light from the breath and fireball, and
 * chain reactions of paper bombs and seal traps caught in another paper bomb's blast.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FireEffectsEvents {

    private FireEffectsEvents() {
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
            FireLight.tick(level);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            FireLight.forget(level);
        }
    }

    /**
     * A paper bomb going off sets off other paper bombs, seal traps and TNT minecarts nearby.
     * Placed paper bomb blocks and TNT blocks already chain through vanilla's {@code wasExploded};
     * entities and seal traps had no such path and needed this bridge.
     */
    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity source = event.getExplosion().getDirectSourceEntity();
        if (!(source instanceof com.sekwah.narutomod.entity.item.PaperBombEntity
                || source instanceof com.sekwah.narutoaddon.entity.item.PaperBombEntity)) {
            return;
        }
        Vec3 center = event.getExplosion().getPosition();
        double radius = Math.max(2.0d, NarutoConfig.paperbombExplosionRadius + 1.0d);
        AABB area = new AABB(center, center).inflate(radius);
        FireIgnition.igniteFireSensitiveEntities(level, area, entity -> entity != source);
    }
}
