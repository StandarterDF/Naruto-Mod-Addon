package com.sekwah.narutoaddon.client.renderer.entity;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The render detail budget for shadow clones.
 *
 * <p>One clone is cheap; three casters with ten copies each put thirty to forty player models on
 * screen at once, and the layers that make a copy look like its caster (armour, held item, the
 * multi-pass aura shell) scale linearly with that count. The distance at which each layer stops
 * earning its pixels is therefore shortened as the crowd grows around the camera. Chibi copies
 * have half-sized bodies (ShadowCloneEntity.CHIBI_SCALE = 0.5, a quarter of the screen area) and
 * drop detail sooner still via the separate CHIBI_SCALE LOD multiplier below.</p>
 *
 * <p>The crowd is counted at most once every {@link #REFRESH_TICKS} ticks from a box around the
 * camera; every other call only compares distances. All methods run on the client render thread.</p>
 */
final class CloneRenderLod {

    /** Beyond this base distance a clone's armour is too small to read. 64 is our own budget; vanilla culling is chunk-distance based, not a fixed block count. */
    private static final double ARMOR_DISTANCE = 64.0d;

    /** Base distance for held items; item models are the most expensive layer per clone. */
    private static final double ITEM_DISTANCE = 40.0d;

    /** Base distance for the full multi-pass aura shell. */
    private static final double AURA_FULL_DISTANCE = 16.0d;

    /** Base distance for any clone aura at all. */
    private static final double AURA_DISTANCE = 48.0d;

    /** Radius of the crowd count box. */
    private static final double CROWD_RADIUS = 48.0d;

    /** LOD multiplier that shortens the detail range of chibi copies; the chibi body itself is half-sized (ShadowCloneEntity.CHIBI_SCALE = 0.5). */
    private static final double CHIBI_SCALE = 0.72d;

    /** How often the nearby-clone count is refreshed, in client ticks. */
    private static final int REFRESH_TICKS = 10;

    private static long lastRefresh = Long.MIN_VALUE;
    private static Object lastLevel;
    private static double crowdScale = 1.0d;

    private CloneRenderLod() {
    }

    /** Whether this clone is close enough to render its armour layer. */
    static boolean showArmor(ShadowCloneEntity clone) {
        double limit = Math.max(16.0d, ARMOR_DISTANCE * scaleFor(clone));
        return distanceSqr(clone) <= limit * limit;
    }

    /** Whether this clone is close enough to render the item in its hands. */
    static boolean showItems(ShadowCloneEntity clone) {
        double limit = ITEM_DISTANCE * scaleFor(clone);
        return distanceSqr(clone) <= limit * limit;
    }

    /** Whether this clone wears any aura shell at all. */
    static boolean showAura(ShadowCloneEntity clone) {
        double limit = AURA_DISTANCE * scaleFor(clone);
        return distanceSqr(clone) <= limit * limit;
    }

    /** Whether this clone gets the full aura shell (including its outer halo pass). */
    static boolean fullAura(ShadowCloneEntity clone) {
        double limit = AURA_FULL_DISTANCE * scaleFor(clone);
        return distanceSqr(clone) <= limit * limit;
    }

    private static double distanceSqr(ShadowCloneEntity clone) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) {
            return 0.0d;
        }
        return clone.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition());
    }

    private static double scaleFor(ShadowCloneEntity clone) {
        updateCrowdScale();
        return clone.isChibi() ? crowdScale * CHIBI_SCALE : crowdScale;
    }

    private static void updateCrowdScale() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null) {
            return;
        }
        long bucket = mc.level.getGameTime() / REFRESH_TICKS;
        if (bucket == lastRefresh && lastLevel == mc.level) {
            return;
        }
        lastRefresh = bucket;
        lastLevel = mc.level;
        Vec3 center = mc.gameRenderer.getMainCamera().getPosition();
        AABB box = new AABB(
                center.x - CROWD_RADIUS, center.y - CROWD_RADIUS, center.z - CROWD_RADIUS,
                center.x + CROWD_RADIUS, center.y + CROWD_RADIUS, center.z + CROWD_RADIUS);
        List<ShadowCloneEntity> clones = mc.level.getEntitiesOfClass(ShadowCloneEntity.class, box);
        int count = 0;
        for (ShadowCloneEntity ignored : clones) {
            count++;
        }
        if (count <= 8) {
            crowdScale = 1.0d;
        } else if (count <= 16) {
            crowdScale = 0.75d;
        } else if (count <= 24) {
            crowdScale = 0.55d;
        } else if (count <= 40) {
            crowdScale = 0.4d;
        } else {
            crowdScale = 0.3d;
        }
    }
}
