package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChibakuTenseiEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws the Chibaku Tensei ball as what it is in 1.7.10: a sphere built out of the ground itself,
 * block by block, with the blocks drifting in from the field around it and, at the end, coming
 * apart again.
 *
 * <p>There is no smooth ball and no model anywhere in here. The ball is a voxel shell of the local
 * ground - the same block sizes, the same textures, the same stair-stepped silhouette Minecraft
 * draws everything else with - and, more importantly, the same blocks the biome actually has: the
 * palette is sampled from the ground around the cast point, and every piece is drawn with that
 * block's own biome tint, so a ball in a forest is grass and dirt and one in a desert is sand and
 * sandstone.</p>
 *
 * <p>Each block is torn out of the ground on a wide ring around the cast, flies slowly in a
 * straight line to its cell, and locks into the lattice. On impact every block is thrown outward
 * and falls, so the ball scatters instead of simply vanishing.</p>
 *
 * <p>Nothing is taken out of the world: the blocks are drawn, not moved. The ground under the cast
 * is untouched, which is the one rule this version of the technique has to keep.</p>
 */
public class ChibakuTenseiRenderer extends EntityRenderer<ChibakuTenseiEntity> {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Radius of the voxel shell in blocks of the lattice. The shell is scaled to the ball's radius,
     * so this is also how many blocks fit across the ball: 21 at any size. Ten keeps the ball at
     * around a thousand blocks, which is Minecraft's own scale and still cheap enough to draw.
     */
    private static final int LATTICE_RADIUS = 10;

    /** How long the last block takes to leave the ground, in ticks. */
    private static final int ASSEMBLY_TICKS = 200;

    /** Logs the palette and the launch ring once per ball. Currently enabled, so this also logs every 20 ticks while a ball is alive; consider turning it off for release builds. */
    private static final boolean DEBUG_PALETTE = true;

    /** How far out on the ground a block is torn from, as a multiple of the ball's radius. */
    private static final float MIN_GATHER = 1.6f;
    private static final float GATHER_SPREAD = 1.8f;

    /**
     * The held ball: blocks are torn from the ground around the caster's whole field once the
     * single core block has climbed above them, and pulled straight into their cells.
     */
    private static final float SOLID_MIN_GATHER = 1.25f;
    private static final float SOLID_GATHER_SPREAD = 1.35f;
    /**
     * The slow stream of blocks visibly pulled in from the ground while the ball is held. The
     * stream is a fixed set of decorative pieces scheduled evenly over the whole charge, not one
     * per lattice cell: the cells of the ball itself are simply drawn as its shell expands (which
     * would otherwise make almost every piece activate only near the end, when the outer shell
     * covers most cells). Each piece starts from the ground ring, drifts for its own travel time
     * and merges into the current surface point when it arrives.
     */
    private static final int PULL_COUNT = 360;
    /** Share of the charge timeline in which the pulled pieces begin their flight. */
    private static final float PULL_SPAN = 0.92f;
    private static final int PULL_MIN_TRAVEL = 50;
    private static final int PULL_MAX_TRAVEL = 72;

    /** Every block of the shell: its cell, where it comes from, when it leaves and how it drifts. */
    private static final int COUNT;
    private static final float[] LAT_X;
    private static final float[] LAT_Y;
    private static final float[] LAT_Z;
    private static final float[] START_ANGLE;
    private static final float[] START_DISTANCE;
    private static final int[] DELAY;
    private static final int[] TRAVEL;
    private static final int[] ORIENT_Y;
    private static final int[] ORIENT_X;
    private static final int[] ORIENT_Z;
    private static final float[] TUMBLE_X;
    private static final float[] TUMBLE_Y;
    private static final float[] RANDOM;

    /** Every lattice cell inside the ball, used for the solid held ball that grows from its centre. */
    private static final int SOLID_COUNT;
    private static final float[] SOLID_X;
    private static final float[] SOLID_Y;
    private static final float[] SOLID_Z;
    private static final float[] SOLID_DISTANCE;
    private static final float[] SOLID_RANDOM;
    private static final int[] SOLID_ORIENT_Y;
    private static final int[] SOLID_ORIENT_X;
    private static final int[] SOLID_ORIENT_Z;
    private static final float[] SOLID_TUMBLE_X;
    private static final float[] SOLID_TUMBLE_Y;
    /** Six axis neighbours of every solid cell, or -1 outside the lattice; used to skip hidden interior cubes. */
    private static final int[][] SOLID_NEIGHBOURS;
    /** Index of the centre cell, the one block that rises first. */
    private static final int SOLID_CENTER;
    /** Sparse pull-in stream: when each piece starts, its travel, origin and surface target. */
    private static final float[] PULL_START_PROGRESS;
    private static final int[] PULL_TRAVEL;
    private static final float[] PULL_START_ANGLE;
    private static final float[] PULL_START_DISTANCE;
    private static final float[] PULL_DIR_X;
    private static final float[] PULL_DIR_Y;
    private static final float[] PULL_DIR_Z;
    private static final int[] PULL_PIECE;

    static {
        List<int[]> points = new ArrayList<>();
        double inner = (LATTICE_RADIUS - 1.0d) * (LATTICE_RADIUS - 1.0d);
        double outer = LATTICE_RADIUS * (double) LATTICE_RADIUS;
        for (int x = -LATTICE_RADIUS; x <= LATTICE_RADIUS; x++) {
            for (int y = -LATTICE_RADIUS; y <= LATTICE_RADIUS; y++) {
                for (int z = -LATTICE_RADIUS; z <= LATTICE_RADIUS; z++) {
                    double distance = x * x + y * y + z * z;
                    if (distance > inner && distance <= outer) {
                        points.add(new int[]{x, y, z});
                    }
                }
            }
        }

        COUNT = points.size();
        LAT_X = new float[COUNT];
        LAT_Y = new float[COUNT];
        LAT_Z = new float[COUNT];
        START_ANGLE = new float[COUNT];
        START_DISTANCE = new float[COUNT];
        DELAY = new int[COUNT];
        TRAVEL = new int[COUNT];
        ORIENT_Y = new int[COUNT];
        ORIENT_X = new int[COUNT];
        ORIENT_Z = new int[COUNT];
        TUMBLE_X = new float[COUNT];
        TUMBLE_Y = new float[COUNT];
        RANDOM = new float[COUNT];

        RandomSource random = RandomSource.create(0x5EED5EEDL);
        for (int i = 0; i < COUNT; i++) {
            int[] point = points.get(i);
            // Kept on the lattice instead of pushed onto a sphere: that is what makes the blocks
            // tile like real terrain and gives the ball Minecraft's stair-stepped silhouette.
            LAT_X[i] = point[0];
            LAT_Y[i] = point[1];
            LAT_Z[i] = point[2];
            RANDOM[i] = random.nextFloat();

            // Every block is torn out of the ground, on a wide ring around the cast point: wider
            // than the ball itself, so it gathers from the whole field and not from under its edge.
            START_ANGLE[i] = random.nextFloat() * Mth.TWO_PI;
            START_DISTANCE[i] = MIN_GATHER + random.nextFloat() * GATHER_SPREAD;

            // Launches are mostly scattered, with only a slight bottom-first lean, so the ball closes
            // up all over rather than filling like a bucket.
            float height = (point[1] + LATTICE_RADIUS) / (2.0f * LATTICE_RADIUS);
            DELAY[i] = (int) (ASSEMBLY_TICKS * (0.25f * height + 0.75f * random.nextFloat()));
            // Slow drift: four to six seconds on the way in. Combined with the straight line this
            // is what makes the assembly read as a steady build and not as a launch.
            TRAVEL[i] = 84 + random.nextInt(42);
            // A random cube orientation, snapped to quarter turns so the block stays a clean cube
            // but its faces point anywhere. Without this a ball of grass shows its green tops only
            // on the very top and reads as dirt from every side.
            ORIENT_Y[i] = random.nextInt(4) * 90;
            ORIENT_X[i] = random.nextInt(4) * 90;
            ORIENT_Z[i] = random.nextInt(4) * 90;
            TUMBLE_X[i] = random.nextFloat() * 2.0f + 0.5f;
            TUMBLE_Y[i] = random.nextFloat() * 2.0f + 0.5f;
        }

        List<int[]> solidPoints = new ArrayList<>();
        double solidOuter = LATTICE_RADIUS * (double) LATTICE_RADIUS;
        for (int x = -LATTICE_RADIUS; x <= LATTICE_RADIUS; x++) {
            for (int y = -LATTICE_RADIUS; y <= LATTICE_RADIUS; y++) {
                for (int z = -LATTICE_RADIUS; z <= LATTICE_RADIUS; z++) {
                    if (x * x + y * y + z * z <= solidOuter) {
                        solidPoints.add(new int[]{x, y, z});
                    }
                }
            }
        }
        SOLID_COUNT = solidPoints.size();
        SOLID_X = new float[SOLID_COUNT];
        SOLID_Y = new float[SOLID_COUNT];
        SOLID_Z = new float[SOLID_COUNT];
        SOLID_DISTANCE = new float[SOLID_COUNT];
        SOLID_RANDOM = new float[SOLID_COUNT];
        SOLID_ORIENT_Y = new int[SOLID_COUNT];
        SOLID_ORIENT_X = new int[SOLID_COUNT];
        SOLID_ORIENT_Z = new int[SOLID_COUNT];
        SOLID_TUMBLE_X = new float[SOLID_COUNT];
        SOLID_TUMBLE_Y = new float[SOLID_COUNT];
        SOLID_NEIGHBOURS = new int[SOLID_COUNT][6];
        Map<Integer, Integer> solidIndex = new HashMap<>();
        for (int i = 0; i < SOLID_COUNT; i++) {
            int[] point = solidPoints.get(i);
            solidIndex.put(cellKey(point[0], point[1], point[2]), i);
        }
        int[][] directions = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        RandomSource solidRandom = RandomSource.create(0x5011D5EEDL);
        int centerIndex = 0;
        for (int i = 0; i < SOLID_COUNT; i++) {
            int[] point = solidPoints.get(i);
            SOLID_X[i] = point[0];
            SOLID_Y[i] = point[1];
            SOLID_Z[i] = point[2];
            SOLID_DISTANCE[i] = (float) Math.sqrt(point[0] * point[0] + point[1] * point[1]
                    + point[2] * point[2]);
            SOLID_RANDOM[i] = solidRandom.nextFloat();
            SOLID_ORIENT_Y[i] = solidRandom.nextInt(4) * 90;
            SOLID_ORIENT_X[i] = solidRandom.nextInt(4) * 90;
            SOLID_ORIENT_Z[i] = solidRandom.nextInt(4) * 90;
            SOLID_TUMBLE_X[i] = solidRandom.nextFloat() * 2.0f + 0.5f;
            SOLID_TUMBLE_Y[i] = solidRandom.nextFloat() * 2.0f + 0.5f;
            if (point[0] == 0 && point[1] == 0 && point[2] == 0) {
                centerIndex = i;
            }
            for (int d = 0; d < 6; d++) {
                int nx = point[0] + directions[d][0];
                int ny = point[1] + directions[d][1];
                int nz = point[2] + directions[d][2];
                SOLID_NEIGHBOURS[i][d] = solidIndex.getOrDefault(cellKey(nx, ny, nz), -1);
            }
        }
        SOLID_CENTER = centerIndex;

        PULL_START_PROGRESS = new float[PULL_COUNT];
        PULL_TRAVEL = new int[PULL_COUNT];
        PULL_START_ANGLE = new float[PULL_COUNT];
        PULL_START_DISTANCE = new float[PULL_COUNT];
        PULL_DIR_X = new float[PULL_COUNT];
        PULL_DIR_Y = new float[PULL_COUNT];
        PULL_DIR_Z = new float[PULL_COUNT];
        PULL_PIECE = new int[PULL_COUNT];
        RandomSource pullRandom = RandomSource.create(0x9E3779B97F4A7C15L);
        for (int j = 0; j < PULL_COUNT; j++) {
            // Even starts from the first moments of the hold to near full charge, so the stream
            // stays roughly constant for the whole growth.
            PULL_START_PROGRESS[j] = (j + 0.5f) / PULL_COUNT * PULL_SPAN;
            PULL_TRAVEL[j] = PULL_MIN_TRAVEL
                    + pullRandom.nextInt(PULL_MAX_TRAVEL - PULL_MIN_TRAVEL + 1);
            PULL_START_ANGLE[j] = pullRandom.nextFloat() * Mth.TWO_PI;
            PULL_START_DISTANCE[j] = SOLID_MIN_GATHER
                    + pullRandom.nextFloat() * SOLID_GATHER_SPREAD;
            double vertical = pullRandom.nextFloat() * 2.0d - 1.0d;
            double ring = Math.sqrt(Math.max(0.0d, 1.0d - vertical * vertical));
            double heading = pullRandom.nextFloat() * Math.PI * 2.0d;
            PULL_DIR_X[j] = (float) (Math.cos(heading) * ring);
            PULL_DIR_Y[j] = (float) vertical;
            PULL_DIR_Z[j] = (float) (Math.sin(heading) * ring);
            PULL_PIECE[j] = pullRandom.nextInt(SOLID_COUNT);
        }
    }

    private static int cellKey(int x, int y, int z) {
        int range = LATTICE_RADIUS * 2 + 1;
        return ((x + LATTICE_RADIUS) * range + (y + LATTICE_RADIUS)) * range + (z + LATTICE_RADIUS);
    }

    private final BlockRenderDispatcher blockRenderer;

    /** Everything visual a particular ball needs, thrown away with the ball. */
    private final Map<ChibakuTenseiEntity, Ball> balls = new WeakHashMap<>();

    /** Rotation of the whole shell this frame, and scratch vectors so a thousand blocks cost no garbage. */
    private final Matrix4f shellRotation = new Matrix4f();
    private final Vector3f target = new Vector3f();
    private final Vector3f scratch = new Vector3f();

    public ChibakuTenseiRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.blockRenderer = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(ChibakuTenseiEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        float radius = entity.getFullRadius();
        if (radius <= 0.1f) {
            return;
        }
        Ball ball = this.balls.get(entity);
        if (ball == null) {
            ball = this.buildBall(entity);
            if (ball == null) {
                // The client does not have the ground under the cast yet; try again next frame
                // instead of baking the fallback palette into the ball for its whole life.
                return;
            }
            this.balls.put(entity, ball);
        }
        float age = entity.renderAge(partialTicks);
        boolean charging = entity.getMode() == ChibakuTenseiEntity.MODE_CHARGING;
        boolean solid = entity.getMode() != ChibakuTenseiEntity.MODE_CLASSIC;
        // While the seals are held the ball grows together with its climb: nothing but the core
        // at the start, a small ball part-way up, and its full charged size by the time the core
        // reaches the top. Tying the drawn radius to the same curve that lifts it keeps blocks
        // streaming in the whole way up instead of waiting for a late fill.
        float growth = charging
                ? (float) ChibakuTenseiEntity.chargingRiseFraction(entity.getPower()) : 1.0f;
        float shownRadius = charging ? radius * growth : radius;
        float maxRadius = solid ? entity.getMaxRadius() : radius;
        float blockSize = maxRadius / LATTICE_RADIUS;
        float fillRadius = solid ? shownRadius / blockSize : LATTICE_RADIUS;
        Vec3 center = entity.ballCenter(partialTicks);
        double centerX = center.x;
        double centerY = center.y;
        double centerZ = center.z;

        if (DEBUG_PALETTE && entity.getAge() % 20 == 0) {
            LOGGER.info("Chibaku render: age={} centerY={} entityY={} radius={}",
                    age, String.format("%.1f", centerY), String.format("%.1f", entity.getY()),
                    String.format("%.1f", radius));
        }

        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vector3f toCamera = new Vector3f((float) (camera.x - centerX),
                (float) (camera.y - centerY),
                (float) (camera.z - centerZ));
        float cameraDistance = toCamera.length();
        float cullLimit = -0.35f * radius * cameraDistance;
        boolean cullBack = cameraDistance > radius * 1.5f;

        // The shell holds still while it is being built, so every block travels a dead straight line
        // into its cell; only once the ball is whole does it start to turn. The solid held ball
        // turns slowly from the start so the growing core reads as a living sphere.
        double spin = solid ? age * 0.25d : Math.max(0.0d, age - 340.0d) * 0.35d;
        this.shellRotation.identity();
        this.shellRotation.rotateY((float) Math.toRadians(spin));
        this.shellRotation.rotateX((float) Math.toRadians(12.0d));

        // The entity sits on the ground, so the light handed in is the light down there. The ball
        // is up in the sky and has to be lit where it actually is, or a cast at night would come out
        // as a black lump.
        int light = LevelRenderer.getLightColor(entity.level(),
                BlockPos.containing(centerX, centerY, centerZ));

        // The whole ball drifts and swells rather than buzzing: a slow wobble, not a vibration.
        double shake = Math.min(0.25d, 0.03d + radius * 0.012d);
        poseStack.pushPose();
        // The entity itself never moves; the climb and flight are functions of the age, evaluated
        // here for the exact frame. That is what keeps the ball sliding smoothly instead of
        // stepping up a position packet at a time.
        poseStack.translate(centerX - entity.getX(), centerY - entity.getY(), centerZ - entity.getZ());
        poseStack.translate(Math.sin(age * 0.12d) * shake,
                Math.cos(age * 0.09d) * shake * 0.5d,
                Math.sin(age * 0.14d + 1.7d) * shake);

        int impactAge = entity.getImpactAge();
        if (impactAge >= 0 && age >= impactAge) {
            if (solid) {
                this.drawSolidScatter(poseStack, buffer, light, blockSize, fillRadius, age,
                        centerX, centerY, centerZ, entity, ball);
            } else {
                this.drawScatter(poseStack, buffer, light, blockSize, age, centerY, entity, ball);
            }
        } else if (solid) {
            if (entity.getMode() == ChibakuTenseiEntity.MODE_CHARGING) {
                this.drawChargingBall(poseStack, buffer, light, blockSize, fillRadius, age,
                        centerX, centerY, centerZ, entity, ball);
            } else {
                this.drawSolidBall(poseStack, buffer, light, blockSize, fillRadius, ball);
            }
        } else {
            this.drawAssembly(entity, poseStack, buffer, light, blockSize, age, centerY,
                    centerX, centerZ, cullBack, cullLimit, toCamera, ball);
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    /**
     * The held ball: a genuinely filled sphere of ground blocks growing from its centre outward.
     * Every lattice cell inside the current radius is drawn, so the ball is solid through and
     * through (and scatters as solid rubble on impact), with the lattice spacing of the full-size
     * ball so blocks keep their size as the ball fills up.
     */
    private void drawSolidBall(PoseStack poseStack, MultiBufferSource buffer, int light,
                               float blockSize, float fillRadius, Ball ball) {
        float outer = fillRadius + 0.35f;
        for (int i = 0; i < SOLID_COUNT; i++) {
            if (SOLID_DISTANCE[i] > outer) {
                continue;
            }
            // The ball is solid: cells completely surrounded by the opaque outer layer can never
            // be seen, so skip only those and keep the whole visible surface.
            boolean enclosed = true;
            for (int neighbour : SOLID_NEIGHBOURS[i]) {
                if (neighbour < 0 || SOLID_DISTANCE[neighbour] > outer) {
                    enclosed = false;
                    break;
                }
            }
            if (enclosed) {
                continue;
            }
            this.target.set(SOLID_X[i] * blockSize, SOLID_Y[i] * blockSize, SOLID_Z[i] * blockSize);
            this.shellRotation.transformPosition(this.target);
            int index = ball.index(SOLID_RANDOM[i]);
            this.drawBlock(poseStack, buffer, light, ball.states[index],
                    ball.tintR[index], ball.tintG[index], ball.tintB[index],
                    this.target.x, this.target.y, this.target.z, blockSize, i, 0.0f, 0.0f,
                    SOLID_ORIENT_X, SOLID_ORIENT_Y, SOLID_ORIENT_Z);
        }
    }

    /**
     * The held ball while the seals are kept: first one core block climbs from where the caster
     * stood to its place above them, and once it is up there the rest of the ground is pulled
     * into it, block by block, filling the sphere as the charge grows.
     */
    private void drawChargingBall(PoseStack poseStack, MultiBufferSource buffer, int light,
                                  float blockSize, float fillRadius, float age,
                                  double centerX, double centerY, double centerZ,
                                  ChibakuTenseiEntity entity, Ball ball) {
        float rise = Mth.clamp(age / (float) ChibakuTenseiEntity.CORE_RISE_TICKS, 0.0f, 1.0f);
        if (rise < 1.0f) {
            float ease = rise * rise * (3.0f - 2.0f * rise);
            float startX = (float) (entity.getX() - centerX);
            float startY = (float) (entity.getY() - centerY);
            float startZ = (float) (entity.getZ() - centerZ);
            this.drawCoreBlock(poseStack, buffer, light, blockSize, ball,
                    Mth.lerp(ease, startX, 0.0f), Mth.lerp(ease, startY, 0.0f),
                    Mth.lerp(ease, startZ, 0.0f));
            return;
        }
        this.drawCoreBlock(poseStack, buffer, light, blockSize, ball, 0.0f, 0.0f, 0.0f);

        // The body of the ball: its lattice cells simply appear as the drawn radius reaches
        // them, so the sphere itself grows smoothly and continuously.
        float outer = fillRadius + 0.35f;
        for (int i = 0; i < SOLID_COUNT; i++) {
            if (i == SOLID_CENTER || SOLID_DISTANCE[i] > outer) {
                continue;
            }
            boolean enclosed = true;
            for (int neighbour : SOLID_NEIGHBOURS[i]) {
                if (neighbour < 0 || SOLID_DISTANCE[neighbour] > outer) {
                    enclosed = false;
                    break;
                }
            }
            if (enclosed) {
                continue;
            }
            this.target.set(SOLID_X[i] * blockSize, SOLID_Y[i] * blockSize, SOLID_Z[i] * blockSize);
            this.shellRotation.transformPosition(this.target);
            this.drawSolidCell(poseStack, buffer, light, blockSize, ball, i,
                    this.target.x, this.target.y, this.target.z);
        }

        // The sparse stream of blocks pulled in from the ground. Starts are spread evenly over
        // the whole charge, so blocks drift in at a steady rate from the first moment of growth
        // to its end instead of clustering at the end where the outer shell fills up.
        float maxRadius = entity.getMaxRadius();
        float shownRadius = fillRadius * blockSize;
        float progress = ChibakuTenseiEntity.chargingProgress(entity.getPower());
        for (int j = 0; j < PULL_COUNT; j++) {
            if (progress < PULL_START_PROGRESS[j]) {
                continue;
            }
            if (ball.pullStartAge[j] < 0.0f) {
                ball.pullStartAge[j] = age;
            }
            float flight = (age - ball.pullStartAge[j]) / (float) PULL_TRAVEL[j];
            if (flight < 0.0f || flight >= 1.0f) {
                continue;
            }
            float ease = flight * flight * (3.0f - 2.0f * flight);
            float distance = PULL_START_DISTANCE[j] * maxRadius;
            float startX = (float) (Math.cos(PULL_START_ANGLE[j]) * distance);
            float startZ = (float) (Math.sin(PULL_START_ANGLE[j]) * distance);
            float startY = ball.pullStartY[j] - (float) centerY;
            // The target is the current ball's surface in that direction: as the ball grows the
            // piece follows its surface outward and merges into it.
            this.target.set(PULL_DIR_X[j] * shownRadius, PULL_DIR_Y[j] * shownRadius,
                    PULL_DIR_Z[j] * shownRadius);
            this.shellRotation.transformPosition(this.target);
            this.drawSolidCell(poseStack, buffer, light, blockSize, ball, PULL_PIECE[j],
                    Mth.lerp(ease, startX, this.target.x),
                    Mth.lerp(ease, startY, this.target.y),
                    Mth.lerp(ease, startZ, this.target.z));
        }
    }

    /** Draws one lattice cell of the held ball at the given ball-local position. */
    private void drawSolidCell(PoseStack poseStack, MultiBufferSource buffer, int light,
                               float blockSize, Ball ball, int piece,
                               float x, float y, float z) {
        int index = ball.index(SOLID_RANDOM[piece]);
        this.drawBlock(poseStack, buffer, light, ball.states[index],
                ball.tintR[index], ball.tintG[index], ball.tintB[index],
                x, y, z, blockSize, piece, 0.0f, 0.0f,
                SOLID_ORIENT_X, SOLID_ORIENT_Y, SOLID_ORIENT_Z);
    }

    /** The single core block that rises first and stays at the heart of the held ball. */
    private void drawCoreBlock(PoseStack poseStack, MultiBufferSource buffer, int light,
                               float blockSize, Ball ball, float x, float y, float z) {
        this.drawSolidCell(poseStack, buffer, light, blockSize, ball, SOLID_CENTER, x, y, z);
    }

    /** The ball being built: blocks drifting in from the field, then locking into the shell. */
    private void drawAssembly(ChibakuTenseiEntity entity, PoseStack poseStack, MultiBufferSource buffer,
                              int light, float blockSize, float age, double centerY,
                              double centerX, double centerZ, boolean cullBack, float cullLimit,
                              Vector3f toCamera, Ball ball) {
        for (int i = 0; i < COUNT; i++) {
            double flight = (age - DELAY[i]) / TRAVEL[i];
            if (flight <= 0.0d) {
                // Still waiting its turn; not in the world yet.
                continue;
            }
            if (!ball.launched[i]) {
                // First rendered frame after launch: one puff where the block was torn from.
                // The flag also prevents a second shadow/render pass in the same frame from
                // spawning it again, and running before the landing branch keeps the puff from
                // being lost when a slow frame skips the rest of the flight.
                ball.launched[i] = true;
                entity.level().addParticle(ParticleTypes.CLOUD,
                        ball.startX[i], ball.startY[i] + 0.2d, ball.startZ[i],
                        0.0d, 0.03d, 0.0d);
            }
            float ease = flight >= 1.0d ? 1.0f : (float) (flight * flight * (3.0d - 2.0d * flight));

            this.target.set(LAT_X[i] * blockSize, LAT_Y[i] * blockSize, LAT_Z[i] * blockSize);
            this.shellRotation.transformPosition(this.target);

            float x;
            float y;
            float z;
            if (ease >= 1.0f) {
                // Part of the ball: blocks on the far side are behind an opaque shell anyway.
                if (cullBack && this.target.dot(toCamera) < cullLimit) {
                    continue;
                }
                x = this.target.x;
                y = this.target.y;
                z = this.target.z;
            } else {
                // Straight up off the ground it was torn from, straight into its cell: no sideways
                // offset at either end, only the easing in time to start and stop gently.
                float startX = ball.startX[i] - (float) centerX;
                float startY = ball.startY[i] - (float) centerY;
                float startZ = ball.startZ[i] - (float) centerZ;
                x = Mth.lerp(ease, startX, this.target.x);
                y = Mth.lerp(ease, startY, this.target.y);
                z = Mth.lerp(ease, startZ, this.target.z);
            }

            int index = ball.index(RANDOM[i]);
            this.drawBlock(poseStack, buffer, light, ball.states[index],
                    ball.tintR[index], ball.tintG[index], ball.tintB[index],
                    x, y, z, blockSize, i, 0.0f, 0.0f);
        }
    }

    /**
     * The ball coming apart on the ground: every block is thrown away from the centre and falls,
     * tumbling, so the technique ends in a pile of rubble rather than in a vanished entity.
     */
    private void drawScatter(PoseStack poseStack, MultiBufferSource buffer, int light, float blockSize,
                             float age, double centerY, ChibakuTenseiEntity entity, Ball ball) {
        float ground = (float) (entity.getGroundY() + 0.5d - centerY);
        double t = age - entity.getImpactAge();
        // In the last moments the rubble sinks away instead of vanishing in one frame.
        float fade = (float) Mth.clamp((entity.getBurstEnd() - age) / 10.0d, 0.0f, 1.0f);

        for (int i = 0; i < COUNT; i++) {
            this.target.set(LAT_X[i] * blockSize, LAT_Y[i] * blockSize, LAT_Z[i] * blockSize);
            this.shellRotation.transformPosition(this.target);

            this.scratch.set(this.target).normalize();
            double spread = (0.30d + RANDOM[i] * 0.55d) * t;
            double lift = (0.10d + RANDOM[i] * 0.20d) * t;
            double fall = 0.006d * t * t;

            float x = (float) (this.target.x + this.scratch.x * spread);
            float y = (float) (this.target.y + this.scratch.y * spread * 0.6d + lift - fall);
            float z = (float) (this.target.z + this.scratch.z * spread);
            y = Math.max(y, ground);

            int index = ball.index(RANDOM[i]);
            this.drawBlock(poseStack, buffer, light, ball.states[index],
                    ball.tintR[index], ball.tintG[index], ball.tintB[index],
                    x, y, z, blockSize * fade, i,
                    TUMBLE_X[i] * 20.0f * (float) t, TUMBLE_Y[i] * 20.0f * (float) t);
        }
    }

    /** The held ball coming apart at the crossed point: its whole solid mass is thrown out. */
    private void drawSolidScatter(PoseStack poseStack, MultiBufferSource buffer, int light,
                                  float blockSize, float fillRadius, float age,
                                  double centerX, double centerY, double centerZ,
                                  ChibakuTenseiEntity entity, Ball ball) {
        float ground = (float) (entity.getGroundY() + 0.5d - centerY);
        double t = age - entity.getImpactAge();
        float fade = (float) Mth.clamp((entity.getBurstEnd() - age) / 10.0d, 0.0f, 1.0f);
        float outer = fillRadius + 0.35f;
        float radius = fillRadius * blockSize;
        // The landing slope is read from the real terrain around the impact once per ball, so
        // rubble on a hillside bursts along the surface and spills downhill instead of always
        // flying straight up off a flat plane.
        if (Float.isNaN(ball.impactSlope[0])) {
            sampleImpactSlope(entity, centerX, centerZ, radius, ball.impactSlope);
        }
        float gx = ball.impactSlope[0];
        float gz = ball.impactSlope[1];
        float slopeSq = gx * gx + gz * gz;
        float slope = (float) Math.sqrt(slopeSq);
        float nlen = (float) Math.sqrt(1.0d + slopeSq);
        float nx = -gx / nlen;
        float ny = 1.0f / nlen;
        float nz = -gz / nlen;
        float downhillX = 0.0f;
        float downhillY = 0.0f;
        float downhillZ = 0.0f;
        if (slopeSq > 1.0e-6f) {
            float dlen = (float) Math.sqrt(slopeSq + slopeSq * slopeSq);
            downhillX = -gx / dlen;
            downhillY = -slopeSq / dlen;
            downhillZ = -gz / dlen;
        }
        // Bigger balls throw their rubble further.
        float size = Mth.clamp(radius / 12.0f, 0.65f, 1.8f);
        float flash = t < 3.0d ? 1.0f + 0.35f * (1.0f - (float) t / 3.0f) : 1.0f;
        for (int i = 0; i < SOLID_COUNT; i++) {
            if (SOLID_DISTANCE[i] > outer) {
                continue;
            }
            this.target.set(SOLID_X[i] * blockSize, SOLID_Y[i] * blockSize, SOLID_Z[i] * blockSize);
            this.shellRotation.transformPosition(this.target);

            float roll = SOLID_RANDOM[i];
            float secondary = (roll * 9.73f + 0.37f) % 1.0f;
            // Lower-hemisphere blocks start on the sloped surface itself, so nothing lingers
            // under the terrain and the buried half reads as debris pushed out along the ground.
            float surfaceAtTarget = ground + gx * this.target.x + gz * this.target.z;
            float startY = Math.max(this.target.y, surfaceAtTarget);
            float dirX = this.target.x;
            float dirZ = this.target.z;
            float horizontal = (float) Math.sqrt(dirX * dirX + dirZ * dirZ);
            if (horizontal < 1.0e-4f) {
                float angle = roll * Mth.TWO_PI;
                dirX = (float) Math.cos(angle);
                dirZ = (float) Math.sin(angle);
            } else {
                dirX /= horizontal;
                dirZ /= horizontal;
            }
            // Project the outward horizontal direction onto the slope plane, then bias it toward
            // the downhill direction so most of the burst flows down the hillside.
            float dot = dirX * nx + dirZ * nz;
            float tx = dirX - nx * dot;
            float ty = -ny * dot;
            float tz = dirZ - nz * dot;
            float tlen = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tlen < 1.0e-4f) {
                tx = downhillX;
                ty = downhillY;
                tz = downhillZ;
                tlen = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            }
            if (tlen < 1.0e-4f) {
                tx = 0.0f;
                ty = 0.0f;
                tz = 0.0f;
                tlen = 1.0f;
            }
            tx /= tlen;
            ty /= tlen;
            tz /= tlen;
            if (slopeSq > 1.0e-6f) {
                float flow = (0.85f + secondary * 0.90f) * Math.min(1.5f, slope);
                tx += downhillX * flow;
                ty += downhillY * flow;
                tz += downhillZ * flow;
                float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                if (len > 1.0e-4f) {
                    tx /= len;
                    ty /= len;
                    tz /= len;
                }
            }
            // Normal and tangential parts of the burst. On a slope the normal kick is damped
            // heavily and the along-slope speed is raised, so the debris visibly pours downhill
            // instead of the tilted-normal hop cancelling the downhill motion.
            float normalFactor = 1.0f / (1.0f + slope * 1.6f);
            double along = (0.25d + roll * 0.55d + slope * 0.30d) * size * t;
            double out = (0.20d + secondary * 0.42d) * normalFactor * size * t;
            double fall = 0.016d * size * t * t;
            float x = (float) (this.target.x + tx * along + nx * out);
            float z = (float) (this.target.z + tz * along + nz * out);
            float y = (float) (startY + ty * along + ny * out - fall);
            float surface = (float) (ground + gx * x + gz * z);
            y = Math.max(y, surface);

            int index = ball.index(roll);
            this.drawBlock(poseStack, buffer, light, ball.states[index],
                    ball.tintR[index], ball.tintG[index], ball.tintB[index],
                    x, y, z, blockSize * fade * flash, i,
                    SOLID_TUMBLE_X[i] * 26.0f * (float) t,
                    SOLID_TUMBLE_Y[i] * 26.0f * (float) t,
                    SOLID_ORIENT_X, SOLID_ORIENT_Y, SOLID_ORIENT_Z);
        }
    }

    /**
     * Samples the ground plane under the impact around the centre and stores its gradients
     * {@code dy/dx, dy/dz} in {@code out}. Falls back to a flat surface when the samples disagree
     * with the impact height (a cave, roofed room, unloaded column or sheer drop).
     */
    private static void sampleImpactSlope(ChibakuTenseiEntity entity, double centerX,
                                          double centerZ, float radius, float[] out) {
        Level level = entity.level();
        double groundY = entity.getGroundY();
        double step = Mth.clamp(radius * 0.35d, 2.0d, 6.0d);
        double tolerance = Math.max(4.0d, step * 1.8d);
        double east = impactGround(level, groundY, centerX + step, centerZ, tolerance);
        double west = impactGround(level, groundY, centerX - step, centerZ, tolerance);
        double south = impactGround(level, groundY, centerX, centerZ + step, tolerance);
        double north = impactGround(level, groundY, centerX, centerZ - step, tolerance);
        float gx = (float) ((east - west) / (2.0d * step));
        float gz = (float) ((south - north) / (2.0d * step));
        float magnitude = (float) Math.sqrt(gx * gx + gz * gz);
        if (magnitude > 1.6f) {
            gx *= 1.6f / magnitude;
            gz *= 1.6f / magnitude;
        }
        out[0] = gx;
        out[1] = gz;
    }

    private static double impactGround(Level level, double fallback, double x, double z,
                                       double tolerance) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(x), Mth.floor(z));
        if (y <= level.getMinBuildHeight() || Math.abs(y - fallback) > tolerance) {
            return fallback;
        }
        return y;
    }

    /**
     * One cube, oriented with the ball and spun by the given angles, in its own biome tint. The
     * piece's own quarter-turn keeps the block a clean cube while letting its faces point in any
     * direction, which is what makes grass and sandstone show up all over the ball.
     */
    private void drawBlock(PoseStack poseStack, MultiBufferSource buffer, int light, BlockState state,
                           float red, float green, float blue,
                           float x, float y, float z, float size, int piece,
                           float spinX, float spinY) {
        this.drawBlock(poseStack, buffer, light, state, red, green, blue, x, y, z, size, piece,
                spinX, spinY, ORIENT_X, ORIENT_Y, ORIENT_Z);
    }

    private void drawBlock(PoseStack poseStack, MultiBufferSource buffer, int light, BlockState state,
                           float red, float green, float blue,
                           float x, float y, float z, float size, int piece,
                           float spinX, float spinY,
                           int[] orientX, int[] orientY, int[] orientZ) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        // The block is oriented with the ball, so landing on the shell never snaps it around.
        poseStack.mulPoseMatrix(this.shellRotation);
        poseStack.mulPose(Axis.YP.rotationDegrees(orientY[piece]));
        poseStack.mulPose(Axis.XP.rotationDegrees(orientX[piece]));
        poseStack.mulPose(Axis.ZP.rotationDegrees(orientZ[piece]));
        if (spinX != 0.0f || spinY != 0.0f) {
            poseStack.mulPose(Axis.YP.rotationDegrees(spinY));
            poseStack.mulPose(Axis.XP.rotationDegrees(spinX));
        }
        poseStack.scale(size, size, size);
        poseStack.translate(-0.5f, -0.5f, -0.5f);

        BakedModel model = this.blockRenderer.getBlockModel(state);
        RenderType type = ItemBlockRenderTypes.getRenderType(state, false);
        this.blockRenderer.getModelRenderer().renderModel(poseStack.last(), buffer.getBuffer(type),
                state, model, red, green, blue, light, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }

    /**
     * Works out what a particular ball is made of, and in what colour. The blocks are sampled from
     * the ground around the cast point - including the surface layer, so grass and sand count - and
     * each one remembers the biome tint of the place it was taken from.
     */
    @Nullable
    private Ball buildBall(ChibakuTenseiEntity entity) {
        Level level = entity.level();
        float groundAnchor = entity.getGroundY();
        BlockPos base = BlockPos.containing(entity.getX(), groundAnchor, entity.getZ());
        RandomSource random = RandomSource.create(entity.getId() * 341873128712L + 132897987541L);

        Map<BlockState, Integer> counts = new HashMap<>();
        Map<BlockState, BlockPos> places = new HashMap<>();
        for (int i = 0; i < 200; i++) {
            int x = base.getX() + random.nextInt(41) - 20;
            int z = base.getZ() + random.nextInt(41) - 20;
            int ground = surfaceY(level, groundAnchor, x, z);
            // Half the samples are the surface itself - the block the place actually looks like,
            // whether it is grass, sand or snow - and half come from the layers just under it.
            int depth = random.nextBoolean() ? 0 : 1 + random.nextInt(3);
            BlockPos pos = new BlockPos(x, ground - 1 - depth, z);
            BlockState state = level.getBlockState(pos);
            if (!isGround(state, level, pos)) {
                continue;
            }
            counts.merge(state, 1, Integer::sum);
            places.putIfAbsent(state, pos.immutable());
        }
        if (counts.isEmpty()) {
            BlockPos under = BlockPos.containing(entity.getX(), groundAnchor - 1.0d, entity.getZ());
            boolean noChunk = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    under.getX(), under.getZ()) <= level.getMinBuildHeight();
            if (noChunk) {
                return null;
            }
        }

        List<BlockState> ordered = new ArrayList<>(counts.keySet());
        ordered.sort(Comparator.comparingInt((BlockState state) -> counts.get(state)).reversed());
        if (ordered.isEmpty()) {
            ordered.add(Blocks.STONE.defaultBlockState());
            ordered.add(Blocks.DIRT.defaultBlockState());
            ordered.add(Blocks.COBBLESTONE.defaultBlockState());
        }
        int size = Math.min(8, ordered.size());
        BlockState[] states = ordered.subList(0, size).toArray(new BlockState[0]);

        // How often each of those blocks actually occurs around the cast, so the ball keeps the mix
        // of the place instead of turning one third of everything into its rarest block.
        int total = 0;
        for (int i = 0; i < size; i++) {
            total += counts.getOrDefault(states[i], 1);
        }
        float[] cumulative = new float[size];
        float running = 0.0f;
        for (int i = 0; i < size; i++) {
            running += counts.getOrDefault(states[i], 1) / (float) total;
            cumulative[i] = running;
        }
        cumulative[size - 1] = 1.0f;

        BlockColors colors = Minecraft.getInstance().getBlockColors();
        float[] tintR = new float[size];
        float[] tintG = new float[size];
        float[] tintB = new float[size];
        for (int i = 0; i < size; i++) {
            BlockState state = states[i];
            int color = colors.getColor(state, level, places.getOrDefault(state, base), 0);
            tintR[i] = color == -1 ? 1.0f : (color >> 16 & 255) / 255.0f;
            tintG[i] = color == -1 ? 1.0f : (color >> 8 & 255) / 255.0f;
            tintB[i] = color == -1 ? 1.0f : (color & 255) / 255.0f;
        }

        // Where each block is torn from: the ground under its own launch spot, on a ring wider than
        // the ball. A block always starts on the actual terrain, never in the air.
        float radius = entity.getFullRadius();
        float[] startX = new float[COUNT];
        float[] startY = new float[COUNT];
        float[] startZ = new float[COUNT];
        for (int i = 0; i < COUNT; i++) {
            double distance = radius * START_DISTANCE[i];
            double x = entity.getX() + Math.cos(START_ANGLE[i]) * distance;
            double z = entity.getZ() + Math.sin(START_ANGLE[i]) * distance;
            int ground = surfaceY(level, groundAnchor, Mth.floor(x), Mth.floor(z));
            startX[i] = (float) x;
            startY[i] = ground + 0.5f;
            startZ[i] = (float) z;
        }

        // Where each pulled-in decorative block starts on the ground ring: the height is sampled
        // once here; the ring follows the ball's horizontal centre.
        float[] pullStartY = new float[PULL_COUNT];
        float maxRadius = entity.getMaxRadius();
        for (int j = 0; j < PULL_COUNT; j++) {
            double distance = maxRadius * PULL_START_DISTANCE[j];
            double x = entity.getX() + Math.cos(PULL_START_ANGLE[j]) * distance;
            double z = entity.getZ() + Math.sin(PULL_START_ANGLE[j]) * distance;
            int ground = surfaceY(level, groundAnchor, Mth.floor(x), Mth.floor(z));
            pullStartY[j] = ground + 0.5f;
        }
        float[] pullStartAge = new float[PULL_COUNT];
        java.util.Arrays.fill(pullStartAge, -1.0f);

        if (DEBUG_PALETTE) {
            StringBuilder names = new StringBuilder();
            for (BlockState state : states) {
                if (names.length() > 0) {
                    names.append(", ");
                }
                names.append(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            }
            float low = Float.MAX_VALUE;
            float high = -Float.MAX_VALUE;
            for (float y : startY) {
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
            LOGGER.info("Chibaku Tensei: ground {}, launch ring {}..{} blocks, start heights {}..{}, palette: {}",
                    groundAnchor, MIN_GATHER * radius, (MIN_GATHER + GATHER_SPREAD) * radius,
                    low, high, names);
        }
        return new Ball(states, tintR, tintG, tintB, cumulative, startX, startY, startZ,
                new boolean[COUNT], pullStartY, pullStartAge, new float[]{Float.NaN, Float.NaN});
    }

    /**
     * The height of the ground at a column, with a fallback for the case the client does not have
     * the column loaded yet: {@code getHeight} answers with the bottom of the world there, which
     * used to send the whole ball - and its palette - under the bedrock.
     */
    private static int surfaceY(Level level, double fallback, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight() || Math.abs(y - fallback) > 80.0d) {
            return Mth.floor(fallback);
        }
        return y;
    }

    /** Whether a block is the sort of thing a ball of ground would be made of. */
    private static boolean isGround(BlockState state, Level level, BlockPos pos) {
        if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
            return false;
        }
        if (state.is(Blocks.BEDROCK) || !state.isSolidRender(level, pos)) {
            return false;
        }
        float hardness = state.getDestroySpeed(level, pos);
        return hardness > 0.1f && hardness <= 50.0f;
    }

    @Override
    public ResourceLocation getTextureLocation(ChibakuTenseiEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    /**
     * The blocks a ball is made of, their biome tints, how often each occurs, where each piece is
     * torn out of the ground, and whether its one-shot launch puff has already been emitted.
     */
    private record Ball(BlockState[] states, float[] tintR, float[] tintG, float[] tintB,
                        float[] cumulative, float[] startX, float[] startY, float[] startZ,
                        boolean[] launched, float[] pullStartY, float[] pullStartAge,
                        float[] impactSlope) {

        /** Picks a block for a piece, weighted by how common it is in the ground around the cast. */
        int index(float roll) {
            for (int i = 0; i < this.cumulative.length; i++) {
                if (roll <= this.cumulative[i]) {
                    return i;
                }
            }
            return this.cumulative.length - 1;
        }
    }
}
