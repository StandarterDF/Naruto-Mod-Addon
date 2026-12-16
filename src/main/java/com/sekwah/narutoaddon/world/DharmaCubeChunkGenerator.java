package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sekwah.narutoaddon.block.NarutoBlocks;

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

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * The terrain of the Dharma pocket dimension: one sealed room per caster in a large grid.
 *
 * <p>The former single cube at {@code 0..47} was the same coordinate for every player, so two
 * casters met inside what both considered their own box. The dimension is still one world, but the
 * room is now placed at a cell derived from the player's name (see {@link DharmaCells}); the old
 * room stays at cell {@code (0, 0)} and remains valid block data.</p>
 *
 * <p>The room is a grass floor under a sky that never ends: the shell is the sky block itself - it
 * is unbreakable, so one layer both seals the room and shows the sky - and the floor is grass over a
 * few layers of dirt. The sky is a block because the room is sealed: there is nothing above it to
 * look at, so the walls carry the picture. The gap between cells is empty air: a player who leaves
 * the room is not walking distance from another one, and the dimension tick puts them back out.</p>
 */
public class DharmaCubeChunkGenerator extends ChunkGenerator {

    public static final Codec<DharmaCubeChunkGenerator> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(DharmaCubeChunkGenerator::getBiomeSource)
    ).apply(instance, DharmaCubeChunkGenerator::new));

    /** How many dirt layers sit under the grass before the sky-block shell. */
    private static final int DIRT_DEPTH = 3;

    private static final int GEN_DEPTH = 256;
    private static final int MIN_Y = 0;

    public DharmaCubeChunkGenerator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    /** @return whether the column belongs to any room in the grid. */
    public static boolean inBounds(int x, int z) {
        return DharmaCells.insideRoom(x, z);
    }

    public static int surfaceY(int x, int z) {
        return inBounds(x, z) ? DharmaCells.FLOOR_Y + 1 : MIN_Y;
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
                                                        StructureManager structureManager, ChunkAccess chunk) {
        return CompletableFuture.supplyAsync(() -> {
            Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            int minX = chunk.getPos().getMinBlockX();
            int minZ = chunk.getPos().getMinBlockZ();

            // A 16-block chunk can only meet the rooms of its own cell or an immediate neighbour.
            int firstCellX = Math.max(0, Math.floorDiv(minX, DharmaCells.CELL_SIZE) - 1);
            int lastCellX = Math.min(DharmaCells.GRID - 1,
                    Math.floorDiv(minX + 15, DharmaCells.CELL_SIZE) + 1);
            int firstCellZ = Math.max(0, Math.floorDiv(minZ, DharmaCells.CELL_SIZE) - 1);
            int lastCellZ = Math.min(DharmaCells.GRID - 1,
                    Math.floorDiv(minZ + 15, DharmaCells.CELL_SIZE) + 1);

            for (int cellX = firstCellX; cellX <= lastCellX; cellX++) {
                for (int cellZ = firstCellZ; cellZ <= lastCellZ; cellZ++) {
                    int originX = cellX * DharmaCells.CELL_SIZE;
                    int originZ = cellZ * DharmaCells.CELL_SIZE;
                    if (originX + DharmaCells.ROOM - 1 < minX || originX > minX + 15
                            || originZ + DharmaCells.ROOM - 1 < minZ || originZ > minZ + 15) {
                        continue;
                    }
                    fillRoom(chunk, oceanFloor, worldSurface, originX, originZ, minX, minZ);
                }
            }
            return chunk;
        }, executor);
    }

    /** Paints one room into the part of the chunk it overlaps. */
    private static void fillRoom(ChunkAccess chunk, Heightmap oceanFloor, Heightmap worldSurface,
                                 int originX, int originZ, int chunkMinX, int chunkMinZ) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int worldX = chunkMinX + x;
                int worldZ = chunkMinZ + z;
                if (!inRoom(worldX, worldZ, originX, originZ)) {
                    continue;
                }
                for (int y = DharmaCells.FLOOR_Y - DIRT_DEPTH - 1; y <= DharmaCells.CEIL_Y; y++) {
                    BlockState state = stateAt(originX, originZ, worldX, y, worldZ);
                    if (state == null) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(worldX, y, worldZ);
                    chunk.setBlockState(pos, state, false);
                    // Only one block entity per room: the sky is painted as a single box from the
                    // middle of the ceiling (see SkyBlockRenderer). Creating one per shell block
                    // cost about fourteen thousand entities and a renderer call each, every frame.
                    if (y == DharmaCells.CEIL_Y
                            && worldX == originX + DharmaCells.ROOM / 2
                            && worldZ == originZ + DharmaCells.ROOM / 2
                            && state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock entityBlock) {
                        net.minecraft.world.level.block.entity.BlockEntity blockEntity =
                                entityBlock.newBlockEntity(pos, state);
                        if (blockEntity != null) {
                            chunk.setBlockEntity(blockEntity);
                        }
                    }
                    if (y == DharmaCells.FLOOR_Y) {
                        oceanFloor.update(x, y, z, state);
                    }
                    if (y == DharmaCells.CEIL_Y) {
                        worldSurface.update(x, y, z, state);
                    }
                }
            }
        }
    }

    private static boolean inRoom(int x, int z, int originX, int originZ) {
        return x >= originX && x < originX + DharmaCells.ROOM
                && z >= originZ && z < originZ + DharmaCells.ROOM;
    }

    /**
     * The block at a position of one room, or null for air.
     *
     * <p>The shell itself is the sky block: it is unbreakable, so one layer does both jobs - it
     * cannot be dug through, and every face turned into the room shows the sky. Inside it: a grass
     * floor over three layers of dirt, and air everywhere else.</p>
     */
    private static BlockState stateAt(int originX, int originZ, int x, int y, int z) {
        if (!inRoom(x, z, originX, originZ)
                || y < DharmaCells.FLOOR_Y - DIRT_DEPTH - 1 || y > DharmaCells.CEIL_Y) {
            return null;
        }
        boolean shell = x == originX || x == originX + DharmaCells.ROOM - 1
                || z == originZ || z == originZ + DharmaCells.ROOM - 1
                || y == DharmaCells.CEIL_Y || y == DharmaCells.FLOOR_Y - DIRT_DEPTH - 1;
        if (shell) {
            return NarutoBlocks.SKY_BLOCK.get().defaultBlockState();
        }
        if (y == DharmaCells.FLOOR_Y) {
            return Blocks.GRASS_BLOCK.defaultBlockState();
        }
        if (y < DharmaCells.FLOOR_Y) {
            return Blocks.DIRT.defaultBlockState();
        }
        return null;
    }

    @Override
    public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager,
                             StructureManager structureManager, ChunkAccess chunk, GenerationStep.Carving step) {
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random,
                             ChunkAccess chunk) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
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
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        if (DharmaCells.insideRoom(x, z)) {
            int originX = Math.floorDiv(x, DharmaCells.CELL_SIZE) * DharmaCells.CELL_SIZE;
            int originZ = Math.floorDiv(z, DharmaCells.CELL_SIZE) * DharmaCells.CELL_SIZE;
            for (int y = DharmaCells.FLOOR_Y - DIRT_DEPTH - 1; y <= DharmaCells.CEIL_Y; y++) {
                BlockState state = stateAt(originX, originZ, x, y, z);
                if (state != null) {
                    states[y - MIN_Y] = state;
                }
            }
        }
        return new NoiseColumn(MIN_Y, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        info.add("Dharma cube: " + (inBounds(pos.getX(), pos.getZ()) ? "inside" : "outside")
                + (inBounds(pos.getX(), pos.getZ())
                ? " cell(" + Math.floorDiv(pos.getX(), DharmaCells.CELL_SIZE)
                + "," + Math.floorDiv(pos.getZ(), DharmaCells.CELL_SIZE) + ")"
                : ""));
    }
}
