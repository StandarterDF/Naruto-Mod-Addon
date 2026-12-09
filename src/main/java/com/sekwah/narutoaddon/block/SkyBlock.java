package com.sekwah.narutoaddon.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BeaconBeamBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * The wall of the Dharma cube: a window into the end sky.
 *
 * <p>It has no model of its own - the drawing is done by {@code SkyBlockRenderer}, which fills the
 * cube with the vanilla end-portal pass. That pass is the only thing in the game that already knows
 * how to draw a parallax starfield, so the block borrows it instead of pretending with a texture.</p>
 *
 * <p>It is also transparent to a beacon beam. The beacon walks the column above itself and stops on
 * the first block that reports a full light block and is not bedrock, so a sky block over a beacon
 * used to cut the beam and, with it, the beacon's effects - the room shell is unbreakable, so the
 * caster had no way to open the ceiling. {@link BeaconBeamBlock} is the vanilla way to say "a beam
 * passes through this block" (it is what stained glass uses); the white colour keeps a plain beam
 * white, and a tinted one is only softened where it crosses the shell.</p>
 */
public class SkyBlock extends Block implements EntityBlock, BeaconBeamBlock {

    public SkyBlock(Properties properties) {
        super(properties);
    }

    /** The beam keeps its own colour through the shell: white is the neutral beacon tint. */
    @Override
    public DyeColor getColor() {
        return DyeColor.WHITE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SkyBlockEntity(pos, state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }
}
