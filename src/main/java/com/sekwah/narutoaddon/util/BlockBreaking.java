package com.sekwah.narutoaddon.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Breaks one block the way the caster's own hand would, tool and all.
 *
 * <p>{@code ServerLevel#destroyBlock(pos, true, player)} looks like the obvious call for a technique
 * that mines, but it hands {@link ItemStack#EMPTY} to {@code Block#dropResources}. Every block it
 * drops is therefore bare: Fortune and Silk Touch on the pickaxe do nothing, and ore that pays
 * experience pays none, because {@code Block#playerDestroy} is never reached. That is exactly the
 * bug the miners had - a Fortune III pickaxe pulled out of a vein exactly what a plain stone one
 * would.</p>
 *
 * <p>What this helper does is the same handful of steps as
 * {@code ServerPlayerGameMode#destroyBlock}: the block is asked whether the player may remove it,
 * it is destroyed, and it then drops with the player and the <em>held stack</em> - which is where
 * Fortune, Silk Touch, experience and block-specific behaviour live. The destroy game event is
 * fired so sculk sensors and the like still hear it.</p>
 *
 * <p>Durability is not spent here: {@link ItemStack#mineBlock} is the caller's job, the same way the
 * vanilla game mode does it.</p>
 */
public final class BlockBreaking {

    private BlockBreaking() {
    }

    /**
     * Breaks {@code pos} with {@code tool} as the tool that did it.
     *
     * @return whether the block was actually removed and its drops rolled.
     */
    public static boolean breakWithTool(ServerLevel level, Player player, BlockPos pos, ItemStack tool) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        boolean canHarvest = state.canHarvestBlock(level, pos, player);
        if (!state.onDestroyedByPlayer(level, pos, player, canHarvest, level.getFluidState(pos))) {
            return false;
        }
        Block block = state.getBlock();
        block.destroy(level, pos, state);
        if (canHarvest) {
            // Where the tool matters: dropResources is called inside with the stack in hand.
            block.playerDestroy(level, player, pos, state, blockEntity, tool);
            popExperience(level, pos, state, tool);
        }
        level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(player, state));
        return true;
    }

    /**
     * The experience the block owes, exactly as Forge's own break event works it out: the block is
     * asked with the tool's Fortune and Silk Touch levels, and silk-touched ore pays nothing. Without
     * this an Amaterasu-blessed pickaxe still pulled ore out of the ground for no experience at all.
     */
    private static void popExperience(ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
        int fortune = tool.getEnchantmentLevel(Enchantments.BLOCK_FORTUNE);
        int silkTouch = tool.getEnchantmentLevel(Enchantments.SILK_TOUCH);
        int experience = state.getExpDrop(level, level.getRandom(), pos, fortune, silkTouch);
        if (experience > 0) {
            state.getBlock().popExperience(level, pos, experience);
        }
    }
}
