package com.sekwah.narutoaddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

public class InariShrinePiece extends StructurePiece {

    /** How far the bounding box reaches below groundY (foundations, buried parts). */
    private static final int DEPTH = 5;
    /** How far it reaches above groundY. */
    private static final int HEIGHT = 18;

    private static final ResourceLocation LOOT =
            new ResourceLocation("narutoaddon", "chests/inari_shrine");

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState MOSSY_COBBLE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState POLISHED_ANDESITE = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState POLISHED_ANDESITE_SLAB = Blocks.POLISHED_ANDESITE_SLAB.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState PODZOL = Blocks.PODZOL.defaultBlockState();
    private static final BlockState MOSS_BLOCK = Blocks.MOSS_BLOCK.defaultBlockState();
    private static final BlockState MOSS_CARPET = Blocks.MOSS_CARPET.defaultBlockState();
    private static final BlockState FERN = Blocks.FERN.defaultBlockState();
    private static final BlockState PINK_PETALS = Blocks.PINK_PETALS.defaultBlockState();
    private static final BlockState AZALEA = Blocks.AZALEA.defaultBlockState();
    private static final BlockState FLOWERING_AZALEA = Blocks.FLOWERING_AZALEA.defaultBlockState();

    private static final BlockState STONE_BRICKS = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState CHISELED_STONE_BRICKS = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
    private static final BlockState STONE_BRICK_SLAB = Blocks.STONE_BRICK_SLAB.defaultBlockState();

    private static final BlockState BLACKSTONE = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
    private static final BlockState BLACKSTONE_BRICKS = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
    private static final BlockState CHISELED_BLACKSTONE = Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState();
    private static final BlockState BLACKSTONE_SLAB = Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState();
    private static final BlockState BLACKSTONE_TOP_SLAB = Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState()
            .setValue(SlabBlock.TYPE, SlabType.TOP);

    private static final BlockState DEEPSLATE_TILE_SLAB = Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState();
    private static final BlockState DEEPSLATE_TILE_TOP_SLAB = Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState()
            .setValue(SlabBlock.TYPE, SlabType.TOP);

    private static final BlockState RED_CONCRETE = Blocks.RED_CONCRETE.defaultBlockState();
    private static final BlockState CRIMSON_PLANKS = Blocks.CRIMSON_PLANKS.defaultBlockState();
    private static final BlockState CRIMSON_STEM_Y = Blocks.CRIMSON_STEM.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
    private static final BlockState CRIMSON_STEM_X = Blocks.CRIMSON_STEM.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    private static final BlockState CRIMSON_STEM_Z = Blocks.CRIMSON_STEM.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);

    private static final BlockState SPRUCE_PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
    private static final BlockState DARK_OAK_FENCE = Blocks.DARK_OAK_FENCE.defaultBlockState();
    private static final BlockState DARK_OAK_LOG = Blocks.DARK_OAK_LOG.defaultBlockState();
    private static final BlockState OAK_LEAVES = Blocks.OAK_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, Boolean.TRUE);

    private static final BlockState ORANGE_TERRACOTTA = Blocks.ORANGE_TERRACOTTA.defaultBlockState();
    private static final BlockState WHITE_TERRACOTTA = Blocks.WHITE_TERRACOTTA.defaultBlockState();
    private static final BlockState QUARTZ_BLOCK = Blocks.QUARTZ_BLOCK.defaultBlockState();
    private static final BlockState CALCITE = Blocks.CALCITE.defaultBlockState();
    private static final BlockState GLASS = Blocks.GLASS.defaultBlockState();
    private static final BlockState CANDLE = Blocks.CANDLE.defaultBlockState();
    private static final BlockState FLOWER_POT = Blocks.FLOWER_POT.defaultBlockState();
    private static final BlockState BOOKSHELF = Blocks.BOOKSHELF.defaultBlockState();

    public InariShrinePiece(BlockPos center) {
        super(NarutoWorldGen.INARI_SHRINE_PIECE.get(), 0, new BoundingBox(
                center.getX() - InariShrineStructure.RADIUS,
                center.getY() - DEPTH,
                center.getZ() - InariShrineStructure.RADIUS,
                center.getX() + InariShrineStructure.RADIUS,
                center.getY() + HEIGHT,
                center.getZ() + InariShrineStructure.RADIUS));
    }

    public InariShrinePiece(CompoundTag tag) {
        super(NarutoWorldGen.INARI_SHRINE_PIECE.get(), tag);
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
        // 1. Level the entire 45x45 compound footprint and clear air up to the full height.
        this.clearCompound(level, box, random, cx, groundY, cz);

        // 2. Perimeter fence at dx, dz = +-20 with stone pillars every 6 blocks and south entrance.
        this.buildPerimeterFence(level, box, cx, groundY, cz);

        // 3. Sacred path (sando) from dz = +22 to dz = +1 with curbs and roadside flora.
        this.buildSacredPath(level, box, random, cx, groundY, cz);

        // 4. Four pairs of stone lanterns (toro) along the path, with one weathered/broken lantern.
        this.buildStoneLanterns(level, box, cx, groundY, cz);

        // 5. Three monumental Torii gates decreasing in size from south to north.
        this.buildTorii(level, box, random, cx, groundY, cz + 16, 6, 9);
        this.buildTorii(level, box, random, cx, groundY, cz + 10, 5, 6);
        this.buildTorii(level, box, random, cx, groundY, cz + 3, 4, 4);

        // 6. Two pairs of sitting kitsune statues on 3x3x2 pedestals (by stairs and by hall entrance).
        this.buildFoxStatue(level, box, cx - 7, groundY, cz + 1, false);
        this.buildFoxStatue(level, box, cx + 7, groundY, cz + 1, true);
        this.buildFoxStatue(level, box, cx - 9, groundY, cz - 2, false);
        this.buildFoxStatue(level, box, cx + 9, groundY, cz - 2, true);

        // 7. Haiden (15x9 worship hall) raised by 2 blocks, with stone stairs and two-tiered roof.
        this.buildHaidenAndRoof(level, box, random, cx, groundY, cz);
        this.buildStoneStaircase(level, box, cx, groundY, cz);

        // 8. Courtyard rock garden (9x7), custom dark-oak/oak-leaf trees, and azalea gardens.
        this.buildCourtyardAndGardens(level, box, random, cx, groundY, cz);
    }

    private void clearCompound(WorldGenLevel level, BoundingBox box, RandomSource random,
                               int cx, int groundY, int cz) {
        this.clearAndFloor(level, box, random, cx, groundY, cz, 22, 22, GRASS, DIRT);
        for (int dx = -22; dx <= 22; dx++) {
            for (int dz = -22; dz <= 22; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                for (int dy = 10; dy <= HEIGHT; dy++) {
                    this.set(level, box, x, groundY + dy, z, AIR);
                }
                // Weathered outer border outside the +-20 fence
                if (Math.abs(dx) > 20 || Math.abs(dz) > 20) {
                    int roll = random.nextInt(10);
                    if (roll < 2) {
                        this.set(level, box, x, groundY - 1, z, COARSE_DIRT);
                    } else if (roll == 2) {
                        this.set(level, box, x, groundY - 1, z, GRAVEL);
                    } else if (roll == 3) {
                        this.set(level, box, x, groundY - 1, z, PODZOL);
                    }
                    if (roll == 4) {
                        this.set(level, box, x, groundY, z, MOSS_CARPET);
                    }
                }
            }
        }
    }

    private void buildPerimeterFence(WorldGenLevel level, BoundingBox box, int cx, int groundY, int cz) {
        // Decide the whole ring first: rails connect to their neighbours and to the stone posts,
        // which worldgen would never work out on its own.
        java.util.List<int[]> cells = new java.util.ArrayList<>();
        for (int i = -20; i <= 20; i++) {
            boolean isPost = (i == -20 || i == -18 || i == -12 || i == -6
                    || i == 0 || i == 6 || i == 12 || i == 18 || i == 20);
            // North wall (dz = -20)
            cells.add(new int[]{cx + i, cz - 20, isPost ? 1 : 0});
            // South wall (dz = +20), leaving an entrance gap (dx = -3..+3) for the sacred path
            if (Math.abs(i) > 3) {
                cells.add(new int[]{cx + i, cz + 20, isPost || Math.abs(i) == 4 ? 1 : 0});
            }
            // West wall (dx = -20) and East wall (dx = +20)
            cells.add(new int[]{cx - 20, cz + i, isPost ? 1 : 0});
            cells.add(new int[]{cx + 20, cz + i, isPost ? 1 : 0});
        }
        FenceLine line = new FenceLine();
        for (int[] cell : cells) {
            if (cell[2] == 1) {
                line.anchor(cell[0], cell[1]);
            } else {
                line.rail(cell[0], cell[1]);
            }
        }
        for (int[] cell : cells) {
            int x = cell[0];
            int z = cell[1];
            this.set(level, box, x, groundY - 1, z, BLACKSTONE_BRICKS);
            if (cell[2] == 1) {
                this.set(level, box, x, groundY, z, BLACKSTONE_BRICKS);
                this.set(level, box, x, groundY + 1, z, BLACKSTONE_BRICKS);
                this.set(level, box, x, groundY + 2, z, BLACKSTONE_SLAB);
            } else {
                this.set(level, box, x, groundY, z, line.state(DARK_OAK_FENCE, x, z));
            }
        }
    }

    private void buildSacredPath(WorldGenLevel level, BoundingBox box, RandomSource random,
                                 int cx, int groundY, int cz) {
        int offset = 0;
        for (int dz = 22; dz >= 1; dz--) {
            if (dz <= 19 && dz >= 6 && dz != 16 && dz != 10) {
                int step = random.nextInt(3) - 1;
                offset = Math.max(-1, Math.min(1, offset + step));
            } else if (dz < 6 || dz == 16 || dz == 10 || dz > 19) {
                offset = 0;
            }

            int pathCenterX = cx + offset;
            int z = cz + dz;

            // 3-block wide path surface
            for (int dx = -1; dx <= 1; dx++) {
                int pick = random.nextInt(3);
                BlockState surface = (pick == 0) ? COARSE_DIRT : (pick == 1 ? GRAVEL : ANDESITE);
                this.set(level, box, pathCenterX + dx, groundY - 1, z, surface);
                this.fillBelow(level, box, pathCenterX + dx, groundY - 2, z);
            }

            // Curbs on both edges of the path (mossy cobblestone + stone brick slabs)
            for (int side : new int[]{-2, 2}) {
                int curbX = pathCenterX + side;
                this.set(level, box, curbX, groundY - 1, z, MOSSY_COBBLE);
                this.fillBelow(level, box, curbX, groundY - 2, z);
                if (dz >= 5 && dz <= 20 && dz != 16 && dz != 10 && dz != 3) {
                    if ((dz + side) % 2 == 0) {
                        this.set(level, box, curbX, groundY, z, STONE_BRICK_SLAB);
                    }
                }
            }

            // Roadside ground cover and flora (podzol, moss block, pink petals, fern, moss carpet)
            for (int side : new int[]{-3, 3}) {
                int vergeX = pathCenterX + side;
                int groundRoll = random.nextInt(5);
                if (groundRoll == 0) {
                    this.set(level, box, vergeX, groundY - 1, z, PODZOL);
                } else if (groundRoll == 1) {
                    this.set(level, box, vergeX, groundY - 1, z, MOSS_BLOCK);
                }
                int floraRoll = random.nextInt(6);
                if (floraRoll == 0) {
                    this.set(level, box, vergeX, groundY, z, PINK_PETALS);
                } else if (floraRoll == 1) {
                    this.set(level, box, vergeX, groundY, z, FERN);
                } else if (floraRoll == 2) {
                    this.set(level, box, vergeX, groundY, z, MOSS_CARPET);
                }
            }
        }
    }

    private void buildStoneLanterns(WorldGenLevel level, BoundingBox box, int cx, int groundY, int cz) {
        // 4 pairs of toro lanterns spaced every 6 blocks along the path at dx = +-4
        int[] lanternZOffsets = new int[]{19, 13, 7, 1};
        for (int i = 0; i < lanternZOffsets.length; i++) {
            int z = cz + lanternZOffsets[i];
            boolean brokenLeft = (i == 1);
            this.placeToroLantern(level, box, cx - 4, groundY, z, brokenLeft);
            this.placeToroLantern(level, box, cx + 4, groundY, z, false);
        }
    }

    private void placeToroLantern(WorldGenLevel level, BoundingBox box, int x, int groundY, int z, boolean broken) {
        this.set(level, box, x, groundY - 1, z, STONE_BRICKS);
        this.fillBelow(level, box, x, groundY - 2, z);
        this.set(level, box, x, groundY, z, STONE_BRICKS);
        this.set(level, box, x, groundY + 1, z, broken ? COBBLE : POLISHED_ANDESITE);
        this.set(level, box, x, groundY + 2, z, POLISHED_ANDESITE);
        this.set(level, box, x, groundY + 3, z, STONE_BRICK_SLAB);
        this.set(level, box, x, groundY + 4, z, this.lantern(false));
        if (!broken) {
            this.set(level, box, x, groundY + 5, z, STONE_BRICK_SLAB);
        } else {
            // Fallen cap slab beside the broken lantern
            this.set(level, box, x - 1, groundY, z, STONE_BRICK_SLAB);
        }
    }

    private void buildTorii(WorldGenLevel level, BoundingBox box, RandomSource random,
                            int cx, int groundY, int cz, int halfWidth, int height) {
        int leftInnerX = cx - halfWidth;
        int leftOuterX = cx - halfWidth - 1;
        int rightInnerX = cx + halfWidth;
        int rightOuterX = cx + halfWidth + 1;

        // 3x2 stone brick / andesite platform under each 2x2 pillar with a stone brick slab curb
        for (int pillarCenterX : new int[]{leftInnerX, rightInnerX}) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -1; dz <= 2; dz++) {
                    int px = pillarCenterX + dx;
                    int pz = cz + dz;
                    boolean isRim = (dx == -2 || dx == 2 || dz == -1 || dz == 2);
                    if (isRim) {
                        if (Math.abs(px - cx) > 2) {
                            this.set(level, box, px, groundY, pz, STONE_BRICK_SLAB);
                        }
                    } else {
                        BlockState pad = random.nextBoolean() ? STONE_BRICKS : ANDESITE;
                        this.set(level, box, px, groundY - 1, pz, pad);
                        this.fillBelow(level, box, px, groundY - 2, pz);
                    }
                }
            }
        }

        // 1-block tall polished blackstone brick bases under each 2x2 pillar
        for (int pz = cz; pz <= cz + 1; pz++) {
            this.set(level, box, leftOuterX, groundY, pz, BLACKSTONE_BRICKS);
            this.set(level, box, leftInnerX, groundY, pz, BLACKSTONE_BRICKS);
            this.set(level, box, rightInnerX, groundY, pz, BLACKSTONE_BRICKS);
            this.set(level, box, rightOuterX, groundY, pz, BLACKSTONE_BRICKS);
        }

        // 2x2 pillars: RED_CONCRETE on the outside and CRIMSON_PLANKS on the inside
        for (int dy = 1; dy < height; dy++) {
            int y = groundY + dy;
            for (int pz = cz; pz <= cz + 1; pz++) {
                this.set(level, box, leftOuterX, y, pz, RED_CONCRETE);
                this.set(level, box, leftInnerX, y, pz, CRIMSON_PLANKS);
                this.set(level, box, rightInnerX, y, pz, CRIMSON_PLANKS);
                this.set(level, box, rightOuterX, y, pz, RED_CONCRETE);
            }
        }

        // Lower crossbar (nuki): protrudes 1 block past pillars on each side
        int nukiY = groundY + Math.max(2, height - 3);
        int nukiSpan = halfWidth + 2;
        for (int dx = -nukiSpan; dx <= nukiSpan; dx++) {
            int x = cx + dx;
            // Ensure head clearance right over the 3-block path for the smallest gate
            if (nukiY <= groundY + 2 && Math.abs(dx) <= 1) {
                this.set(level, box, x, groundY + 3, cz, RED_CONCRETE);
                this.set(level, box, x, groundY + 3, cz + 1, RED_CONCRETE);
            } else {
                this.set(level, box, x, nukiY, cz, RED_CONCRETE);
                this.set(level, box, x, nukiY, cz + 1, RED_CONCRETE);
            }
        }

        // Central strut (gakuzuka) between nuki and kasagi made of POLISHED_BLACKSTONE
        int strutStart = (nukiY <= groundY + 2) ? groundY + 4 : nukiY + 1;
        for (int y = strutStart; y < groundY + height; y++) {
            this.set(level, box, cx, y, cz, BLACKSTONE);
            this.set(level, box, cx, y, cz + 1, BLACKSTONE);
        }

        // Second roof tier under kasagi between the pillars + two hanging lanterns beneath it
        int underKasagiY = groundY + height - 1;
        for (int dx = -(halfWidth - 1); dx <= (halfWidth - 1); dx++) {
            this.set(level, box, cx + dx, underKasagiY, cz, BLACKSTONE_TOP_SLAB);
            this.set(level, box, cx + dx, underKasagiY, cz + 1, BLACKSTONE_TOP_SLAB);
        }
        this.set(level, box, cx - (halfWidth - 1), underKasagiY - 1, cz, this.lantern(true));
        this.set(level, box, cx + (halfWidth - 1), underKasagiY - 1, cz, this.lantern(true));

        // Upper crossbar (kasagi) at height: 2 blocks longer than nuki on each side
        int kasagiY = groundY + height;
        int kasagiSpan = nukiSpan + 2;
        for (int dx = -kasagiSpan; dx <= kasagiSpan; dx++) {
            int x = cx + dx;
            BlockState barState = (Math.abs(dx) <= halfWidth) ? BLACKSTONE : RED_CONCRETE;
            this.set(level, box, x, kasagiY, cz, barState);
            this.set(level, box, x, kasagiY, cz + 1, barState);
        }

        // Upturned ends of kasagi: outward-facing stairs at tips and slabs 1 block higher
        for (int pz = cz; pz <= cz + 1; pz++) {
            this.set(level, box, cx - kasagiSpan, kasagiY, pz,
                    this.stair(Blocks.POLISHED_BLACKSTONE_STAIRS, Direction.WEST));
            this.set(level, box, cx + kasagiSpan, kasagiY, pz,
                    this.stair(Blocks.POLISHED_BLACKSTONE_STAIRS, Direction.EAST));

            this.set(level, box, cx - kasagiSpan - 1, kasagiY + 1, pz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.WEST));
            this.set(level, box, cx + kasagiSpan + 1, kasagiY + 1, pz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.EAST));

            this.set(level, box, cx - kasagiSpan, kasagiY + 1, pz, BLACKSTONE_SLAB);
            this.set(level, box, cx + kasagiSpan, kasagiY + 1, pz, BLACKSTONE_SLAB);
            this.set(level, box, cx - (kasagiSpan - 1), kasagiY + 1, pz, BLACKSTONE_SLAB);
            this.set(level, box, cx + (kasagiSpan - 1), kasagiY + 1, pz, BLACKSTONE_SLAB);
        }
    }

    private void buildFoxStatue(WorldGenLevel level, BoundingBox box,
                                int fx, int groundY, int fz, boolean tailRight) {
        // 3x3x2 pedestal: POLISHED_ANDESITE with CHISELED_STONE_BRICKS inserts, topped with STONE_BRICK_SLAB
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = fx + dx;
                int z = fz + dz;
                this.set(level, box, x, groundY - 1, z, POLISHED_ANDESITE);
                this.fillBelow(level, box, x, groundY - 2, z);

                boolean isSideCenter = (Math.abs(dx) + Math.abs(dz) == 1);
                this.set(level, box, x, groundY, z, isSideCenter ? CHISELED_STONE_BRICKS : POLISHED_ANDESITE);
                this.set(level, box, x, groundY + 1, z, STONE_BRICK_SLAB);
            }
        }

        // Body 2x2x3 of ORANGE_TERRACOTTA with WHITE_TERRACOTTA chest, sitting on pedestal (groundY + 1..3)
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                for (int dy = 1; dy <= 3; dy++) {
                    boolean isChest = (dz == 0 && dy <= 2);
                    this.set(level, box, fx + dx, groundY + dy, fz + dz,
                            isChest ? WHITE_TERRACOTTA : ORANGE_TERRACOTTA);
                }
            }
        }

        // Front paws extending 1 block forward (south, dz = +1)
        this.set(level, box, fx, groundY + 1, fz + 1, ORANGE_TERRACOTTA);
        this.set(level, box, fx + 1, groundY + 1, fz + 1, ORANGE_TERRACOTTA);

        // 2x2 head of QUARTZ_BLOCK at groundY + 4, WHITE_TERRACOTTA snout, and ORANGE_TERRACOTTA ears at groundY + 5
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                this.set(level, box, fx + dx, groundY + 4, fz + dz, QUARTZ_BLOCK);
            }
            this.set(level, box, fx + dx, groundY + 4, fz + 1, WHITE_TERRACOTTA);
        }
        this.set(level, box, fx, groundY + 5, fz - 1, ORANGE_TERRACOTTA);
        this.set(level, box, fx + 1, groundY + 5, fz - 1, ORANGE_TERRACOTTA);

        // Tail: 2 blocks of CALCITE raised upward and slightly to the outer side
        int tailX = tailRight ? (fx + 1) : fx;
        int tailSideX = tailRight ? (fx + 2) : (fx - 1);
        this.set(level, box, tailX, groundY + 2, fz - 2, CALCITE);
        this.set(level, box, tailSideX, groundY + 3, fz - 2, CALCITE);
    }

    private void buildStoneStaircase(WorldGenLevel level, BoundingBox box, int cx, int groundY, int cz) {
        // Width 5 staircase (dx = -2..+2) with 4 steps rising 2 blocks up to the Haiden veranda
        for (int dx = -2; dx <= 2; dx++) {
            int x = cx + dx;
            // Lower steps (dz = 0 and dz = -1) at groundY
            this.set(level, box, x, groundY - 1, cz, STONE_BRICKS);
            this.set(level, box, x, groundY, cz,
                    this.stair(Blocks.STONE_BRICK_STAIRS, Direction.NORTH));
            this.set(level, box, x, groundY, cz - 1, STONE_BRICKS);

            // Upper steps (dz = -2 and dz = -3) rising to groundY + 1
            this.set(level, box, x, groundY, cz - 2, STONE_BRICKS);
            this.set(level, box, x, groundY + 1, cz - 2,
                    this.stair(Blocks.STONE_BRICK_STAIRS, Direction.NORTH));
            this.set(level, box, x, groundY, cz - 3, STONE_BRICKS);
            this.set(level, box, x, groundY + 1, cz - 3,
                    this.stair(Blocks.STONE_BRICK_STAIRS, Direction.SOUTH));
        }

        // Stone brick railings topped with stone brick slabs on both sides (dx = -3 and dx = +3)
        for (int side : new int[]{-3, 3}) {
            int rx = cx + side;
            for (int dz = -3; dz <= 0; dz++) {
                int z = cz + dz;
                this.set(level, box, rx, groundY - 1, z, STONE_BRICKS);
                this.set(level, box, rx, groundY, z, STONE_BRICKS);
                if (dz <= -2) {
                    this.set(level, box, rx, groundY + 1, z, STONE_BRICKS);
                    this.set(level, box, rx, groundY + 2, z, STONE_BRICK_SLAB);
                } else {
                    this.set(level, box, rx, groundY + 1, z, STONE_BRICK_SLAB);
                }
            }
        }
    }

    private void buildHaidenAndRoof(WorldGenLevel level, BoundingBox box, RandomSource random,
                                    int cx, int groundY, int cz) {
        // 1. Plinth: 17x13 (dx = -8..+8, dz = -15..-3), protruding past the 15x9 walls
        // (1 block on the north and sides, 3 blocks on the south).
        // Raised by 2 blocks (groundY and groundY + 1), with CHISELED_POLISHED_BLACKSTONE trim.
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -15; dz <= -3; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                this.set(level, box, x, groundY - 1, z, BLACKSTONE_BRICKS);
                this.fillBelow(level, box, x, groundY - 2, z);
                this.set(level, box, x, groundY, z, BLACKSTONE_BRICKS);

                boolean isOuterTrim = (Math.abs(dx) == 8 || dz == -15 || dz == -3);
                if (isOuterTrim) {
                    this.set(level, box, x, groundY + 1, z, CHISELED_BLACKSTONE);
                } else {
                    // Hall floor (15x11): SPRUCE_PLANKS with central POLISHED_ANDESITE flooring
                    boolean isCenterFloor = (Math.abs(dx) <= 3 && dz >= -13 && dz <= -6);
                    this.set(level, box, x, groundY + 1, z, isCenterFloor ? POLISHED_ANDESITE : SPRUCE_PLANKS);
                }
            }
        }

        // Hidden barrel in the underfloor plinth beneath the altar
        this.barrel(level, box, random, cx, groundY, cz - 12);

        // 2. Open front veranda (width 11, dx = -5..+5, dz = -4..-5) with DARK_OAK_FENCE railings
        java.util.List<int[]> railing = new java.util.ArrayList<>();
        for (int dx = -5; dx <= 5; dx++) {
            if (Math.abs(dx) > 2) {
                railing.add(new int[]{cx + dx, cz - 3});
            }
        }
        for (int dz = -5; dz <= -3; dz++) {
            railing.add(new int[]{cx - 6, cz + dz});
            railing.add(new int[]{cx + 6, cz + dz});
        }
        FenceLine veranda = new FenceLine();
        for (int[] cell : railing) {
            veranda.rail(cell[0], cell[1]);
        }
        for (int[] cell : railing) {
            this.set(level, box, cell[0], groundY + 2, cell[1],
                    veranda.state(DARK_OAK_FENCE, cell[0], cell[1]));
        }

        // 3. Walls of the Haiden (dx = -7..+7, dz = -14..-6, height 6: groundY + 2 .. groundY + 7)
        // Built of CRIMSON_PLANKS with WHITE_TERRACOTTA panels and 2-block GLASS windows
        for (int dy = 2; dy <= 7; dy++) {
            int y = groundY + dy;
            boolean isPanelBand = (dy >= 3 && dy <= 5);
            boolean isWindowBand = (dy == 3 || dy == 4);

            // North (back) wall (dz = -14) and South (front) wall (dz = -6)
            for (int dx = -7; dx <= 7; dx++) {
                boolean isWindowX = (Math.abs(dx) == 5 || Math.abs(dx) == 2);
                BlockState northState = isPanelBand
                        ? (isWindowBand && isWindowX ? GLASS : WHITE_TERRACOTTA)
                        : CRIMSON_PLANKS;
                this.set(level, box, cx + dx, y, cz - 14, northState);

                // Front wall at dz = -6 has a 3-wide open doorway at dx = -1..+1
                if (Math.abs(dx) <= 1 && dy <= 5) {
                    this.set(level, box, cx + dx, y, cz - 6, AIR);
                } else {
                    boolean frontWindow = (Math.abs(dx) == 5) && isWindowBand;
                    BlockState southState = isPanelBand
                            ? (frontWindow ? GLASS : WHITE_TERRACOTTA)
                            : CRIMSON_PLANKS;
                    this.set(level, box, cx + dx, y, cz - 6, southState);
                }
            }

            // West (dx = -7) and East (dx = +7) side walls (dz = -14..-6)
            for (int dz = -13; dz <= -7; dz++) {
                boolean isWindowZ = (dz == -12 || dz == -8) && isWindowBand;
                BlockState sideState = isPanelBand
                        ? (isWindowZ ? GLASS : WHITE_TERRACOTTA)
                        : CRIMSON_PLANKS;
                this.set(level, box, cx - 7, y, cz + dz, sideState);
                this.set(level, box, cx + 7, y, cz + dz, sideState);
            }
        }

        // 4. Nine perimeter CRIMSON_STEM columns of height 6 with POLISHED_BLACKSTONE_SLAB capitals
        int[][] columns = new int[][]{
                {-7, -14}, {0, -14}, {7, -14},
                {-7, -10}, {7, -10},
                {-7, -6}, {-3, -6}, {3, -6}, {7, -6}
        };
        for (int[] col : columns) {
            int colX = cx + col[0];
            int colZ = cz + col[1];
            for (int dy = 2; dy <= 7; dy++) {
                this.set(level, box, colX, groundY + dy, colZ, CRIMSON_STEM_Y);
            }
            // Capitals around the top of each column
            this.set(level, box, colX, groundY + 7, colZ - 1, BLACKSTONE_TOP_SLAB);
            this.set(level, box, colX, groundY + 7, colZ + 1, BLACKSTONE_TOP_SLAB);
        }

        // 5. Interior furnishings: podium, 3x1x2 CHISELED_POLISHED_BLACKSTONE altar, candles,
        // flower pots, sutra bookshelves, and offering chest by the back wall.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -12; dz <= -10; dz++) {
                this.set(level, box, cx + dx, groundY + 2, cz + dz, BLACKSTONE_SLAB);
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            this.set(level, box, cx + dx, groundY + 2, cz - 11, CHISELED_BLACKSTONE);
            this.set(level, box, cx + dx, groundY + 3, cz - 11, CHISELED_BLACKSTONE);
            this.set(level, box, cx + dx, groundY + 4, cz - 11, CANDLE);
        }
        this.set(level, box, cx - 2, groundY + 2, cz - 11, CHISELED_BLACKSTONE);
        this.set(level, box, cx + 2, groundY + 2, cz - 11, CHISELED_BLACKSTONE);
        this.set(level, box, cx - 2, groundY + 3, cz - 11, FLOWER_POT);
        this.set(level, box, cx + 2, groundY + 3, cz - 11, FLOWER_POT);

        // Sutra bookshelves along the inner back corners
        for (int dx : new int[]{-5, -4, 4, 5}) {
            this.set(level, box, cx + dx, groundY + 2, cz - 13, BOOKSHELF);
            this.set(level, box, cx + dx, groundY + 3, cz - 13, BOOKSHELF);
        }

        // Offering chest against the far north wall
        this.chest(level, box, random, cx, groundY + 2, cz - 13);

        // 6. Rafters under the eaves (CRIMSON_STEM every 2 blocks) and 6 hanging lanterns
        for (int dx = -8; dx <= 8; dx += 2) {
            this.set(level, box, cx + dx, groundY + 7, cz - 15, CRIMSON_STEM_Z);
            this.set(level, box, cx + dx, groundY + 7, cz - 16, CRIMSON_STEM_Z);
            this.set(level, box, cx + dx, groundY + 7, cz - 5, CRIMSON_STEM_Z);
            this.set(level, box, cx + dx, groundY + 7, cz - 4, CRIMSON_STEM_Z);
        }
        for (int dz = -14; dz <= -6; dz += 2) {
            this.set(level, box, cx - 8, groundY + 7, cz + dz, CRIMSON_STEM_X);
            this.set(level, box, cx - 9, groundY + 7, cz + dz, CRIMSON_STEM_X);
            this.set(level, box, cx + 8, groundY + 7, cz + dz, CRIMSON_STEM_X);
            this.set(level, box, cx + 9, groundY + 7, cz + dz, CRIMSON_STEM_X);
        }
        this.set(level, box, cx - 6, groundY + 6, cz - 4, this.lantern(true));
        this.set(level, box, cx - 2, groundY + 6, cz - 4, this.lantern(true));
        this.set(level, box, cx + 2, groundY + 6, cz - 4, this.lantern(true));
        this.set(level, box, cx + 6, groundY + 6, cz - 4, this.lantern(true));
        this.set(level, box, cx - 6, groundY + 6, cz - 15, this.lantern(true));
        this.set(level, box, cx + 6, groundY + 6, cz - 15, this.lantern(true));

        // 7. Two-tiered roof with upturned eaves (19x15 lower tier, 13x9 upper tier)
        this.buildTwoTieredRoof(level, box, cx, groundY, cz);
    }

    private void buildTwoTieredRoof(WorldGenLevel level, BoundingBox box, int cx, int groundY, int cz) {
        // Lower roof tier: 19x15 (dx = -9..+9, dz = -16..-2) at groundY + 8 and groundY + 9
        int lowerY = groundY + 8;
        for (int dx = -9; dx <= 9; dx++) {
            for (int dz = -16; dz <= -2; dz++) {
                boolean isOuterEdge = (Math.abs(dx) == 9 || dz == -16 || dz == -2);
                if (isOuterEdge) {
                    this.set(level, box, cx + dx, lowerY, cz + dz, DEEPSLATE_TILE_SLAB);
                }
            }
        }
        // Straight rows of DEEPSLATE_TILE_STAIRS facing the ridge on all four sides
        for (int dx = -7; dx <= 7; dx++) {
            this.set(level, box, cx + dx, lowerY, cz - 15,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
            this.set(level, box, cx + dx, lowerY, cz - 3,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
            this.set(level, box, cx + dx, lowerY + 1, cz - 14,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
            this.set(level, box, cx + dx, lowerY + 1, cz - 4,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
        }
        for (int dz = -14; dz <= -4; dz++) {
            this.set(level, box, cx - 8, lowerY, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.EAST));
            this.set(level, box, cx + 8, lowerY, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.WEST));
            this.set(level, box, cx - 7, lowerY + 1, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.EAST));
            this.set(level, box, cx + 7, lowerY + 1, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.WEST));
        }

        // Upturned corners on all 4 corners of the lower tier (raised 1-2 blocks with stairs & slabs)
        for (int signX : new int[]{-1, 1}) {
            for (int cornerZ : new int[]{-16, -2}) {
                int tipX = cx + signX * 9;
                int innerX = cx + signX * 8;
                int tipZ = cz + cornerZ;
                int innerZ = cz + (cornerZ == -16 ? -15 : -3);
                Direction outX = (signX < 0) ? Direction.WEST : Direction.EAST;

                this.set(level, box, innerX, lowerY + 1, innerZ,
                        this.stair(Blocks.DEEPSLATE_TILE_STAIRS, outX));
                this.set(level, box, tipX, lowerY + 1, innerZ, DEEPSLATE_TILE_SLAB);
                this.set(level, box, innerX, lowerY + 1, tipZ, DEEPSLATE_TILE_SLAB);
                this.set(level, box, tipX, lowerY + 1, tipZ,
                        this.stair(Blocks.DEEPSLATE_TILE_STAIRS, outX));
                this.set(level, box, tipX, lowerY + 2, tipZ, DEEPSLATE_TILE_SLAB);
            }
        }

        // Upper tier support clerestory wall (dx = -5..+5, dz = -12..-6) at groundY + 9
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -12; dz <= -6; dz++) {
                if (Math.abs(dx) == 5 || dz == -12 || dz == -6) {
                    BlockState wall = (Math.abs(dx) == 5 && (dz == -12 || dz == -6))
                            ? CRIMSON_PLANKS : WHITE_TERRACOTTA;
                    this.set(level, box, cx + dx, groundY + 9, cz + dz, wall);
                }
            }
        }

        // Second roof tier: 13x9 (dx = -6..+6, dz = -13..-5), 2 blocks higher (groundY + 10..12)
        int upperY = groundY + 10;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -13; dz <= -5; dz++) {
                boolean isOuterEdge = (Math.abs(dx) == 6 || dz == -13 || dz == -5);
                if (isOuterEdge) {
                    this.set(level, box, cx + dx, upperY, cz + dz, DEEPSLATE_TILE_SLAB);
                }
            }
        }
        for (int dx = -5; dx <= 5; dx++) {
            this.set(level, box, cx + dx, upperY, cz - 12,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
            this.set(level, box, cx + dx, upperY, cz - 6,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
            this.set(level, box, cx + dx, upperY + 1, cz - 11,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
            this.set(level, box, cx + dx, upperY + 1, cz - 7,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
            this.set(level, box, cx + dx, upperY + 2, cz - 10,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.SOUTH));
            this.set(level, box, cx + dx, upperY + 2, cz - 8,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.NORTH));
        }
        for (int dz = -11; dz <= -7; dz++) {
            this.set(level, box, cx - 5, upperY, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.EAST));
            this.set(level, box, cx + 5, upperY, cz + dz,
                    this.stair(Blocks.DEEPSLATE_TILE_STAIRS, Direction.WEST));
        }
        // Upturned corner tips on the upper tier
        for (int signX : new int[]{-1, 1}) {
            for (int cornerZ : new int[]{-13, -5}) {
                this.set(level, box, cx + signX * 6, upperY + 1, cz + cornerZ, DEEPSLATE_TILE_SLAB);
            }
        }

        // Roof ridge (dz = -9, dx = -5..+5) of POLISHED_BLACKSTONE with upturned ends + slabs
        int ridgeY = upperY + 2;
        for (int dx = -5; dx <= 5; dx++) {
            this.set(level, box, cx + dx, ridgeY, cz - 9, BLACKSTONE);
            if (Math.abs(dx) == 5) {
                this.set(level, box, cx + dx, ridgeY + 1, cz - 9, BLACKSTONE);
                this.set(level, box, cx + dx, ridgeY + 2, cz - 9, BLACKSTONE_SLAB);
            } else {
                this.set(level, box, cx + dx, ridgeY + 1, cz - 9, BLACKSTONE_SLAB);
            }
        }
    }

    private void buildCourtyardAndGardens(WorldGenLevel level, BoundingBox box, RandomSource random,
                                          int cx, int groundY, int cz) {
        // 1. Zen rock garden (9x7: dx = -18..-10, dz = +6..+12) of GRAVEL with POLISHED_ANDESITE_SLAB ripples
        for (int dx = -18; dx <= -10; dx++) {
            for (int dz = 6; dz <= 12; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                this.set(level, box, x, groundY - 1, z, GRAVEL);
                this.fillBelow(level, box, x, groundY - 2, z);
                if (dz % 2 == 1 && dx >= -17 && dx <= -11) {
                    this.set(level, box, x, groundY, z, POLISHED_ANDESITE_SLAB);
                }
            }
        }

        // 3 large rock formations (2-3 blocks tall) of ANDESITE and MOSSY_COBBLESTONE in the rock garden
        this.buildGardenRock(level, box, cx - 16, groundY, cz + 8, 3);
        this.buildGardenRock(level, box, cx - 12, groundY, cz + 10, 2);
        this.buildGardenRock(level, box, cx - 14, groundY, cz + 11, 2);

        // 2. Two courtyard trees (DARK_OAK_LOG + OAK_LEAVES) at the edges of the courtyard
        this.buildCourtyardTree(level, box, cx + 14, groundY, cz + 10);
        this.buildCourtyardTree(level, box, cx - 15, groundY, cz - 9);

        // 3. Azalea and flowering azalea bushes, moss carpets, and pink petals
        int[][] azaleaSpots = new int[][]{
                {11, 6}, {12, 6}, {15, 14}, {14, 15},
                {-12, 3}, {-15, 15}, {14, -7}, {15, -8}
        };
        for (int i = 0; i < azaleaSpots.length; i++) {
            int ax = cx + azaleaSpots[i][0];
            int az = cz + azaleaSpots[i][1];
            this.set(level, box, ax, groundY - 1, az, MOSS_BLOCK);
            this.set(level, box, ax, groundY, az, (i % 2 == 0) ? FLOWERING_AZALEA : AZALEA);
        }

        int[][] petalAndMossSpots = new int[][]{
                {10, 8}, {12, 11}, {16, 9}, {13, 13},
                {-11, 14}, {-16, 4}, {-14, -5}, {13, -5}
        };
        for (int i = 0; i < petalAndMossSpots.length; i++) {
            int px = cx + petalAndMossSpots[i][0];
            int pz = cz + petalAndMossSpots[i][1];
            this.set(level, box, px, groundY, pz, (i % 2 == 0) ? PINK_PETALS : MOSS_CARPET);
        }
    }

    private void buildGardenRock(WorldGenLevel level, BoundingBox box, int rx, int groundY, int rz, int height) {
        this.set(level, box, rx, groundY, rz, ANDESITE);
        this.set(level, box, rx + 1, groundY, rz, MOSSY_COBBLE);
        this.set(level, box, rx, groundY, rz + 1, MOSSY_COBBLE);
        this.set(level, box, rx, groundY + 1, rz, MOSSY_COBBLE);
        this.set(level, box, rx + 1, groundY + 1, rz, ANDESITE);
        if (height >= 3) {
            this.set(level, box, rx, groundY + 2, rz, ANDESITE);
        }
    }

    private void buildCourtyardTree(WorldGenLevel level, BoundingBox box, int tx, int groundY, int tz) {
        this.set(level, box, tx, groundY - 1, tz, DIRT);
        for (int dy = 0; dy < 5; dy++) {
            this.set(level, box, tx, groundY + dy, tz, DARK_OAK_LOG);
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
                    continue;
                }
                if (dx != 0 || dz != 0) {
                    this.set(level, box, tx + dx, groundY + 3, tz + dz, OAK_LEAVES);
                    this.set(level, box, tx + dx, groundY + 4, tz + dz, OAK_LEAVES);
                }
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                this.set(level, box, tx + dx, groundY + 5, tz + dz, OAK_LEAVES);
            }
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
    private void door(WorldGenLevel level, BoundingBox box, int x, int y, int z, Direction facing) {
        BlockState lower = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, facing)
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
