package com.sekwah.narutoaddon.particle;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * Particle types of the addon.
 *
 * <p>The types live in a common registry so both sides know them; the visual providers are
 * registered on the client only (see {@code NarutoClientRenderers}).</p>
 */
public final class NarutoParticles {

    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, "narutoaddon");

    /** A near-black mote drifting through the Kamui void. */
    public static final RegistryObject<SimpleParticleType> KAMUI_MOTE =
            PARTICLE_TYPES.register("kamui_mote", () -> new SimpleParticleType(false));

    private NarutoParticles() {
    }

    public static void register(IEventBus eventBus) {
        PARTICLE_TYPES.register(eventBus);
    }
}
