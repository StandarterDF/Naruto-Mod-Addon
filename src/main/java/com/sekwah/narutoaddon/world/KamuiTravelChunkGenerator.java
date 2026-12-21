package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * The terrain of the Kamui travel dimension: an overworld-like landscape made only of stone, with
 * the ordinary overworld ores scattered through it and occasional tall stone pillars rising from
 * the surface.
 *
 * <p>Everything is pure arithmetic from the world coordinates (value-noise hills, a stable hash per
 * chunk for ore veins and a hashed candidate lattice for pillars), so the terrain is identical in
 * every session and whatever order the chunks are visited in. There is no water, no grass and no
 * decoration pass; the generator paints bedrock at the bottom row, plain stone up to the surface,
 * overworld ores inside the stone and random stone pillars on top of the ground.</p>
 */
public class KamuiTravelChunkGenerator extends ChunkGenerator {

    public static final Codec<KamuiTravelChunkGenerator> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(KamuiTravelChunkGenerator::getBiomeSource)
    ).apply(instance, KamuiTravelChunkGenerator::new));

    public static final int MIN_Y = 0;
    public static final int GEN_DEPTH = 256;

    private static final int MIN_SURFACE = 16;
    private static final int MAX_SURFACE = 224;

    // Random stone pillars. World-aligned cells of PILLAR_CELL_SIZE blocks each hold at most one
    // candidate; a candidate survives only if no higher-priority candidate within
    // PILLAR_CHECK_CELLS cells and closer than PILLAR_MIN_SPACING blocks exists. This keeps the
    // scattered look (no grid) while guaranteeing the owner's minimum spacing between pillars.
    private static final int PILLAR_CELL_SIZE = 16;
    private static final double PILLAR_MIN_SPACING = 22.0d;
    /**
     * Candidate cells further than this cannot reach inside the spacing radius: candidates three
     * cells apart are at least {@code 3 * 16 - 15.5 = 32.5} blocks apart.
     */
    private static final int PILLAR_CHECK_CELLS = 2;
    private static final int PILLAR_BASE_MIN = 10;
    private static final int PILLAR_BASE_MAX = 15;
    private static final int PILLAR_HEIGHT_JITTER = 6;
    private static final int PILLAR_DIAMETER_MIN = 3;
    private static final int PILLAR_DIAMETER_MAX = 7;
    private static final double CIRCLE_EPSILON = 1e-9d;

    private static final int SALT_DIAMETER = 1;
    private static final int SALT_ANCHOR_X = 2;
    private static final int SALT_ANCHOR_Z = 3;
    private static final int SALT_HEIGHT_BASE = 4;
    private static final int SALT_HEIGHT_JITTER = 5;
    private static final int SALT_PRIORITY = 6;

    /** One pillar candidate: a circle of {@code diameter} blocks with a flat top. */
    private record Pillar(double centerX, double centerZ, int diameter, int height) {
        double radius() {
            return diameter * 0.5d;
        }
    }

    /** One overworld ore: how many veins a chunk tries and where they may sit. */
    private record OreSpec(BlockState state, int veins, int minY, int maxY, int minSize, int maxSize) {
    }

    private static final List<OreSpec> ORES = List.of(
            new OreSpec(Blocks.COAL_ORE.defaultBlockState(), 24, 8, 160, 8, 16),
            new OreSpec(Blocks.IRON_ORE.defaultBlockState(), 22, 4, 96, 4, 9),
            new OreSpec(Blocks.COPPER_ORE.defaultBlockState(), 14, 12, 120, 5, 10),
            new OreSpec(Blocks.GOLD_ORE.defaultBlockState(), 5, 4, 48, 3, 7),
            new OreSpec(Blocks.REDSTONE_ORE.defaultBlockState(), 8, 2, 24, 4, 8),
            new OreSpec(Blocks.LAPIS_ORE.defaultBlockState(), 3, 4, 40, 3, 7),
            new OreSpec(Blocks.DIAMOND_ORE.defaultBlockState(), 2, 1, 20, 2, 5),
            new OreSpec(Blocks.EMERALD_ORE.defaultBlockState(), 1, 4, 60, 1, 2)
    );

    public KamuiTravelChunkGenerator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** @return the y of the topmost solid block of the stone terrain at (x, z). */
    public static int surfaceHeight(int x, int z) {
        double continent = fbm(x / 700.0d + 11.3d, z / 700.0d - 7.1d, 4);
        double hills = fbm(x / 180.0d - 3.7d, z / 180.0d + 19.4d, 4);
        double detail = fbm(x / 45.0d + 41.2d, z / 45.0d + 5.6d, 2);
        double height = 36.0d + continent * 90.0d + (hills - 0.5d) * 50.0d + (detail - 0.5d) * 8.0d;
        return Mth.clamp((int) Math.round(height), MIN_SURFACE, MAX_SURFACE);
    }

    /** @return the y of the first empty block above the terrain or a pillar, where feet go. */
    public static int surfaceY(int x, int z) {
        return columnTop(x, z) + 1;
    }

    /** @return the y of the topmost solid block (terrain or pillar) at (x, z). */
    public static int columnTop(int x, int z) {
        int top = surfaceHeight(x, z);
        int cellX = Math.floorDiv(x, PILLAR_CELL_SIZE);
        int cellZ = Math.floorDiv(z, PILLAR_CELL_SIZE);
        for (int cx = cellX - 1; cx <= cellX + 1; cx++) {
            for (int cz = cellZ - 1; cz <= cellZ + 1; cz++) {
                if (!isPillarKept(cx, cz)) {
                    continue;
                }
                Pillar pillar = pillarSpec(cx, cz);
                double dx = (x + 0.5d) - pillar.centerX();
                double dz = (z + 0.5d) - pillar.centerZ();
                double radius = pillar.radius();
                if (dx * dx + dz * dz <= radius * radius + CIRCLE_EPSILON) {
                    top = Math.max(top, pillarTop(pillar));
                }
            }
        }
        return top;
    }

    /** Stable splitmix64 hash of a pillar lattice cell and a salt. */
    private static long pillarHash(int cellX, int cellZ, int salt) {
        long h = cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL
                ^ (long) salt * 0xD6E8FEB86659FD93L;
        h += 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    private static int pillarInt(int cellX, int cellZ, int salt, int bound) {
        return (int) Long.remainderUnsigned(pillarHash(cellX, cellZ, salt), bound);
    }

    private static int pillarDiameter(int cellX, int cellZ) {
        return PILLAR_DIAMETER_MIN
                + pillarInt(cellX, cellZ, SALT_DIAMETER, PILLAR_DIAMETER_MAX - PILLAR_DIAMETER_MIN + 1);
    }

    private static double pillarCenterX(int cellX, int cellZ, int diameter) {
        int anchor = cellX * PILLAR_CELL_SIZE + pillarInt(cellX, cellZ, SALT_ANCHOR_X, PILLAR_CELL_SIZE);
        // Odd diameters centre on a block, even diameters on a block corner, so every diameter
        // spans exactly that many blocks across.
        return (diameter & 1) == 1 ? anchor + 0.5d : anchor;
    }

    private static double pillarCenterZ(int cellX, int cellZ, int diameter) {
        int anchor = cellZ * PILLAR_CELL_SIZE + pillarInt(cellX, cellZ, SALT_ANCHOR_Z, PILLAR_CELL_SIZE);
        return (diameter & 1) == 1 ? anchor + 0.5d : anchor;
    }

    /** Base height 10..15 blocks plus a random -6..+6 jitter, i.e. 4..21 blocks. */
    private static int pillarHeight(int cellX, int cellZ) {
        int base = PILLAR_BASE_MIN
                + pillarInt(cellX, cellZ, SALT_HEIGHT_BASE, PILLAR_BASE_MAX - PILLAR_BASE_MIN + 1);
        int jitter = pillarInt(cellX, cellZ, SALT_HEIGHT_JITTER, PILLAR_HEIGHT_JITTER * 2 + 1)
                - PILLAR_HEIGHT_JITTER;
        return base + jitter;
    }

    private static Pillar pillarSpec(int cellX, int cellZ) {
        int diameter = pillarDiameter(cellX, cellZ);
        return new Pillar(
                pillarCenterX(cellX, cellZ, diameter),
                pillarCenterZ(cellX, cellZ, diameter),
                diameter,
                pillarHeight(cellX, cellZ)
        );
    }

    /** @return whether this lattice cell keeps its candidate under the local priority thinning. */
    private static boolean isPillarKept(int cellX, int cellZ) {
        long priority = pillarHash(cellX, cellZ, SALT_PRIORITY);
        Pillar self = pillarSpec(cellX, cellZ);
        double spacingSq = PILLAR_MIN_SPACING * PILLAR_MIN_SPACING;
        for (int dx = -PILLAR_CHECK_CELLS; dx <= PILLAR_CHECK_CELLS; dx++) {
            for (int dz = -PILLAR_CHECK_CELLS; dz <= PILLAR_CHECK_CELLS; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                int otherX = cellX + dx;
                int otherZ = cellZ + dz;
                Pillar other = pillarSpec(otherX, otherZ);
                double ddx = other.centerX() - self.centerX();
                double ddz = other.centerZ() - self.centerZ();
                if (ddx * ddx + ddz * ddz >= spacingSq) {
                    continue;
                }
                long otherPriority = pillarHash(otherX, otherZ, SALT_PRIORITY);
                if (outranks(otherPriority, otherX, otherZ, priority, cellX, cellZ)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Total order on candidates: lower unsigned priority wins, then the lower cell coordinates. */
    private static boolean outranks(long otherPriority, int otherX, int otherZ,
                                    long ownPriority, int ownX, int ownZ) {
        int cmp = Long.compareUnsigned(otherPriority, ownPriority);
        if (cmp != 0) {
            return cmp < 0;
        }
        if (otherX != ownX) {
            return otherX < ownX;
        }
        return otherZ < ownZ;
    }

    /** @return the top y of a pillar: the highest ground under its footprint plus its height. */
    private static int pillarTop(Pillar pillar) {
        double radius = pillar.radius();
        double radiusSq = radius * radius;
        int highest = surfaceHeight((int) Math.floor(pillar.centerX()), (int) Math.floor(pillar.centerZ()));
        int minX = (int) Math.floor(pillar.centerX() - radius);
        int maxX = (int) Math.ceil(pillar.centerX() + radius);
        int minZ = (int) Math.floor(pillar.centerZ() - radius);
        int maxZ = (int) Math.ceil(pillar.centerZ() + radius);
        for (int bx = minX; bx <= maxX; bx++) {
            double dx = (bx + 0.5d) - pillar.centerX();
            for (int bz = minZ; bz <= maxZ; bz++) {
                double dz = (bz + 0.5d) - pillar.centerZ();
                if (dx * dx + dz * dz <= radiusSq + CIRCLE_EPSILON) {
                    highest = Math.max(highest, surfaceHeight(bx, bz));
                }
            }
        }
        return highest + pillar.height();
    }

    /** Smooth deterministic value noise in {@code [0, 1)}. */
    private static double valueNoise(double x, double z) {
        int x0 = (int) Math.floor(x);
        int z0 = (int) Math.floor(z);
        double fx = smoothstep(x - x0);
        double fz = smoothstep(z - z0);
        double row0 = lerp(unitHash(x0, z0), unitHash(x0 + 1, z0), fx);
        double row1 = lerp(unitHash(x0, z0 + 1), unitHash(x0 + 1, z0 + 1), fx);
        return lerp(row0, row1, fz);
    }

    private static double fbm(double x, double z, int octaves) {
        double sum = 0.0d;
        double amplitude = 1.0d;
        double frequency = 1.0d;
        double norm = 0.0d;
        for (int i = 0; i < octaves; i++) {
            sum += valueNoise(x * frequency + i * 37.0d, z * frequency + i * 53.0d) * amplitude;
            norm += amplitude;
            amplitude *= 0.5d;
            frequency *= 2.0d;
        }
        return sum / norm;
    }

    private static double smoothstep(double value) {
        double x = Math.max(0.0d, Math.min(1.0d, value));
        return x * x * (3.0d - 2.0d * x);
    }

    private static double lerp(double from, double to, double t) {
        return from + (to - from) * t;
    }

    private static double unitHash(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
                                                        StructureManager structureManager, ChunkAccess chunk) {
        return CompletableFuture.supplyAsync(() -> {
            BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
            BlockState stone = Blocks.STONE.defaultBlockState();
            Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            int minX = chunk.getPos().getMinBlockX();
            int minZ = chunk.getPos().getMinBlockZ();
            int[] tops = new int[256];
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int worldX = minX + x;
                    int worldZ = minZ + z;
                    int top = surfaceHeight(worldX, worldZ);
                    tops[x * 16 + z] = top;
                    chunk.setBlockState(new BlockPos(worldX, MIN_Y, worldZ), bedrock, false);
                    oceanFloor.update(x, MIN_Y, z, bedrock);
                    worldSurface.update(x, MIN_Y, z, bedrock);
                    for (int y = MIN_Y + 1; y <= top; y++) {
                        chunk.setBlockState(new BlockPos(worldX, y, worldZ), stone, false);
                        oceanFloor.update(x, y, z, stone);
                        worldSurface.update(x, y, z, stone);
                    }
                }
            }
            scatterOres(chunk, minX, minZ, tops);
            placePillars(chunk, minX, minZ, oceanFloor, worldSurface);
            return chunk;
        }, executor);
    }

    /** Paints the parts of all kept pillars that intersect this chunk and updates the heightmaps. */
    private static void placePillars(ChunkAccess chunk, int minX, int minZ,
                                     Heightmap oceanFloor, Heightmap worldSurface) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int chunkCellX = Math.floorDiv(minX, PILLAR_CELL_SIZE);
        int chunkCellZ = Math.floorDiv(minZ, PILLAR_CELL_SIZE);
        for (int cx = chunkCellX - 1; cx <= chunkCellX + 1; cx++) {
            for (int cz = chunkCellZ - 1; cz <= chunkCellZ + 1; cz++) {
                if (!isPillarKept(cx, cz)) {
                    continue;
                }
                Pillar pillar = pillarSpec(cx, cz);
                double radius = pillar.radius();
                double radiusSq = radius * radius;
                int topY = pillarTop(pillar);
                int x0 = Math.max(minX, (int) Math.floor(pillar.centerX() - radius));
                int x1 = Math.min(minX + 15, (int) Math.ceil(pillar.centerX() + radius));
                int z0 = Math.max(minZ, (int) Math.floor(pillar.centerZ() - radius));
                int z1 = Math.min(minZ + 15, (int) Math.ceil(pillar.centerZ() + radius));
                for (int bx = x0; bx <= x1; bx++) {
                    double dx = (bx + 0.5d) - pillar.centerX();
                    for (int bz = z0; bz <= z1; bz++) {
                        double dz = (bz + 0.5d) - pillar.centerZ();
                        if (dx * dx + dz * dz > radiusSq + CIRCLE_EPSILON) {
                            continue;
                        }
                        int ground = surfaceHeight(bx, bz);
                        for (int y = ground + 1; y <= topY; y++) {
                            pos.set(bx, y, bz);
                            chunk.setBlockState(pos, stone, false);
                        }
                        int localX = bx - minX;
                        int localZ = bz - minZ;
                        oceanFloor.update(localX, topY, localZ, stone);
                        worldSurface.update(localX, topY, localZ, stone);
                    }
                }
            }
        }
    }

    /** Scatters deterministic ore vein attempts inside this chunk, replacing only plain stone. */
    private void scatterOres(ChunkAccess chunk, int minX, int minZ, int[] tops) {
        long seed = chunk.getPos().x * 341873128712L ^ chunk.getPos().z * 132897987541L ^ 0x4B414D5549L;
        RandomSource rng = RandomSource.create(seed);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (OreSpec ore : ORES) {
            for (int attempt = 0; attempt < ore.veins(); attempt++) {
                int localX = rng.nextInt(16);
                int localZ = rng.nextInt(16);
                int localY = ore.minY() + rng.nextInt(Math.max(1, ore.maxY() - ore.minY() + 1));
                int size = ore.minSize() + rng.nextInt(Math.max(1, ore.maxSize() - ore.minSize() + 1));
                for (int block = 0; block < size; block++) {
                    if (localX >= 0 && localX < 16 && localZ >= 0 && localZ < 16) {
                        int top = tops[localX * 16 + localZ];
                        if (localY > MIN_Y && localY <= top) {
                            pos.set(minX + localX, localY, minZ + localZ);
                            if (chunk.getBlockState(pos).is(Blocks.STONE)) {
                                chunk.setBlockState(pos, ore.state(), false);
                            }
                        }
                    }
                    localX += rng.nextInt(3) - 1;
                    localZ += rng.nextInt(3) - 1;
                    localY += rng.nextInt(3) - 1;
                }
            }
        }
    }

    @Override
    public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager,
                             StructureManager structureManager, ChunkAccess chunk, GenerationStep.Carving step) {
        // Terrain is painted directly, not carved.
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        // Ores are scattered by the generator itself; vanilla biome features must not paint grass or water.
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random,
                             ChunkAccess chunk) {
        // Every block is already the block it should be.
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
        // No original wildlife.
    }

    @Override
    public int getGenDepth() {
        return GEN_DEPTH;
    }

    @Override
    public int getSeaLevel() {
        return MIN_Y;
    }

    @Override
    public int getMinY() {
        return MIN_Y;
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return surfaceY(x, z);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        BlockState[] states = new BlockState[GEN_DEPTH];
        Arrays.fill(states, Blocks.AIR.defaultBlockState());
        int top = columnTop(x, z);
        states[MIN_Y] = Blocks.BEDROCK.defaultBlockState();
        for (int y = MIN_Y + 1; y <= top; y++) {
            states[y] = Blocks.STONE.defaultBlockState();
        }
        return new NoiseColumn(MIN_Y, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        info.add("Kamui travel terrain: stone hills, overworld ores and random pillars (surface "
                + surfaceHeight(pos.getX(), pos.getZ()) + ", top "
                + columnTop(pos.getX(), pos.getZ()) + ")");
    }
}
