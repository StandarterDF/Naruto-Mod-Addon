package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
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
 * The terrain of the Kamui pocket dimension: a field of square stone pillars standing in the void,
 * with nothing but a two block drop between them.
 *
 * <p>Obito's void is a field of grey blocks of about the same height, and this is that field told in
 * the smallest way possible: every {@link #PLATFORM_PITCH} blocks a {@link #PLATFORM_SIZE} by
 * {@link #PLATFORM_SIZE} square pillar is raised. The first pillar is the low field the caster steps
 * into. From there the average height climbs smoothly with distance while a random difference is
 * added between neighbours, growing as the field is left behind: near the entrance the steps are a
 * single block and the field can be walked, far out they are five to eight blocks and the field is a
 * broken range. Nothing grows above {@link #PILLAR_HEIGHT_MAX}. The very bottom row is bedrock, so
 * the field cannot be mined out from underneath the casters, and everything above it is plain
 * stone.</p>
 *
 * <p>Nothing else is generated - no ore, no caves, no creatures, and deliberately no biome
 * features either ({@link #applyBiomeDecoration} does nothing). Vanilla would otherwise decorate the
 * void biome, and the {@code minecraft:void_start_platform} feature it places is the stray slab of
 * cobblestone that used to hang over the arrival point like a ceiling.</p>
 *
 * <p>Everything is decided from the world coordinates alone, so the terrain is stable no matter in
 * what order chunks are visited.</p>
 */
public class KamuiChunkGenerator extends ChunkGenerator {

    public static final Codec<KamuiChunkGenerator> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(KamuiChunkGenerator::getBiomeSource)
    ).apply(instance, KamuiChunkGenerator::new));

    /** Y of the bottom row of a pillar. */
    public static final int PLATFORM_Y = 0;

    /** Side length of one square pillar. */
    public static final int PLATFORM_SIZE = 5;

    /** Distance between the starts of two pillars; the gap is the difference. */
    public static final int PLATFORM_PITCH = 7;

    /** Height of the pillar at the origin, counting its blocks: the start is the low field it always was. */
    public static final int PILLAR_HEIGHT_LOW = 7;

    /** Nothing in the field ever grows above this, however far out it stands. */
    public static final int PILLAR_HEIGHT_MAX = 64;

    /** The average climb: one block every ten blocks of distance from the origin. */
    private static final double RISE_PER_BLOCK = 0.1d;

    /** Inside this distance the field is smooth: neighbours differ by at most one block. */
    private static final double CALM_RADIUS = 72.0d;

    /** From this distance out the random part between neighbours has its full range. */
    private static final double ROUGH_RADIUS = 220.0d;

    /**
     * How far the random part can lift or drop one pillar. Two neighbours can therefore differ by
     * twice this, so a far step is five to eight blocks: a wall, not a staircase.
     */
    private static final double MAX_JITTER = 3.5d;

    private static final int GEN_DEPTH = 256;
    private static final int MIN_Y = 0;

    public KamuiChunkGenerator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    /** @return whether the block column at (x, z) belongs to a pillar. */
    public static boolean isPlatform(int x, int z) {
        return Math.floorMod(x, PLATFORM_PITCH) < PLATFORM_SIZE
                && Math.floorMod(z, PLATFORM_PITCH) < PLATFORM_SIZE;
    }

    /**
     * @return how many blocks tall the pillar at (x, z) is; only meaningful on a pillar.
     *
     * <p>The field is a smooth average plus a random difference between neighbours. The average
     * rises with distance from the first pillar - one block every ten blocks of the way out - and
     * the random part is zero near the entrance and grows with distance. The start therefore stays
     * a field a body can walk across (neighbours differ by at most one block), while the far field
     * is a broken range with five-to-eight block steps. Nothing grows above
     * {@link #PILLAR_HEIGHT_MAX}.</p>
     *
     * <p>The random value is a hash of the pillar's own indices, not a seeded RNG: it is the same
     * in every chunk, in every session and whatever order the chunks are generated in, so the
     * field never changes under a save.</p>
     */
    public static int pillarHeight(int x, int z) {
        int pillarX = Math.floorDiv(x, PLATFORM_PITCH);
        int pillarZ = Math.floorDiv(z, PLATFORM_PITCH);
        double distance = Math.hypot(pillarX, pillarZ) * PLATFORM_PITCH;
        double average = PILLAR_HEIGHT_LOW + distance * RISE_PER_BLOCK;
        double roughness = Math.max(0.0d, Math.min(1.0d,
                (distance - CALM_RADIUS) / (ROUGH_RADIUS - CALM_RADIUS)));
        double jitter = (unitHash(pillarX, pillarZ) * 2.0d - 1.0d) * MAX_JITTER * roughness;
        long height = Math.round(average + jitter);
        return (int) Math.max(PILLAR_HEIGHT_LOW, Math.min(PILLAR_HEIGHT_MAX, height));
    }

    /**
     * A stable random value in {@code [0, 1)} for one pillar: a 64-bit mix of its two indices
     * (splitmix64 finalizer). Pure arithmetic, so the field does not depend on the world seed, on
     * the order chunks load, or on the session.
     */
    private static double unitHash(int pillarX, int pillarZ) {
        long h = pillarX * 0x9E3779B97F4A7C15L ^ pillarZ * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    /**
     * @return the y of the first empty block above the terrain at (x, z), which is where an entity
     * standing on it has its feet; {@link #MIN_Y} where the column is empty void.
     */
    public static int surfaceY(int x, int z) {
        return isPlatform(x, z) ? pillarHeight(x, z) : MIN_Y;
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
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
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int worldX = minX + x;
                    int worldZ = minZ + z;
                    if (!isPlatform(worldX, worldZ)) {
                        continue;
                    }
                    int height = pillarHeight(worldX, worldZ);
                    // The footing is bedrock so the field cannot be dug out from under the casters,
                    // the rest of the pillar is plain stone.
                    chunk.setBlockState(new BlockPos(worldX, PLATFORM_Y, worldZ), bedrock, false);
                    oceanFloor.update(x, PLATFORM_Y, z, bedrock);
                    worldSurface.update(x, PLATFORM_Y, z, bedrock);
                    for (int y = PLATFORM_Y + 1; y < height; y++) {
                        chunk.setBlockState(new BlockPos(worldX, y, worldZ), stone, false);
                        oceanFloor.update(x, y, z, stone);
                        worldSurface.update(x, y, z, stone);
                    }
                }
            }
            return chunk;
        }, executor);
    }

    @Override
    public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager,
                             StructureManager structureManager, ChunkAccess chunk, GenerationStep.Carving step) {
        // Nothing to carve: the terrain is placed, not shaped.
    }

    /**
     * Deliberately does nothing.
     *
     * <p>This is where vanilla decorates a chunk with the placed features of its biomes. The pocket
     * uses the {@code the_void} biome, whose features include the starter platform meant for
     * superflat void worlds; that platform is what used to appear as a slab of cobblestone hanging
     * over the arrival point. The pillar field is the whole of the terrain here, so no decoration is
     * wanted at all.</p>
     */
    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        // Nothing is ever decorated onto the pillars.
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random,
                             ChunkAccess chunk) {
        // Every block is already the block it should be.
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
        // No wildlife in the void.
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
        if (isPlatform(x, z)) {
            int height = pillarHeight(x, z);
            states[PLATFORM_Y - MIN_Y] = Blocks.BEDROCK.defaultBlockState();
            for (int y = PLATFORM_Y + 1; y < height; y++) {
                states[y - MIN_Y] = Blocks.STONE.defaultBlockState();
            }
        }
        return new NoiseColumn(MIN_Y, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        boolean pillar = isPlatform(pos.getX(), pos.getZ());
        info.add("Kamui pillars: " + PLATFORM_SIZE + "x" + PLATFORM_SIZE + " every " + PLATFORM_PITCH
                + ", rising " + PILLAR_HEIGHT_LOW + ".." + PILLAR_HEIGHT_MAX + " with distance ("
                + (pillar ? "top " + pillarHeight(pos.getX(), pos.getZ()) : "void") + ")");
    }
}
