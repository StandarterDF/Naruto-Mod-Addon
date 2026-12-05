package com.sekwah.narutoaddon.abilities.utility;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Chakra under the feet, spread over any liquid that can hold a body.
 *
 * <p>Water Walking is the one toggle: while it is held the caster runs across water and, without a
 * second technique or stance, across lava as well. Lava is the same trick done on a hotter surface -
 * the film holds the feet up and keeps the boots from catching - so it is paid for and mastered at
 * the same rate as walking on water. Nothing about it is switched on separately.</p>
 *
 * <p>Lava is not handled with the water bob. The water pushes (the probe at {@code y - 0.47}) are
 * what makes a body hop a little as it crosses; on lava that reads as bouncing over a hot floor and
 * still lets the surface lap at the feet. On lava the body is simply held level: the fall is
 * stopped, the feet are put on the surface, and only a body that is actually inside the lava is
 * lifted out. Fire is cleared every tick the film is doing that work.</p>
 */
public class WaterWalkAbility extends Ability implements Ability.Toggled {

    /** The registry id of the toggle, used by anything that asks whether a body is walking liquids. */
    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "water_walk");

    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }

    /** @return whether this caster is holding the water-walking stance, in either toggle set. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public long defaultCombo() {
        return 3;
    }
    private final int CHARKA_COOLDOWN = 15;

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if(player.getVehicle() != null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.riding", Component.translatable("jutsu.waterwalk").withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }

        float fullCost = this.masteryCost(ninjaData, currentUpkeepPerTick(player));
        if(ninjaData.getChakra() < fullCost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra", Component.translatable("jutsu.waterwalk").withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        // Nothing is charged while the caster stands on dry ground: a free tick must not re-arm the
        // regeneration pause either, or simply leaving the toggle on would stop the bar from coming
        // back while no chakra is being spent at all.
        if (fullCost > 0.0f) {
            ninjaData.useChakra(fullCost, CHARKA_COOLDOWN);
        }
        return true;
    }

    /**
     * The raw price of the stance right now, before the mastery discount: the same 1.0 chakra for a
     * fast push-up and 0.12 for a steady surface that {@link #handleCost} charges, and zero when no
     * liquid is carrying the caster. The upkeep is paid every tick, so this is also the number the
     * mode timer has to price; the flat average it used to show made the countdown lie in both
     * directions (too long on a steady surface, far too short on a fast push-up, and non-zero while
     * the caster stood on dry ground and paid nothing).
     */
    public static float currentUpkeepPerTick(Player player) {
        WaterChecks checks = checkSteadyNormalFastPush(player);
        if (checks.pushUpFast()) {
            return 1.0f;
        }
        return checks.steadyCheck() ? 0.12f : 0.0f;
    }

    /**
     * The per-tick price the upward tick actually takes after mastery, sage and affinity - exactly
     * what {@link #handleCost} charges this tick, and zero on dry ground. The mode timer reads this
     * so its countdown is the number the pool is really losing.
     */
    public static float chargedUpkeepPerTick(INinjaData ninjaData, Player player) {
        return NarutoAbilities.WATER_WALK.get().masteryCost(ninjaData, currentUpkeepPerTick(player));
    }

    public SoundEvent castingSound() {
        return null;
    }

    public record WaterChecks(boolean steadyCheck, boolean pushUpFast, boolean pushUpNormal, boolean overLava) {}

    public static WaterChecks checkSteadyNormalFastPush(Player player) {


        int blockX = (int)Math.floor(player.getX());
        int blockZ = (int)Math.floor(player.getZ());
        final int block1 = (int) Math.round(player.getY() - 0.56f);
        FluidState steadyFluid = walkableFluid(player.level(), new BlockPos(blockX, block1, blockZ));
        boolean steadyCheck = steadyFluid != null;

        int block2 = (int) Math.round(player.getY());
        int beforeBlock2 = (int) Math.round(player.yo);
        FluidState fastFluid = walkableFluid(player.level(), new BlockPos(blockX, block2, blockZ));
        boolean pushUpFast = fastFluid != null;
        if(player.level().isClientSide() && player.yo > player.getY() && !isLava(steadyFluid)) {
            boolean beforeYCheck = walkableFluid(player.level(), new BlockPos(blockX, beforeBlock2, blockZ)) != null;
            if(!beforeYCheck && steadyCheck && player.yo - player.getY() < 0.9f) {
                Vec3 vec = player.getDeltaMovement();
                player.lerpMotion(vec.x(), 0, vec.z());
                player.setPos(player.getX(), block2 + 0.05f, player.getZ());
            } else {
                steadyCheck = false;
            }
        }

        int block3 = (int) Math.round(player.getY() - 0.47f);
        FluidState normalFluid = walkableFluid(player.level(), new BlockPos(blockX, block3, blockZ));
        boolean pushUpNormal = normalFluid != null;

        boolean overLava = isLava(steadyFluid) || isLava(fastFluid) || isLava(normalFluid);
        return new WaterChecks(steadyCheck, pushUpFast, pushUpNormal, overLava);
    }

    private void updatePlayerMovement(Player player, INinjaData ninjaData) {

        // TODO rewrite as this is the old way of doing it ported over
        // TODO also check if the block is waterlogged and non solid
        WaterChecks checks = checkSteadyNormalFastPush(player);


        // TODO sort offset
        Vec3 vec = player.getDeltaMovement();
        double resultingYSpeed = vec.y();
        if (checks.overLava()) {
            // The same film, a different floor. Lava is held flat: no water bob, no launch off the
            // probe under the feet. A body already inside the lava is lifted out; one standing on
            // the surface only has its fall stopped, so walking reads as walking and not as hopping.
            if (checks.pushUpFast()) {
                resultingYSpeed += Mastery.scaledBonus(ninjaData, this, 0.2f);
                if (resultingYSpeed > 0.6D) {
                    resultingYSpeed = 0.6D;
                }
            } else if (resultingYSpeed < 0.0D) {
                resultingYSpeed = 0.0D;
            }
            if (!checks.pushUpFast() && resultingYSpeed <= 0.0D) {
                player.resetFallDistance();
                player.setOnGround(true);
                ninjaData.getDoubleJumpData().canDoubleJumpServer = true;
                if(player.isFallFlying()) {
                    player.stopFallFlying();
                }
                float f = (float)Math.min(0.1D, player.getDeltaMovement().horizontalDistance());
                player.bob += (f - player.bob) * 0.4F;
            }
            // Fire is what lava does to a boot that is not wrapped. While the film carries the
            // caster, the burn is put out instead of being applied.
            player.clearFire();
            player.setRemainingFireTicks(0);
        } else if (checks.pushUpFast) {
            resultingYSpeed += Mastery.scaledBonus(ninjaData, this, 0.2f);
            if (resultingYSpeed > 0.6D) {
                resultingYSpeed = 0.6D;
            }
        }
        else if (checks.pushUpNormal) {
            resultingYSpeed += Mastery.scaledBonus(ninjaData, this, 0.1f);
            if (resultingYSpeed > 0.2D) {
                resultingYSpeed = 0.2D;
            }
        } else if (checks.steadyCheck && resultingYSpeed < 0.0D) {
            resultingYSpeed = 0.0D;
            player.resetFallDistance();
            player.setOnGround(true);
            ninjaData.getDoubleJumpData().canDoubleJumpServer = true;
            if(player.isFallFlying()) {
                player.stopFallFlying();
            }
            // This adds the hand bobbing back to the player
            float f = (float)Math.min(0.1D, player.getDeltaMovement().horizontalDistance());
            player.bob += (f - player.bob) * 0.4F;
        }
        player.lerpMotion(vec.x(), resultingYSpeed, vec.z());

    }

    /**
     * The liquid a foot can be held on at this spot, or null for anything else.
     *
     * <p>Water and lava are both walked by the same stance; a solid block in the way (ice, a closed
     * trapdoor, waterlogged stairs) still refuses, exactly as water walking always did.</p>
     */
    private static FluidState walkableFluid(Level level, BlockPos blockPos) {
        FluidState fluidState = level.getFluidState(blockPos);
        if (!fluidState.is(FluidTags.WATER) && !fluidState.is(FluidTags.LAVA)) {
            return null;
        }
        BlockState blockState = level.getBlockState(blockPos);
        return blockState.blocksMotion() ? null : fluidState;
    }

    private static boolean isLava(FluidState fluidState) {
        return fluidState != null && fluidState.is(FluidTags.LAVA);
    }

    public boolean triggerWaterWalk(Level level, BlockPos blockPos) {
        return walkableFluid(level, blockPos) != null;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Mastery is paid for the time the water is actually walked, not for switching it on - and
        // not for standing on dry land with the stance left running, which used to earn the same.
        WaterChecks checks = checkSteadyNormalFastPush(player);
        if (checks.steadyCheck() || checks.pushUpFast() || checks.pushUpNormal()) {
            this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        }
        updatePlayerMovement(player, ninjaData);
    }

    /**
     * A stance is mastered by holding it, not by switching it on, so the credit is paid per active
     * tick from {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        updatePlayerMovement(player, ninjaData);
    }
}
