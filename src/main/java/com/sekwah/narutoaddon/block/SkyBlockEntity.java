package com.sekwah.narutoaddon.block;

import com.sekwah.narutoaddon.world.DharmaCells;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Marker entity for {@link SkyBlock}: the renderer needs a block entity to be called at all, it
 * carries no data of its own.
 *
 * <p>Only one of these is created per Dharma room - the one at the middle of the ceiling, see
 * {@code SkyBlockRenderer}. The other shell blocks stay plain blocks, which is what keeps a room
 * from costing fourteen thousand block entities (and a renderer call each, every frame).</p>
 */
public class SkyBlockEntity extends BlockEntity {

    public SkyBlockEntity(BlockPos pos, BlockState state) {
        super(NarutoBlocks.SKY_BLOCK_ENTITY.get(), pos, state);
    }

    /**
     * The room is painted as one box from the anchor, so the frustum has to treat that anchor as
     * covering the whole room rather than one block.
     */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(this.worldPosition).inflate(DharmaCells.ROOM + 4.0d);
    }
}
