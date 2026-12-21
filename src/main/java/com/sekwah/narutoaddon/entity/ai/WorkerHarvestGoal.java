package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The hoe shift of a worker clone: it walks the fields around itself, reaps ripe crops and plants a
 * fresh seed back into the soil.
 *
 * <p>Supported crops are the vanilla {@link CropBlock} family (wheat, carrots, potatoes, beetroot,
 * torchflower), nether wart, pitcher crops and cocoa pods. The drops go into the clone's bag, which
 * it hands to its caster when it pops (see {@code ShadowCloneEntity#releaseLoot()}). Crops are only
 * taken when the hoe is still in the worker's hand and the block is actually in line of sight, so a
 * farmhand cannot strip a field through a wall from the cellar below.</p>
 *
 * <p>When nothing is ripe yet the farmhand patrols its field - walking between crops and farmland
 * around its post - instead of wandering off at random, so it notices the next crop the moment it
 * ripens.</p>
 */
public class WorkerHarvestGoal extends WorkerBlockGoal {

    /** A farmhand looks a little wider than a miner's default patch: a field is wider than a hole. */
    private static final int FARM_SEARCH_RADIUS = 12;

    /** How far around itself a farmhand looks for a field to patrol when nothing is ripe. */
    private static final int FIELD_PATROL_RADIUS = 10;

    /** How far from the summoning post a farmhand may drift while patrolling its field. */
    private static final double HOME_FIELD_DISTANCE_SQR = 20.0d * 20.0d;

    /** Ticks between checks for a thematic technique (watering or growth) waiting to be cast. */
    private static final int THEME_CHECK_INTERVAL = 10;

    /** Next tick the farmer's watering cast may run again. */
    private int nextWateringTick;

    /** Next tick the farmer's growth cast may run again. */
    private int nextGrowthTick;

    /** Throttles the farmland/crop scan for the thematic casts. */
    private int nextThemeCheckTick;

    public WorkerHarvestGoal(ShadowCloneEntity worker) {
        super(worker);
    }

    @Override
    public boolean canUse() {
        // The farmhand may be idle between ripe crops; its thematic techniques still need to run
        // while it patrols or waits, so they are attempted from both the inactive and active paths.
        this.attemptThemeTechniques();
        return super.canUse();
    }

    @Override
    public void tick() {
        super.tick();
        this.attemptThemeTechniques();
    }

    /**
     * Uses the farmer's thematic techniques on its own initiative when the caster has unlocked them:
     * Watering wetens dry farmland around the worker first, then Wood Release: Growth pushes the
     * field crops around it forward. Both pay from the clone's own chakra pool and respect the
     * player technique cooldowns, reduced by the caster's mastery and skills.
     */
    private void attemptThemeTechniques() {
        if (this.worker.level().isClientSide || !this.worker.isWorker()
                || this.worker.getWorkerJob() != WorkerJob.FARM) {
            return;
        }
        if (this.worker.getTarget() != null || !this.hasRequiredTool()) {
            return;
        }
        int now = this.worker.tickCount;
        if (now < this.nextThemeCheckTick) {
            return;
        }
        this.nextThemeCheckTick = now + THEME_CHECK_INTERVAL;
        if (!(this.worker.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData data = WorkerTechniques.casterData(this.worker);
        if (data == null) {
            return;
        }
        if (now >= this.nextWateringTick) {
            WorkerTechniques.Result result = WorkerTechniques.castWatering(level, this.worker, data);
            if (result == WorkerTechniques.Result.CAST) {
                this.nextWateringTick = now + WorkerTechniques.wateringCooldown(data);
                return;
            }
            if (result == WorkerTechniques.Result.NO_CHAKRA) {
                this.nextWateringTick = now + 40;
            }
        }
        if (now >= this.nextGrowthTick) {
            WorkerTechniques.Result result = WorkerTechniques.castGrowth(level, this.worker, data);
            if (result == WorkerTechniques.Result.CAST) {
                this.nextGrowthTick = now + WorkerTechniques.growthCooldown(data);
            } else if (result == WorkerTechniques.Result.NO_CHAKRA) {
                this.nextGrowthTick = now + 40;
            }
        }
    }

    @Override
    protected WorkerJob job() {
        return WorkerJob.FARM;
    }

    @Override
    protected boolean hasRequiredTool() {
        return this.worker.getMainHandItem().getItem() instanceof HoeItem;
    }

    @Override
    protected int searchRadius() {
        return FARM_SEARCH_RADIUS;
    }

    @Override
    protected boolean matches(BlockState state) {
        if (!this.matchesPreferredSeed(state)) {
            return false;
        }
        if (state.getBlock() instanceof CropBlock crop) {
            return crop.isMaxAge(state);
        }
        if (state.getBlock() instanceof NetherWartBlock) {
            return state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
        }
        if (state.getBlock() instanceof CocoaBlock) {
            return state.getValue(CocoaBlock.AGE) >= CocoaBlock.MAX_AGE;
        }
        if (state.getBlock() instanceof PitcherCropBlock) {
            return state.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.LOWER
                    && state.getValue(PitcherCropBlock.AGE) >= PitcherCropBlock.MAX_AGE;
        }
        return state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN);
    }

    /** Whether a melon/pumpkin block really belongs to a mature stem beside it (not a placed decoration). */
    private boolean hasMatureStem(Level level, BlockPos pos, boolean melon) {
        Block stem = melon ? Blocks.MELON_STEM : Blocks.PUMPKIN_STEM;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockState neighbour = level.getBlockState(pos.relative(dir));
            if (neighbour.is(stem) && neighbour.hasProperty(StemBlock.AGE)
                    && neighbour.getValue(StemBlock.AGE) >= StemBlock.MAX_AGE) {
                return true;
            }
        }
        return false;
    }

    /**
     * When the caster held a seed or plant at summon, the farmhand only works that same crop
     * family. An empty seed leaves the farmhand free to work every supported crop.
     */
    private boolean matchesPreferredSeed(BlockState state) {
        ItemStack seed = this.worker.getWorkerSeed();
        if (seed.isEmpty()) {
            return true;
        }
        Block expected = seedCropBlock(seed);
        return expected != null && state.getBlock() == expected;
    }

    private static Block seedCropBlock(ItemStack seed) {
        Item item = seed.getItem();
        if (item == Items.WHEAT_SEEDS) {
            return Blocks.WHEAT;
        }
        if (item == Items.BEETROOT_SEEDS) {
            return Blocks.BEETROOTS;
        }
        if (item == Items.MELON_SEEDS) {
            return Blocks.MELON;
        }
        if (item == Items.PUMPKIN_SEEDS) {
            return Blocks.PUMPKIN;
        }
        if (item == Items.CARROT) {
            return Blocks.CARROTS;
        }
        if (item == Items.POTATO) {
            return Blocks.POTATOES;
        }
        if (item == Items.TORCHFLOWER_SEEDS) {
            return Blocks.TORCHFLOWER_CROP;
        }
        if (item == Items.PITCHER_POD) {
            return Blocks.PITCHER_CROP;
        }
        if (item == Items.NETHER_WART) {
            return Blocks.NETHER_WART;
        }
        if (item == Items.COCOA_BEANS) {
            return Blocks.COCOA;
        }
        if (item instanceof ItemNameBlockItem blockItem) {
            return blockItem.getBlock();
        }
        return null;
    }

    /**
     * Only a crop the worker can actually see is taken. The ray is tested against colliders, so
     * empty-collision crops are a clean miss while a wall, floor or ceiling before the target stops
     * the harvest; a hit on the crop itself (pitcher/cocoa has a collider) is fine.
     */
    @Override
    protected boolean isTargetAllowed(BlockPos pos) {
        Level level = this.worker.level();
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN)) {
            if (!this.hasMatureStem(level, pos, state.is(Blocks.MELON))) {
                return false;
            }
        }
        Vec3 eye = this.worker.getEyePosition();
        Vec3 target = Vec3.atCenterOf(pos);
        BlockHitResult hit = level.clip(new ClipContext(eye, target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.worker));
        if (hit.getType() == HitResult.Type.MISS) {
            return true;
        }
        return hit.getBlockPos().equals(pos) || hit.getBlockPos().equals(pos.above());
    }

    @Override
    protected List<BlockPos> plan(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!this.matches(state)) {
            return List.of();
        }
        if ((state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN))
                && !this.hasMatureStem(level, pos, state.is(Blocks.MELON))) {
            return List.of();
        }
        return List.of(pos.immutable());
    }

    /**
     * Takes the ripe crop, collects its drops and replants it at age zero so the field keeps
     * producing instead of being stripped bare. Pitcher crops are two blocks tall: the upper half is
     * removed without a second harvest and the lower half is replanted as a fresh sprout.
     */
    @Override
    protected void take(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!this.matches(state)) {
            return;
        }
        boolean fruit = state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN);
        if (fruit && !this.hasMatureStem(level, pos, state.is(Blocks.MELON))) {
            return;
        }
        // Reaping wears the hoe down just like chopping wears the axe; a broken hoe ends the shift.
        ItemStack hoe = this.worker.getMainHandItem();
        if (!hoe.isEmpty()) {
            hoe.hurtAndBreak(1, this.worker, entity -> { });
        }
        if (fruit) {
            // Pick the melon/pumpkin and leave the stem in place so it grows another fruit.
            this.collectDrops(level, pos, state);
            level.destroyBlock(pos, false);
        } else if (state.getBlock() instanceof CropBlock crop) {
            this.collectDrops(level, pos, state);
            level.destroyBlock(pos, false);
            BlockState replanted = crop.getStateForAge(0);
            if (replanted.canSurvive(level, pos)) {
                level.setBlock(pos, replanted, 3);
            }
        } else if (state.getBlock() instanceof NetherWartBlock) {
            this.collectDrops(level, pos, state);
            level.destroyBlock(pos, false);
            BlockState replanted = state.setValue(NetherWartBlock.AGE, 0);
            if (replanted.canSurvive(level, pos)) {
                level.setBlock(pos, replanted, 3);
            }
        } else if (state.getBlock() instanceof CocoaBlock) {
            this.collectDrops(level, pos, state);
            level.destroyBlock(pos, false);
            BlockState replanted = state.setValue(CocoaBlock.AGE, 0);
            if (replanted.canSurvive(level, pos)) {
                level.setBlock(pos, replanted, 3);
            }
        } else if (state.getBlock() instanceof PitcherCropBlock) {
            this.collectDrops(level, pos, state);
            BlockPos upper = pos.above();
            BlockState upperState = level.getBlockState(upper);
            if (upperState.getBlock() == state.getBlock()
                    && upperState.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.UPPER) {
                level.destroyBlock(upper, false);
            }
            level.destroyBlock(pos, false);
            BlockState replanted = state.getBlock().defaultBlockState();
            if (replanted.canSurvive(level, pos)) {
                level.setBlock(pos, replanted, 3);
            }
        }
    }

    private void collectDrops(ServerLevel level, BlockPos pos, BlockState state) {
        for (ItemStack drop : Block.getDrops(state, level, pos, null, this.worker, ItemStack.EMPTY)) {
            this.worker.collect(drop, pos);
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
    }

    /**
     * When nothing is ripe, stay with the field: look for farmland or growing crops near the worker
     * (or near the post if it has drifted) and walk to a standable block among them. Only when there
     * is no field at all does it fall back to the base goal's random exploration.
     */
    @Override
    protected BlockPos findRoam() {
        Level level = this.worker.level();
        BlockPos here = this.worker.blockPosition();
        BlockPos home = this.worker.getWorkerHome();
        BlockPos center = home != null && here.distSqr(home) > HOME_FIELD_DISTANCE_SQR ? home : here;
        List<BlockPos> fieldSpots = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-FIELD_PATROL_RADIUS, -2, -FIELD_PATROL_RADIUS),
                center.offset(FIELD_PATROL_RADIUS, 2, FIELD_PATROL_RADIUS))) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.CROPS) && !state.is(net.minecraft.world.level.block.Blocks.FARMLAND)
                    && !(state.getBlock() instanceof CocoaBlock)
                    && !(state.getBlock() instanceof NetherWartBlock)
                    && !(state.getBlock() instanceof PitcherCropBlock)
                    && !(state.getBlock() instanceof StemBlock)
                    && !state.is(Blocks.MELON) && !state.is(Blocks.PUMPKIN)) {
                continue;
            }
            BlockPos spot = this.fieldStandNear(level, pos);
            if (spot != null) {
                fieldSpots.add(spot);
            }
        }
        if (!fieldSpots.isEmpty()) {
            return fieldSpots.get(this.worker.getRandom().nextInt(fieldSpots.size()));
        }
        return this.findRandomStand(center, 8);
    }

    /** A spot beside or on a field block the farmhand can stand on, or null. */
    private BlockPos fieldStandNear(Level level, BlockPos fieldBlock) {
        // A crop itself is standable by the base definition (empty collision, farmland below), which
        // lets the worker walk along the row; farmland is solid, so the air right above it is the
        // spot to stand on. Neighbours are checked as a fallback.
        if (this.isStandable(fieldBlock)) {
            return fieldBlock.immutable();
        }
        BlockPos above = fieldBlock.above();
        if (this.isStandable(above)) {
            return above.immutable();
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos neighbour = fieldBlock.relative(dir);
            if (this.isStandable(neighbour)) {
                return neighbour.immutable();
            }
        }
        return null;
    }
}
