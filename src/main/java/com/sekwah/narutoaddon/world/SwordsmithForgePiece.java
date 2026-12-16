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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

public class SwordsmithForgePiece extends StructurePiece {

    /** How far the bounding box reaches below groundY (foundations, buried parts). */
    private static final int DEPTH = 4;
    /** How far it reaches above groundY. */
    private static final int HEIGHT = 9;

    private static final ResourceLocation LOOT =
            new ResourceLocation("narutoaddon", "chests/swordsmith_forge");

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState MOSSY_COBBLE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState STONE_BRICKS = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState CRACKED_STONE_BRICKS = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
    private static final BlockState DEEPSLATE_BRICKS = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
    private static final BlockState POLISHED_BLACKSTONE = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
    private static final BlockState BRICKS = Blocks.BRICKS.defaultBlockState();
    private static final BlockState DARK_OAK_LOG_Y = Blocks.DARK_OAK_LOG.defaultBlockState();
    private static final BlockState DARK_OAK_LOG_X = Blocks.DARK_OAK_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    private static final BlockState DARK_OAK_LOG_Z = Blocks.DARK_OAK_LOG.defaultBlockState()
            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
    private static final BlockState DARK_OAK_PLANKS = Blocks.DARK_OAK_PLANKS.defaultBlockState();
    private static final BlockState OAK_PLANKS = Blocks.OAK_PLANKS.defaultBlockState();

    public SwordsmithForgePiece(BlockPos center) {
        super(NarutoWorldGen.SWORDSMITH_FORGE_PIECE.get(), 0, new BoundingBox(
                center.getX() - SwordsmithForgeStructure.RADIUS,
                center.getY() - DEPTH,
                center.getZ() - SwordsmithForgeStructure.RADIUS,
                center.getX() + SwordsmithForgeStructure.RADIUS,
                center.getY() + HEIGHT,
                center.getZ() + SwordsmithForgeStructure.RADIUS));
    }

    public SwordsmithForgePiece(CompoundTag tag) {
        super(NarutoWorldGen.SWORDSMITH_FORGE_PIECE.get(), tag);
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
        // 13x9 footprint (dx: -6..6, dz: -4..4)
        this.clearAndFloor(level, box, random, cx, groundY, cz, 6, 4, STONE_BRICKS, COBBLE);

        // Weather the floor with cobblestone, mossy cobblestone, and cracked stone bricks
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                float roll = random.nextFloat();
                if (roll < 0.25f) {
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, COBBLE);
                } else if (roll < 0.45f) {
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, CRACKED_STONE_BRICKS);
                } else if (roll < 0.60f) {
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, MOSSY_COBBLE);
                }
            }
        }

        // Frame: 4 corner pillars + intermediate pillars along the long sides (dx = -2, 2), height 4
        int[] pillarX = new int[]{-6, -2, 2, 6};
        int[] pillarZ = new int[]{-4, 4};
        for (int dx : pillarX) {
            for (int dz : pillarZ) {
                for (int dy = 0; dy < 4; dy++) {
                    this.set(level, box, cx + dx, groundY + dy, cz + dz, DARK_OAK_LOG_Y);
                }
            }
        }

        // Top ring beam (dark oak logs) connecting the pillars at dy = 3, with a break on the ruined south end
        for (int dx = -6; dx <= 6; dx++) {
            if (dx != -6 && dx != -2 && dx != 2 && dx != 6) {
                this.set(level, box, cx + dx, groundY + 3, cz - 4, DARK_OAK_LOG_X);
                if (dx <= 3) {
                    this.set(level, box, cx + dx, groundY + 3, cz + 4, DARK_OAK_LOG_X);
                }
            }
        }
        for (int dz = -3; dz <= 3; dz++) {
            this.set(level, box, cx - 6, groundY + 3, cz + dz, DARK_OAK_LOG_Z);
            this.set(level, box, cx - 2, groundY + 3, cz + dz, DARK_OAK_LOG_Z);
            this.set(level, box, cx + 2, groundY + 3, cz + dz, DARK_OAK_LOG_Z);
        }

        // Back wall on the short west side (dx = -6, dz = -3..3, dy = 0..2) with breaches
        for (int dz = -3; dz <= 3; dz++) {
            for (int dy = 0; dy < 3; dy++) {
                boolean breach = (dz == 1 && dy >= 1)
                        || (dz == -2 && dy == 2)
                        || (dy >= 1 && random.nextFloat() < 0.20f);
                this.set(level, box, cx - 6, groundY + dy, cz + dz, breach ? AIR : DARK_OAK_PLANKS);
            }
        }

        // Roof support struts on the north and middle frames for the single-pitch roof tiers
        for (int dx : new int[]{-6, -2, 2}) {
            this.set(level, box, cx + dx, groundY + 4, cz - 3, DARK_OAK_PLANKS);
            this.set(level, box, cx + dx, groundY + 4, cz - 2, DARK_OAK_PLANKS);
            this.set(level, box, cx + dx, groundY + 4, cz - 1, DARK_OAK_PLANKS);
            this.set(level, box, cx + dx, groundY + 4, cz, DARK_OAK_PLANKS);
            this.set(level, box, cx + dx, groundY + 5, cz - 1, DARK_OAK_PLANKS);
            this.set(level, box, cx + dx, groundY + 5, cz, DARK_OAK_PLANKS);
        }

        // Single-pitch spruce stair roof over part of the structure (dx = -7..3, 1-block overhang at dx = -7 and dz = -5)
        // 3 tiers at dy = 4, 5, 6; lowest tier (tier 0) has random holes (~0.15 probability)
        BlockState roofStair = this.stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH);
        for (int tier = 0; tier < 3; tier++) {
            int y = groundY + 4 + tier;
            int zStart = -5 + tier * 2;
            for (int dz = zStart; dz <= zStart + 1; dz++) {
                for (int dx = -7; dx <= 3; dx++) {
                    if (tier == 0 && random.nextFloat() < 0.15f) {
                        continue;
                    }
                    this.set(level, box, cx + dx, y, cz + dz, roofStair);
                }
            }
        }

        // 3x3 Forge (dx = -3..-1, dz = -3..-1, height 2 at dy = 0..1)
        for (int dx = -3; dx <= -1; dx++) {
            for (int dz = -3; dz <= -1; dz++) {
                for (int dy = 0; dy < 2; dy++) {
                    BlockState wall = ((dx + dz + dy) & 1) == 0 ? STONE_BRICKS : DEEPSLATE_BRICKS;
                    this.set(level, box, cx + dx, groundY + dy, cz + dz, wall);
                }
            }
        }
        // Front opening of the forge facing south (dz = -1) made of polished blackstone
        this.set(level, box, cx - 3, groundY, cz - 1, POLISHED_BLACKSTONE);
        this.set(level, box, cx - 3, groundY + 1, cz - 1, POLISHED_BLACKSTONE);
        this.set(level, box, cx - 1, groundY, cz - 1, POLISHED_BLACKSTONE);
        this.set(level, box, cx - 1, groundY + 1, cz - 1, POLISHED_BLACKSTONE);
        this.set(level, box, cx - 2, groundY, cz - 1, POLISHED_BLACKSTONE);
        this.set(level, box, cx - 2, groundY + 1, cz - 1, AIR);

        // Inside of the forge: magma block at the bottom and campfire on top for smoke
        this.set(level, box, cx - 2, groundY, cz - 2, Blocks.MAGMA_BLOCK.defaultBlockState());
        this.set(level, box, cx - 2, groundY + 1, cz - 2, Blocks.CAMPFIRE.defaultBlockState());

        // Chimney hood and flue above the forge (dy = 2..7) made of bricks and cobblestone, piercing the roof
        for (int dx = -3; dx <= -1; dx++) {
            for (int dz = -3; dz <= -1; dz++) {
                if (dx == -2 && dz == -2) {
                    this.set(level, box, cx + dx, groundY + 2, cz + dz, AIR);
                } else {
                    BlockState hood = ((dx + dz) & 1) == 0 ? BRICKS : COBBLE;
                    this.set(level, box, cx + dx, groundY + 2, cz + dz, hood);
                }
            }
        }
        for (int dy = 3; dy <= 7; dy++) {
            this.set(level, box, cx - 2, groundY + dy, cz - 2, AIR);
            this.set(level, box, cx - 3, groundY + dy, cz - 2, (dy & 1) == 0 ? BRICKS : COBBLE);
            this.set(level, box, cx - 1, groundY + dy, cz - 2, (dy & 1) == 0 ? COBBLE : BRICKS);
            this.set(level, box, cx - 2, groundY + dy, cz - 3, (dy & 1) == 0 ? COBBLE : BRICKS);
            this.set(level, box, cx - 2, groundY + dy, cz - 1, (dy & 1) == 0 ? BRICKS : COBBLE);
        }

        // Workstations along the back wall (dx = -5): smithing table and stonecutter on the floor
        this.set(level, box, cx - 5, groundY, cz - 1, Blocks.SMITHING_TABLE.defaultBlockState());
        this.set(level, box, cx - 5, groundY, cz + 1, Blocks.STONECUTTER.defaultBlockState());

        // Work area: 2 anvils, cauldron, a smithing table, and barrels
        BlockState anvilNorth = Blocks.ANVIL.defaultBlockState()
                .setValue(AnvilBlock.FACING, Direction.NORTH);
        BlockState anvilEast = Blocks.ANVIL.defaultBlockState()
                .setValue(AnvilBlock.FACING, Direction.EAST);
        this.set(level, box, cx - 2, groundY, cz + 1, anvilNorth);
        this.set(level, box, cx, groundY, cz + 1, anvilEast);
        this.set(level, box, cx - 4, groundY, cz + 1, Blocks.CAULDRON.defaultBlockState());
        this.set(level, box, cx + 1, groundY, cz - 2, Blocks.SMITHING_TABLE.defaultBlockState());

        this.barrel(level, box, random, cx - 5, groundY, cz + 3);
        this.barrel(level, box, random, cx + 1, groundY, cz - 3);

        // Storage area on the eastern side: coal blocks, iron blocks, and oak plank shelving with raw iron / iron ore
        this.set(level, box, cx + 4, groundY, cz - 3, Blocks.COAL_BLOCK.defaultBlockState());
        this.set(level, box, cx + 5, groundY, cz - 3, Blocks.COAL_BLOCK.defaultBlockState());
        this.set(level, box, cx + 5, groundY, cz - 2, Blocks.COAL_BLOCK.defaultBlockState());

        this.set(level, box, cx + 4, groundY, cz + 2, Blocks.IRON_BLOCK.defaultBlockState());
        this.set(level, box, cx + 5, groundY, cz + 2, Blocks.IRON_BLOCK.defaultBlockState());

        // Oak plank rack along dz = 3 (dx = 3..5) stocked with iron ore and raw iron blocks
        for (int dx = 3; dx <= 5; dx++) {
            this.set(level, box, cx + dx, groundY, cz + 3, OAK_PLANKS);
            this.set(level, box, cx + dx, groundY + 2, cz + 3, OAK_PLANKS);
        }
        this.set(level, box, cx + 3, groundY + 1, cz + 3, Blocks.IRON_ORE.defaultBlockState());
        this.set(level, box, cx + 4, groundY + 1, cz + 3, Blocks.RAW_IRON_BLOCK.defaultBlockState());
        this.set(level, box, cx + 5, groundY + 1, cz + 3, Blocks.IRON_ORE.defaultBlockState());

        // Hanging lantern under the roof beam
        this.set(level, box, cx - 2, groundY + 2, cz + 1, this.lantern(true));

        // Loot chest tucked into the far back corner
        this.chest(level, box, random, cx - 5, groundY, cz - 3);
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
