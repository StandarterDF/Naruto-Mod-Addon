package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.entity.ChakraSealBombTrapEntity;
import com.sekwah.narutomod.block.weapons.PaperBombBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.ForgeEventFactory;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/**
 * Shared ignition rules for the addon's fire techniques.
 *
 * <p>Vanilla fire blocks already prime TNT and placed paper bombs through
 * {@code Block#onCaughtFire}. Techniques that do not place a fire block (the breath, the wave, the
 * black flame) or that handle the fireball's blast themselves call this instead, so every fire of
 * the addon ignites the same things flint and steel or a fire charge would: TNT, TNT minecarts,
 * paper bombs and seal traps, unlit candles and campfires, and an obsidian portal frame.</p>
 */
public final class FireIgnition {

    /** Mastery at which the fire breath and fireball start lighting a Nether portal. */
    public static final float PORTAL_MASTERY_MIN = 0.5f;

    /** How many ticks a paper bomb caught by a fire technique burns before going off. */
    private static final int PAPER_BOMB_SHORT_FUSE = 2;

    private FireIgnition() {
    }

    /** @return whether this block state is vanilla TNT (or a block extending {@link TntBlock}). */
    public static boolean isTnt(BlockState state) {
        return state.getBlock() instanceof TntBlock;
    }

    /**
     * Primes one TNT block if the given position holds one, with the same reaction a fire block
     * causes in vanilla: {@code onCaughtFire} spawns the primed entity and plays the fuse sound,
     * then the block itself is removed so it cannot be primed twice.
     *
     * @return whether a TNT block was ignited
     */
    public static boolean igniteTnt(ServerLevel level, BlockPos pos, @Nullable LivingEntity igniter) {
        BlockState state = level.getBlockState(pos);
        if (!isTnt(state)) {
            return false;
        }
        // Mirrors FireBlock#tryCatchFire: let the block react to catching fire, then clear it.
        state.onCaughtFire(level, pos, Direction.UP, igniter);
        level.removeBlock(pos, false);
        return true;
    }

    /**
     * Primes every TNT block whose position falls inside the given area.
     *
     * @return how many TNT blocks were ignited
     */
    public static int igniteTntInArea(ServerLevel level, AABB area, @Nullable LivingEntity igniter) {
        int ignited = 0;
        BlockPos min = BlockPos.containing(area.minX, area.minY, area.minZ);
        BlockPos max = BlockPos.containing(area.maxX, area.maxY, area.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (igniteTnt(level, pos, igniter)) {
                ignited++;
            }
        }
        return ignited;
    }

    /** @return whether the block is a paper bomb attached to a wall, floor or ceiling. */
    public static boolean isPaperBombBlock(BlockState state) {
        return state.getBlock() instanceof PaperBombBlock;
    }

    /**
     * Sets off a placed paper bomb block immediately (with a very short fuse, like a bomb caught by
     * an explosion) and removes the block so it cannot spawn a second entity.
     */
    public static boolean ignitePaperBombBlock(ServerLevel level, BlockPos pos, BlockState state,
                                               @Nullable LivingEntity igniter) {
        if (!(state.getBlock() instanceof PaperBombBlock block)) {
            return false;
        }
        block.spawnPaperbomb(state, level, pos, igniter, true);
        level.removeBlock(pos, false);
        return true;
    }

    /** @return whether the block is TNT or a placed paper bomb that fire should set off. */
    public static boolean isIgnitableExplosive(BlockState state) {
        return isTnt(state) || isPaperBombBlock(state);
    }

    /** Sets off TNT or a placed paper bomb at one position. */
    public static boolean igniteExplosiveBlock(ServerLevel level, BlockPos pos, @Nullable LivingEntity igniter) {
        BlockState state = level.getBlockState(pos);
        if (isTnt(state)) {
            return igniteTnt(level, pos, igniter);
        }
        if (isPaperBombBlock(state)) {
            return ignitePaperBombBlock(level, pos, state, igniter);
        }
        return false;
    }

    /** @return whether this entity reacts to fire (TNT minecart, paper bomb, seal trap). */
    public static boolean isFireSensitiveEntity(Entity entity) {
        return entity instanceof MinecartTNT
                || entity instanceof com.sekwah.narutomod.entity.item.PaperBombEntity
                || entity instanceof com.sekwah.narutoaddon.entity.item.PaperBombEntity
                || entity instanceof ChakraSealBombTrapEntity;
    }

    /**
     * Sets off one fire-sensitive entity: primes a TNT minecart, gives a paper bomb a very short
     * fuse, or triggers a seal trap. Returns whether anything changed.
     */
    public static boolean igniteFireSensitiveEntity(Entity entity) {
        if (entity == null || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof MinecartTNT minecart) {
            if (minecart.isPrimed()) {
                return false;
            }
            minecart.primeFuse();
            return true;
        }
        if (entity instanceof com.sekwah.narutomod.entity.item.PaperBombEntity bomb) {
            return shortenFuse(bomb.getFuse(), bomb::setFuse);
        }
        if (entity instanceof com.sekwah.narutoaddon.entity.item.PaperBombEntity bomb) {
            return shortenFuse(bomb.getFuse(), bomb::setFuse);
        }
        if (entity instanceof ChakraSealBombTrapEntity trap) {
            return trap.ignite();
        }
        return false;
    }

    private static boolean shortenFuse(int current, IntConsumer setter) {
        if (current <= 0 || current <= PAPER_BOMB_SHORT_FUSE) {
            return false;
        }
        setter.accept(PAPER_BOMB_SHORT_FUSE);
        return true;
    }

    /** Sets off every fire-sensitive entity inside the area that passes the extra filter. */
    public static int igniteFireSensitiveEntities(ServerLevel level, AABB area, Predicate<Entity> filter) {
        int ignited = 0;
        for (Entity entity : level.getEntitiesOfClass(Entity.class, area,
                candidate -> candidate.isAlive() && isFireSensitiveEntity(candidate) && filter.test(candidate))) {
            if (igniteFireSensitiveEntity(entity)) {
                ignited++;
            }
        }
        return ignited;
    }

    /**
     * Lights an unlit candle (including candle cakes) or campfire (including the soul campfire)
     * in place.
     */
    public static boolean igniteCandleOrCampfire(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof AbstractCandleBlock && !AbstractCandleBlock.isLit(state)) {
            level.setBlockAndUpdate(pos, state.setValue(AbstractCandleBlock.LIT, true));
            level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.6f, 1.0f);
            return true;
        }
        if (state.getBlock() instanceof CampfireBlock && !state.getValue(CampfireBlock.LIT)) {
            level.setBlockAndUpdate(pos, state.setValue(CampfireBlock.LIT, true));
            level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.8f, 1.0f);
            return true;
        }
        return false;
    }

    /**
     * Whether this air position sits inside an obsidian portal frame in a dimension that can hold
     * a Nether portal. Only a cheap neighbour check; {@link #ignitePortal} does the shape check.
     */
    public static boolean isPortalCandidate(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD && level.dimension() != Level.NETHER) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.isAir() && !state.is(BlockTags.FIRE)) {
            return false;
        }
        for (Direction direction : Direction.values()) {
            BlockPos next = pos.relative(direction);
            if (level.hasChunkAt(next) && level.getBlockState(next).isPortalFrame(level, next)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Builds a Nether portal when the position is inside an obsidian frame, the same way placing a
     * fire block inside the frame does (including Forge's portal spawn event).
     */
    public static boolean ignitePortal(ServerLevel level, BlockPos pos) {
        if (!isPortalCandidate(level, pos)) {
            return false;
        }
        Optional<PortalShape> shape = PortalShape.findEmptyPortalShape(level, pos, Direction.Axis.X);
        shape = ForgeEventFactory.onTrySpawnPortal(level, pos, shape);
        if (shape.isEmpty()) {
            return false;
        }
        shape.get().createPortalBlocks();
        level.playSound(null, pos, SoundEvents.PORTAL_TRIGGER, SoundSource.BLOCKS, 0.7f, 1.0f);
        return true;
    }

    /**
     * Applies all fire-block interactions of a fireball to an area: TNT, placed paper bombs,
     * candles and campfires, and optionally an obsidian portal frame.
     */
    public static int igniteBlocksInArea(ServerLevel level, AABB area, @Nullable LivingEntity igniter,
                                         boolean allowPortal, boolean allowCandles) {
        int changed = 0;
        BlockPos min = BlockPos.containing(area.minX, area.minY, area.minZ);
        BlockPos max = BlockPos.containing(area.maxX, area.maxY, area.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockState state = level.getBlockState(pos);
            if (isTnt(state)) {
                if (igniteTnt(level, pos, igniter)) {
                    changed++;
                }
                continue;
            }
            if (isPaperBombBlock(state)) {
                if (ignitePaperBombBlock(level, pos, state, igniter)) {
                    changed++;
                }
                continue;
            }
            if (allowCandles && igniteCandleOrCampfire(level, pos, state)) {
                changed++;
                continue;
            }
            if (allowPortal && ignitePortal(level, pos)) {
                changed++;
            }
        }
        return changed;
    }
}
