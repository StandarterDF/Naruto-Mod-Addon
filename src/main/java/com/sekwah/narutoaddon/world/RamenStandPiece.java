package com.sekwah.narutoaddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.SmokerBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

public class RamenStandPiece extends StructurePiece {

    /** How far the bounding box reaches below groundY (foundations, buried parts). */
    private static final int DEPTH = 4;
    /** How far it reaches above groundY. */
    private static final int HEIGHT = 7;

    private static final ResourceLocation LOOT =
            new ResourceLocation("narutoaddon", "chests/ramen_stand");

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();

    public RamenStandPiece(BlockPos center) {
        super(NarutoWorldGen.RAMEN_STAND_PIECE.get(), 0, new BoundingBox(
                center.getX() - RamenStandStructure.RADIUS,
                center.getY() - DEPTH,
                center.getZ() - RamenStandStructure.RADIUS,
                center.getX() + RamenStandStructure.RADIUS,
                center.getY() + HEIGHT,
                center.getZ() + RamenStandStructure.RADIUS));
    }

    public RamenStandPiece(CompoundTag tag) {
        super(NarutoWorldGen.RAMEN_STAND_PIECE.get(), tag);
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
        this.build(level, box, layout, cx, groundY, cz, chunkPos);
    }

    // ------------------------------------------------------------------ layout

    private void build(WorldGenLevel level, BoundingBox box, RandomSource random,
                       int cx, int groundY, int cz, ChunkPos chunkPos) {
        BlockState sprucePlanks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState spruceSlab = Blocks.SPRUCE_SLAB.defaultBlockState();
        BlockState strippedSpruce = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        BlockState glass = Blocks.GLASS.defaultBlockState();
        BlockState redWool = Blocks.RED_WOOL.defaultBlockState();
        BlockState whiteWool = Blocks.WHITE_WOOL.defaultBlockState();
        BlockState gravel = Blocks.GRAVEL.defaultBlockState();
        BlockState coarseDirt = Blocks.COARSE_DIRT.defaultBlockState();
        BlockState oakFence = Blocks.OAK_FENCE.defaultBlockState();
        FenceLine fences = new FenceLine();

        // 1. Main 9x7 floor (dx = -4..4, dz = -3..3) of spruce planks and cleared interior
        this.clearAndFloor(level, box, random, cx, groundY, cz, 4, 3, sprucePlanks, COBBLE);

        // Worn footpath patches inside in front of the counter and entrance
        this.set(level, box, cx - 2, groundY - 1, cz + 1, coarseDirt);
        this.set(level, box, cx - 1, groundY - 1, cz + 1, gravel);
        this.set(level, box, cx + 1, groundY - 1, cz + 2, coarseDirt);
        this.set(level, box, cx + 2, groundY - 1, cz + 2, gravel);

        // Clear a 1-block margin around the roof overhang so surrounding terrain does not clip the eaves
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (Math.abs(dx) == 5 || Math.abs(dz) == 4) {
                    for (int dy = 0; dy <= HEIGHT; dy++) {
                        this.set(level, box, cx + dx, groundY + dy, cz + dz, AIR);
                    }
                }
            }
        }

        // 2. Front gravel / coarse dirt yard (dx = -4..4, dz = 4..6)
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = 4; dz <= 6; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                BlockState groundPatch = random.nextBoolean() ? gravel : coarseDirt;
                this.set(level, box, x, groundY - 2, z, COBBLE);
                this.set(level, box, x, groundY - 1, z, groundPatch);
                this.fillBelow(level, box, x, groundY - 3, z);
                for (int dy = 0; dy <= HEIGHT; dy++) {
                    this.set(level, box, x, groundY + dy, z, AIR);
                }
            }
        }

        // 3. Frame: stripped spruce log pillars at the 4 corners and centers of the 9-block long sides
        int[][] pillars = new int[][]{
                {-4, -3}, {0, -3}, {4, -3},
                {-4, 3}, {0, 3}, {4, 3}
        };
        for (int[] p : pillars) {
            for (int dy = 0; dy <= 3; dy++) {
                this.set(level, box, cx + p[0], groundY + dy, cz + p[1], strippedSpruce);
            }
        }

        // Top perimeter beam at groundY + 3
        for (int dx = -4; dx <= 4; dx++) {
            this.set(level, box, cx + dx, groundY + 3, cz - 3, strippedSpruce);
            this.set(level, box, cx + dx, groundY + 3, cz + 3, strippedSpruce);
        }
        for (int dz = -2; dz <= 2; dz++) {
            this.set(level, box, cx - 4, groundY + 3, cz + dz, strippedSpruce);
            this.set(level, box, cx + 4, groundY + 3, cz + dz, strippedSpruce);
        }

        // 4. Walls and windows
        // Back wall (dz = -3) between pillars
        for (int dx : new int[]{-3, -2, -1, 1, 2, 3}) {
            this.set(level, box, cx + dx, groundY, cz - 3, sprucePlanks);
            this.set(level, box, cx + dx, groundY + 1, cz - 3,
                    (dx == -2 || dx == 2) ? glass : sprucePlanks);
            this.set(level, box, cx + dx, groundY + 2, cz - 3, sprucePlanks);
        }

        // Side walls (dx = -4 and dx = 4, dz = -2..2)
        for (int dz = -2; dz <= 2; dz++) {
            this.set(level, box, cx - 4, groundY, cz + dz, sprucePlanks);
            this.set(level, box, cx - 4, groundY + 1, cz + dz, (dz == 0) ? glass : sprucePlanks);
            this.set(level, box, cx - 4, groundY + 2, cz + dz, sprucePlanks);

            this.set(level, box, cx + 4, groundY, cz + dz, sprucePlanks);
            this.set(level, box, cx + 4, groundY + 1, cz + dz, (dz == 0) ? glass : sprucePlanks);
            this.set(level, box, cx + 4, groundY + 2, cz + dz, sprucePlanks);
        }

        // Front wall left bay (dx = -3..-1, dz = 3): half-wall with window
        for (int dx = -3; dx <= -1; dx++) {
            this.set(level, box, cx + dx, groundY, cz + 3, sprucePlanks);
            this.set(level, box, cx + dx, groundY + 1, cz + 3, (dx == -2) ? glass : sprucePlanks);
            this.set(level, box, cx + dx, groundY + 2, cz + 3, sprucePlanks);
        }

        // Front wall right bay (dx = 1..3, dz = 3): 3-block entrance opening with white wool noren at groundY + 2
        for (int dx = 1; dx <= 3; dx++) {
            this.set(level, box, cx + dx, groundY, cz + 3, AIR);
            this.set(level, box, cx + dx, groundY + 1, cz + 3, AIR);
            this.set(level, box, cx + dx, groundY + 2, cz + 3, whiteWool);
        }

        // Gable fill at groundY + 4 on left and right walls
        for (int dz = -2; dz <= 2; dz++) {
            this.set(level, box, cx - 4, groundY + 4, cz + dz, sprucePlanks);
            this.set(level, box, cx + 4, groundY + 4, cz + dz, sprucePlanks);
        }

        // 5. Roof: alternating red and white wool stripes along the slope, 1-block overhang (dx = -5..5, dz = -4..4)
        for (int dx = -5; dx <= 5; dx++) {
            BlockState stripeWool = ((dx + 5) % 2 == 0) ? redWool : whiteWool;
            for (int dz = -4; dz <= 4; dz++) {
                int absZ = Math.abs(dz);
                int roofY;
                if (absZ == 4) {
                    roofY = groundY + 3;
                } else if (absZ >= 2) {
                    roofY = groundY + 4;
                } else {
                    roofY = groundY + 5;
                }
                this.set(level, box, cx + dx, roofY, cz + dz, stripeWool);
            }
        }

        // 6. L-shaped counter of spruce slabs on spruce planks (with a loot chest under the counter)
        // Horizontal arm along dz = 0 (dx = -3..0)
        for (int dx = -3; dx <= 0; dx++) {
            if (dx == -2) {
                this.chest(level, box, random, cx + dx, groundY, cz);
            } else {
                this.set(level, box, cx + dx, groundY, cz, sprucePlanks);
            }
            this.set(level, box, cx + dx, groundY + 1, cz, spruceSlab);
        }
        // Short arm turning north at dx = 0, dz = -1
        this.set(level, box, cx, groundY, cz - 1, sprucePlanks);
        this.set(level, box, cx, groundY + 1, cz - 1, spruceSlab);

        // 7. Kitchen work zone behind the counter (dx = -3..-1, dz = -2..-1)
        // Campfire on the floor with cauldron 1 block above it
        this.set(level, box, cx - 3, groundY, cz - 2, Blocks.CAMPFIRE.defaultBlockState());
        this.set(level, box, cx - 3, groundY + 1, cz - 2, Blocks.CAULDRON.defaultBlockState());

        // Smoker next to the cauldron
        this.set(level, box, cx - 2, groundY, cz - 2,
                Blocks.SMOKER.defaultBlockState().setValue(SmokerBlock.FACING, Direction.SOUTH));

        // Storage barrels in the work zone
        this.barrel(level, box, random, cx - 1, groundY, cz - 2);
        this.barrel(level, box, random, cx - 3, groundY, cz - 1);

        // Composter workstation for the farmer keeper behind the counter
        this.set(level, box, cx, groundY, cz - 2, Blocks.COMPOSTER.defaultBlockState());

        // Bowl shelf on a fence post behind the counter
        fences.rail(cx + 1, cz - 2);
        this.set(level, box, cx + 1, groundY + 1, cz - 2,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH, false));

        // 8. Furniture: counter stools and dining table with chairs
        // Three counter stools in front of the counter (backrest facing away from the counter)
        this.set(level, box, cx - 3, groundY, cz + 1, this.stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
        this.set(level, box, cx - 2, groundY, cz + 1, this.stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
        this.set(level, box, cx - 1, groundY, cz + 1, this.stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));

        // Dining table on the right side (fence posts with spruce trapdoors on top)
        fences.rail(cx + 2, cz - 1);
        this.set(level, box, cx + 2, groundY + 1, cz - 1,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.NORTH, false));
        fences.rail(cx + 3, cz - 1);
        this.set(level, box, cx + 3, groundY + 1, cz - 1,
                this.trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH, false));

        // Chairs at the dining table
        this.set(level, box, cx + 2, groundY, cz - 2, this.stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
        this.set(level, box, cx + 3, groundY, cz, this.stair(Blocks.SPRUCE_STAIRS, Direction.NORTH));

        // 9. Decor: flower pots, hanging interior lantern, standing exterior lanterns, and horse hitching post
        this.set(level, box, cx, groundY + 2, cz, Blocks.POTTED_POPPY.defaultBlockState());
        this.set(level, box, cx + 3, groundY + 2, cz - 1, Blocks.POTTED_FERN.defaultBlockState());

        // Hanging lantern under the central roof ridge
        this.set(level, box, cx, groundY + 4, cz, this.lantern(true));

        // Two short stripped spruce posts flanking the front patio with standing lanterns
        this.set(level, box, cx, groundY, cz + 4, strippedSpruce);
        this.set(level, box, cx, groundY + 1, cz + 4, this.lantern(false));

        this.set(level, box, cx + 4, groundY, cz + 4, strippedSpruce);
        this.set(level, box, cx + 4, groundY + 1, cz + 4, this.lantern(false));

        // Horse hitching post: 2 oak fence blocks in the front gravel yard
        fences.rail(cx - 3, cz + 5);
        fences.rail(cx - 2, cz + 5);

        // Every declared fence cell, with the connections the layout implies
        for (int[] cell : fences.cells()) {
            this.set(level, box, cell[0], groundY, cell[1],
                    fences.state(oakFence, cell[0], cell[1]));
        }

        // 10. Spawn the ramen stand keeper behind the counter in the free kitchen cell
        this.spawnKeeper(level, chunkPos, cx - 1, groundY, cz - 1);
    }

    /**
     * Puts the stall keeper behind the counter. Only the chunk that owns the spot spawns it: the
     * piece's postProcess runs once per intersecting chunk and would otherwise create a copy in
     * every one of them.
     */
    private void spawnKeeper(WorldGenLevel level, ChunkPos chunkPos, int x, int y, int z) {
        if (chunkPos.x != (x >> 4) || chunkPos.z != (z >> 4)) {
            return;
        }
        Villager keeper = EntityType.VILLAGER.create(level.getLevel());
        if (keeper == null) {
            return;
        }
        keeper.moveTo(x + 0.5d, y, z + 0.5d, 0.0f, 0.0f);   // yaw 0 = south, towards the counter
        keeper.setVillagerData(new VillagerData(VillagerType.PLAINS, VillagerProfession.FARMER, 2));
        keeper.setPersistenceRequired();
        level.addFreshEntity(keeper);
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
        int flags = (state.getBlock() instanceof CrossCollisionBlock
                || state.getBlock() instanceof WallBlock) ? 3 : 2;
        level.setBlock(new BlockPos(x, y, z), state, flags);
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
