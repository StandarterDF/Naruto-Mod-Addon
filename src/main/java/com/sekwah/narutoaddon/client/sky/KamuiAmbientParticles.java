package com.sekwah.narutoaddon.client.sky;

import com.sekwah.narutoaddon.abilities.jutsus.KamuiJutsuAbility;
import com.sekwah.narutoaddon.particle.NarutoParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Spawns rare black motes around the player while they are inside the Kamui pocket dimension.
 *
 * <p>Purely client-side ambience: nothing is sent to the server, so it cannot affect gameplay or
 * other players' clients. The particles are spawned on the client level only and disappear on
 * their own after a couple of seconds.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class KamuiAmbientParticles {

    /** Average one particle per 30 client ticks, so the void stays calm and only occasionally stirs. */
    private static final int SPAWN_CHANCE = 30;

    private KamuiAmbientParticles() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        if (!level.dimension().equals(KamuiJutsuAbility.KAMUI_DIMENSION)) {
            return;
        }
        RandomSource random = level.random;
        if (random.nextInt(SPAWN_CHANCE) != 0) {
            return;
        }

        double angle = random.nextDouble() * Mth.TWO_PI;
        double radius = 2.0d + random.nextDouble() * 9.0d;
        double x = minecraft.player.getX() + Mth.cos((float) angle) * radius;
        double z = minecraft.player.getZ() + Mth.sin((float) angle) * radius;
        double y = minecraft.player.getY() + (random.nextDouble() - 0.2d) * 4.5d;
        double xSpeed = (random.nextDouble() - 0.5d) * 0.3d;
        double ySpeed = 0.02d + random.nextDouble() * 0.12d;
        double zSpeed = (random.nextDouble() - 0.5d) * 0.3d;
        level.addParticle(NarutoParticles.KAMUI_MOTE.get(), x, y, z, xSpeed, ySpeed, zSpeed);
    }
}
