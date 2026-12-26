package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.client.renderer.SensingEspRenderer;
import com.sekwah.narutoaddon.client.renderer.SkyBlockRenderer;
import com.sekwah.narutoaddon.client.sky.KamuiMoteParticle;
import com.sekwah.narutoaddon.client.sky.KamuiSkyEffects;
import com.sekwah.narutoaddon.client.sky.SkyBlockSky;
import com.sekwah.narutoaddon.client.vortex.KamuiVortexRenderer;
import com.sekwah.narutoaddon.particle.NarutoParticles;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-side renderers and shaders of the addon's own blocks.
 *
 * <p>Kept in its own client-only class so a dedicated server never loads a class that mentions a
 * renderer or shader type.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class NarutoClientRenderers {

    private NarutoClientRenderers() {
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(NarutoBlocks.SKY_BLOCK_ENTITY.get(), SkyBlockRenderer::new);
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) {
        SkyBlockSky.onRegisterShaders(event);
        KamuiVortexRenderer.onRegisterShaders(event);
        ByakuganPostEffect.onRegisterShaders(event);
        SensingEspRenderer.onRegisterShaders(event);
    }

    @SubscribeEvent
    public static void registerDimensionEffects(RegisterDimensionSpecialEffectsEvent event) {
        event.register(new ResourceLocation("narutoaddon", "kamui"), new KamuiSkyEffects());
    }

    @SubscribeEvent
    public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(NarutoParticles.KAMUI_MOTE.get(), sprites ->
                (type, level, x, y, z, xSpeed, ySpeed, zSpeed) -> {
                    KamuiMoteParticle particle = new KamuiMoteParticle(level, x, y, z, xSpeed, ySpeed, zSpeed);
                    particle.pickSprite(sprites);
                    return particle;
                });
    }
}
