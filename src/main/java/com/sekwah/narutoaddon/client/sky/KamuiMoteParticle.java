package com.sekwah.narutoaddon.client.sky;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.PortalParticle;

/**
 * A near-black version of the End's floating portal particle, used as ambient Kamui dust.
 *
 * <p>It keeps the slow upward drift and shrinking shape of {@link PortalParticle}, but its colour is
 * a very dark cold violet-black instead of the bright purple of the End portal swirl.</p>
 */
public final class KamuiMoteParticle extends PortalParticle {

    private static final float RED = 0.07f;
    private static final float GREEN = 0.055f;
    private static final float BLUE = 0.10f;

    public KamuiMoteParticle(ClientLevel level, double x, double y, double z,
                             double xSpeed, double ySpeed, double zSpeed) {
        super(level, x, y, z, xSpeed, ySpeed, zSpeed);
        setColor(RED, GREEN, BLUE);
    }
}
