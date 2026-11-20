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
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

public class AnbuCampPiece extends StructurePiece {

    /** How far the bounding box reaches below groundY (foundations, buried parts). */
    private static final int DEPTH = 4;
    /** How far it reaches above groundY. */
    private static final int HEIGHT = 7;

    private static final ResourceLocation LOOT =
            new ResourceLocation("narutoaddon", "chests/anbu_camp");

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState PODZOL = Blocks.PODZOL.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState MOSSY_COBBLE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();

    private static final BlockState SPRUCE_FENCE = Blocks.SPRUCE_FENCE.defaultBlockState();
    private static final BlockState SPRUCE_LOG_Y = Blocks.SPRUCE_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
    private static final BlockState SPRUCE_LOG_X = Blocks.SPRUCE_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    private static final BlockState SPRUCE_LOG_Z = Blocks.SPRUCE_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);

    private static final BlockState GREEN_WOOL = Blocks.GREEN_WOOL.defaultBlockState();
    private static final BlockState BROWN_WOOL = Blocks.BROWN_WOOL.defaultBlockState();
    private static final BlockState BLACK_WOOL = Blocks.BLACK_WOOL.defaultBlockState();

    private static final BlockState HAY = Blocks.HAY_BLOCK.defaultBlockState();
    private static final BlockState CRAFTING_TABLE = Blocks.CRAFTING_TABLE.defaultBlockState();
    private static final BlockState SMOKER = Blocks.SMOKER.defaultBlockState();
    private static final BlockState UNLIT_CAMPFIRE = Blocks.CAMPFIRE.defaultBlockState()
            .setValue(CampfireBlock.LIT, Boolean.FALSE);
    private static final BlockState CAMO_LEAVES = Blocks.SPRUCE_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, Boolean.TRUE);

    private static final BlockState[] CAMO_STRIPE = new BlockState[]{
            GREEN_WOOL, BROWN_WOOL, BLACK_WOOL
    };

    public AnbuCampPiece(BlockPos center) {
        super(NarutoWorldGen.ANBU_CAMP_PIECE.get(), 0, new BoundingBox(
                center.getX() - AnbuCampStructure.RADIUS,
                center.getY() - DEPTH,
                center.getZ() - AnbuCampStructure.RADIUS,
                center.getX() + AnbuCampStructure.RADIUS,
                center.getY() + HEIGHT,
                center.getZ() + AnbuCampStructure.RADIUS));
    }

    public AnbuCampPiece(CompoundTag tag) {
        super(NarutoWorldGen.ANBU_CAMP_PIECE.get(), tag);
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
        // 1. Circular clearing of radius ~9, preserving outer trees beyond the clearing
        for (int dx = -9; dx <= 9; dx++) {
            for (int dz = -9; dz <= 9; dz++) {
                int distSq = dx * dx + dz * dz;
                if (distSq > 84) {
                    continue;
                }
                int x = cx + dx;
                int z = cz + dz;

                BlockState floor;
                int roll = random.nextInt(10);
                if (distSq <= 6) {
                    floor = (roll < 6) ? COARSE_DIRT : MOSSY_COBBLE;
                } else if (roll < 4) {
                    floor = PODZOL;
                } else if (roll < 7) {
                    floor = COARSE_DIRT;
                } else {
                    floor = GRASS;
                }

                this.set(level, box, x, groundY - 2, z, DIRT);
                this.set(level, box, x, groundY - 1, z, floor);
                this.fillBelow(level, box, x, groundY - 3, z);

                for (int dy = 0; dy <= HEIGHT; dy++) {
                    this.set(level, box, x, groundY + dy, z, AIR);
                }
            }
        }

        // 2. Approach trail from the south made of coarse dirt and gravel
        for (int dz = 3; dz <= AnbuCampStructure.RADIUS; dz++) {
            int centerOffset = (dz >= 8) ? 1 : 0;
            for (int dx = centerOffset - 1; dx <= centerOffset + 1; dx++) {
                int x = cx + dx;
                int z = cz + dz;
                BlockState pathBlock = (random.nextInt(3) == 0) ? GRAVEL : COARSE_DIRT;
                this.set(level, box, x, groundY - 2, z, DIRT);
                this.set(level, box, x, groundY - 1, z, pathBlock);
                this.fillBelow(level, box, x, groundY - 3, z);
                for (int dy = 0; dy <= 4; dy++) {
                    this.set(level, box, x, groundY + dy, z, AIR);
                }
            }
        }

        // 3. Central extinguished campfire and 4 horizontal spruce log seats around it
        this.set(level, box, cx, groundY - 1, cz, COARSE_DIRT);
        this.set(level, box, cx, groundY, cz, UNLIT_CAMPFIRE);

        // North log seat (axis X)
        this.set(level, box, cx - 1, groundY, cz - 2, SPRUCE_LOG_X);
        this.set(level, box, cx, groundY, cz - 2, SPRUCE_LOG_X);
        this.set(level, box, cx + 1, groundY, cz - 2, SPRUCE_LOG_X);

        // South log seat (axis X)
        this.set(level, box, cx - 1, groundY, cz + 2, SPRUCE_LOG_X);
        this.set(level, box, cx, groundY, cz + 2, SPRUCE_LOG_X);

        // West log seat (axis Z)
        this.set(level, box, cx - 2, groundY, cz - 1, SPRUCE_LOG_Z);
        this.set(level, box, cx - 2, groundY, cz, SPRUCE_LOG_Z);
        this.set(level, box, cx - 2, groundY, cz + 1, SPRUCE_LOG_Z);

        // East log seat (axis Z)
        this.set(level, box, cx + 2, groundY, cz - 1, SPRUCE_LOG_Z);
        this.set(level, box, cx + 2, groundY, cz, SPRUCE_LOG_Z);

        // 4. Tent 1 (3x3, height 2): north-west sector, entrance facing EAST towards the fire
        this.buildTentFacingEast(level, box, random, cx - 5, groundY, cz - 2);

        // 5. Tent 2 (3x3, height 2): north-east sector, placed at an angle (entrance facing SOUTH)
        this.buildTentFacingSouth(level, box, random, cx + 3, groundY, cz - 5);

        // 6. Field workstations and supply crates/bales
        this.set(level, box, cx + 5, groundY, cz + 1, CRAFTING_TABLE);
        this.set(level, box, cx + 5, groundY, cz + 2, SMOKER);
        this.barrel(level, box, random, cx + 5, groundY, cz);
        this.barrel(level, box, random, cx + 4, groundY, cz + 2);

        // Stacked hay bales in the south-west supply corner
        this.set(level, box, cx - 5, groundY, cz + 2, HAY);
        this.set(level, box, cx - 4, groundY, cz + 2, HAY);
        this.set(level, box, cx - 5, groundY + 1, cz + 2, HAY);

        // Gear hanger (dark oak trapdoor mounted on the exterior wall of Tent 1)
        this.set(level, box, cx - 5, groundY + 1, cz,
                this.trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.SOUTH, true));

        // 7. Lanterns: one on a fence post, one on a spruce log stump, one by the trail
        // Lantern on a fence post
        this.set(level, box, cx - 3, groundY, cz + 3, SPRUCE_FENCE);
        this.set(level, box, cx - 3, groundY + 1, cz + 3, this.lantern(false));

        // Lantern on a spruce stump
        this.set(level, box, cx + 3, groundY, cz - 2, SPRUCE_LOG_Y);
        this.set(level, box, cx + 3, groundY + 1, cz - 2, this.lantern(false));

        // Trailside lantern on a fence post
        this.set(level, box, cx + 2, groundY, cz + 4, SPRUCE_FENCE);
        this.set(level, box, cx + 2, groundY + 1, cz + 4, this.lantern(false));

        // 8. Low camouflage foliage along the perimeter of the clearing
        int[][] bushOffsets = new int[][]{{-8, -1}, {-7, 5}, {-2, -8}, {6, -6}, {7, 4}};
        for (int[] offset : bushOffsets) {
            int bx = cx + offset[0];
            int bz = cz + offset[1];
            this.set(level, box, bx, groundY, bz, CAMO_LEAVES);
        }
    }

    /**
     * Builds a 3x3 low camo tent (height 2 walls + roof at y+2) centered at (tcx, tcz)
     * with its open entrance on the east side (+X). Contains brown wool bedding, a barrel, and a chest.
     */
    private void buildTentFacingEast(WorldGenLevel level, BoundingBox box, RandomSource random,
                                     int tcx, int groundY, int tcz) {
        // Brown wool floor/bedding across the 3x3 footprint
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                this.set(level, box, tcx + dx, groundY - 1, tcz + dz, BROWN_WOOL);
            }
        }

        // Four corner posts of spruce fence (height 2)
        for (int dx : new int[]{-1, 1}) {
            for (int dz : new int[]{-1, 1}) {
                this.set(level, box, tcx + dx, groundY, tcz + dz, SPRUCE_FENCE);
                this.set(level, box, tcx + dx, groundY + 1, tcz + dz, SPRUCE_FENCE);
            }
        }

        // Camo wool walls on North, South, and West sides; East center is left open as entrance
        for (int dy = 0; dy < 2; dy++) {
            this.set(level, box, tcx, groundY + dy, tcz - 1, camoBlock(0, dy, -1));
            this.set(level, box, tcx, groundY + dy, tcz + 1, camoBlock(0, dy, 1));
            this.set(level, box, tcx - 1, groundY + dy, tcz, camoBlock(-1, dy, 0));
        }

        // Camo wool roof covering the 3x3 footprint at groundY + 2
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                this.set(level, box, tcx + dx, groundY + 2, tcz + dz, camoBlock(dx, 2, dz));
            }
        }

        // Interior equipment: barrel tucked at the back, chest in the center
        this.barrel(level, box, random, tcx - 1, groundY, tcz);
        this.chest(level, box, random, tcx, groundY, tcz);
    }

    /**
     * Builds a 3x3 low camo tent (height 2 walls + roof at y+2) centered at (tcx, tcz)
     * with its open entrance on the south side (+Z). Contains brown wool bedding and a barrel.
     */
    private void buildTentFacingSouth(WorldGenLevel level, BoundingBox box, RandomSource random,
                                      int tcx, int groundY, int tcz) {
        // Brown wool floor/bedding across the 3x3 footprint
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                this.set(level, box, tcx + dx, groundY - 1, tcz + dz, BROWN_WOOL);
            }
        }

        // Four corner posts of spruce fence (height 2)
        for (int dx : new int[]{-1, 1}) {
            for (int dz : new int[]{-1, 1}) {
                this.set(level, box, tcx + dx, groundY, tcz + dz, SPRUCE_FENCE);
                this.set(level, box, tcx + dx, groundY + 1, tcz + dz, SPRUCE_FENCE);
            }
        }

        // Camo wool walls on North, West, and East sides; South center is left open as entrance
        for (int dy = 0; dy < 2; dy++) {
            this.set(level, box, tcx, groundY + dy, tcz - 1, camoBlock(0, dy, -1));
            this.set(level, box, tcx - 1, groundY + dy, tcz, camoBlock(-1, dy, 0));
            this.set(level, box, tcx + 1, groundY + dy, tcz, camoBlock(1, dy, 0));
        }

        // Camo wool roof covering the 3x3 footprint at groundY + 2
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                this.set(level, box, tcx + dx, groundY + 2, tcz + dz, camoBlock(dx, 2, dz));
            }
        }

        // Interior bedding roll and supply barrel
        this.set(level, box, tcx, groundY, tcz - 1, BROWN_WOOL);
        this.barrel(level, box, random, tcx, groundY, tcz);
    }

    /** Picks a deterministic diagonal stripe of green, brown, or black wool for camouflage. */
    private static BlockState camoBlock(int dx, int dy, int dz) {
        int idx = Math.floorMod(dx + dy + dz, CAMO_STRIPE.length);
        return CAMO_STRIPE[idx];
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
