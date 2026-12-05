package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Tenseigan's gravity drill: a channel that grinds a tunnel through the world as the caster
 * walks.
 *
 * <p>The old version only bit once every ten ticks, so a caster had to stand still and wait for the
 * rock to disappear a slice at a time. That is not a drill, it is a slow pickaxe. It now carves every
 * other tick, and its slice is centred on the body: the blocks the caster is standing in, the ones
 * just ahead and a little to either side all go at once, so walking forward simply opens the way.</p>
 */
public class GravityDrillAbility extends Ability implements Ability.Channeled {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "gravity_drill");

    private static final float COST_PER_TICK = 0.4f;
    private static final int CHAKRA_REGEN_DELAY = 20;

    /** Half-width of the tunnel at no mastery and at full mastery: three blocks wide, then five. */
    private static final int HALF_WIDTH = 1;
    private static final int HALF_WIDTH_MAX = 2;

    /** How high the tunnel is cut, in blocks above the feet. */
    private static final int HEIGHT = 3;
    private static final int HEIGHT_MAX = 4;

    /** How far ahead of the caster the slice reaches, in blocks. */
    private static final int REACH = 2;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!TenseiganAbility.requireOpen(player, ninjaData, this)) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST_PER_TICK);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(net.minecraft.ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Channeled: per-tick work lives in handleChannelling.
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // Every other tick: ten passes a second, so walking forward opens the tunnel instead of
        // stopping at every block while the old ten-tick timer runs down.
        if (ticksChanneled % 2 != 0) {
            return;
        }

        Direction forward = player.getDirection();
        Direction right = (forward.getAxis() == Direction.Axis.Y)
                ? Direction.EAST
                : forward.getClockWise();
        int halfWidth = Mastery.scaledInt(ninjaData, this, HALF_WIDTH, HALF_WIDTH_MAX);
        int height = Mastery.scaledInt(ninjaData, this, HEIGHT, HEIGHT_MAX);

        for (int step = 0; step <= REACH; step++) {
            for (int w = -halfWidth; w <= halfWidth; w++) {
                for (int h = 0; h < height; h++) {
                    BlockPos pos = player.blockPosition()
                            .relative(forward, step)
                            .relative(right, w)
                            .above(h);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) {
                        continue;
                    }
                    if (state.hasBlockEntity()) {
                        continue;
                    }
                    if (state.is(Blocks.BEDROCK)) {
                        continue;
                    }
                    float speed = state.getDestroySpeed(level, pos);
                    if (speed < 0.0f || speed > 5.0f) {
                        continue;
                    }
                    level.removeBlock(pos, false);
                }
            }
        }
        // One puff at the tunnel mouth instead of four particles per broken block: the slice can be
        // forty blocks, and forty times four packets per pass is a lot of noise for a puff of dust.
        BlockPos mouth = player.blockPosition().relative(forward, REACH).above(1);
        level.sendParticles(ParticleTypes.POOF, mouth.getX() + 0.5d, mouth.getY() + 0.5d,
                mouth.getZ() + 0.5d, 6, 0.6d, 0.5d, 0.6d, 0.02d);
    }

    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }
}
