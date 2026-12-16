package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.BlockBreaking;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.util.ToolKind;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Opens the ground around the caster and shakes the ore out of it.
 *
 * <p>It works off the {@code forge:ores} tag rather than a list of blocks, so anything the pack
 * calls an ore counts, modded or not. Every ore in reach is followed out along the vein it belongs
 * to, block by connected block, so a cast takes the whole seam rather than the handful of blocks
 * that happened to be in the scanned box - a vein that wanders out of the scan is still taken,
 * because the walk follows the ore, not the box.</p>
 *
 * <p>It is a hand that digs, not a hand that ignores tools: the caster has to be holding a pickaxe,
 * and only the ores that pickaxe is actually good enough to break are taken, one use of the
 * pickaxe's durability per block. A stone pickaxe will shake the coal out of the ground and leave
 * the diamonds where they are.</p>
 *
 * <p>It is priced like work rather than like a spell. Turning the technique on costs
 * {@link #MIN_COST}, and then every block that actually comes out is charged
 * {@link #PER_BLOCK}: a caster who finds a rich seam pays for it and a caster who finds nothing has
 * only paid for the attempt. Run out of chakra half way and the rest of the vein stays in the
 * ground, to be finished with a second cast.</p>
 *
 * <p>It breaks blocks outright rather than digging them faster, so Mining Fatigue does not slow it
 * down: the old curse drains a caster's arm, and this technique does not use the arm's strength, only
 * its tool. That is a rule of the mod - chakra beats the curse - and not an accident of the
 * implementation, so do not route this through {@code Player#getDigSpeed} or a fatigue-scaled delay
 * later on.</p>
 */
public class OreExcavationJutsuAbility extends Ability {
    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }



    /** How far, in blocks, the technique reaches for the first block of a vein. */
    private static final int RADIUS = 5;

    /** The most blocks one cast will break, however rich the ground is. */
    private static final int MAX_BLOCKS = 128;

    /** Chakra to turn the technique on, before any block is paid for. */
    private static final float MIN_COST = 10.0f;

    /** Chakra charged for every block that actually comes out of the ground. */
    private static final float PER_BLOCK = 4.0f;

    private static final int CHAKRA_REGEN_DELAY = 20 * 2;

    private static final TagKey<Block> ORES = BlockTags.create(new ResourceLocation("forge", "ores"));

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // The technique borrows the caster's arm, so the arm has to be holding a pickaxe. Refusing
        // here rather than in performServer means a caster with the wrong tool is not charged.
        if (!ToolKind.isPickaxe(player.getMainHandItem())) {
            player.displayClientMessage(Component.translatable("jutsu.fail.needpickaxe",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
            return false;
        }
        float minCost = this.masteryCost(ninjaData, MIN_COST);
        if (ninjaData.getChakra() < minCost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        // Only the attempt is paid for here; the blocks charge themselves as they come out.
        ninjaData.useChakra(minCost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        List<BlockPos> toBreak = this.collectVeins(level, player, player.getMainHandItem());
        int broken = 0;

        float perBlock = this.masteryCost(ninjaData, PER_BLOCK);
        // Broken after the scan so the world is not being changed while it is walked, and paid for
        // block by block. The pickaxe is re-read every block: one that snaps half way through takes
        // the rest of the cast with it, and so does an empty chakra bar.
        for (BlockPos pos : toBreak) {
            BlockState state = level.getBlockState(pos);
            ItemStack held = player.getMainHandItem();
            if (!ToolKind.isPickaxe(held) || !held.isCorrectToolForDrops(state)) {
                break;
            }
            if (ninjaData.getChakra() < perBlock) {
                break;
            }
            ninjaData.useChakra(perBlock, CHAKRA_REGEN_DELAY);
            // Broken with the stack in hand, not with a bare hand: Fortune, Silk Touch and the ore's
            // own experience all come from the pickaxe the caster is holding.
            if (!BlockBreaking.breakWithTool(level, player, pos, held)) {
                continue;
            }
            held.mineBlock(level, state, pos, player);
            broken++;
        }
        // An excavation that uncovered nothing is not practice: the cast still cost its opening
        // price, but a pickaxe swung at stone is not the same as ore coming out.
        if (broken == 0) {
            com.sekwah.narutoaddon.bridge.CastResult.failed(player, this);
        }
    }

    /**
     * Finds the vein the caster is actually looking at and walks it out block by block.
     *
     * <p>Only that one vein is taken. The old scan swept every ore in a five-block cube and paid for
     * all of them, so a three-block vein under the crosshair could empty a full chakra bar with the
     * seams behind the caster's back.</p>
     *
     * <p>A "vein" is a run of the same ore block touching each other, which is how ores generate:
     * a diamond vein does not turn into coal half way. Following the block rather than the tag is
     * what keeps two unrelated seams that happen to touch from being treated as one.</p>
     *
     * <p>The look ray stops at the first block, and in a mine that is usually the stone in front of
     * the seam, not the seam itself. That made the technique report a successful cast and then do
     * nothing: the seed was stone, so no vein was walked. When the looked block is not an ore at
     * all, the five-block cube around the look is searched for the nearest ore instead. If the
     * looked block <em>is</em> an ore the pickaxe cannot break, the fallback is deliberately not
     * used - the caster aimed at that seam, and the answer is "this pickaxe is not good enough",
     * not a random coal block behind them.</p>
     */
    private List<BlockPos> collectVeins(ServerLevel level, Player player, ItemStack tool) {
        List<BlockPos> vein = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        BlockHitResult looked = Targeting.lookedAtBlock(player, RADIUS);
        BlockPos centre = looked != null ? looked.getBlockPos() : player.blockPosition();
        if (looked != null) {
            BlockState lookedState = level.getBlockState(centre);
            if (lookedState.is(ORES)) {
                // Aimed at a seam: only that seam, even when the held tool is too weak for it.
                this.followVein(level, centre, tool, vein, seen);
                return vein;
            }
        }

        // Aimed at stone, dirt or air: find the closest seam in the cube the technique claims to
        // reach, then walk that one out. Ties go to the block closest to the crosshair point, so a
        // wall with two seams does not pick the one behind the caster.
        BlockPos seed = null;
        double best = Double.MAX_VALUE;
        Vec3 aim = looked != null ? looked.getLocation() : player.getEyePosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                centre.offset(-RADIUS, -RADIUS, -RADIUS),
                centre.offset(RADIUS, RADIUS, RADIUS))) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(ORES) || !tool.isCorrectToolForDrops(state)) {
                continue;
            }
            double distance = aim.distanceToSqr(pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d);
            if (distance < best) {
                best = distance;
                seed = pos.immutable();
            }
        }
        if (seed != null) {
            this.followVein(level, seed, tool, vein, seen);
        }
        return vein;
    }

    /**
     * Walks one vein out from {@code seed}, breadth-first, so the seed itself is the first block
     * added and the rest follow in rings behind it. Does nothing unless the seed really is an ore
     * this pickaxe is allowed to break.
     */
    private void followVein(ServerLevel level, BlockPos seed, ItemStack tool,
                            List<BlockPos> vein, Set<BlockPos> seen) {
        if (vein.size() >= MAX_BLOCKS || seen.contains(seed)) {
            return;
        }
        BlockState seedState = level.getBlockState(seed);
        // Only what this pickaxe would be allowed to break if it were swung by hand.
        if (!seedState.is(ORES) || !tool.isCorrectToolForDrops(seedState)) {
            return;
        }
        Block ore = seedState.getBlock();

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(seed);
        seen.add(seed);
        while (!queue.isEmpty() && vein.size() < MAX_BLOCKS) {
            BlockPos pos = queue.poll();
            vein.add(pos);
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (seen.contains(next)) {
                    continue;
                }
                seen.add(next);
                BlockState nextState = level.getBlockState(next);
                if (nextState.getBlock() != ore || !tool.isCorrectToolForDrops(nextState)) {
                    continue;
                }
                queue.add(next);
            }
        }
    }

    /** The element this technique belongs to, for the caster's innate affinity. */
    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.EARTH;
    }
}
