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
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * The blocks of the sacred tree: an ancient buttressed trunk that forks into three massive boughs,
 * spreading branches draped in hanging vines and foliage, a moss-dappled clearing ringed by
 * standing stones, a winding stone-and-earth pathway, and a lantern-lit root shrine housing the
 * treasure chest.
 *
 * <p>Everything is built from vanilla blocks. Leaves are placed {@code persistent} so the crown
 * does not decay when a player harvests wood, and the entire tree is drawn from a deterministic
 * seed derived from the piece center so every intersecting chunk pass produces the exact same
 * geometry.</p>
 */
public class SacredTreePiece extends StructurePiece {

    /** How far the bounding box reaches below the ground, for roots and buried stones. */
    private static final int DEPTH = 4;

    /** Radius of the clearing. */
    private static final int CLEARING = 7;

    /** Loot found between the roots. */
    private static final ResourceLocation LOOT = new ResourceLocation("narutoaddon", "chests/sacred_tree");

    private static final BlockState LOG = Blocks.DARK_OAK_LOG.defaultBlockState();
    /** Six-sided bark block used on roots, tapers, and diagonal limbs so cut ends are hidden. */
    private static final BlockState WOOD = Blocks.DARK_OAK_WOOD.defaultBlockState();
    private static final BlockState DARK_SLAB = Blocks.DARK_OAK_SLAB.defaultBlockState();
    private static final BlockState DARK_TOP_SLAB = Blocks.DARK_OAK_SLAB.defaultBlockState()
            .setValue(SlabBlock.TYPE, SlabType.TOP);

    private static final BlockState LEAVES = Blocks.OAK_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, Boolean.TRUE);
    private static final BlockState AZALEA_LEAVES = Blocks.AZALEA_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, Boolean.TRUE);
    private static final BlockState FLOWERING_LEAVES = Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, Boolean.TRUE);

    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState COARSE = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState PODZOL = Blocks.PODZOL.defaultBlockState();
    private static final BlockState DIRT_PATH = Blocks.DIRT_PATH.defaultBlockState();
    private static final BlockState MOSS_BLOCK = Blocks.MOSS_BLOCK.defaultBlockState();
    private static final BlockState MOSS_CARPET = Blocks.MOSS_CARPET.defaultBlockState();

    private static final BlockState STONE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState MOSSY_BRICKS = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
    private static final BlockState CRACKED_BRICKS = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
    private static final BlockState CHISELED_BRICKS = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
    private static final BlockState MOSSY_SLAB = Blocks.MOSSY_COBBLESTONE_SLAB.defaultBlockState();
    private static final BlockState MOSSY_BRICK_SLAB = Blocks.MOSSY_STONE_BRICK_SLAB.defaultBlockState();
    private static final BlockState HANGING_LANTERN = Blocks.LANTERN.defaultBlockState()
            .setValue(LanternBlock.HANGING, Boolean.TRUE);
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** The flower and ground-cover palette of the clearing. */
    private static final BlockState[] FLOWERS = {
            Blocks.POPPY.defaultBlockState(),
            Blocks.DANDELION.defaultBlockState(),
            Blocks.ALLIUM.defaultBlockState(),
            Blocks.AZURE_BLUET.defaultBlockState(),
            Blocks.LILY_OF_THE_VALLEY.defaultBlockState(),
            Blocks.OXEYE_DAISY.defaultBlockState(),
            Blocks.CORNFLOWER.defaultBlockState(),
            Blocks.FERN.defaultBlockState(),
            Blocks.AZALEA.defaultBlockState(),
            Blocks.FLOWERING_AZALEA.defaultBlockState()
    };

    public SacredTreePiece(BlockPos center) {
        super(NarutoWorldGen.SACRED_TREE_PIECE.get(), 0, new BoundingBox(
                center.getX() - SacredTreeStructure.RADIUS,
                center.getY() - DEPTH,
                center.getZ() - SacredTreeStructure.RADIUS,
                center.getX() + SacredTreeStructure.RADIUS,
                center.getY() + SacredTreeStructure.HEIGHT,
                center.getZ() + SacredTreeStructure.RADIUS));
    }

    public SacredTreePiece(CompoundTag tag) {
        super(NarutoWorldGen.SACRED_TREE_PIECE.get(), tag);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        // The bounding box is the whole state: the tree is regenerated from the seed.
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pivot) {
        // postProcess is called once per intersecting chunk with the same piece, so the random
        // numbers of the worldgen pass are different every time. A layout drawn from those would
        // place a different branch in every chunk; a seed taken from the piece position makes the
        // tree identical in all of them.
        RandomSource layout = RandomSource.create(this.boundingBox.getCenter().asLong());
        BlockPos center = this.boundingBox.getCenter();
        int groundY = this.boundingBox.minY() + DEPTH;
        int cx = center.getX();
        int cz = center.getZ();

        this.prepareClearing(level, box, layout, cx, groundY, cz);
        int height = 16 + layout.nextInt(2);
        this.buildTrunk(level, box, layout, cx, groundY, cz, height);
        this.buildCrown(level, box, layout, cx, groundY + height, cz);
        this.placeStones(level, box, layout, cx, groundY, cz);
        this.placeChest(level, box, layout, cx + 3, groundY, cz);
        this.placeFlowers(level, box, layout, cx, groundY, cz);
    }

    /**
     * Flattens and opens up a round, moss-dappled clearing with a winding stone-and-earth pathway
     * leading from the eastern edge to the root shrine.
     */
    private void prepareClearing(WorldGenLevel level, BoundingBox box, RandomSource random,
                                 int cx, int groundY, int cz) {
        for (int dx = -CLEARING; dx <= CLEARING; dx++) {
            for (int dz = -CLEARING; dz <= CLEARING; dz++) {
                int distSq = dx * dx + dz * dz;
                if (distSq > CLEARING * CLEARING + 2) {
                    continue;
                }
                int x = cx + dx;
                int z = cz + dz;
                float roll = random.nextFloat();
                BlockState surface;
                if (roll < 0.26f) {
                    surface = MOSS_BLOCK;
                } else if (roll < 0.36f) {
                    surface = PODZOL;
                } else if (roll < 0.44f) {
                    surface = COARSE;
                } else {
                    surface = GRASS;
                }
                this.set(level, box, x, groundY - 1, z, surface);
                this.set(level, box, x, groundY - 2, z, DIRT);
                // The anchor follows the low ground under the trunk, so on a slope the floor sits a
                // few blocks above the terrain further out. Fill the space underneath, otherwise the
                // clearing is a floating disc of grass with a hollow under it.
                this.fillBelow(level, box, x, groundY - 3, z);
                // Clear the lower forest so the trunk and standing stones are visible.
                for (int dy = 0; dy < 9; dy++) {
                    this.set(level, box, x, groundY + dy, z, AIR);
                }
            }
        }

        // Winding pathway from the eastern edge (dx = 7, dz = 2) to the root shrine at (cx + 3, cz),
        // with a secondary trail curving south-west around the roots.
        int[][] pathPoints = {
                {7, 2}, {6, 2}, {6, 1}, {5, 1}, {5, 0}, {4, 0}, {3, 0},
                {4, -1}, {3, -2}, {2, -3}, {1, -4}, {0, -5}, {-1, -6}
        };
        for (int[] pt : pathPoints) {
            int px = cx + pt[0];
            int pz = cz + pt[1];
            for (int ox = -1; ox <= 1; ox++) {
                for (int oz = -1; oz <= 1; oz++) {
                    if (Math.abs(ox) == 1 && Math.abs(oz) == 1 && random.nextBoolean()) {
                        continue;
                    }
                    int x = px + ox;
                    int z = pz + oz;
                    if ((x - cx) * (x - cx) + (z - cz) * (z - cz) > CLEARING * CLEARING) {
                        continue;
                    }
                    boolean center = (ox == 0 && oz == 0);
                    float roll = random.nextFloat();
                    BlockState pathState;
                    if (center) {
                        pathState = roll < 0.45f ? MOSSY_BRICKS
                                : (roll < 0.75f ? DIRT_PATH : STONE);
                    } else {
                        pathState = roll < 0.50f ? DIRT_PATH
                                : (roll < 0.80f ? COARSE : MOSSY_SLAB);
                    }
                    if (pathState == MOSSY_SLAB) {
                        this.set(level, box, x, groundY - 1, z, STONE);
                    } else {
                        this.set(level, box, x, groundY - 1, z, pathState);
                    }
                }
            }
        }
    }

    /** Fills air under a floor block with dirt down to the first solid block. */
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
            this.set(level, box, x, current, z, DIRT);
        }
    }

    /**
     * Builds the tree's high buttressed roots, gnarled lower trunk, and the main Y-fork where the
     * trunk splits into three ascending primary boughs.
     */
    private void buildTrunk(WorldGenLevel level, BoundingBox box, RandomSource random,
                            int cx, int groundY, int cz, int height) {
        int forkY = 7;

        // Flaring base and lower trunk (y = 0 to forkY).
        for (int y = 0; y <= forkY; y++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int distSq = dx * dx + dz * dz;
                    if (y == 0 && distSq <= 5) {
                        // Leave the eastern shrine hollow (dx = 2, dz = 0) open for the chest.
                        if (dx == 2 && dz == 0) {
                            continue;
                        }
                        this.set(level, box, cx + dx, groundY + y, cz + dz,
                                distSq >= 4 ? WOOD : LOG);
                    } else if (y == 1 && distSq <= 4 && !(dx == 2 && dz == 0)) {
                        this.set(level, box, cx + dx, groundY + y, cz + dz,
                                distSq == 4 ? WOOD : LOG);
                    } else if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                        // Slightly taper corners at mid-trunk (y = 4..5) for an organic profile.
                        if ((y == 4 || y == 5) && Math.abs(dx) == 1 && Math.abs(dz) == 1
                                && ((dx + dz + y) & 1) == 0) {
                            continue;
                        }
                        this.set(level, box, cx + dx, groundY + y, cz + dz, LOG);
                    }
                }
            }
        }

        // High buttressed roots radiating outward from the trunk base.
        int[][][] roots = {
                {{2, -1, 2}, {3, -1, 1}, {4, -2, 0}, {5, -2, -1}},
                {{2, 1, 2}, {3, 1, 1}, {4, 2, 0}, {5, 2, -1}},
                {{0, -2, 2}, {0, -3, 1}, {-1, -4, 0}, {-1, -5, -1}},
                {{0, 2, 2}, {0, 3, 1}, {1, 4, 0}, {1, 5, -1}},
                {{-2, -1, 2}, {-3, -2, 1}, {-4, -3, 0}, {-5, -3, -1}},
                {{-2, 1, 2}, {-3, 2, 1}, {-4, 2, 0}, {-5, 3, -1}}
        };
        for (int[][] root : roots) {
            for (int[] seg : root) {
                int rx = cx + seg[0];
                int rz = cz + seg[1];
                int top = seg[2];
                for (int y = -1; y <= top; y++) {
                    this.set(level, box, rx, groundY + y, rz, WOOD);
                }
                if (top >= 0 && random.nextBoolean()) {
                    this.set(level, box, rx, groundY + top + 1, rz, MOSS_CARPET);
                }
            }
        }

        // Above forkY, the trunk splits into three thick primary boughs that lean outward as they
        // climb, opening a natural fork in the heart of the tree.
        double[][] boughVectors = {
                {-0.42d, -0.32d}, // North-West bough
                {0.42d, -0.28d},  // North-East bough
                {-0.05d, 0.45d}   // South bough
        };
        for (double[] vec : boughVectors) {
            for (int y = forkY; y < height; y++) {
                int progress = y - forkY;
                int bx = cx + (int) Math.round(vec[0] * progress);
                int bz = cz + (int) Math.round(vec[1] * progress);
                this.set(level, box, bx, groundY + y, bz, WOOD);
                // Keep the lower half of each forked limb 2x2 thick so the fork looks massive.
                if (progress <= 5) {
                    int ox = vec[0] >= 0 ? -1 : 1;
                    int oz = vec[1] >= 0 ? -1 : 1;
                    this.set(level, box, bx + ox, groundY + y, bz, WOOD);
                    this.set(level, box, bx, groundY + y, bz + oz, WOOD);
                } else if (progress <= 7) {
                    this.set(level, box, bx, groundY + y, bz + (vec[1] >= 0 ? -1 : 1), WOOD);
                }
            }
        }

        // Moss patches and bark vines clinging to the lower trunk.
        this.hangVineColumn(level, box, cx - 2, groundY + 6, cz, Direction.EAST, 4);
        this.hangVineColumn(level, box, cx, groundY + 6, cz - 2, Direction.SOUTH, 4);
        this.hangVineColumn(level, box, cx, groundY + 6, cz + 2, Direction.NORTH, 3);
    }

    /**
     * Builds spreading secondary branches out of the forked boughs, lays down a multi-layered leaf
     * canopy, and drapes the underside in hanging vines and drooping foliage tendrils.
     */
    private void buildCrown(WorldGenLevel level, BoundingBox box, RandomSource random,
                            int cx, int topY, int cz) {
        int groundY = this.boundingBox.minY() + DEPTH;
        int forkTopY = topY - 1;

        // Primary canopy domes atop the three forked boughs and the central crown peak.
        int[][] mainBoughTips = {
                {cx - 4, forkTopY, cz - 3, 5},
                {cx + 4, forkTopY, cz - 3, 5},
                {cx, forkTopY, cz + 4, 5},
                {cx, topY + 2, cz, 6}
        };

        // Outward-reaching secondary branches at mid and upper crown levels.
        int[][] branches = {
                {-1, -1, -5, -4, topY - 5},
                {1, -1, 5, -4, topY - 5},
                {-1, 1, -5, 4, topY - 4},
                {1, 1, 5, 4, topY - 4},
                {-1, 0, -6, 0, topY - 3},
                {1, 0, 6, 0, topY - 3},
                {0, -1, 0, -6, topY - 3},
                {0, 1, 0, 6, topY - 3}
        };

        for (int[] br : branches) {
            int sx = cx + br[0];
            int sz = cz + br[1];
            int ex = cx + br[2];
            int ez = cz + br[3];
            int by = br[4];
            int steps = Math.max(Math.abs(ex - sx), Math.abs(ez - sz));
            for (int step = 0; step <= steps; step++) {
                int x = sx + (ex - sx) * step / steps;
                int z = sz + (ez - sz) * step / steps;
                int y = by + (step / 2);
                this.set(level, box, x, y, z, WOOD);
            }
            this.growLeafBlob(level, box, random, ex, by + (steps / 2) + 1, ez, 4);
        }

        for (int[] dome : mainBoughTips) {
            this.growLeafBlob(level, box, random, dome[0], dome[1], dome[2], dome[3]);
        }

        // Reinforce the wood limbs inside the crown so leaves never sever the branch lines.
        for (int[] br : branches) {
            int sx = cx + br[0];
            int sz = cz + br[1];
            int ex = cx + br[2];
            int ez = cz + br[3];
            int by = br[4];
            int steps = Math.max(Math.abs(ex - sx), Math.abs(ez - sz));
            for (int step = 0; step <= steps; step++) {
                int x = sx + (ex - sx) * step / steps;
                int z = sz + (ez - sz) * step / steps;
                int y = by + (step / 2);
                this.set(level, box, x, y, z, WOOD);
            }
        }

        // Hanging foliage tendrils and vines beneath the canopy edge.
        int maxReach = SacredTreeStructure.RADIUS;
        for (int dx = -maxReach + 1; dx <= maxReach - 1; dx++) {
            for (int dz = -maxReach + 1; dz <= maxReach - 1; dz++) {
                int distSq = dx * dx + dz * dz;
                if (distSq < 9 || distSq > maxReach * maxReach) {
                    continue;
                }
                int x = cx + dx;
                int z = cz + dz;
                // Find the lowest leaf block in this column.
                for (int y = groundY + 7; y <= topY + 1; y++) {
                    BlockState state = this.stateAt(level, x, y, z, box);
                    if (this.isCanopyLeaf(state) && this.stateAt(level, x, y - 1, z, box).isAir()) {
                        float roll = random.nextFloat();
                        if (roll < 0.28f) {
                            int tendrilLen = 1 + random.nextInt(3) + (distSq > 30 ? 1 : 0);
                            for (int dy = 1; dy <= tendrilLen; dy++) {
                                if (y - dy <= groundY + 3) {
                                    break;
                                }
                                if (this.stateAt(level, x, y - dy, z, box).isAir()) {
                                    this.set(level, box, x, y - dy, z, this.pickLeaf(random));
                                }
                            }
                        }
                        break;
                    }
                }
            }
        }

        // Hang vine curtains along the outer canopy perimeter facing inward toward the leaves.
        for (int i = 0; i < 24; i++) {
            double angle = (Math.PI * 2.0d / 24.0d) * i;
            int r = 6 + (i % 3);
            int vx = cx + (int) Math.round(Math.cos(angle) * r);
            int vz = cz + (int) Math.round(Math.sin(angle) * r);
            Direction inward = Math.abs(vx - cx) > Math.abs(vz - cz)
                    ? (vx > cx ? Direction.WEST : Direction.EAST)
                    : (vz > cz ? Direction.NORTH : Direction.SOUTH);
            int supportX = vx + inward.getStepX();
            int supportZ = vz + inward.getStepZ();
            for (int y = topY; y >= groundY + 9; y--) {
                if (this.isCanopyLeaf(this.stateAt(level, supportX, y, supportZ, box))
                        && this.stateAt(level, vx, y, vz, box).isAir()) {
                    this.hangVineColumn(level, box, vx, y, vz, inward, 2 + random.nextInt(4));
                    break;
                }
            }
        }
    }

    /**
     * Grows an ellipsoidal clump of persistent oak and azalea leaves, softly feathered at the
     * edges and kept inside the piece's horizontal radius so it never clips flat against the box.
     */
    private void growLeafBlob(WorldGenLevel level, BoundingBox box, RandomSource random,
                              int cx, int cy, int cz, int radius) {
        BlockPos pieceCenter = this.boundingBox.getCenter();
        int maxPieceR = SacredTreeStructure.RADIUS;
        int vRadius = Math.max(2, (radius * 2) / 3 + 1);

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -vRadius; dy <= vRadius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    double norm = (double) (dx * dx + dz * dz) / (radius * radius)
                            + (double) (dy * dy) / (vRadius * vRadius);
                    if (norm > 1.05d) {
                        continue;
                    }
                    if (norm > 0.72d && random.nextFloat() < 0.35f) {
                        continue;
                    }
                    int x = cx + dx;
                    int y = cy + dy;
                    int z = cz + dz;
                    int fromCenterSq = (x - pieceCenter.getX()) * (x - pieceCenter.getX())
                            + (z - pieceCenter.getZ()) * (z - pieceCenter.getZ());
                    if (fromCenterSq > maxPieceR * maxPieceR && random.nextBoolean()) {
                        continue;
                    }
                    BlockState current = this.stateAt(level, x, y, z, box);
                    if (current.isAir() || current.canBeReplaced()) {
                        this.set(level, box, x, y, z, this.pickLeaf(random));
                    }
                }
            }
        }
    }

    private BlockState pickLeaf(RandomSource random) {
        float roll = random.nextFloat();
        if (roll < 0.09f) {
            return FLOWERING_LEAVES;
        }
        if (roll < 0.22f) {
            return AZALEA_LEAVES;
        }
        return LEAVES;
    }

    private boolean isCanopyLeaf(BlockState state) {
        return state.is(Blocks.OAK_LEAVES)
                || state.is(Blocks.AZALEA_LEAVES)
                || state.is(Blocks.FLOWERING_AZALEA_LEAVES);
    }

    /** Places a vertical strip of vines attached to the block in the given support direction. */
    private void hangVineColumn(WorldGenLevel level, BoundingBox box, int x, int startY, int z,
                                Direction supportDir, int length) {
        BlockState vine = this.vineTowards(supportDir);
        for (int dy = 0; dy < length; dy++) {
            int y = startY - dy;
            if (this.stateAt(level, x, y, z, box).isAir()) {
                this.set(level, box, x, y, z, vine);
            } else {
                break;
            }
        }
    }

    private BlockState vineTowards(Direction supportDir) {
        BlockState state = Blocks.VINE.defaultBlockState();
        return switch (supportDir) {
            case NORTH -> state.setValue(VineBlock.NORTH, Boolean.TRUE);
            case SOUTH -> state.setValue(VineBlock.SOUTH, Boolean.TRUE);
            case EAST -> state.setValue(VineBlock.EAST, Boolean.TRUE);
            case WEST -> state.setValue(VineBlock.WEST, Boolean.TRUE);
            default -> state.setValue(VineBlock.UP, Boolean.TRUE);
        };
    }

    /**
     * Places a ring of eight ancient, moss-covered standing stones (menhirs) around the clearing
     * perimeter, parting on the east to frame the pathway entrance.
     */
    private void placeStones(WorldGenLevel level, BoundingBox box, RandomSource random,
                             int cx, int groundY, int cz) {
        int count = 8;
        double radius = 6.2d;
        for (int i = 0; i < count; i++) {
            // Offset by half a sector so the eastern pathway passes cleanly between two stones.
            double angle = (Math.PI * 2.0d / count) * (i + 0.5d);
            int sx = cx + (int) Math.round(Math.cos(angle) * radius);
            int sz = cz + (int) Math.round(Math.sin(angle) * radius);
            int height = 2 + (i % 2) + (random.nextFloat() < 0.35f ? 1 : 0);

            // Base boulders around the monolith foot.
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) == 1 && Math.abs(dz) == 1 && random.nextBoolean()) {
                        continue;
                    }
                    this.set(level, box, sx + dx, groundY - 1, sz + dz, STONE);
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    if (random.nextFloat() < 0.45f) {
                        this.set(level, box, sx + dx, groundY, sz + dz,
                                random.nextBoolean() ? MOSSY_SLAB : STONE);
                    }
                }
            }

            // Standing monolith shaft.
            for (int y = 0; y < height; y++) {
                BlockState block;
                if (y == height - 1 && height >= 3) {
                    block = CHISELED_BRICKS;
                } else {
                    float roll = random.nextFloat();
                    block = roll < 0.45f ? MOSSY_BRICKS
                            : (roll < 0.75f ? STONE : CRACKED_BRICKS);
                }
                this.set(level, box, sx, groundY + y, sz, block);
            }
            this.set(level, box, sx, groundY + height, sz,
                    random.nextBoolean() ? MOSSY_BRICK_SLAB : MOSS_CARPET);
        }
    }

    private void placeFlowers(WorldGenLevel level, BoundingBox box, RandomSource random,
                              int cx, int groundY, int cz) {
        for (int i = 0; i < 48; i++) {
            int dx = random.nextInt(CLEARING * 2 + 1) - CLEARING;
            int dz = random.nextInt(CLEARING * 2 + 1) - CLEARING;
            if (dx * dx + dz * dz > (CLEARING - 1) * (CLEARING - 1)) {
                continue;
            }
            // Keep the immediate doorway of the eastern root shrine clear.
            if (dx >= 3 && dx <= 5 && Math.abs(dz) <= 1) {
                continue;
            }
            BlockPos pos = new BlockPos(cx + dx, groundY, cz + dz);
            if (!box.isInside(pos)) {
                continue;
            }
            if (!this.stateAt(level, pos.getX(), pos.getY(), pos.getZ(), box).isAir()) {
                continue;
            }
            BlockState below = level.getBlockState(pos.below());
            if (!below.is(Blocks.GRASS_BLOCK) && !below.is(Blocks.MOSS_BLOCK)
                    && !below.is(Blocks.PODZOL) && !below.is(Blocks.DIRT)) {
                continue;
            }
            float roll = random.nextFloat();
            BlockState plant;
            if (roll < 0.30f) {
                plant = MOSS_CARPET;
            } else if (roll < 0.52f) {
                plant = Blocks.GRASS.defaultBlockState();
            } else {
                plant = FLOWERS[random.nextInt(FLOWERS.length)];
            }
            this.set(level, box, pos.getX(), pos.getY(), pos.getZ(), plant);
        }
    }

    /**
     * Builds a lantern-lit root shrine on the east side of the trunk, framing the treasure chest
     * beneath an arched canopy of dark oak roots and mossy stone.
     */
    private void placeChest(WorldGenLevel level, BoundingBox box, RandomSource random,
                            int x, int y, int z) {
        // Paved stone-brick shrine floor.
        this.set(level, box, x, y - 1, z, CHISELED_BRICKS);
        this.set(level, box, x + 1, y - 1, z, MOSSY_BRICKS);
        this.set(level, box, x, y - 1, z - 1, MOSSY_BRICKS);
        this.set(level, box, x, y - 1, z + 1, MOSSY_BRICKS);

        // Clear the hollow inside the root arch.
        for (int dy = 0; dy <= 2; dy++) {
            this.set(level, box, x, y + dy, z, AIR);
            this.set(level, box, x + 1, y + dy, z, AIR);
        }

        // Flanking root pillars and arched wooden canopy.
        for (int sz : new int[]{-1, 1}) {
            this.set(level, box, x, y, z + sz, WOOD);
            this.set(level, box, x, y + 1, z + sz, WOOD);
            this.set(level, box, x + 1, y, z + sz,
                    Blocks.DARK_OAK_STAIRS.defaultBlockState()
                            .setValue(StairBlock.FACING, Direction.WEST)
                            .setValue(StairBlock.HALF, Half.BOTTOM));
            this.set(level, box, x, y + 2, z + sz,
                    Blocks.DARK_OAK_STAIRS.defaultBlockState()
                            .setValue(StairBlock.FACING, sz < 0 ? Direction.SOUTH : Direction.NORTH)
                            .setValue(StairBlock.HALF, Half.BOTTOM));
        }
        this.set(level, box, x, y + 3, z, WOOD);
        this.set(level, box, x + 1, y + 3, z, DARK_SLAB);
        this.set(level, box, x, y + 4, z, MOSS_CARPET);
        this.set(level, box, x, y + 2, z, HANGING_LANTERN);
        this.set(level, box, x + 1, y + 2, z, DARK_TOP_SLAB);

        this.chest(level, box, random, x, y, z);
    }

    /**
     * Places one block at absolute world coordinates.
     *
     * <p>{@link net.minecraft.world.level.levelgen.structure.StructurePiece#placeBlock} expects
     * coordinates relative to the piece's bounding box. This piece lays itself out in world
     * coordinates instead, so it writes through {@link WorldGenLevel#setBlock} directly; the box is
     * checked first so nothing spills outside the reserved area.</p>
     */
    private void set(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        if (!box.isInside(x, y, z)) {
            return;
        }
        level.setBlock(new BlockPos(x, y, z), state, 2);
    }

    private BlockState stateAt(WorldGenLevel level, int x, int y, int z, BoundingBox box) {
        return box.isInside(x, y, z)
                ? level.getBlockState(new BlockPos(x, y, z))
                : AIR;
    }

    /** A chest with the mod's loot table, placed at absolute coordinates facing the east path. */
    private void chest(WorldGenLevel level, BoundingBox box, RandomSource random,
                       int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!box.isInside(pos)) {
            return;
        }
        level.setBlock(pos, Blocks.CHEST.defaultBlockState()
                .setValue(ChestBlock.FACING, Direction.EAST), 2);
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            chest.setLootTable(LOOT, random.nextLong());
        }
    }
}
