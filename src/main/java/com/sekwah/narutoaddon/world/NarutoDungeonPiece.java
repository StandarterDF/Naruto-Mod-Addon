package com.sekwah.narutoaddon.world;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutomod.block.weapons.PaperBombBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * Builds one {@link NarutoDungeonStructure.Variant} out of vanilla blocks.
 *
 * <p>Nothing here uses structure templates: the buildings are simple enough to be drawn block by
 * block, and doing it in code keeps the mod free of {@code .nbt} assets that would have to be
 * authored in an editor. Every random choice goes through the piece's {@link RandomSource}, so the
 * same seed always produces the same ruin.</p>
 */
public class NarutoDungeonPiece extends StructurePiece {

    private static final int DEPTH = 4;
    private static final String VARIANT_TAG = "Variant";

    private static final ResourceLocation LOOT = new ResourceLocation("narutoaddon", "chests/dungeon");

    /** A smaller table for the outpost's barrels: supplies rather than weapons. */
    private static final ResourceLocation BARREL_LOOT =
            new ResourceLocation("narutoaddon", "chests/outpost_barrel");

    private static final BlockState BRICKS = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState CRACKED = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
    private static final BlockState MOSSY = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
    private static final BlockState CHISELED = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState MOSSY_COBBLE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState BRICK_SLAB = Blocks.STONE_BRICK_SLAB.defaultBlockState();
    private static final BlockState MOSSY_BRICK_SLAB = Blocks.MOSSY_STONE_BRICK_SLAB.defaultBlockState();
    private static final BlockState COBBLE_SLAB = Blocks.COBBLESTONE_SLAB.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private static final BlockState PLANKS = Blocks.OAK_PLANKS.defaultBlockState();
    private static final BlockState LOG = Blocks.OAK_LOG.defaultBlockState();
    private static final BlockState STRIPPED_OAK = Blocks.STRIPPED_OAK_LOG.defaultBlockState();
    private static final BlockState DARK_LOG = Blocks.DARK_OAK_LOG.defaultBlockState();
    private static final BlockState SLAB = Blocks.DARK_OAK_SLAB.defaultBlockState();
    private static final BlockState TOP_SLAB = Blocks.DARK_OAK_SLAB.defaultBlockState()
            .setValue(SlabBlock.TYPE, SlabType.TOP);
    private static final BlockState SPRUCE_SLAB = Blocks.SPRUCE_SLAB.defaultBlockState();
    private static final BlockState SPRUCE_TOP_SLAB = Blocks.SPRUCE_SLAB.defaultBlockState()
            .setValue(SlabBlock.TYPE, SlabType.TOP);
    private static final BlockState ROOF = Blocks.DARK_OAK_PLANKS.defaultBlockState();
    private static final BlockState FENCE = Blocks.OAK_FENCE.defaultBlockState();
    private static final BlockState SPRUCE_FENCE = Blocks.SPRUCE_FENCE.defaultBlockState();
    private static final BlockState CRAFTING = Blocks.CRAFTING_TABLE.defaultBlockState();
    private static final BlockState BARREL = Blocks.BARREL.defaultBlockState();
    private static final BlockState WEB = Blocks.COBWEB.defaultBlockState();
    private static final BlockState PUMPKIN = Blocks.CARVED_PUMPKIN.defaultBlockState();
    private static final BlockState TARGET = Blocks.TARGET.defaultBlockState();

    // Outpost and yard palette.
    private static final BlockState SPRUCE = Blocks.SPRUCE_PLANKS.defaultBlockState();
    private static final BlockState GLASS_BLOCK = Blocks.GLASS.defaultBlockState();
    private static final BlockState LANTERN = Blocks.LANTERN.defaultBlockState();
    private static final BlockState HANGING_LANTERN = Blocks.LANTERN.defaultBlockState()
            .setValue(LanternBlock.HANGING, Boolean.TRUE);
    private static final BlockState BOOKSHELF = Blocks.BOOKSHELF.defaultBlockState();
    private static final BlockState CAMPFIRE = Blocks.CAMPFIRE.defaultBlockState();
    private static final BlockState FLOWER_POT = Blocks.POTTED_FERN.defaultBlockState();
    private static final BlockState POTTED_POPPY = Blocks.POTTED_POPPY.defaultBlockState();
    private static final BlockState HAY = Blocks.HAY_BLOCK.defaultBlockState();
    private static final BlockState RED_CARPET = Blocks.RED_CARPET.defaultBlockState();
    private static final BlockState BROWN_CARPET = Blocks.BROWN_CARPET.defaultBlockState();
    private static final BlockState RED_WOOL = Blocks.RED_WOOL.defaultBlockState();
    private static final BlockState WHITE_WOOL = Blocks.WHITE_WOOL.defaultBlockState();
    private static final BlockState GRASS_BLOCK = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState PODZOL = Blocks.PODZOL.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState BUSH_LEAVES = Blocks.OAK_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, Boolean.TRUE);

    private final NarutoDungeonStructure.Variant variant;

    public NarutoDungeonPiece(BlockPos center, NarutoDungeonStructure.Variant variant) {
        super(NarutoWorldGen.DUNGEON_PIECE.get(), 0, boxFor(center, variant));
        this.variant = variant;
    }

    public NarutoDungeonPiece(CompoundTag tag) {
        super(NarutoWorldGen.DUNGEON_PIECE.get(), tag);
        this.variant = byName(tag.getString(VARIANT_TAG));
    }

    private static NarutoDungeonStructure.Variant byName(String name) {
        for (NarutoDungeonStructure.Variant value : NarutoDungeonStructure.Variant.values()) {
            if (value.getSerializedName().equals(name)) {
                return value;
            }
        }
        return NarutoDungeonStructure.Variant.RUINED_TRAINING_GROUNDS;
    }

    private static BoundingBox boxFor(BlockPos center, NarutoDungeonStructure.Variant variant) {
        int radius = variant == NarutoDungeonStructure.Variant.ABANDONED_OUTPOST ? 11 : 16;
        int height = variant == NarutoDungeonStructure.Variant.ABANDONED_OUTPOST ? 16 : 10;
        return new BoundingBox(center.getX() - radius, center.getY() - DEPTH, center.getZ() - radius,
                center.getX() + radius, center.getY() + height, center.getZ() + radius);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString(VARIANT_TAG, this.variant.getSerializedName());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pivot) {
        // A structure piece is generated once per intersecting chunk, and the worldgen random is not
        // shared between those passes. The layout is therefore drawn from a seed that depends only
        // on the piece, so every chunk sees the same ruin.
        RandomSource layout = RandomSource.create(this.boundingBox.getCenter().asLong());
        BlockPos center = this.boundingBox.getCenter();
        int groundY = this.boundingBox.minY() + DEPTH;
        if (this.variant == NarutoDungeonStructure.Variant.ABANDONED_OUTPOST) {
            this.buildOutpost(level, box, layout, center.getX(), groundY, center.getZ());
        } else {
            this.buildTrainingGrounds(level, box, layout, center.getX(), groundY, center.getZ());
        }
    }

    // ------------------------------------------------------------------ training grounds

    /**
     * Builds a ruined shinobi training courtyard: a central sparring ring scarred by a jutsu blast
     * crater, a grand north entrance gate (torii-style archway), tiered spectator bleachers with a
     * partially caved-in canopy on the west side, an archery/kunai target wall, agility poles,
     * detailed combat mannequins (one blasted off its post), toppled pillars, paper bomb traps, and
     * a collapsed stone vault housing the loot chest in the south-east corner.
     */
    private void buildTrainingGrounds(WorldGenLevel level, BoundingBox box, RandomSource random,
                                      int cx, int groundY, int cz) {
        int radius = 15;
        this.clearAndFloor(level, box, random, cx, groundY, cz, radius);

        // Pattern the courtyard floor: overgrown outer border, weathered walkways, and a central
        // circular sparring ring with cardinal markings.
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                int distSq = dx * dx + dz * dz;
                int maxCheb = Math.max(Math.abs(dx), Math.abs(dz));

                if (maxCheb == radius) {
                    float roll = random.nextFloat();
                    BlockState edge = roll < 0.45f ? GRASS_BLOCK
                            : (roll < 0.75f ? COARSE_DIRT : MOSSY_COBBLE);
                    this.set(level, box, x, groundY - 1, z, edge);
                } else if (distSq >= 30 && distSq <= 42) {
                    // Ring boundary of the central sparring circle.
                    this.set(level, box, x, groundY - 1, z,
                            (dx == 0 || dz == 0) ? CHISELED : this.brickMix(random));
                } else if (distSq < 30) {
                    // Inside the sparring ring.
                    if (dx == 0 && dz == 0) {
                        this.set(level, box, x, groundY - 1, z, CHISELED);
                    } else {
                        this.set(level, box, x, groundY - 1, z, this.weatheredBrick(random));
                    }
                } else {
                    // Outer yard: weathered bricks broken up by dirt, gravel, and mossy cobble.
                    float roll = random.nextFloat();
                    if (roll < 0.16f) {
                        this.set(level, box, x, groundY - 1, z, COARSE_DIRT);
                    } else if (roll < 0.28f) {
                        this.set(level, box, x, groundY - 1, z, MOSSY_COBBLE);
                    } else if (roll < 0.35f) {
                        this.set(level, box, x, groundY - 1, z, GRAVEL);
                    }
                }
            }
        }

        // Paved north approach leading from the gate into the sparring ring.
        for (int dz = -radius; dz <= -6; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                BlockState road = Math.abs(dx) == 2 ? this.stoneMix(random) : this.brickMix(random);
                this.set(level, box, cx + dx, groundY - 1, cz + dz, road);
            }
        }

        // Jutsu blast crater on the east side of the sparring ring: scorched pit and upturned slabs.
        int craterX = cx + 2;
        int craterZ = cz + 1;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int d2 = dx * dx + dz * dz;
                int x = craterX + dx;
                int z = craterZ + dz;
                if (d2 == 0) {
                    this.set(level, box, x, groundY - 2, z, Blocks.COAL_BLOCK.defaultBlockState());
                    this.set(level, box, x, groundY - 1, z, AIR);
                } else if (d2 <= 2) {
                    this.set(level, box, x, groundY - 2, z, COBBLE);
                    this.set(level, box, x, groundY - 1, z, COBBLE_SLAB);
                } else if (d2 <= 5) {
                    this.set(level, box, x, groundY - 1, z,
                            random.nextBoolean() ? CRACKED : COARSE_DIRT);
                    if (random.nextFloat() < 0.35f) {
                        this.set(level, box, x, groundY, z, BRICK_SLAB);
                    }
                }
            }
        }

        // Broken perimeter wall at radius 14, with corner brazier towers and pilasters.
        int wallR = 14;
        for (int dx = -wallR; dx <= wallR; dx++) {
            for (int dz = -wallR; dz <= wallR; dz++) {
                if (Math.abs(dx) != wallR && Math.abs(dz) != wallR) {
                    continue;
                }
                // Keep the north entrance gate open.
                if (dz == -wallR && Math.abs(dx) <= 3) {
                    continue;
                }
                // Keep the west wall behind the bleachers high and solid.
                boolean behindBleachers = (dx == -wallR && Math.abs(dz) <= 6);
                boolean pilaster = (dx % 4 == 0) || (dz % 4 == 0);
                int maxH = behindBleachers ? (pilaster ? 5 : 4) : (pilaster ? 4 : random.nextInt(4));
                for (int y = 0; y < maxH; y++) {
                    this.set(level, box, cx + dx, groundY + y, cz + dz, this.weatheredBrick(random));
                }
                if (maxH > 0 && !behindBleachers) {
                    if (pilaster && maxH >= 3) {
                        this.set(level, box, cx + dx, groundY + maxH, cz + dz, CHISELED);
                    } else if (random.nextBoolean()) {
                        this.set(level, box, cx + dx, groundY + maxH, cz + dz,
                                random.nextBoolean() ? BRICK_SLAB : MOSSY_BRICK_SLAB);
                    }
                }
            }
        }

        // Four corner towers with campfires/braziers (north-west one partially collapsed).
        this.buildCornerTower(level, box, random, cx - wallR, groundY, cz - wallR, false);
        this.buildCornerTower(level, box, random, cx + wallR, groundY, cz - wallR, true);
        this.buildCornerTower(level, box, random, cx - wallR, groundY, cz + wallR, true);
        this.buildCornerTower(level, box, random, cx + wallR, groundY, cz + wallR, true);

        // Grand entrance archway on the north side (dz = -wallR).
        this.buildEntranceArch(level, box, random, cx, groundY, cz - wallR);

        // Tiered spectator bleachers along the west side of the courtyard.
        this.buildBleachers(level, box, random, cx, groundY, cz);

        // Ruined inner partition walls dividing the south and east training pens.
        for (int dx = -4; dx <= 3; dx++) {
            int h = (dx == -4 || dx == 3) ? 3 : random.nextInt(3);
            for (int y = 0; y < h; y++) {
                this.set(level, box, cx + dx, groundY + y, cz - 5, this.weatheredBrick(random));
            }
            if (h > 0 && random.nextBoolean()) {
                this.set(level, box, cx + dx, groundY + h, cz - 5, BRICK_SLAB);
            }
        }
        for (int dz = -3; dz <= 4; dz++) {
            int h = (dz == -3 || dz == 4) ? 3 : random.nextInt(3);
            for (int y = 0; y < h; y++) {
                this.set(level, box, cx + 6, groundY + y, cz + dz, this.weatheredBrick(random));
            }
            if (h > 0 && random.nextBoolean()) {
                this.set(level, box, cx + 6, groundY + h, cz + dz, MOSSY_BRICK_SLAB);
            }
        }

        // North-east archery and kunai target range.
        for (int dx = 5; dx <= 11; dx++) {
            int h = (dx % 2 == 1) ? 3 : 2;
            for (int y = 0; y < h; y++) {
                this.set(level, box, cx + dx, groundY + y, cz - 12, this.weatheredBrick(random));
            }
        }
        for (int tx : new int[]{6, 8, 10}) {
            this.set(level, box, cx + tx, groundY, cz - 11, COBBLE);
            this.set(level, box, cx + tx, groundY + 1, cz - 11, TARGET);
            this.set(level, box, cx + tx, groundY + 2, cz - 11, SPRUCE_SLAB);
        }

        // South-west shinobi agility poles (plum-blossom stepping posts).
        int[][] poles = {
                {-6, 8, 1}, {-4, 8, 2}, {-5, 10, 3},
                {-7, 10, 2}, {-3, 10, 1}, {-6, 12, 2}, {-4, 12, 1}
        };
        for (int[] pole : poles) {
            int px = cx + pole[0];
            int pz = cz + pole[1];
            int ph = pole[2];
            this.set(level, box, px, groundY - 1, pz, COBBLE);
            for (int y = 0; y < ph; y++) {
                this.set(level, box, px, groundY + y, pz, STRIPPED_OAK);
            }
        }

        // Standing combat mannequins with arms, target/hay torsos, pumpkin heads, and straw hats.
        this.buildMannequin(level, box, cx - 5, groundY, cz - 4, Direction.SOUTH, true);
        this.buildMannequin(level, box, cx + 8, groundY, cz - 5, Direction.WEST, false);
        this.buildMannequin(level, box, cx + 9, groundY, cz + 2, Direction.WEST, true);
        this.buildMannequin(level, box, cx - 2, groundY, cz + 8, Direction.NORTH, false);

        // One blasted/toppled mannequin near the crater: snapped fence stump and fallen parts.
        this.set(level, box, cx + 4, groundY - 1, cz - 1, COBBLE);
        this.set(level, box, cx + 4, groundY, cz - 1, FENCE);
        this.set(level, box, cx + 5, groundY, cz - 1,
                HAY.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        this.set(level, box, cx + 5, groundY, cz,
                PUMPKIN.setValue(CarvedPumpkinBlock.FACING, Direction.WEST));

        // Fallen stone pillar and rubble heaps showing structural collapse.
        this.set(level, box, cx - 3, groundY, cz - 8, CHISELED);
        this.set(level, box, cx - 3, groundY + 1, cz - 8, CRACKED);
        this.set(level, box, cx - 1, groundY, cz - 8, this.weatheredBrick(random));
        this.set(level, box, cx, groundY, cz - 8, CRACKED);
        this.set(level, box, cx + 1, groundY, cz - 8, CHISELED);
        this.set(level, box, cx + 2, groundY, cz - 8, BRICK_SLAB);

        for (int i = 0; i < 16; i++) {
            int rx = cx + random.nextInt(wallR * 2 - 4) - wallR + 2;
            int rz = cz + random.nextInt(wallR * 2 - 4) - wallR + 2;
            if (Math.abs(rx - cx) <= 2 && rz < cz - 5) {
                continue; // Keep the main north entrance path walkable.
            }
            if (rx <= cx - 9 && Math.abs(rz - cz) <= 6) {
                continue; // Do not bury the bleachers.
            }
            if (rx >= cx + 7 && rz >= cz + 7) {
                continue; // Keep the chest alcove area clear.
            }
            BlockState rubble = random.nextBoolean() ? COBBLE : MOSSY_COBBLE;
            this.set(level, box, rx, groundY, rz,
                    random.nextFloat() < 0.4f ? COBBLE_SLAB : rubble);
        }

        // Cobwebs clinging to ruined wall corners.
        for (int i = 0; i < 7; i++) {
            int wx = cx + (random.nextBoolean() ? wallR - 1 : -wallR + 1);
            int wz = cz + random.nextInt(wallR * 2 - 4) - wallR + 2;
            this.set(level, box, wx, groundY + 1 + random.nextInt(2), wz, WEB);
        }

        // Paper bomb traps guarding the approach to the south-east vault alcove.
        int[][] traps = {{2, 5}, {4, 6}, {6, 8}, {8, 7}};
        for (int[] trap : traps) {
            int tx = cx + trap[0];
            int tz = cz + trap[1];
            this.set(level, box, tx, groundY - 1, tz, COBBLE);
            this.set(level, box, tx, groundY, tz, this.paperBomb());
        }

        int chestX = cx + 10;
        int chestZ = cz + 10;
        this.buildChestAlcove(level, box, random, chestX, groundY, chestZ);
    }

    /** Builds a 3x3 corner watch-post / brazier tower at a corner of the training grounds. */
    private void buildCornerTower(WorldGenLevel level, BoundingBox box, RandomSource random,
                                  int tx, int groundY, int tz, boolean intact) {
        int topY = intact ? 4 : 2;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                boolean center = (dx == 0 && dz == 0);
                int h = center ? topY : topY - (intact ? 0 : random.nextInt(2));
                for (int y = 0; y < h; y++) {
                    this.set(level, box, tx + dx, groundY + y, tz + dz, this.weatheredBrick(random));
                }
            }
        }
        if (intact) {
            this.set(level, box, tx - 1, groundY + topY, tz - 1, CHISELED);
            this.set(level, box, tx + 1, groundY + topY, tz - 1, CHISELED);
            this.set(level, box, tx - 1, groundY + topY, tz + 1, CHISELED);
            this.set(level, box, tx + 1, groundY + topY, tz + 1, CHISELED);
            this.set(level, box, tx, groundY + topY, tz - 1, this.brickStair(Direction.SOUTH, false));
            this.set(level, box, tx, groundY + topY, tz + 1, this.brickStair(Direction.NORTH, false));
            this.set(level, box, tx - 1, groundY + topY, tz, this.brickStair(Direction.EAST, false));
            this.set(level, box, tx + 1, groundY + topY, tz, this.brickStair(Direction.WEST, false));
            this.set(level, box, tx, groundY + topY, tz, CAMPFIRE);
        } else {
            this.set(level, box, tx, groundY + topY, tz, MOSSY_BRICK_SLAB);
        }
    }

    /** Builds a traditional shinobi gate archway at the north entrance of the training grounds. */
    private void buildEntranceArch(WorldGenLevel level, BoundingBox box, RandomSource random,
                                   int cx, int groundY, int gateZ) {
        for (int side : new int[]{-3, 3}) {
            int px = cx + side;
            // Stone base with side buttress stairs.
            for (int dz = -1; dz <= 1; dz++) {
                this.set(level, box, px, groundY, gateZ + dz, this.brickMix(random));
            }
            this.set(level, box, px, groundY + 1, gateZ - 1, this.brickStair(Direction.SOUTH, false));
            this.set(level, box, px, groundY + 1, gateZ + 1, this.brickStair(Direction.NORTH, false));
            this.set(level, box, px, groundY, gateZ, CHISELED);
            this.set(level, box, px, groundY + 1, gateZ, CHISELED);

            // Tall timber gate posts.
            for (int y = 2; y <= 6; y++) {
                this.set(level, box, px, groundY + y, gateZ, DARK_LOG);
            }
        }

        // Lower horizontal tie-beam (nuki) and corbel brackets.
        BlockState beamX = DARK_LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        for (int dx = -4; dx <= 4; dx++) {
            this.set(level, box, cx + dx, groundY + 5, gateZ, beamX);
        }
        this.set(level, box, cx - 2, groundY + 4, gateZ, this.stair(Direction.WEST, true));
        this.set(level, box, cx + 2, groundY + 4, gateZ, this.stair(Direction.EAST, true));
        this.set(level, box, cx - 2, groundY + 3, gateZ, HANGING_LANTERN);
        this.set(level, box, cx + 2, groundY + 3, gateZ, HANGING_LANTERN);
        this.set(level, box, cx, groundY + 6, gateZ, CHISELED);

        // Upper gate lintel and upturned eaves (kasagi).
        for (int dx = -5; dx <= 5; dx++) {
            this.set(level, box, cx + dx, groundY + 7, gateZ,
                    Math.abs(dx) == 5 ? TOP_SLAB : ROOF);
            this.set(level, box, cx + dx, groundY + 7, gateZ - 1,
                    this.stair(Direction.SOUTH, false));
            this.set(level, box, cx + dx, groundY + 7, gateZ + 1,
                    this.stair(Direction.NORTH, false));
            if (Math.abs(dx) <= 4) {
                this.set(level, box, cx + dx, groundY + 8, gateZ, SLAB);
            }
        }
        // Upturned wing tips at the ends of the gate roof, with one slightly weathered side.
        this.set(level, box, cx - 5, groundY + 8, gateZ, SLAB);
        this.set(level, box, cx + 5, groundY + 8, gateZ, AIR);
    }

    /**
     * Builds three-tier spectator bleachers on the west side of the arena, complete with side
     * balustrades and a partially collapsed timber canopy overhead.
     */
    private void buildBleachers(WorldGenLevel level, BoundingBox box, RandomSource random,
                                int cx, int groundY, int cz) {
        for (int dz = -5; dz <= 5; dz++) {
            // Tier 1 (front row at dx = -10, y = 0).
            this.set(level, box, cx - 10, groundY, cz + dz,
                    this.spruceStair(Direction.WEST, false));
            // Tier 2 (middle row at dx = -11, y = 1).
            this.set(level, box, cx - 11, groundY, cz + dz, this.weatheredBrick(random));
            this.set(level, box, cx - 11, groundY + 1, cz + dz,
                    this.spruceStair(Direction.WEST, false));
            // Tier 3 (top row at dx = -12, y = 2).
            this.set(level, box, cx - 12, groundY, cz + dz, this.weatheredBrick(random));
            this.set(level, box, cx - 12, groundY + 1, cz + dz, this.weatheredBrick(random));
            this.set(level, box, cx - 12, groundY + 2, cz + dz,
                    this.spruceStair(Direction.WEST, false));
            // Back ledge along dx = -13.
            for (int y = 0; y <= 2; y++) {
                this.set(level, box, cx - 13, groundY + y, cz + dz, this.weatheredBrick(random));
            }
            this.set(level, box, cx - 13, groundY + 3, cz + dz, BRICK_SLAB);
        }

        // Side stone balustrades and timber canopy posts at dz = -6 and dz = 6.
        for (int sideZ : new int[]{-6, 6}) {
            for (int tier = 0; tier < 3; tier++) {
                int bx = cx - 10 - tier;
                for (int y = 0; y <= tier; y++) {
                    this.set(level, box, bx, groundY + y, cz + sideZ, this.brickMix(random));
                }
                this.set(level, box, bx, groundY + tier + 1, cz + sideZ,
                        this.brickStair(Direction.WEST, false));
            }
            for (int y = 0; y <= 4; y++) {
                this.set(level, box, cx - 13, groundY + y, cz + sideZ, DARK_LOG);
                if (y <= 3) {
                    this.set(level, box, cx - 10, groundY + y, cz + sideZ, DARK_LOG);
                }
            }
        }

        // Intermediate timber posts supporting the canopy roof, with the south-middle one snapped.
        for (int y = 2; y <= 4; y++) {
            this.set(level, box, cx - 13, groundY + y, cz - 2, DARK_LOG);
            this.set(level, box, cx - 13, groundY + y, cz + 2, DARK_LOG);
        }
        for (int y = 1; y <= 3; y++) {
            this.set(level, box, cx - 10, groundY + y, cz - 2, FENCE);
        }
        this.set(level, box, cx - 10, groundY + 1, cz + 2, FENCE);

        // Sloped canopy roof over the bleachers, with a caved-in section on the south end (dz = 2..4).
        for (int dz = -6; dz <= 6; dz++) {
            boolean collapsed = (dz >= 2 && dz <= 4);
            if (!collapsed) {
                this.set(level, box, cx - 13, groundY + 5, cz + dz, ROOF);
                this.set(level, box, cx - 12, groundY + 5, cz + dz,
                        this.stair(Direction.WEST, false));
                this.set(level, box, cx - 11, groundY + 4, cz + dz,
                        this.stair(Direction.WEST, false));
                this.set(level, box, cx - 10, groundY + 4, cz + dz, SLAB);
            } else if (dz == 3) {
                // Fallen roof debris resting on the bleachers below.
                this.set(level, box, cx - 11, groundY + 2, cz + dz, SLAB);
                this.set(level, box, cx - 10, groundY + 1, cz + dz, SLAB);
            }
        }
    }

    /** Places a shinobi training mannequin facing the given direction. */
    private void buildMannequin(WorldGenLevel level, BoundingBox box, int x, int groundY, int z,
                                Direction facing, boolean useTargetBlock) {
        this.set(level, box, x, groundY - 1, z, CHISELED);
        this.set(level, box, x, groundY, z, FENCE);
        this.set(level, box, x, groundY + 1, z, useTargetBlock ? TARGET : HAY);
        this.set(level, box, x, groundY + 2, z,
                PUMPKIN.setValue(CarvedPumpkinBlock.FACING, facing));
        this.set(level, box, x, groundY + 3, z, SLAB);

        Direction left = facing.getClockWise();
        Direction right = facing.getCounterClockWise();
        this.set(level, box, x + left.getStepX(), groundY + 1, z + left.getStepZ(), FENCE);
        this.set(level, box, x + right.getStepX(), groundY + 1, z + right.getStepZ(), FENCE);
    }

    // ------------------------------------------------------------------ abandoned outpost

    /**
     * A timbered shinobi watch-house set in a landscaped compound: a weathered perimeter fence with
     * gate bollards, a covered firewood and supply shed on the west, a target and watch-fire on the
     * east, a stone plinth with corner buttresses, two-tone timber-framed walls, shuttered windows,
     * a covered front porch with a gabled awning, a steep vaulted hipped roof with overhanging eaves
     * and ridge finials, a stone hearth with a chimney stack, and a furnished interior complete with
     * rafters, a war table, and an upper mezzanine loft.
     */
    private void buildOutpost(WorldGenLevel level, BoundingBox box, RandomSource random,
                              int cx, int groundY, int cz) {
        final int hx = 6;                       // house half-width along X
        final int hz = 5;                       // house half-depth along Z
        final int wallTop = groundY + 4;        // top ring-beam of the walls
        final int roofBase = groundY + 5;
        final int yardRadius = 10;

        this.clearAndFloor(level, box, random, cx, groundY, cz, yardRadius);

        // Resurface the outer yard so the house sits in a natural compound with stone paths rather
        // than on an artificial square of solid bricks.
        for (int dx = -yardRadius; dx <= yardRadius; dx++) {
            for (int dz = -yardRadius; dz <= yardRadius; dz++) {
                if (Math.abs(dx) <= hx + 1 && Math.abs(dz) <= hz + 1) {
                    continue;
                }
                int x = cx + dx;
                int z = cz + dz;
                boolean northPath = (dz < -hz - 1 && Math.abs(dx) <= 1);
                boolean sideWalk = (Math.abs(dx) == hx + 2 && Math.abs(dz) <= 2)
                        || (dz == -hz - 2 && Math.abs(dx) <= hx + 1);
                if (northPath) {
                    this.set(level, box, x, groundY - 1, z, this.brickMix(random));
                } else if (sideWalk) {
                    this.set(level, box, x, groundY - 1, z,
                            random.nextBoolean() ? this.stoneMix(random) : GRAVEL);
                } else {
                    float roll = random.nextFloat();
                    BlockState ground = roll < 0.50f ? GRASS_BLOCK
                            : (roll < 0.78f ? COARSE_DIRT
                            : (roll < 0.90f ? PODZOL : MOSSY_COBBLE));
                    this.set(level, box, x, groundY - 1, z, ground);
                }
            }
        }

        // Low compound perimeter fence and corner bollards at radius 10.
        this.buildOutpostYard(level, box, random, cx, groundY, cz, hx, hz, yardRadius);

        // Plinth: stone one block proud of the walls, patterned wood flooring inside.
        for (int dx = -hx - 1; dx <= hx + 1; dx++) {
            for (int dz = -hz - 1; dz <= hz + 1; dz++) {
                boolean outside = Math.abs(dx) > hx || Math.abs(dz) > hz;
                if (outside) {
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, this.stoneMix(random));
                } else {
                    boolean border = Math.abs(dx) == hx - 1 || Math.abs(dz) == hz - 1;
                    this.set(level, box, cx + dx, groundY - 1, cz + dz, border ? PLANKS : SPRUCE);
                }
            }
        }

        // Exterior corner stone buttresses giving the lower walls 3D relief.
        for (int sx : new int[]{-1, 1}) {
            for (int sz : new int[]{-1, 1}) {
                int bxX = cx + sx * (hx + 1);
                int bzX = cz + sz * hz;
                this.set(level, box, bxX, groundY, bzX, this.brickMix(random));
                this.set(level, box, bxX, groundY + 1, bzX,
                        this.brickStair(sx > 0 ? Direction.WEST : Direction.EAST, false));

                int bxZ = cx + sx * hx;
                int bzZ = cz + sz * (hz + 1);
                this.set(level, box, bxZ, groundY, bzZ, this.brickMix(random));
                this.set(level, box, bxZ, groundY + 1, bzZ,
                        this.brickStair(sz > 0 ? Direction.NORTH : Direction.SOUTH, false));
            }
        }

        // Walls: two courses of stone, two of spruce, a horizontal log ring-beam on top, and
        // vertical log posts at the corners and every third block for authentic timber framing.
        BlockState logX = LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        BlockState logZ = LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
        for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
                boolean xEdge = Math.abs(dx) == hx;
                boolean zEdge = Math.abs(dz) == hz;
                if (!xEdge && !zEdge) {
                    continue;
                }
                this.set(level, box, cx + dx, groundY, cz + dz, this.stoneMix(random));
                this.set(level, box, cx + dx, groundY + 1, cz + dz, this.brickMix(random));
                boolean corner = xEdge && zEdge;
                boolean post = corner || (xEdge && dz % 3 == 0) || (zEdge && dx % 3 == 0);
                for (int y = groundY + 2; y < wallTop; y++) {
                    this.set(level, box, cx + dx, y, cz + dz, post ? LOG : SPRUCE);
                }
                BlockState topBeam = corner ? LOG : (zEdge ? logX : logZ);
                this.set(level, box, cx + dx, wallTop, cz + dz, topBeam);
            }
        }

        // Windows with glass blocks, upside-down stair sills, and open spruce trapdoor shutters.
        for (int wx : new int[]{-4, 4}) {
            this.window(level, box, cx + wx, cz - hz, groundY, false);
            this.windowExterior(level, box, cx + wx, groundY, cz - hz, Direction.NORTH);
        }
        for (int wx : new int[]{-4, 0}) {
            this.window(level, box, cx + wx, cz + hz, groundY, false);
            this.windowExterior(level, box, cx + wx, groundY, cz + hz, Direction.SOUTH);
        }
        for (int wz : new int[]{-2, 2}) {
            this.window(level, box, cx - hx, cz + wz, groundY, true);
            this.windowExterior(level, box, cx - hx, groundY, cz + wz, Direction.WEST);
            this.window(level, box, cx + hx, cz + wz, groundY, true);
            this.windowExterior(level, box, cx + hx, groundY, cz + wz, Direction.EAST);
        }

        // Door in the north wall and covered front porch with a gabled awning.
        this.set(level, box, cx, groundY, cz - hz, AIR);
        this.set(level, box, cx, groundY + 1, cz - hz, AIR);
        this.door(level, box, cx, groundY, cz - hz, Direction.NORTH);

        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -hz - 2; dz <= -hz - 1; dz++) {
                this.set(level, box, cx + dx, groundY - 1, cz + dz,
                        Math.abs(dx) == 3 ? CHISELED : this.brickMix(random));
            }
        }
        // Steps leading onto the north porch.
        for (int dx = -1; dx <= 1; dx++) {
            this.set(level, box, cx + dx, groundY - 1, cz - hz - 3,
                    this.brickStair(Direction.SOUTH, false));
        }
        // Porch columns, railings, and gabled porch roof.
        for (int side : new int[]{-3, 3}) {
            int px = cx + side;
            this.set(level, box, px, groundY, cz - hz - 2, LOG);
            this.set(level, box, px, groundY + 1, cz - hz - 2, FENCE);
            this.set(level, box, px, groundY + 2, cz - hz - 2, FENCE);
            this.set(level, box, px, groundY, cz - hz - 1, FENCE);
            this.set(level, box, px, groundY, cz - hz - 3, LANTERN);
        }
        for (int dz = -hz - 2; dz <= -hz - 1; dz++) {
            this.set(level, box, cx - 3, groundY + 3, cz + dz, this.stair(Direction.EAST, false));
            this.set(level, box, cx - 2, groundY + 3, cz + dz, ROOF);
            this.set(level, box, cx - 2, groundY + 4, cz + dz, this.stair(Direction.EAST, false));
            this.set(level, box, cx - 1, groundY + 4, cz + dz, TOP_SLAB);
            this.set(level, box, cx, groundY + 4, cz + dz, logZ);
            this.set(level, box, cx, groundY + 5, cz + dz, SLAB);
            this.set(level, box, cx + 1, groundY + 4, cz + dz, TOP_SLAB);
            this.set(level, box, cx + 2, groundY + 3, cz + dz, ROOF);
            this.set(level, box, cx + 2, groundY + 4, cz + dz, this.stair(Direction.WEST, false));
            this.set(level, box, cx + 3, groundY + 3, cz + dz, this.stair(Direction.WEST, false));
        }
        this.set(level, box, cx, groundY + 3, cz - hz - 2, HANGING_LANTERN);

        // Under-eave corbels around the house perimeter at wallTop.
        for (int dx = -hx; dx <= hx; dx++) {
            if (Math.abs(dx) > 3) {
                this.set(level, box, cx + dx, wallTop, cz - hz - 1,
                        this.stair(Direction.SOUTH, true));
            }
            this.set(level, box, cx + dx, wallTop, cz + hz + 1,
                    this.stair(Direction.NORTH, true));
        }
        for (int dz = -hz; dz <= hz; dz++) {
            this.set(level, box, cx - hx - 1, wallTop, cz + dz,
                    this.stair(Direction.EAST, true));
            this.set(level, box, cx + hx + 1, wallTop, cz + dz,
                    this.stair(Direction.WEST, true));
        }

        // Steep vaulted hipped roof: 6 stepped layers rising to a central ridge beam. Corners of
        // each layer use slabs so they never expose an unrotated stair back.
        for (int layer = 0; layer <= 5; layer++) {
            int rx = hx + 1 - layer;
            int rz = hz + 1 - layer;
            int y = roofBase + layer;
            for (int dx = -rx; dx <= rx; dx++) {
                for (int dz = -rz; dz <= rz; dz++) {
                    int distFromEdge = Math.min(rx - Math.abs(dx), rz - Math.abs(dz));
                    // Leave the interior of the lower layers hollow so the room has a high vaulted
                    // ceiling rather than a solid block of planks.
                    if (layer < 4 && distFromEdge > 1) {
                        continue;
                    }
                    boolean xEdge = Math.abs(dx) == rx;
                    boolean zEdge = Math.abs(dz) == rz;
                    BlockState state;
                    if (xEdge && zEdge) {
                        state = SLAB;
                    } else if (xEdge) {
                        state = this.stair(dx > 0 ? Direction.WEST : Direction.EAST);
                    } else if (zEdge) {
                        state = this.stair(dz > 0 ? Direction.NORTH : Direction.SOUTH);
                    } else {
                        state = ROOF;
                    }
                    this.set(level, box, cx + dx, y, cz + dz, state);
                }
            }
        }
        // Ridge beam and finials at the peak of the roof (roofBase + 5 and roofBase + 6).
        for (int dx = -2; dx <= 2; dx++) {
            this.set(level, box, cx + dx, roofBase + 5, cz, logX);
            this.set(level, box, cx + dx, roofBase + 6, cz, SLAB);
        }
        this.set(level, box, cx - 2, roofBase + 6, cz, this.stair(Direction.WEST, false));
        this.set(level, box, cx + 2, roofBase + 6, cz, this.stair(Direction.EAST, false));

        // Exposed interior ceiling rafters and hanging lanterns.
        for (int rx : new int[]{-3, 0, 3}) {
            for (int dz = -hz + 1; dz <= hz - 1; dz++) {
                this.set(level, box, cx + rx, wallTop, cz + dz, logZ);
            }
        }
        this.set(level, box, cx, wallTop - 1, cz - 1, HANGING_LANTERN);
        this.set(level, box, cx + 3, wallTop - 1, cz + 1, HANGING_LANTERN);

        // Hooded stone fireplace in the south-east corner with a tall chimney rising through the roof.
        this.set(level, box, cx + 4, groundY - 1, cz + hz - 1, COBBLE);
        this.set(level, box, cx + 5, groundY - 1, cz + hz - 1, COBBLE);
        this.set(level, box, cx + 4, groundY, cz + hz - 1, CAMPFIRE);
        this.set(level, box, cx + 5, groundY, cz + hz - 1, CAMPFIRE);
        this.set(level, box, cx + 3, groundY, cz + hz - 1, this.brickMix(random));
        this.set(level, box, cx + 3, groundY + 1, cz + hz - 1, this.brickMix(random));
        this.set(level, box, cx + 4, groundY + 1, cz + hz - 1, AIR);
        this.set(level, box, cx + 5, groundY + 1, cz + hz - 1, AIR);
        // Stone hood over the fire and chimney flue rising above the roof slope.
        this.set(level, box, cx + 4, groundY + 2, cz + hz - 1,
                this.brickStair(Direction.SOUTH, true));
        this.set(level, box, cx + 5, groundY + 2, cz + hz - 1,
                this.brickStair(Direction.SOUTH, true));
        for (int y = groundY + 3; y <= roofBase + 5; y++) {
            this.set(level, box, cx + 5, y, cz + hz - 1, this.stoneMix(random));
            if (y <= roofBase + 4) {
                this.set(level, box, cx + 4, y, cz + hz - 1, this.brickMix(random));
            }
        }
        this.set(level, box, cx + 4, roofBase + 5, cz + hz - 1, BRICK_SLAB);
        this.set(level, box, cx + 5, roofBase + 6, cz + hz - 1, CHISELED);
        this.set(level, box, cx + 5, roofBase + 7, cz + hz - 1, WEB);

        // Interior west mezzanine loft (dx = -5..-3, y = groundY + 3) with ladder access.
        for (int dx = -hx + 1; dx <= -3; dx++) {
            for (int dz = -hz + 1; dz <= hz - 1; dz++) {
                this.set(level, box, cx + dx, groundY + 3, cz + dz,
                        dx == -3 ? logZ : SPRUCE_TOP_SLAB);
            }
        }
        for (int y = 0; y <= 3; y++) {
            this.set(level, box, cx - 3, groundY + y, cz - 2, LOG);
            this.set(level, box, cx - 3, groundY + y, cz + 2, LOG);
            this.set(level, box, cx - 2, groundY + y, cz - 2,
                    Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
        }
        // Sleeping roll and hidden supply barrel on the mezzanine loft.
        this.set(level, box, cx - 5, groundY + 4, cz + 2, WHITE_WOOL);
        this.set(level, box, cx - 5, groundY + 4, cz + 1, RED_WOOL);
        this.barrel(level, box, random, cx - 5, groundY + 4, cz - 3, BARREL_LOOT);

        // Ground-floor interior: entry runner carpet, war table, study shelves, workbenches, and loot.
        for (int dz = -hz + 2; dz <= 1; dz++) {
            this.set(level, box, cx, groundY, cz + dz, dz % 2 == 0 ? RED_CARPET : BROWN_CARPET);
        }
        // Tactical table under the east side.
        this.set(level, box, cx + 2, groundY, cz - 1, FENCE);
        this.set(level, box, cx + 2, groundY + 1, cz - 1, BROWN_CARPET);
        this.set(level, box, cx + 3, groundY, cz - 1, this.spruceStair(Direction.EAST, false));
        this.set(level, box, cx + 1, groundY, cz - 1, this.spruceStair(Direction.WEST, false));

        // Study alcove under the west loft.
        this.set(level, box, cx - 5, groundY, cz + hz - 1, BOOKSHELF);
        this.set(level, box, cx - 4, groundY, cz + hz - 1, BOOKSHELF);
        this.set(level, box, cx - 5, groundY + 1, cz + hz - 1, BOOKSHELF);
        this.set(level, box, cx - 4, groundY + 1, cz + hz - 1, BOOKSHELF);
        this.set(level, box, cx - 5, groundY, cz + hz - 2, BOOKSHELF);
        this.set(level, box, cx - 5, groundY + 1, cz + hz - 2, POTTED_POPPY);

        // Supplies, crafting bench, and the main treasure chest along the back wall.
        this.set(level, box, cx + 2, groundY, cz + hz - 1, CRAFTING);
        this.barrel(level, box, random, cx + 1, groundY, cz + hz - 1, BARREL_LOOT);
        this.barrel(level, box, random, cx - 2, groundY, cz + hz - 1, BARREL_LOOT);
        this.set(level, box, cx - 2, groundY + 1, cz + hz - 1, BARREL);
        this.chest(level, box, random, cx, groundY, cz + hz - 1);
        this.set(level, box, cx + 4, groundY, cz - hz + 1, FLOWER_POT);
        this.set(level, box, cx - 5, groundY + 2, cz - hz + 1, WEB);

        // A paper bomb on the door mat, hidden until someone steps on it.
        this.set(level, box, cx, groundY, cz - hz + 1, this.paperBomb());
    }

    /**
     * Builds the exterior details of the outpost compound: perimeter fence with gate bollards,
     * a covered supply and firewood shed on the west side, and a target/watch post on the east.
     */
    private void buildOutpostYard(WorldGenLevel level, BoundingBox box, RandomSource random,
                                  int cx, int groundY, int cz, int hx, int hz, int yardRadius) {
        // Perimeter fence and corner bollards at yardRadius. The ring is decided first and placed
        // afterwards so every rail knows its neighbours: worldgen never recalculates fence shapes.
        int r = yardRadius;
        int side = 2 * r + 1;
        int[] kind = new int[side * side];       // 0 empty, 1 rail, 2 stone, 3 bush, 4 pillar
        for (int d = -r; d <= r; d++) {
            for (int edge : new int[]{-r, r}) {
                boolean corner = Math.abs(d) == r;
                // North/South edges, the north one leaving the gate open.
                if (!(edge == -r && Math.abs(d) <= 2)) {
                    kind[(d + r) + (edge + r) * side] = this.yardFenceKind(random, corner);
                }
                // West/East edges.
                kind[(edge + r) + (d + r) * side] = this.yardFenceKind(random, corner);
            }
        }
        FenceLine line = new FenceLine();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int cell = kind[(dx + r) + (dz + r) * side];
                if (cell == 1) {
                    line.rail(cx + dx, cz + dz);
                } else if (cell == 2 || cell == 4) {
                    line.anchor(cx + dx, cz + dz);
                }
            }
        }
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int cell = kind[(dx + r) + (dz + r) * side];
                int x = cx + dx;
                int z = cz + dz;
                switch (cell) {
                    case 1 -> this.set(level, box, x, groundY, z, line.state(FENCE, x, z));
                    case 2 -> this.set(level, box, x, groundY, z, this.stoneMix(random));
                    case 3 -> this.set(level, box, x, groundY, z, BUSH_LEAVES);
                    case 4 -> {
                        this.set(level, box, x, groundY, z, this.brickMix(random));
                        this.set(level, box, x, groundY + 1, z, CHISELED);
                    }
                    default -> {
                    }
                }
            }
        }
        // Gate bollards framing the north compound entrance.
        for (int gx : new int[]{-2, 2}) {
            this.set(level, box, cx + gx, groundY, cz - yardRadius, this.brickMix(random));
            this.set(level, box, cx + gx, groundY + 1, cz - yardRadius, CHISELED);
            this.set(level, box, cx + gx, groundY + 2, cz - yardRadius, LANTERN);
        }

        // West yard: covered firewood & supply lean-to shed (dx = -9..-8, dz = -2..2).
        BlockState logZ = LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
        for (int dz = -2; dz <= 2; dz++) {
            this.set(level, box, cx - 9, groundY - 1, cz + dz, COBBLE);
            this.set(level, box, cx - 8, groundY - 1, cz + dz, COBBLE);
            this.set(level, box, cx - 9, groundY + 3, cz + dz, SPRUCE_SLAB);
            this.set(level, box, cx - 8, groundY + 3, cz + dz, SPRUCE_TOP_SLAB);
        }
        for (int sz : new int[]{-2, 2}) {
            for (int y = 0; y <= 2; y++) {
                this.set(level, box, cx - 9, groundY + y, cz + sz, SPRUCE_FENCE);
            }
        }
        this.set(level, box, cx - 9, groundY, cz - 1, logZ);
        this.set(level, box, cx - 9, groundY, cz, logZ);
        this.set(level, box, cx - 9, groundY + 1, cz - 1, logZ);
        this.set(level, box, cx - 9, groundY, cz + 1, HAY);
        this.set(level, box, cx - 8, groundY, cz + 1, HAY);
        this.set(level, box, cx - 9, groundY + 1, cz + 1, HAY);
        this.barrel(level, box, random, cx - hx - 1, groundY, cz - hz + 1, BARREL_LOOT);
        this.set(level, box, cx - hx - 1, groundY + 1, cz - hz + 1, BARREL);

        // East yard: shinobi target dummy, supply crates, and outdoor watch campfire.
        this.buildMannequin(level, box, cx + 9, groundY, cz - 2, Direction.WEST, true);
        this.barrel(level, box, random, cx + hx + 1, groundY, cz - hz + 1, BARREL_LOOT);
        this.set(level, box, cx + hx + 1, groundY, cz - hz + 2, BARREL);
        this.set(level, box, cx + 8, groundY - 1, cz + 3, COBBLE);
        this.set(level, box, cx + 8, groundY, cz + 3, CAMPFIRE);
        this.set(level, box, cx + 8, groundY, cz + 2, logZ);
        this.set(level, box, cx + 9, groundY, cz + 3, this.spruceStair(Direction.EAST, false));
    }

    /** Chooses what the weathered perimeter ring shows in one cell: nothing, a rail, a stone, a bush, or a pillar at the corners. */
    private int yardFenceKind(RandomSource random, boolean corner) {
        if (corner) {
            return 4;
        }
        float roll = random.nextFloat();
        if (roll < 0.45f) {
            return 1;
        }
        if (roll < 0.65f) {
            return 2;
        }
        if (roll < 0.80f) {
            return 3;
        }
        return 0;
    }

    /** A two-block window; the frame is the timbering already in the wall. */
    private void window(WorldGenLevel level, BoundingBox box, int x, int z, int groundY,
                        boolean alongX) {
        this.set(level, box, x, groundY + 2, z, GLASS_BLOCK);
        this.set(level, box, x, groundY + 3, z, GLASS_BLOCK);
        if (alongX) {
            this.set(level, box, x, groundY + 1, z, BRICKS);
            this.set(level, box, x, groundY + 4, z,
                    LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        } else {
            this.set(level, box, x, groundY + 1, z, this.brickMixForSill());
            this.set(level, box, x, groundY + 4, z,
                    LOG.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        }
    }

    /** Adds an exterior stone sill and open spruce trapdoor shutters outside a window. */
    private void windowExterior(WorldGenLevel level, BoundingBox box, int x, int groundY, int z,
                                Direction outward) {
        int ox = x + outward.getStepX();
        int oz = z + outward.getStepZ();
        this.set(level, box, ox, groundY + 1, oz, this.brickStair(outward.getOpposite(), true));

        BlockState shutter = Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.FACING, outward)
                .setValue(TrapDoorBlock.OPEN, Boolean.TRUE)
                .setValue(TrapDoorBlock.HALF, Half.BOTTOM);
        Direction left = outward.getClockWise();
        Direction right = outward.getCounterClockWise();
        for (int dy = 2; dy <= 3; dy++) {
            this.set(level, box, ox + left.getStepX(), groundY + dy, oz + left.getStepZ(), shutter);
            this.set(level, box, ox + right.getStepX(), groundY + dy, oz + right.getStepZ(), shutter);
        }
    }

    private BlockState brickMixForSill() {
        return BRICKS;
    }

    private BlockState stair(Direction facing) {
        return this.stair(facing, false);
    }

    private BlockState stair(Direction facing, boolean upsideDown) {
        return Blocks.DARK_OAK_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, facing)
                .setValue(StairBlock.HALF, upsideDown ? Half.TOP : Half.BOTTOM);
    }

    private BlockState spruceStair(Direction facing, boolean upsideDown) {
        return Blocks.SPRUCE_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, facing)
                .setValue(StairBlock.HALF, upsideDown ? Half.TOP : Half.BOTTOM);
    }

    private BlockState brickStair(Direction facing, boolean upsideDown) {
        return Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, facing)
                .setValue(StairBlock.HALF, upsideDown ? Half.TOP : Half.BOTTOM);
    }

    private void door(WorldGenLevel level, BoundingBox box, int x, int y, int z, Direction facing) {
        var lower = Blocks.DARK_OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, facing)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)
                .setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
        var upper = lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        this.set(level, box, x, y, z, lower);
        this.set(level, box, x, y + 1, z, upper);
    }

    private BlockState stoneMix(RandomSource random) {
        float roll = random.nextFloat();
        if (roll < 0.25f) {
            return MOSSY_COBBLE;
        }
        if (roll < 0.45f) {
            return BRICKS;
        }
        return COBBLE;
    }

    private BlockState brickMix(RandomSource random) {
        float roll = random.nextFloat();
        if (roll < 0.30f) {
            return MOSSY;
        }
        if (roll < 0.50f) {
            return CRACKED;
        }
        return BRICKS;
    }

    private void barrel(WorldGenLevel level, BoundingBox box, RandomSource random,
                        int x, int y, int z, ResourceLocation loot) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!box.isInside(pos)) {
            return;
        }
        level.setBlock(pos, Blocks.BARREL.defaultBlockState()
                .setValue(BarrelBlock.FACING, Direction.UP), 2);
        if (level.getBlockEntity(pos) instanceof BarrelBlockEntity entity) {
            entity.setLootTable(loot, random.nextLong());
        }
    }

    // ------------------------------------------------------------------ shared helpers

    private void clearAndFloor(WorldGenLevel level, BoundingBox box, RandomSource random,
                               int cx, int groundY, int cz, int radius) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                this.set(level, box, x, groundY - 2, z, COBBLE);
                BlockState floor = this.weatheredBrick(random);
                this.set(level, box, x, groundY - 1, z, floor);
                // The anchor follows the low ground under the middle of the ruin, so on a slope the
                // yard can sit a few blocks above the terrain further out; fill the space under it
                // instead of leaving a hollow.
                this.fillBelow(level, box, x, groundY - 3, z);
                for (int dy = 0; dy < 10; dy++) {
                    this.set(level, box, x, groundY + dy, z, AIR);
                }
            }
        }
    }

    /** Fills air under a floor block with cobblestone down to the first solid block. */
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

    /**
     * Builds a partially collapsed stone shrine / vault alcove around the treasure chest, open on
     * the north and west sides facing the courtyard.
     */
    private void buildChestAlcove(WorldGenLevel level, BoundingBox box, RandomSource random,
                                  int x, int groundY, int z) {
        // Raised stone-brick dais under the vault.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                this.set(level, box, x + dx, groundY - 1, z + dz,
                        (Math.abs(dx) == 2 || Math.abs(dz) == 2) ? this.brickMix(random) : CHISELED);
            }
        }

        // Back (south and east) walls and corner pillars.
        for (int d = -2; d <= 2; d++) {
            for (int y = 0; y < 3; y++) {
                this.set(level, box, x + d, groundY + y, z + 2, this.weatheredBrick(random));
                this.set(level, box, x + 2, groundY + y, z + d, this.weatheredBrick(random));
            }
        }
        // Front-left and front-right corner pillars with chiseled capitals.
        for (int y = 0; y < 3; y++) {
            this.set(level, box, x - 2, groundY + y, z + 2, this.brickMix(random));
            this.set(level, box, x + 2, groundY + y, z - 2, this.brickMix(random));
            if (y < 2) {
                this.set(level, box, x - 2, groundY + y, z - 2, this.brickMix(random));
            }
        }
        this.set(level, box, x - 2, groundY + 2, z - 2, CHISELED);
        this.set(level, box, x - 2, groundY + 3, z + 2, CHISELED);
        this.set(level, box, x + 2, groundY + 3, z - 2, CHISELED);

        // Partially collapsed vaulted roof of stone-brick stairs and slabs.
        for (int dx = -1; dx <= 2; dx++) {
            for (int dz = -1; dz <= 2; dz++) {
                if (dx == -1 && dz == -1) {
                    continue; // Caved-in front corner.
                }
                BlockState roofBlock = (dx == 2 || dz == 2) ? this.weatheredBrick(random) : BRICK_SLAB;
                this.set(level, box, x + dx, groundY + 3, z + dz, roofBlock);
            }
        }
        this.set(level, box, x + 1, groundY + 2, z + 1, WEB);
        this.set(level, box, x, groundY - 1, z, CHISELED);
        this.chest(level, box, random, x, groundY, z);
    }

    private BlockState weatheredBrick(RandomSource random) {
        float roll = random.nextFloat();
        if (roll < 0.18f) {
            return CRACKED;
        }
        if (roll < 0.32f) {
            return MOSSY;
        }
        return BRICKS;
    }

    /** A paper bomb lying flat on the floor, hidden until someone steps on it. */
    private BlockState paperBomb() {
        return NarutoBlocks.PAPER_BOMB.get().defaultBlockState()
                .setValue(PaperBombBlock.FACE, AttachFace.FLOOR)
                .setValue(PaperBombBlock.FACING, Direction.NORTH)
                .setValue(PaperBombBlock.HIDDEN, Boolean.TRUE);
    }

    private BlockState stateAt(WorldGenLevel level, BoundingBox box, int x, int y, int z) {
        return box.isInside(x, y, z)
                ? level.getBlockState(new BlockPos(x, y, z))
                : AIR;
    }

    private void set(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        if (!box.isInside(x, y, z)) {
            return;
        }
        level.setBlock(new BlockPos(x, y, z), state, 2);
    }

    private void chest(WorldGenLevel level, BoundingBox box, RandomSource random,
                       int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!box.isInside(pos)) {
            return;
        }
        level.setBlock(pos, Blocks.CHEST.defaultBlockState()
                .setValue(ChestBlock.FACING, Direction.NORTH), 2);
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            chest.setLootTable(LOOT, random.nextLong());
        }
    }
}
