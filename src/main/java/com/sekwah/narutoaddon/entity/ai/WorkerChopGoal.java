package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The axe shift of a worker clone: it fells the trees around itself and carries the logs back in its
 * bag.
 *
 * <p>Reaching a trunk plans the whole thing - the connected logs of that tree, and the crown that
 * hangs off them - but the goal brings it down a log at a time (from the stump up), so a tree visibly
 * falls apart instead of vanishing in one swing. The plan is the reason an upper log does not have
 * to be reachable in its own right, and it is what the tree-capitator mods do as well: an
 * upward-biased search over connected logs of the tree, a cap so a logged-out world does not eat a
 * whole forest, and the crown treated as part of the tree.</p>
 *
 * <p>The crown used to be left to vanilla leaf decay, which only runs on random ticks: on a server
 * with a low random-tick speed, or on trees whose leaves were placed with persistence, the trunk
 * came down and the top stayed floating. The felling therefore takes the canopy with it: the leaves
 * within leaf-decay distance of the trunk are collected when the tree is planned and removed when the
 * last log falls.</p>
 */
public class WorkerChopGoal extends WorkerBlockGoal {

    /**
     * Cap on one felling. High enough for a modded giant, low enough not to eat a whole forest (and
     * the loaded chunks around it) in a single take. The old 128 was reached by large modded trees;
     * when it is reached the plan is taken from the top down instead, so whatever is left is the low
     * part of the trunk, which the worker can still see from the ground.
     */
    private static final int MAX_LOGS = 512;

    /**
     * How many leaves of one crown are taken with the tree. A vanilla crown is a couple of hundred;
     * the cap only exists so a pathological canopy cannot turn one felling into a minute of work.
     */
    private static final int MAX_CANOPY_LEAVES = 1024;

    /**
     * How many leaf steps from a log still count as the same crown. Vanilla leaf decay lets a leaf
     * live up to six steps from a log, so this is the same measure the game itself uses.
     */
    private static final int LEAF_SUPPORT_STEPS = 6;

    private static final Direction[] DIRECTIONS = Direction.values();

    /** Where the last cleared slice left room to stand, so the worker can step into its tunnel. */
    private BlockPos step;

    /** Logs of the felling in progress that the worker has not taken yet. */
    private Set<BlockPos> plannedLogs = Set.of();

    /** Leaves of the crown that come down once the last log of the plan is gone. */
    private Set<BlockPos> plannedCanopy = Set.of();

    /** True while {@link #plannedLogs} describes a felling whose crown is still to be cleared. */
    private boolean felling;

    public WorkerChopGoal(ShadowCloneEntity worker) {
        super(worker);
    }

    @Override
    protected WorkerJob job() {
        return WorkerJob.CHOP;
    }

    /**
     * A lumberjack sweeps a much wider patch than the other jobs: the whole point of it is to strip
     * the woods around it, so it looks a good couple of dozen blocks out for the next tree.
     */
    @Override
    protected int searchRadius() {
        return 24;
    }

    /**
     * A lumberjack scans further up than the other jobs: a trunk at its feet may still have most of
     * its wood above the worker's head, and a copy that climbed a tree must be able to see the crown.
     */
    @Override
    protected int verticalReach() {
        return 6;
    }

    /**
     * A trunk whose sides are all walled in still gets picked when it is close: the worker hacks the
     * leaves between itself and the wood and then reaches it. Far trees still need a reachable side,
     * otherwise the chopper would set off for trunks it has no way through to.
     */
    @Override
    protected boolean needsStand(BlockPos pos) {
        return this.worker.distanceToSqr(Vec3.atCenterOf(pos)) > 16.0d;
    }

    @Override
    protected boolean matches(BlockState state) {
        if (!state.is(BlockTags.LOGS)) {
            return false;
        }
        return this.matchesPreferredWood(state);
    }

    /**
     * When the caster held a log/wood block at summon, the lumberjack only fells that same wood
     * block (e.g. oak_log filters oak trees and leaves spruce, birch and crimson alone).
     */
    private boolean matchesPreferredWood(BlockState state) {
        ItemStack wood = this.worker.getWorkerWood();
        if (wood.isEmpty()) {
            return true;
        }
        return wood.getItem() instanceof net.minecraft.world.item.BlockItem blockItem
                && state.getBlock() == blockItem.getBlock();
    }

    /**
     * Leaves are not wood, but they can wall a trunk in so that no log has a reachable side. When no
     * log can be got at, the chopper clears the leaves in its way and only then reaches the trunk.
     * Only leaves touching a log count, so a worker is not turned into a leaf mower once the wood is
     * gone.
     */
    @Override
    protected boolean secondary(BlockState state, BlockPos pos) {
        if (!state.is(BlockTags.LEAVES)) {
            return false;
        }
        Level level = this.worker.level();
        for (Direction dir : DIRECTIONS) {
            if (level.getBlockState(pos.relative(dir)).is(BlockTags.LOGS)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The whole trunk, hung from the stump up. The base goal then takes them one at a time, which is
     * why the upper logs do not need a way to walk to them.
     *
     * <p>The crown is planned with the trunk, but not queued: leaves at the top of a thirty-block
     * tree are not something to walk to, they are what is left when the wood is gone. They are kept
     * aside and taken when the last log of the plan falls.</p>
     */
    @Override
    protected List<BlockPos> plan(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(BlockTags.LOGS)) {
            Set<BlockPos> logs = this.connectedLogs(level, pos);
            boolean truncated = logs.size() >= MAX_LOGS;
            List<BlockPos> trunk = new ArrayList<>(logs);
            // A complete tree falls from the stump up, which reads well. A capped one has to start at
            // the top: the part left behind is then low enough for the worker to pick up again.
            if (truncated) {
                trunk.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed());
            } else {
                trunk.sort(Comparator.comparingInt(BlockPos::getY));
            }
            this.plannedLogs = new HashSet<>(logs);
            this.plannedCanopy = truncated ? Set.of() : this.crown(level, logs);
            this.felling = true;
            return trunk;
        }
        if (this.secondary(state, pos)) {
            // A leaf cleared to get at a trunk: take just the one block and move on.
            return List.of(pos.immutable());
        }
        return List.of();
    }

    /**
     * Tree Capitator is paid per log, one take at a time. Returning false leaves the log in the
     * queue until the clone has chakra again (and the charge goal takes over when the pool runs low).
     */
    @Override
    protected boolean beforeTake(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.LOGS)) {
            return true;
        }
        return WorkerTechniques.payTreeCapitatorBlock(this.worker);
    }

    @Override
    protected void take(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        boolean log = state.is(BlockTags.LOGS);
        if (log || this.secondary(state, pos)) {
            this.breakBlock(level, pos, state);
        }
        // The felling remembers its own logs so the crown is only dropped once the wood is gone,
        // even if some blocks were already broken by something else.
        if (this.felling && this.plannedLogs.remove(pos) && this.plannedLogs.isEmpty()) {
            this.felling = false;
            this.clearCrown(level);
        }
    }

    /**
     * The crown of the tree: leaves within {@link #LEAF_SUPPORT_STEPS} steps of one of its logs. The
     * search starts at the leaves touching the trunk and spreads through foliage only, so the crown
     * of a neighbouring tree is not carried off with this one (unless the two touch, in which case
     * they are one canopy anyway).
     *
     * <p>Leaves placed with shears carry the {@code persistent} flag and are left alone: they are a
     * hedge or a decoration, not part of a tree that grew here, and a felling has no business taking
     * them.</p>
     */
    private Set<BlockPos> crown(Level level, Set<BlockPos> logs) {
        Set<BlockPos> leaves = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos log : logs) {
            for (Direction dir : DIRECTIONS) {
                BlockPos candidate = log.relative(dir).immutable();
                if (leaves.contains(candidate)) {
                    continue;
                }
                BlockState state = level.getBlockState(candidate);
                if (state.is(BlockTags.LEAVES) && !isPersistent(state)) {
                    leaves.add(candidate);
                    queue.add(candidate);
                    if (leaves.size() >= MAX_CANOPY_LEAVES) {
                        return leaves;
                    }
                }
            }
        }
        for (int step = 1; step < LEAF_SUPPORT_STEPS && !queue.isEmpty(); step++) {
            int layer = queue.size();
            for (int i = 0; i < layer; i++) {
                BlockPos current = queue.poll();
                for (Direction dir : DIRECTIONS) {
                    BlockPos candidate = current.relative(dir).immutable();
                    if (leaves.contains(candidate)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(candidate);
                    if (state.is(BlockTags.LEAVES) && !isPersistent(state)) {
                        leaves.add(candidate);
                        queue.add(candidate);
                        if (leaves.size() >= MAX_CANOPY_LEAVES) {
                            return leaves;
                        }
                    }
                }
            }
        }
        return leaves;
    }

    /** @return whether these leaves were placed by hand and must survive a felling. */
    private static boolean isPersistent(BlockState state) {
        return state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT);
    }

    /**
     * Takes the crown down once the last log of its tree is gone. Vanilla leaf decay does the same,
     * one random tick at a time; doing it here means a treetop never outlives its trunk, whether the
     * server runs random ticks or not.
     */
    private void clearCrown(ServerLevel level) {
        for (BlockPos pos : this.plannedCanopy) {
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.LEAVES) && !isPersistent(state)) {
                // No drops and no break effect: this is the leaf losing its branch, not the worker
                // cutting every leaf by hand.
                level.removeBlock(pos, false);
            }
        }
        this.plannedCanopy = Set.of();
    }

    /**
     * Hacks the leaves out of the way when they wall a tree in so that no path to it opens.
     *
     * <p>The worker samples the straight line from itself to the trunk and opens the first blocking
     * slice it finds: both the floor and the head block, so a one-wide corridor two blocks tall is
     * cut in one go. It then steps into what it opened (see {@link #afterClear}) and cuts the next
     * slice from there, so a tunnel through the canopy advances instead of a single leaf falling and
     * the worker wandering off to try the other side of the tree.</p>
     */
    @Override
    protected boolean clearPath(ServerLevel level, BlockPos target) {
        Vec3 from = this.worker.position();
        Vec3 to = new Vec3(target.getX() + 0.5d, target.getY() + 0.5d, target.getZ() + 0.5d);
        Vec3 ray = to.subtract(from);
        double length = ray.length();
        if (length < 1.0e-4d) {
            return false;
        }
        Vec3 direction = ray.scale(1.0d / length);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (double travelled = 0.6d; travelled < length; travelled += 0.4d) {
            Vec3 point = from.add(direction.scale(travelled));
            BlockPos slice = null;
            boolean broke = false;
            for (int dy = 0; dy <= 1; dy++) {
                cursor.set(point.x, point.y + dy, point.z);
                if (cursor.equals(this.worker.blockPosition())) {
                    continue;
                }
                BlockState state = level.getBlockState(cursor);
                if (!state.is(BlockTags.LEAVES)) {
                    continue;
                }
                BlockPos pos = cursor.immutable();
                if (slice == null) {
                    slice = pos;
                }
                this.worker.startWorkSwing();
                this.breakBlock(level, pos, state);
                broke = true;
            }
            if (broke) {
                this.step = slice;
                return true;
            }
        }
        return false;
    }

    /**
     * Steps into the slice just opened and carries on cutting from closer in, the way a miner walks
     * into its own tunnel. If the slice is not a place to stand the worker falls back to walking at
     * a standing spot, which is the old behaviour and still fine for a gap in the canopy.
     */
    @Override
    protected void afterClear(ServerLevel level, BlockPos target) {
        this.worker.stopWorkSwing();
        BlockPos next = this.step;
        this.step = null;
        if (next != null && this.isStandable(next)
                && level.getBlockState(next.above()).getCollisionShape(level, next.above()).isEmpty()) {
            this.worker.getNavigation().moveTo(next.getX() + 0.5d, next.getY(),
                    next.getZ() + 0.5d, 1.0d);
            return;
        }
        this.walkToStand();
    }

    /**
     * A whole trunk is spoken for the moment a chopper picks it, so the other workers in the wood
     * move on to trees of their own instead of all hacking at the same one.
     */
    @Override
    protected Set<BlockPos> claimGroup(BlockPos pos) {
        Level level = this.worker.level();
        if (level instanceof ServerLevel server && level.getBlockState(pos).is(BlockTags.LOGS)) {
            return this.connectedLogs(server, pos);
        }
        return Set.of();
    }

    /** Takes one block into the bag, plays the break effect, wears the axe and removes it. */
    private void breakBlock(ServerLevel level, BlockPos pos, BlockState state) {
        ItemStack tool = this.worker.getMainHandItem();
        for (ItemStack drop : Block.getDrops(state, level, pos, null, this.worker, tool)) {
            this.worker.collect(drop, pos);
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        // Wears the axe down, and empties its slot when it finally snaps. (A clone is not a
        // Player, so ItemStack#mineBlock cannot be used here.)
        tool.hurtAndBreak(1, this.worker, entity -> { });
        level.destroyBlock(pos, false);
    }

    /** @return the trunk connected to the first log, capped at {@link #MAX_LOGS} blocks. */
    private Set<BlockPos> connectedLogs(ServerLevel level, BlockPos start) {
        Set<BlockPos> logs = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        logs.add(start.immutable());
        queue.add(start.immutable());
        while (!queue.isEmpty() && logs.size() < MAX_LOGS) {
            BlockPos current = queue.poll();
            for (BlockPos next : BlockPos.betweenClosed(current.offset(-1, -1, -1),
                    current.offset(1, 1, 1))) {
                BlockPos candidate = next.immutable();
                if (logs.contains(candidate)) {
                    continue;
                }
                if (this.matches(level.getBlockState(candidate))) {
                    logs.add(candidate);
                    queue.add(candidate);
                }
            }
        }
        return logs;
    }
}
