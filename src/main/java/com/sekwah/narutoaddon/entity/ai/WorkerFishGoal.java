package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import com.sekwah.narutoaddon.util.ToolKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * The fishing shift of a worker clone: it finds open water near its post, casts the rod it was handed
 * and pulls in what the water gives.
 *
 * <p>It does not imitate the minigame - a copy has no player to watch a bobber - it simply fishes the
 * way the game resolves a catch: after a cast of a few seconds the ordinary fishing loot table is
 * rolled at the water block, with the rod as the tool, and the catch goes wherever a worker's take
 * goes (the caster's supply chest once it is learned, the ground where it fell until then). That
 * keeps every fishing change - the vanilla fish, the pack's fish, the scrolls and gear added to the
 * table - in front of one shared roll instead of a second, private list.</p>
 *
 * <p>Only a worker summoned with a fishing rod in hand takes this shift, and only while that rod is
 * still in its hand: a broken rod ends the shift, exactly as a broken axe ends the woodcutting one.</p>
 */
public class WorkerFishGoal extends Goal {

    /** How far from itself a worker looks for open water. */
    private static final int SEARCH_RADIUS = 12;

    /** How close to the water the worker has to stand for a cast to count. */
    private static final double CAST_RANGE_SQR = 16.0d;

    /** Shortest and longest cast, in ticks: a real fishing rod takes a few seconds too. */
    private static final int CAST_MIN_TICKS = 100;
    private static final int CAST_MAX_TICKS = 240;

    /** How often a worker with no water in sight looks again. */
    private static final int SEARCH_COOLDOWN = 40;

    /** How long the worker stays with one water block before looking for another. */
    private static final int SPOT_PATIENCE = 1200;

    private final ShadowCloneEntity worker;

    private BlockPos water;
    private BlockPos stand;
    private int castTicks;
    private int spotTicks;
    private int cooldown;

    public WorkerFishGoal(ShadowCloneEntity worker) {
        this.worker = worker;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (this.worker.level().isClientSide || !this.worker.isWorker()
                || this.worker.getWorkerJob() != WorkerJob.FISH) {
            return false;
        }
        if (this.worker.getTarget() != null) {
            // Something is on top of the worker: the shift waits for the fight, like every other job.
            return false;
        }
        if (!this.hasRod()) {
            return false;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        if (this.water != null && this.isFishable(this.water) && this.stand != null) {
            return true;
        }
        return this.findSpot();
    }

    @Override
    public boolean canContinueToUse() {
        return this.hasRod() && this.worker.getTarget() == null
                && this.water != null && this.isFishable(this.water);
    }

    @Override
    public void start() {
        this.castTicks = this.rollCast();
        this.spotTicks = SPOT_PATIENCE;
        if (this.stand != null) {
            this.worker.getNavigation().moveTo(this.stand.getX() + 0.5d, this.stand.getY(),
                    this.stand.getZ() + 0.5d, 1.0d);
        }
    }

    @Override
    public void stop() {
        this.worker.getNavigation().stop();
        this.worker.setFishingCast(false);
        this.water = null;
        this.stand = null;
        this.cooldown = SEARCH_COOLDOWN;
    }

    @Override
    public void tick() {
        if (this.water == null) {
            this.worker.setFishingCast(false);
            return;
        }
        this.worker.getLookControl().setLookAt(Vec3.atCenterOf(this.water));
        if (--this.spotTicks <= 0) {
            // This pond is not producing: look for another one.
            this.worker.setFishingCast(false);
            this.water = null;
            this.stand = null;
            this.cooldown = SEARCH_COOLDOWN;
            return;
        }
        if (this.worker.distanceToSqr(Vec3.atCenterOf(this.water)) > CAST_RANGE_SQR) {
            this.worker.setFishingCast(false);
            if (this.worker.getNavigation().isDone() && this.stand != null) {
                this.worker.getNavigation().moveTo(this.stand.getX() + 0.5d, this.stand.getY(),
                        this.stand.getZ() + 0.5d, 1.0d);
            }
            return;
        }

        // Reaching the shore is the cast: the arm goes forward, the line is drawn, and the bobber
        // sits on the water until the pull. A clone that used to stand still now visibly fishes.
        if (!this.worker.isFishingCast()) {
            this.castTicks = this.rollCast();
            this.worker.setFishingCast(true);
            this.worker.level().playSound(null, this.worker.blockPosition(),
                    SoundEvents.FISHING_BOBBER_THROW, SoundSource.NEUTRAL, 0.5f, 0.9f);
            this.drawLine();
        }
        if (this.worker.tickCount % 3 == 0) {
            this.drawLine();
        }
        if (this.worker.tickCount % 10 == 0 && this.worker.level() instanceof ServerLevel level) {
            Vec3 bobber = Vec3.atCenterOf(this.water).add(0.0d, 0.35d, 0.0d);
            level.sendParticles(ParticleTypes.FISHING, bobber.x, bobber.y, bobber.z,
                    2, 0.08d, 0.02d, 0.08d, 0.005d);
        }
        if (--this.castTicks > 0) {
            return;
        }
        if (this.worker.level() instanceof ServerLevel level) {
            this.catchFish(level);
        }
        this.castTicks = this.rollCast();
    }

    /** Draws the taut line from the rod tip to the bobber, so a still clone visibly has a cast out. */
    private void drawLine() {
        if (this.water == null || !(this.worker.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 start = this.worker.getEyePosition()
                .add(this.worker.getViewVector(1.0f).scale(0.45d))
                .add(0.0d, -0.15d, 0.0d);
        Vec3 end = Vec3.atCenterOf(this.water).add(0.0d, 0.35d, 0.0d);
        Vec3 delta = end.subtract(start);
        int steps = Math.max(4, (int) Math.min(16, delta.length() * 2.0d));
        for (int step = 1; step <= steps; step++) {
            Vec3 point = start.add(delta.scale(step / (double) steps));
            level.sendParticles(ParticleTypes.FISHING, point.x, point.y, point.z,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
    }

    /** Rolls the catch at the water block and hands it where a worker's take goes. */
    private void catchFish(ServerLevel level) {
        ItemStack rod = this.worker.getMainHandItem();
        Player owner = this.worker.getOwner();
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(this.water))
                .withParameter(LootContextParams.TOOL, rod)
                .withParameter(LootContextParams.THIS_ENTITY, this.worker)
                .withParameter(LootContextParams.KILLER_ENTITY, owner != null ? owner : this.worker)
                .withLuck(0.0f)
                .create(LootContextParamSets.FISHING);
        LootTable table = level.getServer().getLootData().getLootTable(BuiltInLootTables.FISHING);
        for (ItemStack caught : table.getRandomItems(params)) {
            this.worker.collect(caught, this.water);
        }

        // The splash a real rod makes, and the wear a real rod takes.
        Vec3 splash = Vec3.atCenterOf(this.water).add(0.0d, 0.35d, 0.0d);
        level.sendParticles(ParticleTypes.FISHING, splash.x, splash.y, splash.z,
                8, 0.25d, 0.1d, 0.25d, 0.01d);
        level.sendParticles(ParticleTypes.BUBBLE, splash.x, splash.y, splash.z,
                4, 0.2d, 0.05d, 0.2d, 0.01d);
        level.playSound(null, this.water, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL,
                0.4f, 0.9f + this.worker.getRandom().nextFloat() * 0.3f);
        level.playSound(null, this.water, SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.NEUTRAL,
                0.35f, 0.9f + this.worker.getRandom().nextFloat() * 0.2f);
        rod.hurtAndBreak(1, this.worker, entity -> { });
    }

    private int rollCast() {
        return CAST_MIN_TICKS + this.worker.getRandom().nextInt(CAST_MAX_TICKS - CAST_MIN_TICKS + 1);
    }

    private boolean hasRod() {
        return !this.worker.getMainHandItem().isEmpty()
                && ToolKind.isFishingRod(this.worker.getMainHandItem());
    }

    /**
     * Finds open water with a shore a clone can stand on and casts at it. Source water with air above
     * is preferred, so a worker does not try to fish a waterfall or a single flowing block.
     */
    private boolean findSpot() {
        Level level = this.worker.level();
        BlockPos here = this.worker.blockPosition();
        BlockPos bestWater = null;
        BlockPos bestStand = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-SEARCH_RADIUS, -3, -SEARCH_RADIUS),
                here.offset(SEARCH_RADIUS, 3, SEARCH_RADIUS))) {
            if (!this.isFishable(pos)) {
                continue;
            }
            BlockPos stand = this.shoreOf(pos);
            if (stand == null) {
                continue;
            }
            double distance = this.worker.distanceToSqr(Vec3.atCenterOf(stand));
            if (distance < bestDistance) {
                bestDistance = distance;
                bestWater = pos.immutable();
                bestStand = stand;
            }
        }
        if (bestWater == null) {
            this.cooldown = SEARCH_COOLDOWN;
            return false;
        }
        this.water = bestWater;
        this.stand = bestStand;
        this.castTicks = this.rollCast();
        this.spotTicks = SPOT_PATIENCE;
        this.worker.getNavigation().moveTo(bestStand.getX() + 0.5d, bestStand.getY(),
                bestStand.getZ() + 0.5d, 1.0d);
        return true;
    }

    /** @return whether the block is water a rod could be cast into. */
    private boolean isFishable(BlockPos pos) {
        Level level = this.worker.level();
        BlockState state = level.getBlockState(pos);
        FluidState fluid = state.getFluidState();
        if (!state.is(Blocks.WATER) || !fluid.isSource() || !state.getCollisionShape(level, pos).isEmpty()) {
            return false;
        }
        return level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    /** @return a spot beside the water a clone can stand on, or null when the shore is a wall. */
    private BlockPos shoreOf(BlockPos water) {
        Level level = this.worker.level();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos candidate = water.relative(dir);
            if (!level.getBlockState(candidate).getCollisionShape(level, candidate).isEmpty()) {
                continue;
            }
            if (!level.getBlockState(candidate.above()).getCollisionShape(level, candidate.above()).isEmpty()) {
                continue;
            }
            if (!level.getBlockState(candidate.below()).isFaceSturdy(level, candidate.below(), Direction.UP)) {
                continue;
            }
            return candidate.immutable();
        }
        return null;
    }
}
