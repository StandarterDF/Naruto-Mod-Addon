package com.sekwah.narutoaddon.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * A chakra seal that watches a perimeter. It can be laid flat on the ground, stuck to a ceiling or
 * pressed against a wall, so a base can be warded without a free floor tile for every seal.
 *
 * <p>The block entity scans for hostile mobs and warns its owner, and a creeper that detonates next
 * to the seal spends its blast on the ward instead of the base: the seal breaks and the explosion is
 * cancelled. Neither job needs a GUI or an entity that would be visible from across the map.</p>
 *
 * <p>The block is deliberately cheap to break: a ward is a warning, not a wall.</p>
 */
public class SentrySealBlock extends BaseEntityBlock {

    /** Which way the seal faces: UP lies on the floor, DOWN on a ceiling, the rest are walls. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    /** A thin plate for each mounting direction; the plate sits against its support. */
    private static final Map<Direction, VoxelShape> SHAPES = Map.of(
            Direction.UP, Block.box(2.0d, 0.0d, 2.0d, 14.0d, 1.0d, 14.0d),
            Direction.DOWN, Block.box(2.0d, 15.0d, 2.0d, 14.0d, 16.0d, 14.0d),
            Direction.NORTH, Block.box(2.0d, 2.0d, 15.0d, 14.0d, 14.0d, 16.0d),
            Direction.SOUTH, Block.box(2.0d, 2.0d, 0.0d, 14.0d, 14.0d, 1.0d),
            Direction.WEST, Block.box(15.0d, 2.0d, 2.0d, 16.0d, 14.0d, 14.0d),
            Direction.EAST, Block.box(0.0d, 2.0d, 2.0d, 1.0d, 14.0d, 14.0d));

    public SentrySealBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockPos support = pos.relative(facing.getOpposite());
        return level.getBlockState(support).isFaceSturdy(level, support, facing);
    }

    @Override
    public net.minecraft.world.InteractionResult use(BlockState state, net.minecraft.world.level.Level level,
                                                    BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                    net.minecraft.world.InteractionHand hand,
                                                    net.minecraft.world.phys.BlockHitResult hit) {
        if (level.isClientSide) {
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.sekwah.narutoaddon.client.ClientSentrySeal.open(pos));
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
                                  LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        return this.canSurvive(state, level, pos) ? state : Blocks.AIR.defaultBlockState();
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SentrySealBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        // Scanning mobs is server work; the client only draws the block.
        return level.isClientSide ? null
                : createTickerHelper(type, NarutoBlocks.SENTRY_SEAL_ENTITY.get(),
                SentrySealBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
                            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SentrySealBlockEntity seal) {
            seal.setOwner(placer);
        }
    }
}
