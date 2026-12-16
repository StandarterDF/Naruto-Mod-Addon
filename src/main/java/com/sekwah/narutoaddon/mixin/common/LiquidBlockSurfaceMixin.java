package com.sekwah.narutoaddon.mixin.common;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Puts a body that can stand on lava on the real surface, not half a block inside it.
 *
 * <p>Vanilla gives a fluid a standable collision top only when the body answers
 * {@code canStandOnFluid}, and it uses one shared {@code STABLE_SHAPE} for every fluid. That shape
 * is only half a block tall ({@code 0..8/16}), which is fine for the water bob but wrong for lava:
 * a lava source is about eight ninths of a block deep, so a strider - or the addon's Water Walking
 * plus water hand pair - stands roughly four tenths of a block sunk into the lava. From the eyes it
 * reads as slowly sinking while walking.</p>
 *
 * <p>The fix is local to the standing case: when vanilla has already decided the fluid is standable
 * (the returned shape is not empty), the top is replaced with the fluid's own height. Anything that
 * cannot stand on the fluid never reaches this branch, so ordinary swimming and the empty collision
 * of deep lava are untouched.</p>
 */
@Mixin(LiquidBlock.class)
public abstract class LiquidBlockSurfaceMixin {

    @Inject(method = "getCollisionShape", at = @At("RETURN"), cancellable = true)
    private void narutoaddon$standOnTrueLavaSurface(BlockState state, BlockGetter level, BlockPos pos,
                                                    CollisionContext context,
                                                    CallbackInfoReturnable<VoxelShape> cir) {
        VoxelShape shape = cir.getReturnValue();
        if (shape.isEmpty()) {
            // Vanilla refused the standable top; leave it empty.
            return;
        }
        FluidState fluid = state.getFluidState();
        if (!fluid.is(FluidTags.LAVA)) {
            return;
        }
        float height = fluid.getHeight(level, pos);
        if (height <= 0.0f || height > 1.0f) {
            return;
        }
        cir.setReturnValue(Shapes.box(0.0d, 0.0d, 0.0d, 1.0d, height, 1.0d));
    }
}
