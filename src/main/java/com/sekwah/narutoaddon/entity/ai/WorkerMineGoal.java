package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import com.sekwah.narutoaddon.util.OreBlocks;
import com.sekwah.narutoaddon.util.ToolKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The pickaxe shift of a worker clone: it looks for the ore in the rock around itself and carries
 * the spoils back in its bag.
 *
 * <p>It goes for ore, not for plain stone: a worker that dug whatever rock was under its feet just
 * made a hole, while a miner that works the ore it can feel is actually prospecting. What sets it
 * apart from the other shifts is that it does not need to reach the ore on foot - when the vein is
 * walled in by stone on every side, the miner cuts a proper staircase tunnel toward it instead,
 * going one step at a time horizontally, up or down, opening only what the pickaxe in its hand can
 * actually take. That lets it follow a vein up into a cliff or down into a shaft instead of
 * stalling above or below the target.</p>
 *
 * <p>Safety comes first: blocks touching water or lava, blocks with block entities (chests,
 * furnaces, spawners), logs/planks/leaves and other ores are never carved through. A vein is claimed
 * as a whole so another miner walks past it to a different one, and only what the pickaxe in hand
 * would actually take is broken, so a wooden pickaxe leaves the diamonds where they are. The
 * pickaxe wears down as it works and the shift simply ends when it breaks.</p>
 */
public class WorkerMineGoal extends WorkerBlockGoal {

    /** A miner works a wider patch than a farmer: it is digging a hole, not weeding a field. */
    private static final int MINE_SEARCH_RADIUS = 14;

    /** How far above and below its feet the miner can sense ore before it has to move closer. */
    private static final int MINE_VERTICAL_REACH = 6;

    /** Cap on how many ores of one vein are claimed together. */
    private static final int MAX_VEIN_CLAIM = 24;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    /** Where the miner last opened a step, so it can walk into it after the swing. */
    private BlockPos tunnelStep;

    /** The step the miner is walking into right now, and the tick by which it must be there. */
    private BlockPos pendingStep;
    private int pendingStepTick;

    public WorkerMineGoal(ShadowCloneEntity worker) {
        super(worker);
    }

    @Override
    protected WorkerJob job() {
        return WorkerJob.MINE;
    }

    @Override
    protected boolean hasRequiredTool() {
        return ToolKind.isPickaxe(this.worker.getMainHandItem());
    }

    @Override
    protected int searchRadius() {
        return MINE_SEARCH_RADIUS;
    }

    @Override
    protected int verticalReach() {
        return MINE_VERTICAL_REACH;
    }

    /**
     * Ore the pickaxe in hand would actually take, through the forge ore tags so modded ores count
     * too. Plain stone is deliberately not here: digging it out from under itself is not mining, and
     * the stone on the way to an ore is dealt with by {@link #clearPath} instead.
     */
    @Override
    protected boolean matches(BlockState state) {
        return OreBlocks.isOre(state)
                && this.worker.getMainHandItem().isCorrectToolForDrops(state);
    }

    /** Do not open an ore whose neighbour is water or lava, or the tunnel would flood or burn. */
    @Override
    protected boolean isTargetAllowed(BlockPos pos) {
        return !this.touchesFluid(this.worker.level(), pos);
    }

    /**
     * A miner does not have to stand beside the ore, because it digs to it. Buried ore with no
     * reachable side is exactly the case this goal exists for: the target is taken anyway and
     * {@link #clearPath} opens the way through the rock.
     */
    @Override
    protected boolean needsStand(BlockPos pos) {
        return false;
    }

    /**
     * Prefers ore the miner can actually see from where it stands over ore it merely senses
     * through the rock. Without this the nearest ore by distance was often a buried seam right
     * under the worker's feet, so a miner standing next to a visible outcrop would ignore it and
     * start a staircase down into the ground - X-ray behaviour that looked like it simply did
     * not see the obvious ore. Buried seams are still worked when nothing exposed is in range.
     */
    @Override
    protected BlockPos findTarget() {
        BlockPos visible = this.findNearest(pos -> {
            BlockState state = this.worker.level().getBlockState(pos);
            return this.matches(state) && this.isVisibleOre(pos);
        });
        if (visible != null) {
            return visible;
        }
        return super.findTarget();
    }

    /** Whether a clear line of sight reaches any part of the ore block. */
    private boolean isVisibleOre(BlockPos pos) {
        Vec3 eye = this.worker.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        if (this.canSeePoint(eye, center, pos)) {
            return true;
        }
        for (Direction dir : Direction.values()) {
            Vec3 face = center.add(dir.getStepX() * 0.45d, dir.getStepY() * 0.45d,
                    dir.getStepZ() * 0.45d);
            if (this.canSeePoint(eye, face, pos)) {
                return true;
            }
        }
        return false;
    }

    private boolean canSeePoint(Vec3 eye, Vec3 point, BlockPos pos) {
        HitResult hit = this.worker.level().clip(new ClipContext(eye, point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.worker));
        return hit instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK
                && blockHit.getBlockPos().equals(pos);
    }

    @Override
    protected List<BlockPos> plan(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!this.matches(state)) {
            return List.of();
        }
        return List.of(pos.immutable());
    }

    @Override
    protected void take(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!this.matches(state)) {
            return;
        }
        BlockPos origin = pos.immutable();
        this.breakBlock(level, pos, state);
        // Thematic trade technique: with the caster's Living Pickaxe (or Ore Excavation as the
        // fallback) the swing that breaks the ore pulls the rest of the seam out for clone chakra.
        WorkerTechniques.tryMineVein(level, this.worker, origin, state);
    }

    /** Reserves the whole connected vein for this miner so a squad spreads over different ores. */
    @Override
    protected Set<BlockPos> claimGroup(BlockPos pos) {
        if (!(this.worker.level() instanceof ServerLevel level)) {
            return Set.of();
        }
        BlockState start = level.getBlockState(pos);
        if (!OreBlocks.isOre(start)) {
            return Set.of();
        }
        Block ore = start.getBlock();
        Set<BlockPos> vein = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        BlockPos origin = pos.immutable();
        vein.add(origin);
        queue.add(origin);
        while (!queue.isEmpty() && vein.size() < MAX_VEIN_CLAIM) {
            BlockPos current = queue.poll();
            for (BlockPos next : BlockPos.betweenClosed(current.offset(-1, -1, -1),
                    current.offset(1, 1, 1))) {
                BlockPos candidate = next.immutable();
                if (vein.contains(candidate)) {
                    continue;
                }
                if (level.getBlockState(candidate).is(ore)) {
                    vein.add(candidate);
                    queue.add(candidate);
                    if (vein.size() >= MAX_VEIN_CLAIM) {
                        break;
                    }
                }
            }
        }
        return vein;
    }

    /**
     * Opens the next step of a mine tunnel toward the ore: horizontal when the ore is on this level,
     * a one-block stair up when it is above, and a one-block stair down when it is below. Only a
     * fully validated step is carved, so a wall of bedrock or a pocket of lava simply makes the
     * miner try another direction instead of half-opening a dangerous hole.
     */
    @Override
    protected boolean clearPath(ServerLevel level, BlockPos target) {
        BlockPos feet = this.worker.blockPosition();
        int dx = target.getX() - feet.getX();
        int dz = target.getZ() - feet.getZ();
        int dy = target.getY() - feet.getY();
        int sx = Integer.signum(dx);
        int sz = Integer.signum(dz);

        if (Math.abs(dx) >= Math.abs(dz)) {
            if (sx != 0 && this.tryStep(level, feet, sx, 0, dy, true)) {
                return true;
            }
            if (sz != 0 && this.tryStep(level, feet, 0, sz, dy, true)) {
                return true;
            }
        } else {
            if (sz != 0 && this.tryStep(level, feet, 0, sz, dy, true)) {
                return true;
            }
            if (sx != 0 && this.tryStep(level, feet, sx, 0, dy, true)) {
                return true;
            }
        }
        if (dx == 0 && dz == 0) {
            // Directly above or below: try a staircase in any horizontal direction, but do not
            // wander sideways when there is no ledge to climb or drop from.
            int offset = this.worker.getId() & 3;
            for (int i = 0; i < HORIZONTALS.length; i++) {
                Direction dir = HORIZONTALS[(i + offset) & 3];
                if (this.tryStep(level, feet, dir.getStepX(), dir.getStepZ(), dy, false)) {
                    return true;
                }
            }
        }
        // Could not tunnel by hand to a seam it can still see: fall back to Ore Excavation
        // (Rudokop), which pulls the whole vein out from a distance.
        if (WorkerTechniques.tryOreExcavation(level, this.worker, target)) {
            this.clearAbandoned();
            this.clearTarget(20);
            return false;
        }
        WorkerTrace.state(this.worker, "PATH_BLOCKED",
                "target=" + target.toShortString() + " delta=(" + dx + "," + dy + "," + dz + ")");
        return false;
    }

    /**
     * Tries to advance one block from {@code feet} in direction {@code (sx, sz)}, choosing the
     * vertical mode from the height difference {@code dy} to the ore.
     */
    private boolean tryStep(ServerLevel level, BlockPos feet, int sx, int sz, int dy,
                            boolean allowHorizontalFallback) {
        int x = feet.getX() + sx;
        int y = feet.getY();
        int z = feet.getZ() + sz;
        if (dy > 0) {
            // Stair up: keep the block at foot level as the step, open the two blocks above it.
            BlockPos base = new BlockPos(x, y, z);
            BlockPos step = new BlockPos(x, y + 1, z);
            BlockPos head = new BlockPos(x, y + 2, z);
            if (this.isSolidFloor(level, base)
                    && this.isStandableAfterCarve(level, step, head)
                    && this.commitOpen(level, step, head)) {
                this.tunnelStep = step;
                return true;
            }
            if (!allowHorizontalFallback) {
                return false;
            }
        } else if (dy < 0) {
            // Stair down: open the lower feet and head blocks, plus the block above the head. The
            // worker has to walk horizontally over the lip before it can drop, so the space at its
            // own upper body height must be open too - otherwise the overhang blocks it and the
            // carved step is a pit it can neither enter nor fall into.
            BlockPos step = new BlockPos(x, y - 1, z);
            BlockPos head = new BlockPos(x, y, z);
            BlockPos upper = new BlockPos(x, y + 1, z);
            BlockPos floor = new BlockPos(x, y - 2, z);
            if (this.isSolidFloor(level, floor)
                    && this.commitOpen(level, step, head, upper)) {
                this.tunnelStep = step;
                return true;
            }
            if (!allowHorizontalFallback) {
                return false;
            }
        }
        // Horizontal, or the fallback when a stair cannot be cut: open feet and head on this level.
        BlockPos step = new BlockPos(x, y, z);
        BlockPos head = new BlockPos(x, y + 1, z);
        BlockPos floor = new BlockPos(x, y - 1, z);
        if (this.isSolidFloor(level, floor)
                && this.isStandableAfterCarve(level, step, head)
                && this.commitOpen(level, step, head)) {
            this.tunnelStep = step;
            return true;
        }
        return false;
    }

    /** A standable block that may still need to be carved but keeps a solid floor under the feet. */
    private boolean isStandableAfterCarve(ServerLevel level, BlockPos feet, BlockPos head) {
        return this.isSolidFloor(level, feet.below())
                && this.canOpen(level, feet)
                && this.canOpen(level, head);
    }

    private boolean isSolidFloor(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.isFaceSturdy(level, pos, Direction.UP)
                && state.getFluidState().isEmpty()
                && !this.touchesFluid(level, pos);
    }

    /** Whether a block can safely be opened on the way to the ore. Air is already open. */
    private boolean canOpen(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty()) {
            return true;
        }
        if (!state.getFluidState().isEmpty() || state.hasBlockEntity()) {
            return false;
        }
        if (OreBlocks.isOre(state)) {
            return false;
        }
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.LEAVES)) {
            return false;
        }
        ItemStack tool = this.worker.getMainHandItem();
        if (tool.isEmpty() || state.getDestroySpeed(level, pos) < 0.0f) {
            return false;
        }
        boolean allowed = tool.isCorrectToolForDrops(state)
                || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY);
        return allowed && !this.touchesFluid(level, pos);
    }

    /** Validates every slice and, only then, carves them and records the step to walk into. */
    private boolean commitOpen(ServerLevel level, BlockPos... blocks) {
        for (BlockPos pos : blocks) {
            if (!this.canOpen(level, pos)) {
                return false;
            }
        }
        if (!this.worker.getMainHandItem().isEmpty()) {
            for (BlockPos pos : blocks) {
                this.openBlock(level, pos);
            }
        }
        return true;
    }

    private void openBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty()) {
            return;
        }
        this.breakBlock(level, pos, state);
    }

    /** Whether this block or any face-neighbour holds water or lava. */
    private boolean touchesFluid(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!level.getFluidState(pos).isEmpty()) {
            return true;
        }
        for (Direction dir : Direction.values()) {
            if (!level.getFluidState(pos.relative(dir)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Steps into the tunnel just opened, if a clone fits there. The pathfinder is unreliable on
     * freshly carved one-wide stairs (that was the endless CLEARING_PATH/ABANDONED loop), so the
     * clone is placed directly into the validated step. If the step is unusable, the seam is pulled
     * out with Ore Excavation when available before the target is abandoned.
     */
    @Override
    protected void afterClear(ServerLevel level, BlockPos target) {
        BlockPos step = this.tunnelStep;
        this.tunnelStep = null;
        if (step == null || !this.isStandable(step)) {
            this.pathFailed(level, target, "CLEAR_PATH_CLOSED", step);
            return;
        }
        BlockPos head = step.above();
        if (!level.getBlockState(head).getCollisionShape(level, head).isEmpty()) {
            this.pathFailed(level, target, "CLEAR_PATH_CLOSED", step);
            return;
        }
        this.enterStep(step);
        WorkerTrace.state(this.worker, "TUNNELLING",
                "target=" + target.toShortString() + " step=" + step.toShortString());
    }

    /** Moves the clone exactly into a carved, validated step cell. */
    private void enterStep(BlockPos step) {
        this.worker.getNavigation().stop();
        this.worker.setPos(step.getX() + 0.5d, step.getY(), step.getZ() + 0.5d);
        this.worker.setDeltaMovement(Vec3.ZERO);
        this.worker.fallDistance = 0.0f;
        this.pendingStep = null;
    }

    private void pathFailed(ServerLevel level, BlockPos target, String state, BlockPos step) {
        if (WorkerTechniques.tryOreExcavation(level, this.worker, target)) {
            this.clearAbandoned();
            this.clearTarget(20);
            return;
        }
        WorkerTrace.fail(this.worker, state,
                "target=" + target.toShortString()
                        + (step == null ? "" : " step=" + step.toShortString()));
        this.abandon();
    }

    private boolean needsEscape() {
        BlockPos home = this.worker.getWorkerHome();
        return home != null && this.worker.blockPosition().getY() < home.getY();
    }

    /** With no ore in reach, a miner below its post climbs out in a staircase back toward it. */
    @Override
    protected BlockPos findRoam() {
        BlockPos home = this.worker.getWorkerHome();
        if (home != null && this.worker.blockPosition().getY() < home.getY()) {
            return home;
        }
        return super.findRoam();
    }

    private boolean tryEscapeStep(ServerLevel level) {
        BlockPos feet = this.worker.blockPosition();
        BlockPos home = this.worker.getWorkerHome();
        if (home == null) {
            return false;
        }
        int dx = home.getX() - feet.getX();
        int dz = home.getZ() - feet.getZ();
        int sx = Integer.signum(dx);
        int sz = Integer.signum(dz);
        boolean ok = false;
        if (Math.abs(dx) >= Math.abs(dz)) {
            if (sx != 0 && this.tryStep(level, feet, sx, 0, 2, false)) {
                ok = true;
            } else if (sz != 0 && this.tryStep(level, feet, 0, sz, 2, false)) {
                ok = true;
            }
        } else {
            if (sz != 0 && this.tryStep(level, feet, 0, sz, 2, false)) {
                ok = true;
            } else if (sx != 0 && this.tryStep(level, feet, sx, 0, 2, false)) {
                ok = true;
            }
        }
        if (!ok) {
            int offset = this.worker.getId() & 3;
            for (int i = 0; i < HORIZONTALS.length; i++) {
                Direction dir = HORIZONTALS[(i + offset) & 3];
                if (this.tryStep(level, feet, dir.getStepX(), dir.getStepZ(), 2, false)) {
                    ok = true;
                    break;
                }
            }
        }
        BlockPos step = this.tunnelStep;
        this.tunnelStep = null;
        if (!ok || step == null || !this.isStandable(step)
                || !level.getBlockState(step.above()).getCollisionShape(level, step.above()).isEmpty()) {
            return false;
        }
        this.enterStep(step);
        WorkerTrace.state(this.worker, "ESCAPING",
                "home=" + home.toShortString() + " step=" + step.toShortString());
        return true;
    }

    @Override
    public void start() {
        this.pendingStep = null;
        super.start();
    }

    @Override
    public void stop() {
        this.pendingStep = null;
        super.stop();
    }

    @Override
    public void tick() {
        if (this.pendingStep != null) {
            if (this.worker.distanceToSqr(Vec3.atCenterOf(this.pendingStep)) <= 0.36d) {
                this.pendingStep = null;
            } else if (this.worker.tickCount >= this.pendingStepTick) {
                WorkerTrace.fail(this.worker, "TUNNEL_STALLED",
                        "step=" + this.pendingStep.toShortString()
                                + (this.target == null ? "" : " target=" + this.target.toShortString()));
                BlockPos stalled = this.pendingStep;
                this.pendingStep = null;
                if (this.worker.level() instanceof ServerLevel level && this.target != null) {
                    if (WorkerTechniques.tryOreExcavation(level, this.worker, this.target)) {
                        this.clearAbandoned();
                        this.clearTarget(20);
                    } else {
                        this.abandon();
                    }
                }
                return;
            }
        }
        if (this.roaming && this.queue.isEmpty() && this.needsEscape()
                && this.worker.level() instanceof ServerLevel level && this.tryEscapeStep(level)) {
            return;
        }
        super.tick();
    }

    /** Takes one block into the bag, plays the break effect, wears the pickaxe and removes it. */
    private void breakBlock(ServerLevel level, BlockPos pos, BlockState state) {
        ItemStack tool = this.worker.getMainHandItem();
        for (ItemStack drop : Block.getDrops(state, level, pos, null, this.worker, tool)) {
            this.worker.collect(drop, pos);
        }
        // The experience a player would have picked up from the ore. The block is removed with
        // drops disabled below (the bag already has them), which also skips vanilla's experience
        // step, so the amount is asked for here and paid to the caster directly.
        if (level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
            int fortune = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, tool);
            int silk = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, tool);
            this.worker.giveOwnerExperience(
                    state.getExpDrop(level, level.getRandom(), pos, fortune, silk));
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        // Wears the tool down, and empties its slot when it finally snaps. (A clone is not a
        // Player, so ItemStack#mineBlock cannot be used here.)
        tool.hurtAndBreak(1, this.worker, entity -> { });
        level.destroyBlock(pos, false);
    }
}
