package com.sekwah.narutoaddon.util;

import com.mojang.logging.LogUtils;
import com.sekwah.narutoaddon.mixin.common.AbstractFurnaceAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Fire that works a furnace, shared by the fire breath and Amaterasu.
 *
 * <p>A furnace answers heat in two ways. With nothing in the fuel slot the technique is the only
 * flame there is, so it keeps the furnace lit for free and drives the cook at its own pace. With
 * real fuel waiting the flame instead bellows that fuel: the cook runs twice as fast as it would on
 * the technique alone, and the fuel is spent twice as fast for it. That trade is the point - a
 * ninja can either run a furnace on chakra and save the coal, or spend the coal to finish twice as
 * quickly.</p>
 *
 * <p>"Fuel" here means a burnable stack in the fuel slot, which is what a player sees and controls.
 * A furnace that is merely still burning a leftover of an earlier item is treated as unfuelled, so
 * the technique keeps it alive instead of silently eating the last embers.</p>
 *
 * <p>Vanilla furnaces and everything that extends them are driven directly: their cooking counters
 * are private, so they are reached through {@link AbstractFurnaceAccessor}. A modded machine with a
 * block entity of its own has no such counters to reach, so the same heat is delivered the only way
 * it can be: the machine's own tick is run several times per level tick while the flame is on it
 * ({@link #overheat}). The ticker is asked from the machine's block through
 * {@link EntityBlock#getTicker(Level, BlockState, BlockEntityType)}, which is exactly the ticker the
 * game itself runs, so no mod has to be known by name and no level internals are patched. Progress
 * and the machine's own fuel burn both scale with that, exactly as the bellows above scale a vanilla
 * furnace. What the generic path cannot do is invent fuel, so a modded machine still has to be able
 * to run on its own.</p>
 */
public final class FurnaceHeat {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** The fuel slot of every vanilla furnace family. */
    private static final int FUEL_SLOT = 1;

    /** The input slot; progress is meaningless when it is empty. */
    private static final int INPUT_SLOT = 0;

    /**
     * Machine types the flame has already reported, and those it had to refuse. One line per type
     * is enough to see in the log what the flame actually drove, and it is what makes a "the
     * furnace does not speed up" report traceable without guessing.
     */
    private static final Set<String> REPORTED_DRIVEN = new HashSet<>();
    private static final Set<String> REPORTED_SKIPPED = new HashSet<>();

    private FurnaceHeat() {
    }

    /** @return the burn time of the stack waiting in the fuel slot, in ticks; zero when there is none. */
    public static int waitingFuelTicks(AbstractFurnaceBlockEntity furnace) {
        ItemStack fuel = furnace.getItem(FUEL_SLOT);
        if (fuel.isEmpty()) {
            return 0;
        }
        // The furnace's own burn duration, so a fuel a mod registered for one furnace family is
        // recognised exactly as that furnace would recognise it.
        return ((AbstractFurnaceAccessor) furnace).naruto$burnDuration(fuel);
    }

    /** @return whether a burnable stack is waiting in the fuel slot. */
    public static boolean hasFuel(AbstractFurnaceBlockEntity furnace) {
        return waitingFuelTicks(furnace) > 0;
    }

    /**
     * Drives one furnace along.
     *
     * @param cook    extra cooking ticks this call is worth on the technique's own heat
     * @param lit     burn ticks the technique lends the furnace when it has no fuel of its own
     * @param drained fuel ticks vanilla has already burnt since the previous call; the bellows take
     *                the same amount again, so real fuel lasts half as long
     */
    public static void stoke(AbstractFurnaceBlockEntity furnace, int cook, int lit, int drained) {
        AbstractFurnaceAccessor accessor = (AbstractFurnaceAccessor) furnace;
        boolean fuelled = hasFuel(furnace);
        int total = accessor.naruto$cookingTotalTime();
        // The furnace only completes a cook when its own tick lands exactly on the total, so every
        // nudge stops one short and lets that tick finish the item.
        if (total > 1 && !furnace.getItem(INPUT_SLOT).isEmpty()) {
            int boost = fuelled ? cook * 2 : cook;
            accessor.naruto$setCookingProgress(Math.min(total - 1,
                    accessor.naruto$cookingProgress() + boost));
        }
        if (fuelled) {
            // Bellows: the same span of heat costs the fuel twice as many burn ticks.
            accessor.naruto$setLitTime(Math.max(0, accessor.naruto$litTime() - drained));
        } else {
            int kept = Math.max(accessor.naruto$litTime(), lit);
            accessor.naruto$setLitTime(kept);
            accessor.naruto$setLitDuration(Math.max(accessor.naruto$litDuration(), kept));
        }
        furnace.setChanged();
    }

    /**
     * Machines whose own tick is run extra times, per world instance. Keyed like the black flame's
     * own furnace map in {@code AmaterasuEvents}: by the {@link ServerLevel} itself, so a dimension
     * that is torn down and rebuilt starts cold and no stale "until" survives into the new game time.
     */
    private static final Map<ServerLevel, Map<BlockPos, Overheat>> OVERHEATS = new WeakHashMap<>();

    /** One heated machine: when the flame stops and how many extra ticks it gets per level tick. */
    private record Overheat(long until, int extraTicks) {
    }

    /**
     * Sets a machine ticking faster for a while.
     *
     * @param durationTicks how long the extra ticking lasts, in game ticks
     * @param extraTicks    whole extra machine ticks per level tick, on top of the normal one
     */
    public static void overheat(ServerLevel level, BlockPos pos, int durationTicks, int extraTicks) {
        if (durationTicks <= 0 || extraTicks <= 0) {
            return;
        }
        OVERHEATS.computeIfAbsent(level, key -> new HashMap<>())
                .put(pos.immutable(), new Overheat(level.getGameTime() + durationTicks, extraTicks));
        report(level, pos, extraTicks);
    }

    /**
     * Runs every machine this world is heating a few extra times, then forgets the ones whose heat
     * has run out. Called from the level tick, next to the vanilla furnaces the flame bellows.
     *
     * <p>Each machine is driven through the ticker its own block hands out, so nothing about its
     * internals is assumed: the machine cooks and burns its own fuel once per pass, exactly as if
     * the level had ticked more often. That is also why this does not go through the level's list of
     * ticking block entities: performance mods are free to replace or skip entries in that list
     * (Radium puts quiet block entities to sleep), and a machine the flame is heating is not quiet.
     * </p>
     */
    public static void driveHeatedMachines(ServerLevel level) {
        Map<BlockPos, Overheat> heats = OVERHEATS.get(level);
        if (heats == null || heats.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        heats.entrySet().removeIf(entry -> now >= entry.getValue().until());
        if (heats.isEmpty()) {
            return;
        }
        // A copy of the positions, because a machine that fails an extra tick is dropped from the
        // heat while this loop is running.
        List<BlockPos> positions = new ArrayList<>(heats.keySet());
        for (BlockPos pos : positions) {
            Overheat heat = heats.get(pos);
            if (heat != null) {
                drive(level, pos, heat.extraTicks());
            }
        }
    }

    /** Runs one heated machine's own ticker {@code extraTicks} times more this level tick. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void drive(ServerLevel level, BlockPos pos, int extraTicks) {
        if (!level.hasChunkAt(pos) || !level.shouldTickBlocksAt(pos)) {
            return;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null || blockEntity.isRemoved()) {
            stop(level, pos);
            return;
        }
        BlockState state = blockEntity.getBlockState();
        if (!(state.getBlock() instanceof EntityBlock entityBlock)) {
            stop(level, pos);
            return;
        }
        BlockEntityTicker ticker = entityBlock.getTicker(level, state, (BlockEntityType) blockEntity.getType());
        if (ticker == null) {
            stop(level, pos);
            return;
        }
        for (int pass = 0; pass < extraTicks; pass++) {
            if (blockEntity.isRemoved() || !level.shouldTickBlocksAt(pos)) {
                stop(level, pos);
                return;
            }
            try {
                ticker.tick(level, pos, state, blockEntity);
            } catch (Throwable thrown) {
                // The level would have removed a machine that throws; for an extra pass it is
                // enough to stop heating it and let its normal tick keep its own guard.
                stop(level, pos);
                LOGGER.error("A machine heated by Amaterasu failed an extra tick at {}; "
                        + "it keeps ticking normally", pos, thrown);
                return;
            }
        }
    }

    /** Ends the extra ticking of one machine, e.g. after its ticker threw and is no longer safe to drive. */
    public static void stop(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Overheat> heats = OVERHEATS.get(level);
        if (heats != null) {
            heats.remove(pos);
        }
    }

    /** A world that goes away takes its heated machines with it. */
    public static void forget(ServerLevel level) {
        OVERHEATS.remove(level);
    }

    /** Says once per machine type that the flame is driving it, and how hard. */
    private static void report(ServerLevel level, BlockPos pos, int extraTicks) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return;
        }
        String type = BlockEntityType.getKey(blockEntity.getType()).toString();
        if (REPORTED_DRIVEN.add(type)) {
            LOGGER.info("Amaterasu drives {} with {} extra ticks per tick (first at {})",
                    type, extraTicks, pos);
        }
    }

    /**
     * Says once per machine type that the flame was aimed at something it could not read as a
     * furnace. A machine that is simply missed leaves this line behind, which is what turns "the
     * furnace does not speed up" into a fact instead of a guess.
     */
    public static void noteSkipped(BlockEntity blockEntity) {
        String type = BlockEntityType.getKey(blockEntity.getType()).toString();
        if (REPORTED_SKIPPED.add(type)) {
            LOGGER.info("Amaterasu found no furnace to drive in {} at {}: it holds no smelting input "
                    + "and its name gives no hint", type, blockEntity.getBlockPos());
        }
    }

    /**
     * @return whether this block entity is a furnace-like machine the flame can drive by ticking it
     *         faster: it holds an inventory, and either that inventory has something the world can
     *         smelt, blast or smoke, or the block or block entity is a furnace under another name
     *         ("oven", "kiln", "smelter"...). Furnaces that already extend
     *         {@link AbstractFurnaceBlockEntity} are handled directly and do not need this test.
     */
    public static boolean isSmeltingMachine(Level level, BlockEntity blockEntity) {
        if (!(blockEntity instanceof Container) && !hasItemHandler(blockEntity)) {
            return false;
        }
        return hasCookingInput(level, blockEntity) || looksLikeFurnace(blockEntity);
    }

    /** @return whether the machine exposes an item inventory through the Forge item handler. */
    private static boolean hasItemHandler(BlockEntity blockEntity) {
        return blockEntity.getCapability(
                net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).isPresent();
    }

    /** @return whether any slot of the machine holds a stack with a cooking recipe. */
    private static boolean hasCookingInput(Level level, BlockEntity blockEntity) {
        if (blockEntity instanceof Container container) {
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                if (smelts(level, container.getItem(slot))) {
                    return true;
                }
            }
        }
        // Many modded machines expose their slots only through the Forge item handler.
        var items = blockEntity.getCapability(
                net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER)
                .resolve().orElse(null);
        if (items != null) {
            for (int slot = 0; slot < items.getSlots(); slot++) {
                if (smelts(level, items.getStackInSlot(slot))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * An empty furnace has nothing to match recipes against, so a name is the only hint left. This is
     * a safety net for pre-heating a modded furnace before the ore is put in, not the main test. Both
     * the block entity and the block are asked, because a machine may carry its type on either one.
     */
    private static boolean looksLikeFurnace(BlockEntity blockEntity) {
        return nameSuggestsFurnace(BlockEntityType.getKey(blockEntity.getType()).getPath())
                || nameSuggestsFurnace(BuiltInRegistries.BLOCK
                .getKey(blockEntity.getBlockState().getBlock()).getPath());
    }

    private static boolean nameSuggestsFurnace(String path) {
        return path.contains("furnace") || path.contains("smelt") || path.contains("oven")
                || path.contains("kiln") || path.contains("stove") || path.contains("forge")
                || path.contains("cook");
    }

    /** Probes one stack against the three cooking recipe types a furnace family can use. */
    private static boolean smelts(Level level, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        // The recipe is matched against a one-slot container, because a smelting recipe always reads
        // slot zero and a furnace-like machine may keep its input anywhere.
        Container probe = new SimpleContainer(stack.copyWithCount(1));
        return level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, probe, level).isPresent()
                || level.getRecipeManager().getRecipeFor(RecipeType.BLASTING, probe, level).isPresent()
                || level.getRecipeManager().getRecipeFor(RecipeType.SMOKING, probe, level).isPresent();
    }
}
