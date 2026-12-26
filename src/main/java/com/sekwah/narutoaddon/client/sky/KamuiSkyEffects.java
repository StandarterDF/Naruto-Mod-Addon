package com.sekwah.narutoaddon.client.sky;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The sky of the Kamui pocket dimension: a near-black cold blue void instead of the bright End sky.
 *
 * <p>The sky is a closed sphere around the camera with a smooth elevation gradient: almost black at
 * the zenith and nadir, with a dim desaturated blue-teal band near the horizon. The sphere is used
 * instead of a cube so there are no flat caps or visible edges when looking straight up. Two
 * translucent mist bands drift around the horizon in opposite directions, and the horizon itself
 * breathes slowly so the sky never looks like a frozen picture. The fog colour matches the horizon
 * so terrain fades into the same cold darkness.</p>
 */
public final class KamuiSkyEffects extends DimensionSpecialEffects {

    /** Radius of the sky sphere, matching the scale vanilla uses for its own sky. */
    private static final float SKY_RADIUS = 100.0f;

    /** Latitude bands and longitude segments of the sky sphere. */
    private static final int LATITUDE_STEPS = 18;
    private static final int LONGITUDE_SEGMENTS = 36;

    /** Cold blue-black sky colours as RGB bytes: [red, green, blue]. */
    private static final int[] TOP_COLOR = {2, 5, 8};
    private static final int[] HORIZON_COLOR = {10, 23, 30};
    private static final int[] BOTTOM_COLOR = {1, 2, 3};

    /** Cold blue-black fog, kept close to the horizon colour so terrain melts into the sky. */
    private static final Vec3 FOG_COLOR = new Vec3(0.020d, 0.044d, 0.056d);

    /** How strongly the horizon breathes, as a fraction of its colour. */
    private static final float HORIZON_PULSE = 0.08f;

    /** A drifting mist band: a cylinder wall around the camera with a soft alpha profile. */
    private record MistBand(float radius, float bottomY, float middleY, float topY, int red, int green,
                            int blue, float maxAlpha, int segments, int waves, float speed, float phase) {
    }

    private static final MistBand[] MIST_BANDS = {
            new MistBand(86.0f, -20.0f, 10.0f, 46.0f, 48, 82, 98, 0.14f, 48, 3, 0.50f, 0.0f),
            new MistBand(72.0f, -30.0f, 2.0f, 34.0f, 30, 58, 78, 0.10f, 40, 5, -0.35f, 1.7f)
    };

    public KamuiSkyEffects() {
        // Same flags as the End: no clouds, no ground, fixed lightmap brightening, no ambient light change.
        super(Float.NaN, false, SkyType.END, true, false);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 biomeFogColor, float brightness) {
        return FOG_COLOR;
    }

    @Override
    public boolean isFoggyAt(int x, int z) {
        return false;
    }

    @Override
    public float[] getSunriseColor(float timeOfDay, float partialTick) {
        return null;
    }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack poseStack,
                             Camera camera, Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        setupFog.run();
        if (shouldHideSky(camera, isFoggy)) {
            return true;
        }

        float timeSeconds = (ticks + partialTick) / 20.0f;
        int[] horizon = scaleColor(HORIZON_COLOR, 1.0f + HORIZON_PULSE * Mth.sin(timeSeconds * 0.7f));

        Matrix4f pose = poseStack.last().pose();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            skySphere(builder, pose, horizon);
            for (MistBand band : MIST_BANDS) {
                mistBand(builder, pose, band, timeSeconds);
            }

            BufferUploader.drawWithShader(builder.end());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
        return true;
    }

    /** Mirrors vanilla's sky visibility rules, which the custom pass replaces. */
    private static boolean shouldHideSky(Camera camera, boolean isFoggy) {
        if (isFoggy) {
            return true;
        }
        FogType fluid = camera.getFluidInCamera();
        if (fluid == FogType.LAVA || fluid == FogType.POWDER_SNOW) {
            return true;
        }
        Entity entity = camera.getEntity();
        return entity instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
    }

    private static void mistBand(BufferBuilder builder, Matrix4f pose, MistBand band, float timeSeconds) {
        for (int i = 0; i < band.segments(); i++) {
            float angle0 = i * Mth.TWO_PI / band.segments();
            float angle1 = (i + 1) * Mth.TWO_PI / band.segments();
            float x0 = Mth.cos(angle0) * band.radius();
            float z0 = Mth.sin(angle0) * band.radius();
            float x1 = Mth.cos(angle1) * band.radius();
            float z1 = Mth.sin(angle1) * band.radius();
            int alpha0 = mistAlpha(band, angle0, timeSeconds);
            int alpha1 = mistAlpha(band, angle1, timeSeconds);

            // Lower half: fully transparent at the bottom edge, peaking at the middle row.
            mistVertex(builder, pose, x0, band.bottomY(), z0, band, 0);
            mistVertex(builder, pose, x1, band.bottomY(), z1, band, 0);
            mistVertex(builder, pose, x1, band.middleY(), z1, band, alpha1);
            mistVertex(builder, pose, x0, band.middleY(), z0, band, alpha0);
            // Upper half: fades back out to the top edge.
            mistVertex(builder, pose, x0, band.middleY(), z0, band, alpha0);
            mistVertex(builder, pose, x1, band.middleY(), z1, band, alpha1);
            mistVertex(builder, pose, x1, band.topY(), z1, band, 0);
            mistVertex(builder, pose, x0, band.topY(), z0, band, 0);
        }
    }

    private static int mistAlpha(MistBand band, float angle, float timeSeconds) {
        float wave = 0.5f + 0.5f * Mth.sin(angle * band.waves() + band.phase() + timeSeconds * band.speed());
        // Narrow the bright crests so the mist reads as drifting wisps rather than a smooth ring.
        wave *= wave;
        float alpha = band.maxAlpha() * (0.08f + 0.92f * wave);
        return Mth.clamp(Math.round(alpha * 255.0f), 0, 255);
    }

    private static void mistVertex(BufferBuilder builder, Matrix4f pose, float x, float y, float z,
                                   MistBand band, int alpha) {
        builder.vertex(pose, x, y, z).color(band.red(), band.green(), band.blue(), alpha).endVertex();
    }

    /** Draws the inside of a smooth sphere around the camera, coloured by elevation. */
    private static void skySphere(BufferBuilder builder, Matrix4f pose, int[] horizon) {
        float halfPi = Mth.TWO_PI * 0.25f;
        float pi = Mth.TWO_PI * 0.5f;
        for (int lat = 0; lat < LATITUDE_STEPS; lat++) {
            float phi0 = -halfPi + lat * pi / LATITUDE_STEPS;
            float phi1 = -halfPi + (lat + 1) * pi / LATITUDE_STEPS;
            float y0 = Mth.sin(phi0) * SKY_RADIUS;
            float y1 = Mth.sin(phi1) * SKY_RADIUS;
            float r0 = lat == 0 ? 0.0f : Mth.cos(phi0) * SKY_RADIUS;
            float r1 = lat == LATITUDE_STEPS - 1 ? 0.0f : Mth.cos(phi1) * SKY_RADIUS;
            for (int lon = 0; lon < LONGITUDE_SEGMENTS; lon++) {
                float theta0 = lon * Mth.TWO_PI / LONGITUDE_SEGMENTS;
                float theta1 = (lon + 1) * Mth.TWO_PI / LONGITUDE_SEGMENTS;
                float c0 = Mth.cos(theta0);
                float s0 = Mth.sin(theta0);
                float c1 = Mth.cos(theta1);
                float s1 = Mth.sin(theta1);
                // Wind each cell so the face normal points at the camera inside the sphere.
                vertex(builder, pose, r0 * c0, y0, r0 * s0, horizon);
                vertex(builder, pose, r0 * c1, y0, r0 * s1, horizon);
                vertex(builder, pose, r1 * c1, y1, r1 * s1, horizon);
                vertex(builder, pose, r1 * c0, y1, r1 * s0, horizon);
            }
        }
    }

    private static void vertex(BufferBuilder builder, Matrix4f pose, float x, float y, float z, int[] horizon) {
        float elevation = Mth.clamp(y / SKY_RADIUS, -1.0f, 1.0f);
        float t = Math.abs(elevation);
        // Smoothstep removes the visible kink at the horizon and flattens both poles.
        t = t * t * (3.0f - 2.0f * t);
        int[] to = elevation < 0.0f ? BOTTOM_COLOR : TOP_COLOR;
        int red = Math.round(horizon[0] + (to[0] - horizon[0]) * t);
        int green = Math.round(horizon[1] + (to[1] - horizon[1]) * t);
        int blue = Math.round(horizon[2] + (to[2] - horizon[2]) * t);
        builder.vertex(pose, x, y, z).color(red, green, blue, 255).endVertex();
    }

    private static int[] scaleColor(int[] color, float factor) {
        return new int[]{
                Mth.clamp(Math.round(color[0] * factor), 0, 255),
                Mth.clamp(Math.round(color[1] * factor), 0, 255),
                Mth.clamp(Math.round(color[2] * factor), 0, 255)
        };
    }
}
