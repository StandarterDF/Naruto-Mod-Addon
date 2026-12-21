package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.MokutonGrowthAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OreVeinMiningAbility;
import com.sekwah.narutoaddon.abilities.jutsus.WateringAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.OreBlocks;
import com.sekwah.narutoaddon.util.ToolKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Worker-side versions of the caster's trade techniques.
 *
 * <p>A worker is a copy of its caster, so it can perform the trade techniques the caster has
 * unlocked, but it does so on its own initiative and pays from its own half-sized chakra pool
 * ({@link ShadowCloneEntity#useCloneChakra(float)}): the miner breaks a whole vein with Living
 * Pickaxe (or Ore Excavation when that is the only earth technique known), the farmer waters dry
 * farmland and pushes field crops forward with Wood Release: Growth, and the hunter wraps a Chakra
 * Fist around its sword blows.</p>
 *
 * <p>The prices and ranges follow the player techniques and scale with the caster's mastery through
 * {@link Mastery#cost}, {@link Mastery#scaledInt} and {@link Mastery#reduceCooldown}. The gate is
 * {@link AbilityUnlocks#isUnlocked}: a worker whose caster has not learned the technique simply
 * keeps doing the plain shift. Every successful use is reported through {@link WorkerTrace} as a
 * {@code THEMATIC_*} event, so the chat log shows exactly which technique fired and what it cost.</p>
 */
public final class WorkerTechniques {

    /** Registry id of Ore Excavation; the ability class has no ID constant of its own. */
    private static final ResourceLocation ORE_EXCAVATION_ID =
            new ResourceLocation("narutoaddon", "ore_excavation");

    // Living Pickaxe: the mastered ore-vein stance (see OreVeinEvents).
    private static final int VEIN_MINING_MAX_BLOCKS = 96;
    private static final float VEIN_MINING_PER_BLOCK = 3.0f;

    // Tree Capitator: the same Living Pickaxe stance extended to a felled trunk, charged per log.
    private static final float TREE_CAPITATOR_PER_BLOCK = 5.0f;

    // Ore Excavation: the instant earth technique (see OreExcavationJutsuAbility).
    private static final int ORE_EXCAVATION_MAX_BLOCKS = 128;
    private static final float ORE_EXCAVATION_MIN_COST = 10.0f;
    private static final float ORE_EXCAVATION_PER_BLOCK = 4.0f;

    // Watering (see WateringAbility).
    private static final float WATERING_COST = 15.0f;
    private static final int WATERING_BASE_RADIUS = 4;
    private static final int WATERING_BASE_VERTICAL = 2;
    private static final int WATERING_BASE_COOLDOWN = 400;

    // Wood Release: Growth (see MokutonGrowthAbility). A worker pays a steeper price and waits a
    // real cooldown so a farmhand cannot turn one patch into an infinite harvest loop.
    private static final float GROWTH_COST = 50.0f;
    private static final int GROWTH_BASE_HALF_SIZE = 2;
    private static final int GROWTH_BASE_COOLDOWN = 600;
    private static final int GROWTH_MIN_COOLDOWN = 200;

    private WorkerTechniques() {
    }

    /** Outcome of trying one thematic technique, so the goal only puts a cast on cooldown when it fired. */
    public enum Result {
        /** The technique actually did something and paid its chakra. */
        CAST,
        /** Nothing for it to do here (no dry farmland, no crops, technique not unlocked). */
        NOT_APPLICABLE,
        /** There was work for it, but the clone's own chakra pool is too small right now. */
        NO_CHAKRA
    }

    /** The caster's capability data when the caster is online and resolvable, otherwise null. */
    public static INinjaData casterData(ShadowCloneEntity worker) {
        if (worker == null) {
            return null;
        }
        var owner = worker.getOwner();
        if (owner == null) {
            return null;
        }
        return owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
    }

    /** Cooldown of the worker's watering cast after the caster's mastery and skill discounts. */
    public static int wateringCooldown(INinjaData data) {
        return Mastery.reduceCooldown(data, WateringAbility.ID.toString(), WATERING_BASE_COOLDOWN);
    }

    /** Cooldown of the worker's growth cast after the caster's mastery and skill discounts. */
    public static int growthCooldown(INinjaData data) {
        return Math.max(GROWTH_MIN_COOLDOWN,
                Mastery.reduceCooldown(data, MokutonGrowthAbility.ID.toString(), GROWTH_BASE_COOLDOWN));
    }

    /**
     * Pulls out the rest of the ore vein after the miner has just broken {@code origin} with its
     * pickaxe by hand. This is the reachable-ore path: only Living Pickaxe ({@code ore_vein_mining})
     * is used here. Ore Excavation is reserved for seams the miner can see but cannot tunnel to,
     * see {@link #tryOreExcavation}.
     *
     * @return whether any additional ore block was broken
     */
    public static boolean tryMineVein(ServerLevel level, ShadowCloneEntity worker, BlockPos origin,
                                      BlockState broken) {
        if (level == null || worker == null || broken == null || origin == null) {
            return false;
        }
        INinjaData data = casterData(worker);
        if (data == null || !AbilityUnlocks.isUnlocked(data, OreVeinMiningAbility.ID)) {
            return false;
        }
        ItemStack tool = worker.getMainHandItem();
        if (!ToolKind.isPickaxe(tool) || !tool.isCorrectToolForDrops(broken)) {
            return false;
        }
        List<BlockPos> vein = collectVein(level, origin, broken.getBlock(), tool, VEIN_MINING_MAX_BLOCKS);
        if (vein.isEmpty()) {
            return false;
        }
        float perBlock = Math.max(1.0f,
                Mastery.cost(data, NarutoAbilities.ORE_VEIN_MINING.get(), VEIN_MINING_PER_BLOCK));
        if (worker.getCloneChakra() < perBlock) {
            return false;
        }
        float spent = 0.0f;
        int brokenCount = 0;
        for (BlockPos pos : vein) {
            ItemStack held = worker.getMainHandItem();
            BlockState state = level.getBlockState(pos);
            if (!ToolKind.isPickaxe(held) || !held.isCorrectToolForDrops(state)) {
                break;
            }
            if (state.getBlock() != broken.getBlock()) {
                continue;
            }
            if (!worker.useCloneChakra(perBlock)) {
                break;
            }
            spent += perBlock;
            breakOreBlock(level, worker, pos, state, held);
            brokenCount++;
        }
        if (brokenCount > 0) {
            WorkerTrace.event(worker, "THEMATIC_ORE",
                    "technique=ore_vein_mining extra=" + brokenCount
                            + " spent=" + format(spent)
                            + " left=" + format(worker.getCloneChakra()));
        }
        return brokenCount > 0;
    }

    /**
     * Ore Excavation for a seam the miner can see but cannot reach by tunnelling (blocked by lava,
     * water, bedrock, a protected block, or simply out of reach). The whole connected vein is pulled
     * out from a distance for the technique's opening price plus a cost per ore block.
     */
    public static boolean tryOreExcavation(ServerLevel level, ShadowCloneEntity worker, BlockPos origin) {
        if (level == null || worker == null || origin == null) {
            return false;
        }
        INinjaData data = casterData(worker);
        if (data == null || !AbilityUnlocks.isUnlocked(data, ORE_EXCAVATION_ID)) {
            return false;
        }
        ItemStack tool = worker.getMainHandItem();
        if (!ToolKind.isPickaxe(tool)) {
            return false;
        }
        BlockState start = level.getBlockState(origin);
        if (!OreBlocks.isOre(start)
                || !tool.isCorrectToolForDrops(start)) {
            return false;
        }
        List<BlockPos> vein = collectVeinIncluding(level, origin, start.getBlock(), tool,
                ORE_EXCAVATION_MAX_BLOCKS);
        if (vein.isEmpty()) {
            return false;
        }
        float upfront = Math.max(1.0f,
                Mastery.cost(data, NarutoAbilities.ORE_EXCAVATION.get(), ORE_EXCAVATION_MIN_COST));
        float perBlock = Math.max(1.0f,
                Mastery.cost(data, NarutoAbilities.ORE_EXCAVATION.get(), ORE_EXCAVATION_PER_BLOCK));
        if (worker.getCloneChakra() < upfront + perBlock) {
            return false;
        }
        if (!worker.useCloneChakra(upfront)) {
            return false;
        }
        float spent = upfront;
        int brokenCount = 0;
        for (BlockPos pos : vein) {
            ItemStack held = worker.getMainHandItem();
            BlockState state = level.getBlockState(pos);
            if (!ToolKind.isPickaxe(held) || !held.isCorrectToolForDrops(state)) {
                break;
            }
            if (state.getBlock() != start.getBlock()) {
                continue;
            }
            if (!worker.useCloneChakra(perBlock)) {
                break;
            }
            spent += perBlock;
            breakOreBlock(level, worker, pos, state, held);
            brokenCount++;
        }
        if (brokenCount == 0) {
            worker.addCloneChakra(upfront);
            return false;
        }
        WorkerTrace.event(worker, "THEMATIC_ORE",
                "technique=ore_excavation extra=" + brokenCount
                        + " spent=" + format(spent)
                        + " left=" + format(worker.getCloneChakra()));
        return true;
    }

    /** Connected same-ore BFS including the seed block, used by Ore Excavation. */
    private static List<BlockPos> collectVeinIncluding(ServerLevel level, BlockPos origin, Block ore,
                                                       ItemStack tool, int maxBlocks) {
        List<BlockPos> vein = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos start = origin.immutable();
        seen.add(start);
        vein.add(start);
        queue.add(start);
        while (!queue.isEmpty() && vein.size() < maxBlocks) {
            BlockPos pos = queue.poll();
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (!seen.add(next)) {
                    continue;
                }
                BlockState state = level.getBlockState(next);
                if (state.getBlock() == ore && tool.isCorrectToolForDrops(state)) {
                    vein.add(next);
                    queue.add(next);
                    if (vein.size() >= maxBlocks) {
                        break;
                    }
                }
            }
        }
        return vein;
    }

    /** Breadth-first walk of the rest of the seam from the neighbours of the just-broken origin. */
    private static List<BlockPos> collectVein(ServerLevel level, BlockPos origin, Block ore,
                                              ItemStack tool, int maxBlocks) {
        List<BlockPos> vein = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos originKey = origin.immutable();
        seen.add(originKey);
        for (Direction direction : Direction.values()) {
            BlockPos next = originKey.relative(direction);
            if (!seen.add(next)) {
                continue;
            }
            BlockState state = level.getBlockState(next);
            if (state.getBlock() == ore && tool.isCorrectToolForDrops(state)) {
                queue.add(next);
            }
        }
        while (!queue.isEmpty() && vein.size() < maxBlocks) {
            BlockPos pos = queue.poll();
            vein.add(pos);
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (!seen.add(next)) {
                    continue;
                }
                BlockState state = level.getBlockState(next);
                if (state.getBlock() == ore && tool.isCorrectToolForDrops(state)) {
                    queue.add(next);
                }
            }
        }
        return vein;
    }

    /** Breaks one vein block the same way the miner's normal take does: drops, XP, wear, effect. */
    private static void breakOreBlock(ServerLevel level, ShadowCloneEntity worker, BlockPos pos,
                                      BlockState state, ItemStack tool) {        for (ItemStack drop : Block.getDrops(state, level, pos, null, worker, tool)) {
            worker.collect(drop, pos);
        }
        if (level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
            int fortune = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, tool);
            int silk = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, tool);
            worker.giveOwnerExperience(state.getExpDrop(level, level.getRandom(), pos, fortune, silk));
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        tool.hurtAndBreak(1, worker, entity -> { });
        level.destroyBlock(pos, false);
    }

    /**
     * Tree Capitator's gradual price: every log the lumberjack brings down pays chakra, so a whole
     * tree costs by its size and drains the clone's pool block by block instead of blinking out for
     * a token sum. With the technique not unlocked the ordinary axe felling is free.
     *
     * @return whether the clone could pay for this log; false leaves the log queued
     */
    public static boolean payTreeCapitatorBlock(ShadowCloneEntity worker) {
        if (worker == null) {
            return false;
        }
        INinjaData data = casterData(worker);
        if (data == null) {
            return true;
        }
        if (!(AbilityUnlocks.isUnlocked(data, OreVeinMiningAbility.ID)
                || OreVeinMiningAbility.isActive(data))) {
            return true;
        }
        float perBlock = Math.max(1.0f,
                Mastery.cost(data, NarutoAbilities.ORE_VEIN_MINING.get(), TREE_CAPITATOR_PER_BLOCK));
        if (worker.getMaxCloneChakra() < perBlock) {
            return true;
        }
        return worker.useCloneChakra(perBlock);
    }

    /**
     * Waters every dry farmland block around the worker, using the same mastery-scaled radius and
     * vertical reach as the player's Watering technique. Does nothing (and costs nothing) when there
     * is no dry farmland in reach or the caster has not unlocked the technique.
     */
    public static Result castWatering(ServerLevel level, ShadowCloneEntity worker, INinjaData data) {
        if (level == null || worker == null || data == null
                || !AbilityUnlocks.isUnlocked(data, WateringAbility.ID)) {
            return Result.NOT_APPLICABLE;
        }
        BlockPos centre = worker.blockPosition();
        int radius = Mastery.scaledInt(data, WateringAbility.ID, WATERING_BASE_RADIUS,
                Math.round(WATERING_BASE_RADIUS * (1.0f + Mastery.EFFECT_BONUS)));
        int vertical = Mastery.scaledInt(data, WateringAbility.ID, WATERING_BASE_VERTICAL,
                Math.round(WATERING_BASE_VERTICAL * (1.0f + Mastery.EFFECT_BONUS)));
        List<BlockPos> dry = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(
                centre.offset(-radius, -vertical, -radius),
                centre.offset(radius, vertical, radius))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.FARMLAND)
                    && state.getValue(FarmBlock.MOISTURE) < FarmBlock.MAX_MOISTURE) {
                dry.add(pos.immutable());
            }
        }
        if (dry.isEmpty()) {
            return Result.NOT_APPLICABLE;
        }
        float cost = Mastery.cost(data, NarutoAbilities.SUITON_WATERING.get(), WATERING_COST);
        if (!worker.useCloneChakra(cost)) {
            return Result.NO_CHAKRA;
        }
        int watered = 0;
        for (BlockPos pos : dry) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(Blocks.FARMLAND)
                    || state.getValue(FarmBlock.MOISTURE) >= FarmBlock.MAX_MOISTURE) {
                continue;
            }
            level.setBlockAndUpdate(pos, state.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE));
            level.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5d, pos.getY() + 1.0d,
                    pos.getZ() + 0.5d, 4, 0.3d, 0.2d, 0.3d, 0.0d);
            watered++;
        }
        if (watered > 0) {
            level.playSound(null, worker.blockPosition(), SoundEvents.BUCKET_EMPTY,
                    SoundSource.PLAYERS, 0.4f, 1.2f);
        }
        WorkerTrace.event(worker, "THEMATIC_WATERING",
                "farmland=" + watered + " radius=" + radius + " cost=" + format(cost)
                        + " left=" + format(worker.getCloneChakra()));
        return Result.CAST;
    }

    /**
     * Grows field crops around the worker with the same mastery-scaled square and price as Wood
     * Release: Growth. Only actual field crops (the farmer's supported families, crops on farmland
     * or crop-tag plants) are fed; grass, saplings, vines and decorative plants outside a field are
     * left alone so a farmhand does not turn every nearby lawn into tall grass.
     */
    public static Result castGrowth(ServerLevel level, ShadowCloneEntity worker, INinjaData data) {
        if (level == null || worker == null || data == null
                || !AbilityUnlocks.isUnlocked(data, MokutonGrowthAbility.ID)) {
            return Result.NOT_APPLICABLE;
        }
        BlockPos centre = worker.blockPosition();
        int half = Mastery.scaledInt(data, MokutonGrowthAbility.ID, GROWTH_BASE_HALF_SIZE,
                Math.round(GROWTH_BASE_HALF_SIZE * (1.0f + Mastery.EFFECT_BONUS)));
        List<BlockPos> targets = new ArrayList<>();
        for (int dy = -1; dy <= 1; dy++) {
            for (BlockPos pos : BlockPos.betweenClosed(
                    centre.offset(-half, dy, -half),
                    centre.offset(half, dy, half))) {
                BlockPos target = pos.immutable();
                BlockState state = level.getBlockState(target);
                if (!isFieldCrop(level, target, state)) {
                    continue;
                }
                if (state.getBlock() instanceof PitcherCropBlock
                        && state.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.UPPER) {
                    // The lower half is the one that owns the bonemeal action; do not double-grow it.
                    continue;
                }
                if (!(state.getBlock() instanceof BonemealableBlock growable)
                        || !growable.isValidBonemealTarget(level, target, state, false)) {
                    continue;
                }
                targets.add(target);
            }
        }
        if (targets.isEmpty()) {
            return Result.NOT_APPLICABLE;
        }
        float cost = Mastery.cost(data, NarutoAbilities.MOKUTON_GROWTH.get(), GROWTH_COST);
        if (!worker.useCloneChakra(cost)) {
            return Result.NO_CHAKRA;
        }
        int grown = 0;
        for (BlockPos target : targets) {
            BlockState state = level.getBlockState(target);
            if (!isFieldCrop(level, target, state)) {
                continue;
            }
            if (!(state.getBlock() instanceof BonemealableBlock growable)
                    || !growable.isValidBonemealTarget(level, target, state, false)) {
                continue;
            }
            growable.performBonemeal(level, level.getRandom(), target, state);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    target.getX() + 0.5d, target.getY() + 0.5d, target.getZ() + 0.5d,
                    4, 0.3d, 0.3d, 0.3d, 0.0d);
            grown++;
        }
        if (grown > 0) {
            level.playSound(null, centre, SoundEvents.BONE_MEAL_USE,
                    SoundSource.PLAYERS, 1.0f, 1.0f);
        }
        WorkerTrace.event(worker, "THEMATIC_GROWTH",
                "crops=" + grown + " half=" + half + " cost=" + format(cost)
                        + " left=" + format(worker.getCloneChakra()));
        return Result.CAST;
    }

    /** Whether a block is one of the farmhand's field crops rather than wild vegetation. */
    private static boolean isFieldCrop(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof CropBlock
                || state.getBlock() instanceof NetherWartBlock
                || state.getBlock() instanceof PitcherCropBlock
                || state.getBlock() instanceof CocoaBlock
                || state.is(BlockTags.CROPS)) {
            return true;
        }
        return level.getBlockState(pos.below()).is(Blocks.FARMLAND);
    }

    private static String format(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
