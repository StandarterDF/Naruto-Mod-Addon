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
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

public class NakaShrinePiece extends StructurePiece {

    /** How far the bounding box reaches below groundY (foundations, buried parts). */
    private static final int DEPTH = 16;
    /** How far it reaches above groundY. */
    private static final int HEIGHT = 10;

    private static final ResourceLocation LOOT =
            new ResourceLocation("narutoaddon", "chests/naka_shrine");

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();

    public NakaShrinePiece(BlockPos center) {
        super(NarutoWorldGen.NAKA_SHRINE_PIECE.get(), 0, new BoundingBox(
                center.getX() - NakaShrineStructure.RADIUS,
                center.getY() - DEPTH,
                center.getZ() - NakaShrineStructure.RADIUS,
                center.getX() + NakaShrineStructure.RADIUS,
                center.getY() + HEIGHT,
                center.getZ() + NakaShrineStructure.RADIUS));
    }

    public NakaShrinePiece(CompoundTag tag) {
        super(NarutoWorldGen.NAKA_SHRINE_PIECE.get(), tag);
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
        BlockState darkOakPlanks = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        BlockState sprucePlanks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState darkOakLog = Blocks.DARK_OAK_LOG.defaultBlockState();
        BlockState darkOakBeamZ = Blocks.DARK_OAK_LOG.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
        BlockState darkOakSlab = Blocks.DARK_OAK_SLAB.defaultBlockState();
        BlockState darkOakTopSlab = Blocks.DARK_OAK_SLAB.defaultBlockState()
                .setValue(SlabBlock.TYPE, SlabType.TOP);
        BlockState bamboo = Blocks.BAMBOO.defaultBlockState();
        BlockState bambooPlanks = Blocks.BAMBOO_PLANKS.defaultBlockState();
        BlockState podzol = Blocks.PODZOL.defaultBlockState();
        BlockState hay = Blocks.HAY_BLOCK.defaultBlockState();
        BlockState greenCarpet = Blocks.GREEN_CARPET.defaultBlockState();
        BlockState smoothStone = Blocks.SMOOTH_STONE.defaultBlockState();
        BlockState chiseledDeepslate = Blocks.CHISELED_DEEPSLATE.defaultBlockState();
        BlockState polishedDeepslateSlab = Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState();
        BlockState redGlass = Blocks.RED_STAINED_GLASS.defaultBlockState();
        BlockState bookshelf = Blocks.BOOKSHELF.defaultBlockState();

        // 1. Clear and lay the 11x9 foundation (dx: -5..5, dz: -4..4) and fill below
        this.clearAndFloor(level, box, random, cx, groundY, cz, 5, 4, darkOakPlanks, COBBLE);

        // Mix floor planks, make outer edges ragged, and remove ~20% of interior floor blocks
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                boolean isEdge = Math.abs(dx) == 5 || Math.abs(dz) == 4;
                boolean isCollapsedCorner = dx >= 3 && dz >= 2;
                boolean isTatamiZone = dx >= -4 && dx <= -1 && dz >= -2 && dz <= 1;

                BlockState plank = random.nextBoolean() ? darkOakPlanks : sprucePlanks;
                this.set(level, box, x, groundY - 1, z, plank);

                if (isCollapsedCorner && (dx + dz >= 7)) {
                    this.set(level, box, x, groundY - 1, z, random.nextBoolean() ? COBBLE : AIR);
                } else if (isEdge && random.nextInt(4) == 0 && !(dx == 0 && dz == 4)) {
                    this.set(level, box, x, groundY - 1, z, AIR);
                } else if (!isEdge && !isTatamiZone && random.nextInt(5) == 0) {
                    this.set(level, box, x, groundY - 1, z, AIR);
                }
            }
        }

        // Front entrance step on the south side (cx, cz + 5)
        this.set(level, box, cx, groundY - 2, cz + 5, COBBLE);
        this.fillBelow(level, box, cx, groundY - 3, cz + 5);
        this.set(level, box, cx, groundY - 1, cz + 5,
                this.stair(Blocks.COBBLESTONE_STAIRS, Direction.NORTH));

        // 2. Upper ruined walls (height 3: groundY .. groundY + 2)
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                boolean onXWall = Math.abs(dx) == 5;
                boolean onZWall = Math.abs(dz) == 4;
                if (!onXWall && !onZWall) {
                    continue;
                }

                int x = cx + dx;
                int z = cz + dz;
                boolean isCorner = onXWall && onZWall;

                // Collapsed SE corner (dx >= 3, dz >= 2): replace walls with rubble
                if (dx >= 3 && dz >= 2) {
                    if (dx == 5 && dz == 4) {
                        this.set(level, box, x, groundY, z, COBBLE);
                    } else if (dx == 4 && dz == 4 || dx == 5 && dz == 3) {
                        this.set(level, box, x, groundY, z, COBBLE);
                        this.set(level, box, x, groundY + 1, z, darkOakSlab);
                    } else {
                        this.set(level, box, x, groundY, z, darkOakSlab);
                    }
                    continue;
                }

                // South doorway opening at dx == 0, dz == 4
                if (dx == 0 && dz == 4) {
                    this.set(level, box, x, groundY + 2, z, bambooPlanks);
                    continue;
                }

                for (int dy = 0; dy < 3; dy++) {
                    // Breach 1: North wall gap (dz == -4, dx == 1..2)
                    if (dz == -4 && (dx == 1 || dx == 2) && (dy >= 1 || dx == 2)) {
                        continue;
                    }
                    // Breach 2: West wall gap (dx == -5, dz == 1..2)
                    if (dx == -5 && (dz == 1 || dz == 2) && dy >= 1) {
                        continue;
                    }

                    BlockState wallBlock;
                    if (isCorner) {
                        wallBlock = darkOakLog;
                    } else if (dy == 1 && (Math.abs(dx) == 2 || Math.abs(dz) == 2)) {
                        wallBlock = bambooPlanks;
                    } else {
                        wallBlock = darkOakPlanks;
                    }
                    this.set(level, box, x, groundY + dy, z, wallBlock);
                }
            }
        }

        // Extra rubble around the collapsed SE corner
        this.set(level, box, cx + 4, groundY, cz + 3, COBBLE);
        this.set(level, box, cx + 3, groundY, cz + 3, darkOakSlab);
        this.set(level, box, cx + 4, groundY, cz + 2, darkOakSlab);

        // 3. Collapsed roof: rafters of DARK_OAK_LOG and scattered DARK_OAK_SLAB
        int[] rafterXs = new int[]{-3, 0, 2};
        for (int rDx : rafterXs) {
            int maxZ = (rDx == 2) ? 1 : 4;
            for (int dz = -4; dz <= maxZ; dz++) {
                if (rDx == 0 && dz == 1) {
                    continue; // broken gap in middle rafter
                }
                this.set(level, box, cx + rDx, groundY + 3, cz + dz, darkOakBeamZ);
                if ((dz + rDx) % 2 == 0) {
                    this.set(level, box, cx + rDx, groundY + 4, cz + dz, darkOakSlab);
                }
            }
        }
        // Remaining roof slabs clinging between rafters and fallen on the floor
        this.set(level, box, cx - 4, groundY + 3, cz - 3, darkOakTopSlab);
        this.set(level, box, cx - 4, groundY + 3, cz - 2, darkOakTopSlab);
        this.set(level, box, cx - 2, groundY + 3, cz - 2, darkOakTopSlab);
        this.set(level, box, cx - 1, groundY + 3, cz - 3, darkOakTopSlab);
        this.set(level, box, cx + 1, groundY + 3, cz - 1, darkOakTopSlab);
        this.set(level, box, cx - 2, groundY + 3, cz + 2, darkOakTopSlab);
        this.set(level, box, cx - 1, groundY + 3, cz + 3, darkOakTopSlab);
        this.set(level, box, cx + 1, groundY, cz + 1, darkOakSlab);

        // Interior bamboo planks trim near the intact corners
        this.set(level, box, cx - 4, groundY, cz - 3, bambooPlanks);
        this.set(level, box, cx + 4, groundY, cz - 3, bambooPlanks);
        this.set(level, box, cx - 4, groundY, cz + 3, bambooPlanks);

        // 4. Vertical bamboo stalks (2-3 blocks high) along the exterior walls
        int[][] bambooSpots = new int[][]{
                {-6, -2, 3},
                {-6, 2, 2},
                {-3, -5, 3},
                {3, -5, 2},
                {-3, 5, 3}
        };
        for (int[] spot : bambooSpots) {
            int bx = cx + spot[0];
            int bz = cz + spot[1];
            int bh = spot[2];
            this.set(level, box, bx, groundY - 2, bz, COBBLE);
            this.set(level, box, bx, groundY - 1, bz, podzol);
            this.fillBelow(level, box, bx, groundY - 3, bz);
            for (int dy = 0; dy < 6; dy++) {
                this.set(level, box, bx, groundY + dy, bz, AIR);
            }
            for (int dy = 0; dy < bh; dy++) {
                this.set(level, box, bx, groundY + dy, bz, bamboo);
            }
        }

        // 5. Tatami mat on the floor: 2x2 HAY_BLOCK + GREEN_CARPET with SPRUCE_TRAPDOOR border
        for (int dx = -3; dx <= -2; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                this.set(level, box, cx + dx, groundY - 1, cz + dz, hay);
                this.set(level, box, cx + dx, groundY, cz + dz, greenCarpet);
            }
        }
        // Spruce trapdoor border (half = TOP) flush with the floor around the tatami
        this.set(level, box, cx - 3, groundY - 1, cz - 2,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.NORTH, true));
        this.set(level, box, cx - 2, groundY - 1, cz - 2,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.NORTH, true));
        this.set(level, box, cx - 3, groundY - 1, cz + 1,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH, true));
        this.set(level, box, cx - 2, groundY - 1, cz + 1,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH, true));
        this.set(level, box, cx - 1, groundY - 1, cz - 1,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.EAST, true));
        this.set(level, box, cx - 1, groundY - 1, cz,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.EAST, true));
        this.set(level, box, cx - 4, groundY - 1, cz - 1,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.WEST, true));
        this.set(level, box, cx - 4, groundY - 1, cz,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.WEST, true));

        // 6. Underground room (9 x 7, interior height 4)
        // Base/floor: groundY - 14 and groundY - 13
        // Interior: groundY - 12 .. groundY - 9 (4 blocks high)
        // Ceiling: groundY - 8 (7 blocks below upper floor)
        int roomFloorY = groundY - 13;
        int roomCeilY = groundY - 8;

        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                boolean isWall = Math.abs(dx) == 4 || Math.abs(dz) == 3;

                // Solid floor and sub-floor
                this.set(level, box, x, roomFloorY - 1, z, smoothStone);
                this.set(level, box, x, roomFloorY, z, smoothStone);

                // Solid ceiling
                this.set(level, box, x, roomCeilY, z, smoothStone);

                // Walls and interior
                for (int y = roomFloorY + 1; y < roomCeilY; y++) {
                    if (isWall) {
                        boolean isChiseledAccent = (y == roomFloorY + 2 && (dx % 2 == 0 || dz % 2 == 0))
                                || random.nextInt(5) == 0;
                        this.set(level, box, x, y, z, isChiseledAccent ? chiseledDeepslate : smoothStone);
                    } else {
                        this.set(level, box, x, y, z, AIR);
                    }
                }
            }
        }

        // Red stained glass "lanterns" embedded in the east wall behind the altar, backed by solid stone
        this.set(level, box, cx + 5, roomFloorY + 2, cz - 1, chiseledDeepslate);
        this.set(level, box, cx + 5, roomFloorY + 2, cz + 1, chiseledDeepslate);
        this.set(level, box, cx + 4, roomFloorY + 2, cz - 1, redGlass);
        this.set(level, box, cx + 4, roomFloorY + 2, cz + 1, redGlass);

        // 7. 1x1 shaft down from the hidden trapdoor at (cx - 3, groundY - 1, cz)
        int shaftX = cx - 3;
        int shaftZ = cz;
        for (int y = roomCeilY; y <= groundY - 2; y++) {
            for (int sdx = -1; sdx <= 1; sdx++) {
                for (int sdz = -1; sdz <= 1; sdz++) {
                    if (sdx == 0 && sdz == 0) {
                        continue;
                    }
                    this.set(level, box, shaftX + sdx, y, shaftZ + sdz, smoothStone);
                }
            }
        }
        // Continuous ladder on the west side of the shaft/room from bottom to trapdoor
        for (int y = roomFloorY + 1; y <= groundY - 2; y++) {
            this.set(level, box, shaftX - 1, y, shaftZ, smoothStone);
            this.set(level, box, shaftX, y, shaftZ, this.ladder(Direction.EAST));
        }
        // Hidden trapdoor in the tatami mat at (cx - 3, groundY - 1, cz)
        this.set(level, box, shaftX, groundY - 1, shaftZ,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.EAST, true));
        this.set(level, box, shaftX, groundY, shaftZ, AIR);
        this.set(level, box, shaftX, groundY + 1, shaftZ, AIR);

        // 8. Altar at the far east end of the underground room (3x3: dx = 1..3, dz = -1..1)
        for (int dx = 1; dx <= 3; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                this.set(level, box, cx + dx, roomFloorY + 1, cz + dz, chiseledDeepslate);
                if (dx == 1 || Math.abs(dz) == 1) {
                    this.set(level, box, cx + dx, roomFloorY + 2, cz + dz, polishedDeepslateSlab);
                }
            }
        }
        // Standing lanterns on the back corners of the altar
        this.set(level, box, cx + 3, roomFloorY + 2, cz - 1, this.lantern(false));
        this.set(level, box, cx + 3, roomFloorY + 2, cz + 1, this.lantern(false));

        // Loot chest at the centre of the altar
        this.chest(level, box, random, cx + 2, roomFloorY + 2, cz);

        // 9. Bookshelves and barrels along the north and south walls of the underground room
        for (int dx = -1; dx <= 0; dx++) {
            for (int dy = 1; dy <= 2; dy++) {
                this.set(level, box, cx + dx, roomFloorY + dy, cz - 2, bookshelf);
                this.set(level, box, cx + dx, roomFloorY + dy, cz + 2, bookshelf);
            }
        }
        this.barrel(level, box, random, cx - 2, roomFloorY + 1, cz - 2);
        this.barrel(level, box, random, cx - 2, roomFloorY + 1, cz + 2);

        // Hanging lanterns from the underground ceiling
        this.set(level, box, cx, roomCeilY - 1, cz, this.lantern(true));
        this.set(level, box, cx - 2, roomCeilY - 1, cz, this.lantern(true));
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
