package com.sekwah.narutoaddon.client.model.jutsu;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * The Truth-Seeking Orb: a hand-sized sphere of solid black chakra.
 *
 * <p>One piece of geometry shared by everything that wears the look: the halo behind a Six Paths
 * caster ({@code SixPathsOrbRenderer}), the Tenseigan halo ({@code TenseiganOrbRenderer}), the
 * thrown Tailed Beast Bomb ({@code TailedBallRenderer}) and the chakra orb projectile
 * ({@code ChakraOrbRenderer}). It is drawn with the black concrete texture and a white vertex
 * colour, so the sphere comes out flat black, and fullbright, so it reads as chakra rather than
 * stone even at night.</p>
 */
public final class TruthSeekerOrbModel {

    private static final int LAT_SEGMENTS = 8;
    private static final int LON_SEGMENTS = 12;

    /**
     * Detail used by the body-sized halo orbs. They are only about 0.18 blocks in radius (0.36
     * across), so the full sphere spends triangles nobody can see; at this size the coarser mesh
     * reads the same while drawing half the vertices. The big projectiles keep the full mesh.
     */
    private static final int HALO_LAT_SEGMENTS = 6;
    private static final int HALO_LON_SEGMENTS = 8;

    private TruthSeekerOrbModel() {
    }

    /**
     * Draws one black UV sphere centred on the given point, in the current pose.
     *
     * @param poseStack the pose to draw in
     * @param consumer  the black-textured buffer to write into
     * @param cx        centre of the sphere
     * @param cy        centre of the sphere
     * @param cz        centre of the sphere
     * @param radius    radius of the sphere
     * @param packedLight lightmap coordinates for the sphere
     */
    public static void renderSphere(PoseStack poseStack, VertexConsumer consumer,
                                    double cx, double cy, double cz,
                                    double radius, int packedLight) {
        renderSphere(poseStack, consumer, cx, cy, cz, radius, packedLight, 1.0f, 1.0f, 1.0f, 1.0f);
    }

    /**
     * Draws one sphere tinted by the given vertex colour. The Tenseigan halo uses this to paint the
     * same geometry turquoise and to draw a soft translucent shell around a bright core.
     *
     * @param red   red part of the vertex colour, multiplied with the texture
     * @param green green part of the vertex colour
     * @param blue  blue part of the vertex colour
     * @param alpha opacity written into the vertex colour
     */
    public static void renderSphere(PoseStack poseStack, VertexConsumer consumer,
                                    double cx, double cy, double cz,
                                    double radius, int packedLight,
                                    float red, float green, float blue, float alpha) {
        renderSphere(poseStack, consumer, cx, cy, cz, radius, packedLight, red, green, blue, alpha,
                LAT_SEGMENTS, LON_SEGMENTS);
    }

    /** Low-detail variant of {@link #renderSphere} for the small halo orbs behind a caster. */
    public static void renderHaloSphere(PoseStack poseStack, VertexConsumer consumer,
                                        double cx, double cy, double cz,
                                        double radius, int packedLight) {
        renderSphere(poseStack, consumer, cx, cy, cz, radius, packedLight, 1.0f, 1.0f, 1.0f, 1.0f,
                HALO_LAT_SEGMENTS, HALO_LON_SEGMENTS);
    }

    /** Low-detail tinted variant of {@link #renderSphere} for the small halo orbs behind a caster. */
    public static void renderHaloSphere(PoseStack poseStack, VertexConsumer consumer,
                                        double cx, double cy, double cz,
                                        double radius, int packedLight,
                                        float red, float green, float blue, float alpha) {
        renderSphere(poseStack, consumer, cx, cy, cz, radius, packedLight, red, green, blue, alpha,
                HALO_LAT_SEGMENTS, HALO_LON_SEGMENTS);
    }

    private static void renderSphere(PoseStack poseStack, VertexConsumer consumer,
                                     double cx, double cy, double cz,
                                     double radius, int packedLight,
                                     float red, float green, float blue, float alpha,
                                     int latSegments, int lonSegments) {
        for (int lat = 0; lat < latSegments; lat++) {
            double lat0 = Math.PI * (-0.5d + (double) lat / latSegments);
            double lat1 = Math.PI * (-0.5d + (double) (lat + 1) / latSegments);
            double z0 = Math.sin(lat0);
            double zr0 = Math.cos(lat0);
            double z1 = Math.sin(lat1);
            double zr1 = Math.cos(lat1);

            for (int lon = 0; lon < lonSegments; lon++) {
                double lon0 = 2 * Math.PI * (double) lon / lonSegments;
                double lon1 = 2 * Math.PI * (double) (lon + 1) / lonSegments;

                double x00 = cx + radius * zr0 * Math.cos(lon0);
                double y00 = cy + radius * z0;
                double z00 = cz + radius * zr0 * Math.sin(lon0);

                double x10 = cx + radius * zr1 * Math.cos(lon0);
                double y10 = cy + radius * z1;
                double z10 = cz + radius * zr1 * Math.sin(lon0);

                double x11 = cx + radius * zr1 * Math.cos(lon1);
                double y11 = cy + radius * z1;
                double z11 = cz + radius * zr1 * Math.sin(lon1);

                double x01 = cx + radius * zr0 * Math.cos(lon1);
                double y01 = cy + radius * z0;
                double z01 = cz + radius * zr0 * Math.sin(lon1);

                vertex(poseStack, consumer, x00, y00, z00, 0, 0, packedLight, red, green, blue, alpha);
                vertex(poseStack, consumer, x10, y10, z10, 0, 1, packedLight, red, green, blue, alpha);
                vertex(poseStack, consumer, x11, y11, z11, 1, 1, packedLight, red, green, blue, alpha);
                vertex(poseStack, consumer, x01, y01, z01, 1, 0, packedLight, red, green, blue, alpha);
            }
        }
    }

    private static void vertex(PoseStack poseStack, VertexConsumer consumer,
                               double x, double y, double z, float u, float v, int packedLight) {
        vertex(poseStack, consumer, x, y, z, u, v, packedLight, 1.0f, 1.0f, 1.0f, 1.0f);
    }

    private static void vertex(PoseStack poseStack, VertexConsumer consumer,
                               double x, double y, double z, float u, float v, int packedLight,
                               float red, float green, float blue, float alpha) {
        consumer.vertex(poseStack.last().pose(), (float) x, (float) y, (float) z)
                .color(red, green, blue, alpha).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight).normal(0.0f, 1.0f, 0.0f).endVertex();
    }
}
