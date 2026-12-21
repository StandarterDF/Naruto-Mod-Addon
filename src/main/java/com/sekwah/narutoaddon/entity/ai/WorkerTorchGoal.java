package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A worker's habit of lighting its own way: when the spot it is working in is dark and it is
 * carrying torches, it plants one nearby and carries on.
 *
 * <p>The torches are copied from the caster when the shift starts (see
 * {@code ShadowCloneEntity#copyWorkerTorches}), so a worker sent down a mine with a stack of them
 * leaves a lit trail behind instead of groping about in the black - and a miner that has tunnelled
 * into solid rock lights the tunnel it just opened.</p>
 *
 * <p>For the non-lumberjack shifts the placement is a little more careful than dropping a torch in
 * the worker's own feet: it looks for a wall to mount a wall torch on around its feet or head first,
 * then a dry floor block beside it, and only falls back to its own feet when nothing else is free.
 * Lumberjacks keep their original feet-first behaviour unchanged.</p>
 *
 * <p>The goal claims no {@link Flag}s on purpose: placing a torch is something a worker does
 * <em>while</em> it works, not a job of its own, so it rides along with whichever shift goal is
 * running instead of fighting it for movement or looking.</p>
 */
public class WorkerTorchGoal extends Goal {

    /** How often a worker stops to look at the light around it, in ticks. */
    private static final int CHECK_INTERVAL = 40;

    /** Raw brightness below which a worker decides it is too dark to keep working. */
    private static final int LIGHT_THRESHOLD = 7;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    private final ShadowCloneEntity worker;

    private int cooldown;
    private BlockPos placement;
    private BlockState placementState;

    public WorkerTorchGoal(ShadowCloneEntity worker) {
        this.worker = worker;
    }

    @Override
    public boolean canUse() {
        if (!this.worker.isWorker() || this.worker.level().isClientSide) {
            return false;
        }
        if (this.worker.getWorkerTorches() <= 0) {
            return false;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        this.cooldown = CHECK_INTERVAL;
        if (!this.isDark()) {
            return false;
        }
        this.placement = null;
        this.placementState = null;
        if (this.worker.getWorkerJob() != WorkerJob.CHOP) {
            this.findSmartPlacement();
        }
        if (this.placement == null) {
            this.findLegacyPlacement();
        }
        return this.placement != null;
    }

    @Override
    public boolean canContinueToUse() {
        // The torch is planted the moment the goal starts; there is nothing to keep doing.
        return false;
    }

    @Override
    public void start() {
        if (this.placement != null && this.worker.level() instanceof ServerLevel level) {
            BlockState state = this.placementState != null ? this.placementState
                    : Blocks.TORCH.defaultBlockState();
            level.setBlockAndUpdate(this.placement, state);
            level.playSound(null, this.placement, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8f, 1.0f);
            this.worker.consumeTorch();
            WorkerTrace.event(this.worker, "TORCH",
                    "at=" + this.placement.toShortString() + " left=" + this.worker.getWorkerTorches());
        }
        this.placement = null;
        this.placementState = null;
    }

    /** @return whether the spot the worker stands in is too dark to work by. */
    private boolean isDark() {
        Level level = this.worker.level();
        return level.getMaxLocalRawBrightness(this.worker.blockPosition()) < LIGHT_THRESHOLD;
    }

    /** The first free spot at the worker's feet or right beside it, or null (original behaviour). */
    private void findLegacyPlacement() {
        Level level = this.worker.level();
        BlockPos feet = this.worker.blockPosition();
        if (this.canPlaceFloor(level, feet)) {
            this.placement = feet;
            this.placementState = Blocks.TORCH.defaultBlockState();
            return;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos side = feet.relative(dir);
            if (this.canPlaceFloor(level, side)) {
                this.placement = side;
                this.placementState = Blocks.TORCH.defaultBlockState();
                return;
            }
        }
    }

    /**
     * Non-lumberjack placement: prefer a wall torch on a nearby wall at feet or head level, then a
     * floor torch on a free block beside the worker; the worker's own feet stay as the last resort
     * through {@link #findLegacyPlacement()}.
     */
    private void findSmartPlacement() {
        Level level = this.worker.level();
        BlockPos feet = this.worker.blockPosition();
        // Nearby air blocks, first around the feet and then around the head, nearest ring first.
        for (int dy = 0; dy <= 1; dy++) {
            int y = feet.getY() + dy;
            for (int ring = 1; ring <= 2; ring++) {
                for (int dx = -ring; dx <= ring; dx++) {
                    for (int dz = -ring; dz <= ring; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                            continue;
                        }
                        BlockPos pos = new BlockPos(feet.getX() + dx, y, feet.getZ() + dz);
                        if (!this.isFreeForTorch(level, pos)) {
                            continue;
                        }
                        if (this.tryWallTorch(level, pos)) {
                            return;
                        }
                        if (this.canPlaceFloor(level, pos)) {
                            this.placement = pos;
                            this.placementState = Blocks.TORCH.defaultBlockState();
                            return;
                        }
                    }
                }
            }
        }
    }

    private boolean tryWallTorch(Level level, BlockPos pos) {
        for (Direction facing : HORIZONTALS) {
            BlockState state = Blocks.WALL_TORCH.defaultBlockState()
                    .setValue(WallTorchBlock.FACING, facing);
            if (state.canSurvive(level, pos)) {
                this.placement = pos;
                this.placementState = state;
                return true;
            }
        }
        return false;
    }

    private boolean isFreeForTorch(Level level, BlockPos pos) {
        if (!level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
            return false;
        }
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private boolean canPlaceFloor(Level level, BlockPos pos) {
        if (!this.isFreeForTorch(level, pos)) {
            return false;
        }
        BlockPos below = pos.below();
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
            return false;
        }
        BlockState torch = Blocks.TORCH.defaultBlockState();
        return torch.canSurvive(level, pos);
    }
}
