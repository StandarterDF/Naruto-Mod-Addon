package com.sekwah.narutoaddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

public class SamuraiDojoPiece extends StructurePiece {

    /** How far the bounding box reaches below groundY (foundations, buried parts). */
    private static final int DEPTH = 4;
    /** How far it reaches above groundY. */
    private static final int HEIGHT = 12;

    private static final ResourceLocation LOOT =
            new ResourceLocation("narutoaddon", "chests/samurai_dojo");

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState MOSSY_COBBLE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState POLISHED_ANDESITE = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState POLISHED_ANDESITE_SLAB = Blocks.POLISHED_ANDESITE_SLAB.defaultBlockState();
    private static final BlockState SPRUCE_PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
    private static final BlockState DARK_OAK_LOG_Y = Blocks.DARK_OAK_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
    private static final BlockState DARK_OAK_LOG_X = Blocks.DARK_OAK_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    private static final BlockState DARK_OAK_LOG_Z = Blocks.DARK_OAK_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
    private static final BlockState WHITE_CONCRETE = Blocks.WHITE_CONCRETE.defaultBlockState();
    private static final BlockState WHITE_WOOL = Blocks.WHITE_WOOL.defaultBlockState();
    private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState SNOW_LAYER = Blocks.SNOW.defaultBlockState();
    private static final BlockState GLASS = Blocks.GLASS.defaultBlockState();
    private static final BlockState DEEPSLATE_TILES = Blocks.DEEPSLATE_TILES.defaultBlockState();
    private static final BlockState DEEPSLATE_TILE_SLAB = Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState();
    private static final BlockState HAY_BLOCK = Blocks.HAY_BLOCK.defaultBlockState();
    private static final BlockState GREEN_CARPET = Blocks.GREEN_CARPET.defaultBlockState();
    private static final BlockState SMITHING_TABLE = Blocks.SMITHING_TABLE.defaultBlockState();
    private static final BlockState IRON_BLOCK = Blocks.IRON_BLOCK.defaultBlockState();
    private static final BlockState BOOKSHELF = Blocks.BOOKSHELF.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState PACKED_ICE = Blocks.PACKED_ICE.defaultBlockState();
    private static final BlockState SPRUCE_FENCE = Blocks.SPRUCE_FENCE.defaultBlockState();

    public SamuraiDojoPiece(BlockPos center) {
        super(NarutoWorldGen.SAMURAI_DOJO_PIECE.get(), 0, new BoundingBox(
                center.getX() - SamuraiDojoStructure.RADIUS,
                center.getY() - DEPTH,
                center.getZ() - SamuraiDojoStructure.RADIUS,
                center.getX() + SamuraiDojoStructure.RADIUS,
                center.getY() + HEIGHT,
                center.getZ() + SamuraiDojoStructure.RADIUS));
    }

    public SamuraiDojoPiece(CompoundTag tag) {
        super(NarutoWorldGen.SAMURAI_DOJO_PIECE.get(), tag);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        // The bounding box is the whole state: the layout is regenerated from it.
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pivot) {
        RandomSource layout = RandomSource.create(this.boundingBox.getCenter().asLong());
        int cx = this.boundingBox.getCenter().getX();
        int cz = this.boundingBox.getCenter().getZ();
        int groundY = this.boundingBox.minY() + DEPTH;
        this.build(level, box, layout, cx, groundY, cz);
    }

    // ------------------------------------------------------------------ layout

    private void build(WorldGenLevel level, BoundingBox box, RandomSource random,
                       int cx, int groundY, int cz) {
        // 1. Clear and prepare the entire site (dojo + courtyard) and fill below
        this.clearAndFloor(level, box, random, cx, groundY, cz, 12, 15, SNOW_BLOCK, COBBLE);
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -16; dz <= 15; dz++) {
                for (int dy = 10; dy <= HEIGHT; dy++) {
                    this.set(level, box, cx + dx, groundY + dy, cz + dz, AIR);
                }
            }
        }
        // Clear air for the north roof overhang at dz = -16
        for (int dx = -10; dx <= 10; dx++) {
            for (int dy = 0; dy <= HEIGHT; dy++) {
                this.set(level, box, cx + dx, groundY + dy, cz - 16, AIR);
            }
        }

        // 2. Dojo foundation: 17 x 15 (1 block protruding beyond the 15 x 13 walls)
        // Walls are dx = -7..7 (15 wide), dz = -14..-2 (13 deep).
        // Foundation is dx = -8..8, dz = -15..-1.
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -15; dz <= -1; dz++) {
                this.set(level, box, cx + dx, groundY - 2, cz + dz, COBBLE);
                this.set(level, box, cx + dx, groundY - 1, cz + dz, POLISHED_ANDESITE);
                this.fillBelow(level, box, cx + dx, groundY - 3, cz + dz);
            }
        }

        // 3. Interior hall floor (13 x 11: dx = -6..6, dz = -13..-3) of SPRUCE_PLANKS
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -13; dz <= -3; dz++) {
                this.set(level, box, cx + dx, groundY - 1, cz + dz, SPRUCE_PLANKS);
            }
        }

        // Central tatami mat (dx = -3..3, dz = -10..-6) made of HAY_BLOCK and GREEN_CARPET
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -10; dz <= -6; dz++) {
                this.set(level, box, cx + dx, groundY - 1, cz + dz, HAY_BLOCK);
                if (dx >= -2 && dx <= 2 && dz >= -9 && dz <= -7) {
                    this.set(level, box, cx + dx, groundY, cz + dz, GREEN_CARPET);
                }
            }
        }
        // Tatami border of SPRUCE_TRAPDOOR around the hay mat
        for (int dx = -3; dx <= 3; dx++) {
            this.set(level, box, cx + dx, groundY, cz - 11,
                    this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.NORTH, false));
            this.set(level, box, cx + dx, groundY, cz - 5,
                    this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH, false));
        }
        for (int dz = -10; dz <= -6; dz++) {
            this.set(level, box, cx - 4, groundY, cz + dz,
                    this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.WEST, false));
            this.set(level, box, cx + 4, groundY, cz + dz,
                    this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.EAST, false));
        }

        // 4. Dojo walls: 15 x 13 (dx = -7..7, dz = -14..-2), height 5 (dy = 0..4)
        for (int dy = 0; dy <= 4; dy++) {
            // North (dz = -14) and South (dz = -2) walls
            for (int dx = -7; dx <= 7; dx++) {
                BlockState state = this.chooseWallBlock(dx, dy, true, random);
                this.set(level, box, cx + dx, groundY + dy, cz - 14, state);
                this.set(level, box, cx + dx, groundY + dy, cz - 2, state);
            }
            // West (dx = -7) and East (dx = 7) walls
            for (int dz = -14; dz <= -2; dz++) {
                BlockState state = this.chooseWallBlock(dz + 8, dy, false, random);
                this.set(level, box, cx - 7, groundY + dy, cz + dz, state);
                this.set(level, box, cx + 7, groundY + dy, cz + dz, state);
            }
        }

        // Windows: 2-block high GLASS (dy = 1..2) framed by vertical DARK_OAK_LOG pillars
        int[] northSouthWindowsX = new int[]{-4, 4};
        for (int wx : northSouthWindowsX) {
            for (int dy = 1; dy <= 2; dy++) {
                this.set(level, box, cx + wx, groundY + dy, cz - 14, GLASS);
                this.set(level, box, cx + wx, groundY + dy, cz - 2, GLASS);
                this.set(level, box, cx + wx - 1, groundY + dy, cz - 14, DARK_OAK_LOG_Y);
                this.set(level, box, cx + wx + 1, groundY + dy, cz - 14, DARK_OAK_LOG_Y);
                this.set(level, box, cx + wx - 1, groundY + dy, cz - 2, DARK_OAK_LOG_Y);
                this.set(level, box, cx + wx + 1, groundY + dy, cz - 2, DARK_OAK_LOG_Y);
            }
        }

        int[] eastWestWindowsZ = new int[]{-11, -8, -5};
        for (int wz : eastWestWindowsZ) {
            for (int dy = 1; dy <= 2; dy++) {
                this.set(level, box, cx - 7, groundY + dy, cz + wz, GLASS);
                this.set(level, box, cx + 7, groundY + dy, cz + wz, GLASS);
                this.set(level, box, cx - 7, groundY + dy, cz + wz - 1, DARK_OAK_LOG_Y);
                this.set(level, box, cx - 7, groundY + dy, cz + wz + 1, DARK_OAK_LOG_Y);
                this.set(level, box, cx + 7, groundY + dy, cz + wz - 1, DARK_OAK_LOG_Y);
                this.set(level, box, cx + 7, groundY + dy, cz + wz + 1, DARK_OAK_LOG_Y);
            }
        }

        // Entrance: double door at the center of the South facade (dz = -2) + DARK_OAK_LOG frame
        for (int dy = 0; dy <= 3; dy++) {
            this.set(level, box, cx - 2, groundY + dy, cz - 2, DARK_OAK_LOG_Y);
            this.set(level, box, cx + 1, groundY + dy, cz - 2, DARK_OAK_LOG_Y);
        }
        this.set(level, box, cx - 1, groundY + 2, cz - 2, DARK_OAK_LOG_X);
        this.set(level, box, cx, groundY + 2, cz - 2, DARK_OAK_LOG_X);
        this.door(level, box, cx - 1, groundY, cz - 2, Direction.SOUTH,
                net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT);
        this.door(level, box, cx, groundY, cz - 2, Direction.SOUTH,
                net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT);

        // 3 POLISHED_ANDESITE stairs in front of the entrance
        for (int dx = -1; dx <= 1; dx++) {
            this.set(level, box, cx + dx, groundY - 1, cz - 1,
                    this.stair(Blocks.POLISHED_ANDESITE_STAIRS, Direction.NORTH));
        }

        // 5. Interior ceiling beams and furnishings
        // Ceiling beams at dy = 4 across X, with hanging lanterns under them at dy = 3
        int[] beamZ = new int[]{-11, -8, -5};
        for (int bz : beamZ) {
            for (int dx = -6; dx <= 6; dx++) {
                this.set(level, box, cx + dx, groundY + 4, cz + bz, DARK_OAK_LOG_X);
            }
        }
        this.set(level, box, cx - 3, groundY + 3, cz - 8, this.lantern(true));
        this.set(level, box, cx + 3, groundY + 3, cz - 8, this.lantern(true));
        this.set(level, box, cx, groundY + 3, cz - 11, this.lantern(true));
        this.set(level, box, cx, groundY + 3, cz - 5, this.lantern(true));

        // 3 SMITHING_TABLE + ANVIL + IRON_BLOCK along West wall
        this.set(level, box, cx - 6, groundY, cz - 9, SMITHING_TABLE);
        this.set(level, box, cx - 6, groundY, cz - 8, SMITHING_TABLE);
        this.set(level, box, cx - 6, groundY, cz - 7, SMITHING_TABLE);
        this.set(level, box, cx - 6, groundY, cz - 6,
                Blocks.ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.NORTH));
        this.set(level, box, cx - 6, groundY, cz - 10, IRON_BLOCK);

        // 2 STONECUTTER along East wall
        BlockState stonecutter = Blocks.STONECUTTER.defaultBlockState()
                .setValue(StonecutterBlock.FACING, Direction.WEST);
        this.set(level, box, cx + 6, groundY, cz - 9, stonecutter);
        this.set(level, box, cx + 6, groundY, cz - 7, stonecutter);

        // CHEST in two corners (North-West and North-East)
        this.chest(level, box, random, cx - 6, groundY, cz - 13);
        this.chest(level, box, random, cx + 6, groundY, cz - 13);

        // BOOKSHELF along the North wall
        for (int dx = -3; dx <= 3; dx++) {
            this.set(level, box, cx + dx, groundY, cz - 13, BOOKSHELF);
            this.set(level, box, cx + dx, groundY + 1, cz - 13, BOOKSHELF);
        }

        // 6. Two-tier Japanese roof (DEEPSLATE_TILE_STAIRS and DEEPSLATE_TILE_SLAB)
        this.buildRoof(level, box, random, cx, groundY, cz);

        // 7. Courtyard (South of the dojo, dz = 0..10)
        this.buildCourtyard(level, box, random, cx, groundY, cz);
    }

    private BlockState chooseWallBlock(int offset, int dy, boolean alongX, RandomSource random) {
        int limit = alongX ? 7 : 6;
        if (Math.abs(offset) == limit) {
            return DARK_OAK_LOG_Y;
        }
        if (dy == 0) {
            return SPRUCE_PLANKS;
        }
        if (dy == 4) {
            return alongX ? DARK_OAK_LOG_X : DARK_OAK_LOG_Z;
        }
        if (dy == 3) {
            return SPRUCE_PLANKS;
        }
        int roll = Math.abs((offset * 31 + dy * 17) % 3);
        if (roll == 0) {
            return WHITE_CONCRETE;
        } else if (roll == 1) {
            return WHITE_WOOL;
        } else {
            return SNOW_BLOCK;
        }
    }

    private void buildRoof(WorldGenLevel level, BoundingBox box, RandomSource random,
                           int cx, int groundY, int cz) {
        // First tier: 2-block overhang beyond walls (dx = -9..9, dz = -16..0)
        // Layer dy = 5 (outer eaves)
        for (int dx = -8; dx <= 8; dx++) {
            this.set(level, box, cx + dx, groundY + 5, cz - 16,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
            this.set(level, box, cx + dx, groundY + 5, cz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
        }
        for (int dz = -15; dz <= -1; dz++) {
            this.set(level, box, cx - 9, groundY + 5, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.EAST));
            this.set(level, box, cx + 9, groundY + 5, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.WEST));
        }
        // Corner slabs for first tier outer eaves
        this.set(level, box, cx - 9, groundY + 5, cz - 16, DEEPSLATE_TILE_SLAB);
        this.set(level, box, cx + 9, groundY + 5, cz - 16, DEEPSLATE_TILE_SLAB);
        this.set(level, box, cx - 9, groundY + 5, cz, DEEPSLATE_TILE_SLAB);
        this.set(level, box, cx + 9, groundY + 5, cz, DEEPSLATE_TILE_SLAB);

        // Support deck at dy = 5 inside the first tier overhang
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -15; dz <= -1; dz++) {
                this.set(level, box, cx + dx, groundY + 5, cz + dz, SPRUCE_PLANKS);
            }
        }

        // Layer dy = 6 (second step of first tier: dx = -8..8, dz = -15..-1)
        for (int dx = -7; dx <= 7; dx++) {
            this.set(level, box, cx + dx, groundY + 6, cz - 15,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
            this.set(level, box, cx + dx, groundY + 6, cz - 1,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
        }
        for (int dz = -14; dz <= -2; dz++) {
            this.set(level, box, cx - 8, groundY + 6, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.EAST));
            this.set(level, box, cx + 8, groundY + 6, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.WEST));
        }
        this.set(level, box, cx - 8, groundY + 6, cz - 15, DEEPSLATE_TILE_SLAB);
        this.set(level, box, cx + 8, groundY + 6, cz - 15, DEEPSLATE_TILE_SLAB);
        this.set(level, box, cx - 8, groundY + 6, cz - 1, DEEPSLATE_TILE_SLAB);
        this.set(level, box, cx + 8, groundY + 6, cz - 1, DEEPSLATE_TILE_SLAB);

        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -14; dz <= -2; dz++) {
                this.set(level, box, cx + dx, groundY + 6, cz + dz, DEEPSLATE_TILES);
            }
        }

        // Upper neck wall between Tier 1 and Tier 2 at dy = 7 (dx = -5..5, dz = -12..-4)
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -12; dz <= -4; dz++) {
                if (Math.abs(dx) == 5 || dz == -12 || dz == -4) {
                    BlockState wall = (Math.abs(dx) == 5 && (dz == -12 || dz == -4))
                            ? DARK_OAK_LOG_Y : WHITE_CONCRETE;
                    this.set(level, box, cx + dx, groundY + 7, cz + dz, wall);
                }
            }
        }

        // Second tier of roof (smaller footprint: dx = -6..6, dz = -13..-3)
        // Straight rows of DEEPSLATE_TILE_STAIRS facing the central ridge (dz = -8)
        for (int step = 0; step < 4; step++) {
            int dy = 7 + step;
            int northZ = -13 + step;
            int southZ = -3 - step;
            for (int dx = -6; dx <= 6; dx++) {
                this.set(level, box, cx + dx, dy + groundY, cz + northZ,
                        this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
                this.set(level, box, cx + dx, dy + groundY, cz + southZ,
                        this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
            }
            // Gable infill between North and South slopes
            for (int dz = northZ + 1; dz <= southZ - 1; dz++) {
                this.set(level, box, cx - 5, dy + groundY, cz + dz, WHITE_CONCRETE);
                this.set(level, box, cx + 5, dy + groundY, cz + dz, WHITE_CONCRETE);
                this.set(level, box, cx - 6, dy + groundY, cz + dz, DEEPSLATE_TILE_SLAB);
                this.set(level, box, cx + 6, dy + groundY, cz + dz, DEEPSLATE_TILE_SLAB);
            }
        }

        // Top of the second tier: DEEPSLATE_TILES at dy = 10, DEEPSLATE_TILE_SLAB at dy = 11
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -9; dz <= -7; dz++) {
                this.set(level, box, cx + dx, groundY + 10, cz + dz, DEEPSLATE_TILES);
                this.set(level, box, cx + dx, groundY + 11, cz + dz, DEEPSLATE_TILE_SLAB);
            }
            this.set(level, box, cx + dx, groundY + 11, cz - 8, DEEPSLATE_TILES);
        }
        // Upturned Japanese ridge ends
        this.set(level, box, cx - 6, groundY + 12, cz - 8, DEEPSLATE_TILE_SLAB);
        this.set(level, box, cx + 6, groundY + 12, cz - 8, DEEPSLATE_TILE_SLAB);

        // Light snow dusting on a few outer roof slab corners
        if (random.nextBoolean()) {
            this.set(level, box, cx - 8, groundY + 7, cz - 14, SNOW_LAYER);
            this.set(level, box, cx + 8, groundY + 7, cz - 2, SNOW_LAYER);
        }
    }

    private void buildCourtyard(WorldGenLevel level, BoundingBox box, RandomSource random,
                                int cx, int groundY, int cz) {
        // Central stone path from entrance stairs into the courtyard (dx = -1..1, dz = 0..10)
        for (int dz = 0; dz <= 10; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                BlockState pathBlock = (dx == 0) ? POLISHED_ANDESITE : ANDESITE;
                this.set(level, box, cx + dx, groundY - 1, cz + dz, pathBlock);
            }
        }

        // 2 standing lanterns on fence posts flanking the courtyard path
        int[][] lanternPosts = new int[][]{{-2, 2}, {2, 2}};
        for (int[] post : lanternPosts) {
            this.set(level, box, cx + post[0], groundY - 1, cz + post[1], POLISHED_ANDESITE);
            this.set(level, box, cx + post[0], groundY, cz + post[1], SPRUCE_FENCE);
            this.set(level, box, cx + post[0], groundY + 1, cz + post[1], SPRUCE_FENCE);
            this.set(level, box, cx + post[0], groundY + 2, cz + post[1], this.lantern(false));
        }

        // Rock garden (Zen garden): 7 x 5 GRAVEL platform (dx = -10..-4, dz = 3..7)
        for (int dx = -11; dx <= -3; dx++) {
            for (int dz = 2; dz <= 8; dz++) {
                if (dx == -11 || dx == -3 || dz == 2 || dz == 8) {
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, SPRUCE_PLANKS);
                } else {
                    // Furrows of ANDESITE and POLISHED_ANDESITE_SLAB on the 7 x 5 GRAVEL bed
                    if (dz == 4 || dz == 6) {
                        this.set(level, box, cx + dx, groundY - 1, cz + dz,
                                (dx % 2 == 0) ? GRAVEL : ANDESITE);
                        if (dx % 2 == 0) {
                            this.set(level, box, cx + dx, groundY, cz + dz, POLISHED_ANDESITE_SLAB);
                        }
                    } else {
                        this.set(level, box, cx + dx, groundY - 1, cz + dz, GRAVEL);
                    }
                }
            }
        }

        // 3 large rocks in the rock garden made of ANDESITE and MOSSY_COBBLESTONE
        // Rock 1
        this.set(level, box, cx - 9, groundY, cz + 4, MOSSY_COBBLE);
        this.set(level, box, cx - 9, groundY + 1, cz + 4, ANDESITE);
        this.set(level, box, cx - 8, groundY, cz + 4, ANDESITE);
        // Rock 2
        this.set(level, box, cx - 5, groundY, cz + 6, ANDESITE);
        this.set(level, box, cx - 5, groundY + 1, cz + 6, MOSSY_COBBLE);
        this.set(level, box, cx - 5, groundY, cz + 5, MOSSY_COBBLE);
        // Rock 3
        this.set(level, box, cx - 7, groundY, cz + 5, MOSSY_COBBLE);
        this.set(level, box, cx - 7, groundY + 1, cz + 5, ANDESITE);

        // Frozen pond: 5 x 4 of PACKED_ICE (dx = 4..8, dz = 4..7) with COBBLESTONE border (dx = 3..9, dz = 3..8)
        for (int dx = 3; dx <= 9; dx++) {
            for (int dz = 3; dz <= 8; dz++) {
                if (dx == 3 || dx == 9 || dz == 3 || dz == 8) {
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, COBBLE);
                } else {
                    this.set(level, box, cx + dx, groundY - 2, cz + dz, PACKED_ICE);
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, PACKED_ICE);
                }
            }
        }

        // Sprinkle snow layers on courtyard edges
        int[][] snowSpots = new int[][]{
                {-11, 1}, {-10, 9}, {-4, 9}, {3, 2}, {9, 2}, {9, 9}, {4, 9}, {-2, 9}, {2, 9}
        };
        for (int[] spot : snowSpots) {
            this.set(level, box, cx + spot[0], groundY, cz + spot[1], SNOW_LAYER);
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Lays a floor and clears the space above it. Call it first: it also fills the void under the
     * floor down to solid ground.
     */
    private void clearAndFloor(WorldGenLevel level, BoundingBox box, RandomSource random,
                               int cx, int groundY, int cz, int radiusX, int radiusZ,
                               BlockState floor, BlockState base) {
        for (int dx = -radiusX; dx <= radiusX; dx++) {
            for (int dz = -radiusZ; dz <= radiusZ; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                this.set(level, box, x, groundY - 2, z, base);
                this.set(level, box, x, groundY - 1, z, floor);
                this.fillBelow(level, box, x, groundY - 3, z);
                for (int dy = 0; dy < 10; dy++) {
                    this.set(level, box, x, groundY + dy, z, AIR);
                }
            }
        }
    }

    /** Fills air under a floor block down to the first solid block. Start at floor - 1 at most. */
    private void fillBelow(WorldGenLevel level, BoundingBox box, int x, int y, int z) {
        for (int dy = 0; dy < 16; dy++) {
            int current = y - dy;
            if (!box.isInside(x, current, z)) {
                return;
            }
            BlockState state = level.getBlockState(new BlockPos(x, current, z));
            if (!state.isAir() && !state.canBeReplaced()) {
                return;
            }
            this.set(level, box, x, current, z, COBBLE);
        }
    }

    /** Places one block at absolute world coordinates; writes outside the chunk box are dropped. */
    private void set(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        if (!box.isInside(x, y, z)) {
            return;
        }
        level.setBlock(new BlockPos(x, y, z), state, 2);
    }

    /** Reads a block, returning air outside the box so callers do not need a null check. */
    private BlockState stateAt(WorldGenLevel level, BoundingBox box, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        return box.isInside(pos) ? level.getBlockState(pos) : AIR;
    }

    /** A stair whose tall side faces `facing` (that is how StairBlock.FACING works). */
    private BlockState stair(net.minecraft.world.level.block.Block block, Direction facing) {
        return block.defaultBlockState()
                .setValue(net.minecraft.world.level.block.StairBlock.FACING, facing);
    }

    /** A trapdoor: `top` chooses the upper half, `facing` the direction it opens towards. */
    private BlockState trapdoor(net.minecraft.world.level.block.Block block, Direction facing, boolean top) {
        return block.defaultBlockState()
                .setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, facing)
                .setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF,
                        top ? net.minecraft.world.level.block.state.properties.Half.TOP
                            : net.minecraft.world.level.block.state.properties.Half.BOTTOM)
                .setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, Boolean.FALSE);
    }

    /** A ladder attached to the wall it faces away from. */
    private BlockState ladder(Direction facing) {
        return Blocks.LADDER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LadderBlock.FACING, facing);
    }

    /** A lantern, either standing or hanging from the block above. */
    private BlockState lantern(boolean hanging) {
        return Blocks.LANTERN.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LanternBlock.HANGING, hanging);
    }

    /** A two-block door; `facing` is the side the door looks at. */
    private void door(WorldGenLevel level, BoundingBox box, int x, int y, int z, Direction facing,
                      net.minecraft.world.level.block.state.properties.DoorHingeSide hinge) {
        BlockState lower = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, facing)
                .setValue(net.minecraft.world.level.block.DoorBlock.HINGE, hinge)
                .setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                        net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER);
        this.set(level, box, x, y, z, lower);
        this.set(level, box, x, y + 1, z, upper);
    }

    private void chest(WorldGenLevel level, BoundingBox box, RandomSource random, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!box.isInside(pos)) {
            return;
        }
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
        if (level.getBlockEntity(pos)
                instanceof net.minecraft.world.level.block.entity.ChestBlockEntity entity) {
            entity.setLootTable(LOOT, random.nextLong());
        }
    }

    private void barrel(WorldGenLevel level, BoundingBox box, RandomSource random, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!box.isInside(pos)) {
            return;
        }
        level.setBlock(pos, Blocks.BARREL.defaultBlockState()
                .setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.UP), 2);
        if (level.getBlockEntity(pos)
                instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity entity) {
            entity.setLootTable(LOOT, random.nextLong());
        }
    }
}
